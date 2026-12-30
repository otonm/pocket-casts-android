package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import com.pocketcasts.whisper.WhisperNative
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * End-to-end transcription: episode audio file → 16 kHz WAV → whisper.cpp →
 * timestamped [TranscriptSegment]s.
 *
 * The episode is transcribed in pieces of [PIECE_DURATION_MS]; after every
 * piece the progress goes to [PartialTranscriptStore], so an interrupted run
 * continues where it stopped.
 *
 * The model context is kept alive across episodes (loading costs seconds and
 * RAM). WorkManager may run several transcription workers in parallel, and
 * whisper_full is not safe to run twice at once on one context, so a mutex
 * serializes every use of the native model handle.
 */
@Singleton
class WhisperTranscriber @Inject constructor(
    private val modelManager: WhisperModelManager,
    private val audioPcmExtractor: AudioPcmExtractor,
    private val partialTranscriptStore: PartialTranscriptStore,
    @ApplicationContext private val context: Context,
) {
    private val mutex = Mutex()
    private var modelHandle = 0L

    /**
     * @param onProgress receives the progress over the whole episode (0-100),
     * never decreasing; polled while the native calls run.
     * @param onPreparing receives the audio extraction progress (0-100) of the
     * first piece; called with 0 right after the mutex is acquired, before
     * whisper.cpp starts.
     * @throws NoSpeechFoundException when no piece produced any segments.
     * @throws IOException when the model fails to load, decoding fails, or
     * whisper.cpp fails.
     */
    suspend fun transcribe(
        episodeUuid: String,
        episodeAudio: File,
        onProgress: suspend (Int) -> Unit = {},
        onPreparing: suspend (Int) -> Unit = {},
    ): TranscriptionResult = mutex.withLock {
        onPreparing(0)
        withContext(Dispatchers.IO) {
            WhisperNative.load()
            val modelFile = modelManager.ensureModel()
            val tempDir = File(context.cacheDir, "whisper-transcription").apply { mkdirs() }
            // Drop WAV files a killed run left behind before its finally block ran.
            tempDir.listFiles { file -> file.name.startsWith("episode-") && file.name.endsWith(".wav") }
                ?.forEach { it.delete() }
            val wavFile = File.createTempFile("episode-", ".wav", tempDir)
            try {
                val handle = ensureModelLoaded(modelFile)
                var durationMs: Long? = null
                var lastOverallPercent = -1
                var isFirstPiece = true
                val result = transcribePieces(
                    saved = partialTranscriptStore.load(episodeUuid, episodeAudio),
                    extract = { startMs ->
                        val preparing = isFirstPiece
                        isFirstPiece = false
                        audioPcmExtractor
                            .extractToWav(
                                episodeAudio,
                                wavFile,
                                startMs = startMs,
                                maxDurationMs = PIECE_DURATION_MS,
                                onProgress = { percent -> if (preparing) onPreparing(percent) },
                            )
                            .also { durationMs = it.durationMs }
                    },
                    transcribe = { audio, language ->
                        coroutineContext.ensureActive()
                        val nativeResult = runNativeTranscribe(handle, wavFile.absolutePath, language) { piecePercent ->
                            if (piecePercent >= 0) {
                                val overall = overallPercent(audio.startMs, audio.endMs, piecePercent, durationMs)
                                if (overall > lastOverallPercent) {
                                    lastOverallPercent = overall
                                    onProgress(overall)
                                }
                            }
                        } ?: throw IOException("Whisper transcription failed for ${episodeAudio.name}")
                        TranscriptionResult(
                            segments = parseSegments(nativeResult.toString(Charsets.UTF_8)),
                            language = WhisperNative.nativeGetDetectedLanguage(handle).takeIf { it.isNotEmpty() },
                        )
                    },
                    save = { partial -> partialTranscriptStore.save(episodeUuid, episodeAudio, partial) },
                )
                if (result.segments.isEmpty()) {
                    throw NoSpeechFoundException()
                }
                result
            } finally {
                wavFile.delete()
            }
        }
    }

    // Runs the blocking native call on a daemon thread and polls its progress
    // from the coroutine, so cancellation can request the native abort
    // (encoder_begin_callback returns false) instead of waiting out whisper_full.
    private suspend fun runNativeTranscribe(
        handle: Long,
        wavPath: String,
        language: String?,
        onProgress: suspend (Int) -> Unit,
    ): ByteArray? {
        val future = CompletableFuture<ByteArray?>()
        thread(isDaemon = true) {
            try {
                future.complete(WhisperNative.nativeTranscribe(handle, wavPath, language))
            } catch (error: Throwable) {
                future.completeExceptionally(error)
            }
        }
        try {
            while (!future.isDone) {
                onProgress(WhisperNative.nativeGetTranscribeProgress(handle))
                delay(PROGRESS_POLL_INTERVAL_MS)
            }
            return future.get()
        } catch (error: ExecutionException) {
            // Unwrap so IOException-based retry logic in the worker sees the real failure.
            throw error.cause ?: error
        } catch (error: CancellationException) {
            withContext(NonCancellable) {
                // The native code clears its cancel flag when a whisper run starts, so a
                // single early request can be lost; keep asking until the native call
                // has really stopped, or the next job would enter the same context.
                while (!future.isDone) {
                    WhisperNative.nativeRequestCancelTranscribe(handle)
                    delay(PROGRESS_POLL_INTERVAL_MS)
                }
            }
            throw error
        }
    }

    private fun ensureModelLoaded(modelFile: File): Long {
        if (modelHandle == 0L) {
            modelHandle = WhisperNative.nativeLoadModel(modelFile.absolutePath)
            if (modelHandle == 0L) {
                throw IOException("Failed to load the Whisper model")
            }
        }
        return modelHandle
    }

    companion object {
        private const val PROGRESS_POLL_INTERVAL_MS = 500L
        internal const val PIECE_DURATION_MS = 5 * 60 * 1000L

        /**
         * Progress over the whole episode from a piece's progress: the piece's
         * share of the duration plus its own percent, clamped to 0..100, or 0
         * when the duration is unknown.
         */
        internal fun overallPercent(pieceStartMs: Long, pieceEndMs: Long, piecePercent: Int, durationMs: Long?): Int {
            if (durationMs == null || durationMs <= 0L) {
                return 0
            }
            val positionMs = pieceStartMs + (pieceEndMs - pieceStartMs) * piecePercent / 100
            return (positionMs * 100 / durationMs).toInt().coerceIn(0, 100)
        }

        internal fun parseSegments(result: String): List<TranscriptSegment> = result.lineSequence()
            .filter { it.isNotBlank() }
            .map { line ->
                val parts = line.split('\t')
                require(parts.size == 3) { "Malformed Whisper segment row" }
                TranscriptSegment(
                    startMs = parts[0].toLong(),
                    endMs = parts[1].toLong(),
                    text = parts[2],
                )
            }
            .toList()
    }
}

data class TranscriptionResult(
    val segments: List<TranscriptSegment>,
    val language: String?,
)

/**
 * Thrown when no piece produced any segments. A permanent failure, so the
 * worker fails at once instead of retrying.
 */
class NoSpeechFoundException : Exception("No speech found")
