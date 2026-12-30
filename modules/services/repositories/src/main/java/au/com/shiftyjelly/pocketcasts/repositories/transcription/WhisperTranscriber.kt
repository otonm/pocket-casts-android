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
 * The model context is kept alive across episodes (loading costs seconds and
 * RAM). WorkManager may run several transcription workers in parallel, and
 * whisper_full is not safe to run twice at once on one context, so a mutex
 * serializes every use of the native model handle.
 */
@Singleton
class WhisperTranscriber @Inject constructor(
    private val modelManager: WhisperModelManager,
    private val audioPcmExtractor: AudioPcmExtractor,
    @ApplicationContext private val context: Context,
) {
    private val mutex = Mutex()
    private var modelHandle = 0L

    /**
     * @param language whisper language code such as "en", or null to auto-detect.
     * @param onProgress receives the native transcription percentage (0-100), or
     * -1 before the first progress callback; polled while the native call runs.
     * @param onPreparing receives the audio extraction percentage (0-100); called
     * with 0 right after the mutex is acquired, before whisper.cpp starts.
     * @throws IOException when the model fails to load, decoding fails, whisper.cpp
     * fails, or no speech was found.
     */
    suspend fun transcribe(
        episodeAudio: File,
        language: String? = null,
        onProgress: suspend (Int) -> Unit = {},
        onPreparing: suspend (Int) -> Unit = {},
    ): TranscriptionResult = mutex.withLock {
        onPreparing(0)
        withContext(Dispatchers.IO) {
            WhisperNative.load()
            val modelFile = modelManager.ensureModel()
            val tempDir = File(context.cacheDir, "whisper-transcription").apply { mkdirs() }
            val wavFile = File.createTempFile("episode-", ".wav", tempDir)
            try {
                val handle = ensureModelLoaded(modelFile)
                audioPcmExtractor.extractToWav(episodeAudio, wavFile, onProgress = onPreparing)
                coroutineContext.ensureActive()
                val result = runNativeTranscribe(handle, wavFile.absolutePath, language, onProgress)
                    ?: throw IOException("Whisper transcription failed for ${episodeAudio.name}")
                val segments = parseSegments(result.toString(Charsets.UTF_8))
                if (segments.isEmpty()) {
                    throw IOException("No speech found")
                }
                val detectedLanguage = WhisperNative.nativeGetDetectedLanguage(handle).takeIf { it.isNotEmpty() }
                TranscriptionResult(segments = segments, language = detectedLanguage)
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
