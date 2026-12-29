package au.com.shiftyjelly.pocketcasts.repositories.transcription

import kotlin.math.floor

/**
 * Linear-interpolation resampler from an arbitrary sample rate to
 * [TARGET_SAMPLE_RATE], streaming buffer by buffer.
 *
 * Carries the fractional read position across buffers so the output stream is
 * continuous. At a buffer boundary the interpolation may need the sample just
 * before the current buffer, so the last sample of the previous buffer is
 * remembered and used as the left neighbour.
 */
internal class LinearResampler(private val sourceSampleRate: Int) {

    private val step = sourceSampleRate.toDouble() / TARGET_SAMPLE_RATE
    private var carryPos = 0.0
    private var lastSample = 0f

    /** Converts the first [count] samples of [input], invoking [writeS16] per output sample. */
    fun process(input: FloatArray, count: Int, writeS16: (Short) -> Unit) {
        if (count == 0) {
            return
        }
        if (sourceSampleRate == TARGET_SAMPLE_RATE) {
            for (index in 0 until count) {
                writeS16(toS16(input[index]))
            }
            lastSample = input[count - 1]
            return
        }
        var pos = carryPos
        while (pos + 1 < count) {
            // floor, not toInt(): carryPos lies in [-1, 0) at buffer boundaries,
            // where the left neighbour is the previous buffer's last sample.
            val index = floor(pos).toInt()
            val fraction = (pos - index).toFloat()
            val left = if (index < 0) lastSample else input[index]
            val value = left * (1f - fraction) + input[index + 1] * fraction
            writeS16(toS16(value))
            pos += step
        }
        carryPos = pos - count
        lastSample = input[count - 1]
    }

    private fun toS16(value: Float): Short = (value.coerceIn(-1f, 1f) * 32767f).toInt().toShort()

    companion object {
        const val TARGET_SAMPLE_RATE = 16000
    }
}

/** Mixes [frames] interleaved frames from [interleaved] into [target] as mono samples. */
internal fun mixToMono(interleaved: FloatArray, frames: Int, channelCount: Int, target: FloatArray) {
    for (frame in 0 until frames) {
        var sum = 0f
        for (channel in 0 until channelCount) {
            sum += interleaved[frame * channelCount + channel]
        }
        target[frame] = sum / channelCount
    }
}
