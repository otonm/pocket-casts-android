package au.com.shiftyjelly.pocketcasts.repositories.transcription

import java.util.UUID
import kotlinx.coroutines.flow.Flow

/**
 * Queues on-device Whisper transcription and exposes its state to the UI.
 */
interface TranscriptionManager {
    /**
     * Enqueues transcription for [episodeUuid] (unique per episode). A waiting
     * job for the same episode is replaced so it starts now; a running one is
     * left alone. An episode that is still downloading gets a job that waits
     * for the download and starts when it succeeds.
     */
    fun enqueueTranscription(episodeUuid: String)

    /**
     * Called when the download of [episodeUuid] succeeded. Replaces a job that
     * waited for the download with one that starts now; otherwise enqueues the
     * automatic transcription when the setting is on. Ignores uuids that are
     * not podcast episodes.
     */
    fun onEpisodeDownloaded(episodeUuid: String)

    /**
     * Re-applies the current automatic constraints to waiting automatic jobs,
     * so jobs left over from an earlier version stop waiting for Wi-Fi. Jobs
     * are cancelled when the model is missing.
     */
    fun updateAutomaticConstraints()

    /** Emits the current transcription state for [episodeUuid]. */
    fun observeStatus(episodeUuid: String): Flow<TranscriptionStatus>

    /** Cancels any queued, blocked, or running transcription for [episodeUuid]. */
    fun cancelTranscription(episodeUuid: String)

    /** Emits every transcription job WorkManager knows about, including recent terminal ones. */
    fun observeJobs(): Flow<List<TranscriptionJob>>

    /** Hides a failed job from [observeJobs]; a later attempt for the same episode shows up again. */
    fun dismissJob(jobId: UUID)

    /** Starts the background download of the transcription model, if it is not already running. */
    fun downloadModel()

    /** Cancels the background model download, if one is queued or running. */
    fun cancelModelDownload()

    /**
     * Emits the state of the model download: its own background job, or a download
     * started by a transcription job, via [WhisperModelManager.downloadProgress].
     */
    fun observeModelDownload(): Flow<ModelDownloadState>
}

/** A single transcription job as tracked by WorkManager. */
data class TranscriptionJob(
    val id: UUID,
    val episodeUuid: String,
    val state: TranscriptionJobState,
    val progressPercent: Int,
    val remainingMs: Long?,
    val errorMessage: String?,
)

enum class TranscriptionJobState {
    QUEUED,
    WAITING_FOR_CHARGING,
    WAITING_FOR_DOWNLOAD,
    DOWNLOADING_MODEL,
    PREPARING,
    TRANSCRIBING,
    FAILED,
    SUCCEEDED,
    CANCELLED,
}

sealed interface TranscriptionStatus {
    /** No transcription work to show: nothing queued or running, or the last attempt was cancelled. */
    data object Idle : TranscriptionStatus

    /** Queued for transcription but not started yet; the worker has not begun running. */
    data object Queued : TranscriptionStatus

    /** Queued but only starts while the device is charging. */
    data object WaitingForCharging : TranscriptionStatus

    /** Queued but the episode is still downloading; starts when the download succeeds. */
    data object WaitingForDownload : TranscriptionStatus

    data class InProgress(
        val phase: Phase,
        val progressPercent: Int,
        val remainingMs: Long? = null,
    ) : TranscriptionStatus {
        enum class Phase {
            MODEL_DOWNLOAD,
            PREPARING,
            TRANSCRIBING,
        }
    }

    data object Completed : TranscriptionStatus

    data class Failed(
        val message: String?,
    ) : TranscriptionStatus
}

/** The state of the transcription model download, for the settings UI. */
sealed interface ModelDownloadState {
    /** No download queued, running, or the last one finished or was cancelled. */
    data object Idle : ModelDownloadState

    /** Queued for the download but not started yet; the device is offline or waiting for a retry. */
    data object WaitingForNetwork : ModelDownloadState

    /**
     * A download is running. [isCancellable] is true only when the download's own
     * background job is running; a download started by a transcription job is false.
     */
    data class Downloading(
        val percent: Int?,
        val isCancellable: Boolean,
    ) : ModelDownloadState

    data class Failed(
        val message: String?,
    ) : ModelDownloadState
}
