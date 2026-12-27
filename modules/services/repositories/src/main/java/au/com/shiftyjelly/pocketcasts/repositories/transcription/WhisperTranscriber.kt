package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import com.pocketcasts.whisper.WhisperNative
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * End-to-end transcription: episode audio file → 16 kHz WAV → whisper.cpp →
 * timestamped [TranscriptSegment]s.
 *
 * The model context is kept alive across episodes (loading costs seconds and
 * RAM); the transcription worker is the only caller and runs on a single
 * thread, so no locking is needed.
 */
@Singleton
class WhisperTranscriber @Inject constructor(
    private val modelManager: WhisperModelManager,
    private val audioPcmExtractor: AudioPcmExtractor,
    @ApplicationContext private val context: Context,
) {
    private var modelHandle = 0L

    /**
     * @param language whisper language code such as "en", or null to auto-detect.
     * @throws IOException when the model fails to load, decoding fails, or
     * whisper.cpp returns no segments.
     */
    suspend fun transcribe(
        episodeAudio: File,
        language: String? = null,
    ): TranscriptionResult = withContext(Dispatchers.IO) {
        WhisperNative.load()
        val modelFile = modelManager.ensureModel()
        val tempDir = File(context.cacheDir, "whisper-transcription").apply { mkdirs() }
        val wavFile = File.createTempFile("episode-", ".wav", tempDir)
        try {
            val handle = ensureModelLoaded(modelFile)
            audioPcmExtractor.extractToWav(episodeAudio, wavFile)
            coroutineContext.ensureActive()
            val result = WhisperNative.nativeTranscribe(handle, wavFile.absolutePath, language)
            if (result.isEmpty()) {
                throw IOException("Whisper transcription failed for ${episodeAudio.name}")
            }
            val detectedLanguage = WhisperNative.nativeGetDetectedLanguage(handle).takeIf { it.isNotEmpty() }
            TranscriptionResult(segments = parseSegments(result), language = detectedLanguage)
        } finally {
            wavFile.delete()
        }
    }

    fun releaseModel() {
        if (modelHandle != 0L) {
            WhisperNative.nativeReleaseModel(modelHandle)
            modelHandle = 0L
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
        internal fun parseSegments(result: String): List<TranscriptSegment> =
            result.lineSequence()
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