package au.com.shiftyjelly.pocketcasts.models.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import au.com.shiftyjelly.pocketcasts.models.db.AppDatabase
import au.com.shiftyjelly.pocketcasts.models.entity.Transcript
import kotlinx.coroutines.flow.Flow

@Dao
abstract class TranscriptDao {
    @Query("DELETE FROM episode_transcript WHERE episode_uuid IN (:episodeUuids)")
    protected abstract suspend fun deleteForEpisodesUnsafe(episodeUuids: List<String>)

    // Keeps locally transcribed (Whisper) rows so re-processing show notes never wipes them.
    @Query("DELETE FROM episode_transcript WHERE episode_uuid IN (:episodeUuids) AND url NOT LIKE 'local://%'")
    protected abstract suspend fun deletePublisherForEpisodesUnsafe(episodeUuids: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertAll(transcripts: List<Transcript>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(transcript: Transcript)

    @Transaction
    open suspend fun replaceAll(transcripts: List<Transcript>) {
        deleteForEpisodes(transcripts.map { it.episodeUuid })
        insertAll(transcripts)
    }

    @Transaction
    open suspend fun replacePublisherTranscripts(transcripts: List<Transcript>) {
        transcripts.map { it.episodeUuid }
            .chunked(AppDatabase.SQLITE_BIND_ARG_LIMIT)
            .forEach { chunk -> deletePublisherForEpisodesUnsafe(chunk) }
        insertAll(transcripts)
    }

    @Transaction
    open suspend fun deleteForEpisodes(episodeUuids: Collection<String>) {
        episodeUuids.chunked(AppDatabase.SQLITE_BIND_ARG_LIMIT).forEach { chunk ->
            deleteForEpisodesUnsafe(chunk)
        }
    }

    @Query("SELECT * FROM episode_transcript WHERE episode_uuid IS :episodeUuid")
    abstract fun observeTranscripts(episodeUuid: String): Flow<List<Transcript>>
}
