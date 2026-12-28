package au.com.shiftyjelly.pocketcasts.repositories.transcription

import kotlinx.coroutines.flow.Flow

/**
 * Queues on-device Whisper transcription and exposes its state to the UI.
 */
interface TranscriptionManager {
    /**
     * Enqueues transcription for [episodeUuid] (unique per episode; an
     * already-queued episode is left alone). The episode must be downloaded.
     */
    fun enqueueTranscription(episodeUuid: String)

    /** Emits the current transcription state for [episodeUuid]. */
    fun observeStatus(episodeUuid: String): Flow<TranscriptionStatus>

    /** Cancels any queued, blocked, or running transcription for [episodeUuid]. */
    fun cancelTranscription(episodeUuid: String)

    /** Emits every transcription job WorkManager knows about, including recent terminal ones. */
    fun observeJobs(): Flow<List<TranscriptionJob>>
}

/** A single transcription job as tracked by WorkManager. */
data class TranscriptionJob(
    val episodeUuid: String,
    val state: TranscriptionJobState,
    val progressPercent: Int,
    val remainingMs: Long?,
    val errorMessage: String?,
)

enum class TranscriptionJobState {
    QUEUED,
    WAITING_FOR_CONSTRAINTS,
    DOWNLOADING_MODEL,
    TRANSCRIBING,
    FAILED,
    SUCCEEDED,
    CANCELLED,
}

sealed interface TranscriptionStatus {
    /** No transcription work is queued or running (including blocked-on-constraints). */
    data object Idle : TranscriptionStatus

    data class InProgress(
        val phase: Phase,
        val progressPercent: Int,
        val remainingMs: Long? = null,
    ) : TranscriptionStatus {
        enum class Phase {
            MODEL_DOWNLOAD,
            TRANSCRIBING,
        }
    }

    data object Completed : TranscriptionStatus

    data class Failed(
        val message: String?,
    ) : TranscriptionStatus
}
