package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import au.com.shiftyjelly.pocketcasts.models.db.dao.TranscriptDao
import au.com.shiftyjelly.pocketcasts.models.entity.PodcastEpisode
import au.com.shiftyjelly.pocketcasts.models.entity.Transcript
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.BufferedSource
import okio.buffer
import okio.source

/**
 * Persists locally transcribed (Whisper) transcripts: a VTT file under
 * `filesDir/transcripts/` plus an `episode_transcript` row with a synthetic
 * `local://` URL and `is_generated = true`.
 *
 * The synthetic URL scheme keeps local rows distinguishable from publisher
 * URLs (which are always http(s)) and lets
 * `TranscriptManagerImpl` read from disk instead of the network.
 */
interface TranscriptStore {
    /** Writes [segments] as a local VTT file and upserts the episode's transcript row. */
    suspend fun saveTranscript(episode: PodcastEpisode, segments: List<TranscriptSegment>, language: String?)

    /** Opens a saved local transcript file. Throws [IOException] when the file is missing. */
    fun openLocalTranscript(url: String): BufferedSource

    /** Deletes the local VTT file for an episode. Database rows are deleted by the episode-deletion path. */
    fun deleteLocalFiles(episodeUuid: String)

    companion object {
        internal const val URL_PREFIX = "local://whisper/"
        internal const val FILE_SUFFIX = ".vtt"

        fun isFileUrl(url: String): Boolean = url.startsWith(URL_PREFIX)

        fun localTranscriptUrl(episodeUuid: String): String = "$URL_PREFIX$episodeUuid$FILE_SUFFIX"
    }
}

@Singleton
class TranscriptStoreImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transcriptDao: TranscriptDao,
) : TranscriptStore {

    override suspend fun saveTranscript(
        episode: PodcastEpisode,
        segments: List<TranscriptSegment>,
        language: String?,
    ) = withContext(Dispatchers.IO) {
        val file = localFile(episode.uuid)
        file.parentFile?.mkdirs()
        val tempFile = File(file.parentFile, "${file.name}.tmp")
        tempFile.writeText(WhisperVttWriter.write(segments))
        if (!tempFile.renameTo(file)) {
            tempFile.delete()
            throw IOException("Failed to save transcript file for episode ${episode.uuid}")
        }
        transcriptDao.upsert(
            Transcript(
                episodeUuid = episode.uuid,
                url = TranscriptStore.localTranscriptUrl(episode.uuid),
                type = "text/vtt",
                isGenerated = true,
                language = language,
            ),
        )
    }

    override fun openLocalTranscript(url: String): BufferedSource {
        val file = localFileForUrl(url)
        if (!file.exists()) {
            throw IOException("Local transcript file is missing: $url")
        }
        return file.source().buffer()
    }

    override fun deleteLocalFiles(episodeUuid: String) {
        localFile(episodeUuid).delete()
    }

    private fun localFile(episodeUuid: String): File =
        File(context.filesDir, "transcripts/$episodeUuid${TranscriptStore.FILE_SUFFIX}")

    private fun localFileForUrl(url: String): File {
        val episodeUuid = url
            .removePrefix(TranscriptStore.URL_PREFIX)
            .removeSuffix(TranscriptStore.FILE_SUFFIX)
        return localFile(episodeUuid)
    }
}