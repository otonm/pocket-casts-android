package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Decodes an episode's audio file to a 16 kHz mono PCM s16le WAV file using
 * MediaExtractor + MediaCodec, streaming straight to disk so a one-hour
 * episode never sits in memory.
 *
 * Linear-interpolation resampling (see [LinearResampler]) is good enough for
 * speech recognition; it aliases on steep content but Whisper is robust to it.
 */
@Singleton
class AudioPcmExtractor @Inject constructor() {

    suspend fun extractToWav(
        source: File,
        target: File,
        onProgress: suspend (Int) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(source.absolutePath)
            val trackIndex = selectAudioTrack(extractor)
            val trackFormat = extractor.getTrackFormat(trackIndex)
            val mimeType = trackFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalArgumentException("Audio track has no MIME type")
            val durationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                trackFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                -1L
            }
            extractor.selectTrack(trackIndex)

            val codec = MediaCodec.createDecoderByType(mimeType)
            try {
                codec.configure(trackFormat, null, null, 0)
                codec.start()
                decodeToWav(extractor, codec, target, durationUs, onProgress)
            } finally {
                try {
                    codec.stop()
                } catch (ignored: IllegalStateException) {
                    // The codec may never have been started.
                }
                codec.release()
            }
        } finally {
            extractor.release()
        }
    }

    private fun selectAudioTrack(extractor: MediaExtractor): Int {
        for (index in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
            if (mime != null && mime.startsWith("audio/")) {
                return index
            }
        }
        throw IllegalArgumentException("No audio track found")
    }

    private suspend fun decodeToWav(
        extractor: MediaExtractor,
        codec: MediaCodec,
        target: File,
        durationUs: Long,
        onProgress: suspend (Int) -> Unit,
    ) {
        val output = RandomAccessFile(target, "rw")
        try {
            output.setLength(0)
            output.write(PLACEHOLDER_HEADER)

            var resampler = LinearResampler(LinearResampler.TARGET_SAMPLE_RATE)
            var channelCount = 1
            var isFloatOutput = false
            var interleaved = FloatArray(FRAMES_CAPACITY)
            var mono = FloatArray(FRAMES_CAPACITY)
            val writeScratch = ByteArray(WRITE_SCRATCH_BYTES)
            var writePos = 0
            var pcmBytes = 0L
            var eosQueued = false
            var tryAgainCount = 0
            var lastReportedPercent = -1

            fun flushWrites() {
                if (writePos > 0) {
                    output.write(writeScratch, 0, writePos)
                    writePos = 0
                }
            }

            while (true) {
                coroutineContext.ensureActive()
                val inputIndex = codec.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                // MediaCodec forbids queueing input after END_OF_STREAM was queued.
                if (inputIndex >= 0 && !eosQueued) {
                    val inputBuffer = codec.getInputBuffer(inputIndex)!!
                    inputBuffer.clear()
                    val sampleSize = extractor.readSampleData(inputBuffer, 0)
                    if (sampleSize < 0) {
                        codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosQueued = true
                    } else {
                        codec.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }

                val bufferInfo = MediaCodec.BufferInfo()
                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = codec.outputFormat
                        channelCount = format.getIntOr(MediaFormat.KEY_CHANNEL_COUNT, 1)
                        val sampleRate = format.getIntOr(MediaFormat.KEY_SAMPLE_RATE, LinearResampler.TARGET_SAMPLE_RATE)
                        val encoding = format.getIntOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                        isFloatOutput = encoding == AudioFormat.ENCODING_PCM_FLOAT
                        resampler = LinearResampler(sampleRate)
                    }

                    outputIndex >= 0 -> {
                        val outputBuffer = codec.getOutputBuffer(outputIndex)!!
                        val isCodecConfig = bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (bufferInfo.size > 0 && !isCodecConfig) {
                            val bytesPerSample = if (isFloatOutput) 4 else 2
                            val frames = bufferInfo.size / bytesPerSample / channelCount
                            if (frames > interleaved.size / channelCount) {
                                interleaved = FloatArray(frames * channelCount)
                                mono = FloatArray(frames)
                            }
                            if (frames > mono.size) {
                                mono = FloatArray(frames)
                            }
                            outputBuffer.order(ByteOrder.LITTLE_ENDIAN)
                            outputBuffer.position(bufferInfo.offset)
                            readInterleaved(outputBuffer, interleaved, frames * channelCount, isFloatOutput)
                            mixToMono(interleaved, frames, channelCount, mono)
                            resampler.process(mono, frames) { sample ->
                                writeScratch[writePos++] = (sample.toInt() and 0xFF).toByte()
                                writeScratch[writePos++] = ((sample.toInt() shr 8) and 0xFF).toByte()
                                pcmBytes += 2
                                if (writePos == writeScratch.size) {
                                    output.write(writeScratch, 0, writePos)
                                    writePos = 0
                                }
                            }
                            val percent = extractionPercent(bufferInfo.presentationTimeUs, durationUs)
                            if (percent != null && percent != lastReportedPercent) {
                                lastReportedPercent = percent
                                onProgress(percent)
                            }
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            break
                        }
                        tryAgainCount = 0
                    }

                    else -> {
                        // INFO_TRY_AGAIN_LATER
                        if (eosQueued && ++tryAgainCount >= MAX_TRY_AGAIN_AFTER_EOS) {
                            break
                        }
                    }
                }
            }
            flushWrites()
            patchWavHeader(output, pcmBytes)
        } finally {
            output.close()
        }
    }

    private fun readInterleaved(buffer: java.nio.ByteBuffer, target: FloatArray, count: Int, isFloat: Boolean) {
        if (isFloat) {
            buffer.asFloatBuffer().get(target, 0, minOf(count, buffer.remaining() / 4))
        } else {
            val shorts = buffer.asShortBuffer()
            val available = minOf(count, shorts.remaining())
            for (index in 0 until available) {
                target[index] = shorts.get(index) / 32768f
            }
        }
    }

    private fun MediaFormat.getIntOr(key: String, default: Int): Int = if (containsKey(key)) getInteger(key) else default

    private fun patchWavHeader(output: RandomAccessFile, pcmBytes: Long) {
        val riffSize = (36 + pcmBytes).toInt()
        output.seek(4)
        output.write(int32LE(riffSize))
        output.seek(40)
        output.write(int32LE(pcmBytes.toInt()))
    }

    private fun int32LE(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte(),
    )

    private companion object {
        const val DEQUEUE_TIMEOUT_US = 10_000L
        const val FRAMES_CAPACITY = 16_384
        const val WRITE_SCRATCH_BYTES = 16_384 * 2
        const val MAX_TRY_AGAIN_AFTER_EOS = 50

        val PLACEHOLDER_HEADER = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            0, 0, 0, 0,
            'W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte(),
            'f'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte(), ' '.code.toByte(),
            16, 0, 0, 0,
            1, 0, // PCM
            1, 0, // mono
            0x80.toByte(), 0x3E, 0, 0, // 16000 Hz
            0x00, 0x7D, 0, 0, // 32000 bytes/s
            2, 0, // block align
            16, 0, // bits per sample
            'd'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte(),
            0, 0, 0, 0,
        )
    }
}

/**
 * Extraction progress as a whole percent of the decoded presentation time over
 * the track duration, clamped to 0..100, or null when the duration is unknown.
 */
internal fun extractionPercent(positionUs: Long, durationUs: Long): Int? {
    if (durationUs <= 0L) {
        return null
    }
    return (positionUs * 100 / durationUs).toInt().coerceIn(0, 100)
}
