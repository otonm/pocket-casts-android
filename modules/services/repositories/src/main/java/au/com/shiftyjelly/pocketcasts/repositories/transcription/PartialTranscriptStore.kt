package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Progress of an interrupted transcription: the segments so far, where the next
 * piece starts and the detected language. Ignored when the audio file changed.
 */
data class PartialTranscript(
    val segments: List<TranscriptSegment>,
    val nextStartMs: Long,
    val language: String?,
)

/**
 * Persists [PartialTranscript]s next to the finished transcripts under
 * `cacheDir/whisper-transcription/`, so an interrupted transcription continues
 * where it stopped. A failed save must never fail the transcription itself; the
 * run then just starts the piece over.
 */
@Singleton
class PartialTranscriptStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * Returns the saved progress for [episodeUuid], or null when it is missing,
     * malformed, or was saved for a different state of [audioFile].
     */
    suspend fun load(episodeUuid: String, audioFile: File): PartialTranscript? = withContext(Dispatchers.IO) {
        try {
            readPartial(partialFile(episodeUuid), audioFile)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }
    }

    /** Writes [partial] for [episodeUuid] atomically; logs and gives up on failure. */
    suspend fun save(episodeUuid: String, audioFile: File, partial: PartialTranscript) = withContext(Dispatchers.IO) {
        try {
            val file = partialFile(episodeUuid)
            file.parentFile?.mkdirs()
            val tempFile = File(file.parentFile, "${file.name}.tmp")
            val header = listOf(
                VERSION,
                audioFile.length().toString(),
                audioFile.lastModified().toString(),
                partial.nextStartMs.toString(),
                partial.language.orEmpty(),
            ).joinToString("\t")
            val rows = partial.segments.joinToString("\n") { segment -> "${segment.startMs}\t${segment.endMs}\t${segment.text}" }
            val content = if (rows.isEmpty()) "$header\n" else "$header\n$rows\n"
            tempFile.writeText(content)
            if (!tempFile.renameTo(file)) {
                tempFile.delete()
                throw IOException("Failed to save partial transcript for episode $episodeUuid")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.e(error, "Failed to save partial transcript for episode $episodeUuid")
        }
    }

    fun delete(episodeUuid: String) {
        partialFile(episodeUuid).delete()
    }

    private fun readPartial(file: File, audioFile: File): PartialTranscript? {
        if (!file.isFile) {
            return null
        }
        val lines = file.readLines()
        val header = lines.firstOrNull()?.split('\t') ?: return null
        require(header.size == 5 && header[0] == VERSION) { "Malformed partial transcript header" }
        if (header[1].toLong() != audioFile.length() || header[2].toLong() != audioFile.lastModified()) {
            return null
        }
        return PartialTranscript(
            segments = WhisperTranscriber.parseSegments(lines.drop(1).joinToString("\n")),
            nextStartMs = header[3].toLong(),
            language = header[4].takeIf { it.isNotEmpty() },
        )
    }

    private fun partialFile(episodeUuid: String): File = File(
        File(context.cacheDir, "whisper-transcription"),
        "$episodeUuid.partial",
    )

    private companion object {
        const val VERSION = "1"
    }
}
