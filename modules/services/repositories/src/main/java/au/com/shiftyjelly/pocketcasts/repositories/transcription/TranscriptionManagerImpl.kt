package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import au.com.shiftyjelly.pocketcasts.coroutines.di.ApplicationScope
import au.com.shiftyjelly.pocketcasts.models.db.AppDatabase
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

@Singleton
class TranscriptionManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: Settings,
    private val appDatabase: AppDatabase,
    private val modelManager: WhisperModelManager,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : TranscriptionManager {

    // shortcut: in-memory only, a dismissed failure can reappear after a restart until WorkManager
    // prunes it; persist if that annoys.
    private val dismissedJobIds = MutableStateFlow<Set<UUID>>(emptySet())

    override fun enqueueTranscription(episodeUuid: String) {
        applicationScope.launch {
            val episode = findEpisode(episodeUuid)
            val isWaitingForDownload = episode != null && !episode.isDownloaded && episode.isDownloadCancellable
            val uniqueWork = TranscribeEpisodeWorker.episodeTag(episodeUuid)
            val infos = withContext(Dispatchers.IO) {
                WorkManager.getInstance(context).getWorkInfosForUniqueWork(uniqueWork).get()
            }
            // Replace only a waiting job so the manual transcription starts now; a running
            // job must not be cancelled, and finished work can be started again with KEEP.
            val policy = manualEnqueuePolicy(infos)
            if (!isWaitingForDownload) {
                TranscribeEpisodeWorker.enqueue(context, episodeUuid, policy = policy)
                return@launch
            }
            // The episode is still downloading: queue a job that waits far into the future,
            // replaced without the delay when the download succeeds (onEpisodeDownloaded).
            val operation = TranscribeEpisodeWorker.enqueue(context, episodeUuid, waitForDownload = true, policy = policy)
            try {
                operation.await()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.w(error, "Failed to enqueue the transcription waiting for the download of $episodeUuid")
            }
            // The download can finish while the enqueue is still running; start now if it did.
            if (findEpisode(episodeUuid)?.isDownloaded == true) {
                TranscribeEpisodeWorker.enqueue(context, episodeUuid, policy = ExistingWorkPolicy.REPLACE)
            }
        }
    }

    override fun onEpisodeDownloaded(episodeUuid: String) {
        applicationScope.launch {
            // Local files and other non-podcast episodes have no download to wait for.
            if (findEpisode(episodeUuid) == null) {
                return@launch
            }
            val isWaiting = withContext(Dispatchers.IO) {
                WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(TranscribeEpisodeWorker.episodeTag(episodeUuid))
                    .get()
                    .any(::isWaitingForDownload)
            }
            if (isWaiting) {
                TranscribeEpisodeWorker.enqueue(context, episodeUuid, policy = ExistingWorkPolicy.REPLACE)
            } else if (settings.autoTranscribeDownloads.value) {
                enqueueAutomaticTranscription(episodeUuid)
            }
        }
    }

    private suspend fun enqueueAutomaticTranscription(episodeUuid: String) {
        if (modelManager.modelState() != ModelModelState.READY) {
            Timber.d("Skipping automatic transcription of $episodeUuid: the model is not downloaded")
            return
        }
        TranscribeEpisodeWorker.enqueue(
            context = context,
            episodeUuid = episodeUuid,
            constraints = automaticConstraints(),
            automatic = true,
        )
    }

    private suspend fun findEpisode(episodeUuid: String) = withContext(Dispatchers.IO) {
        appDatabase.episodeDao().findByUuid(episodeUuid)
    }

    override fun updateAutomaticConstraints() {
        applicationScope.launch {
            try {
                val infos = withContext(Dispatchers.IO) {
                    WorkManager.getInstance(context).getWorkInfosByTag(TranscribeEpisodeWorker.WORKER_TAG).get()
                }
                val modelReady = modelManager.modelState() == ModelModelState.READY
                val onlyWhenCharging = settings.autoTranscribeOnlyWhenCharging.value
                infos.forEach { info ->
                    val update = automaticJobUpdate(info, onlyWhenCharging = onlyWhenCharging, modelReady = modelReady)
                    when (update) {
                        null -> Unit

                        is AutomaticJobUpdate.Cancel -> WorkManager.getInstance(context)
                            .cancelUniqueWork(TranscribeEpisodeWorker.episodeTag(update.episodeUuid))

                        is AutomaticJobUpdate.Reenqueue -> TranscribeEpisodeWorker.enqueue(
                            context = context,
                            episodeUuid = update.episodeUuid,
                            constraints = update.constraints,
                            automatic = true,
                            policy = ExistingWorkPolicy.REPLACE,
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.e(error, "Failed to update the automatic transcription constraints")
            }
        }
    }

    override fun observeStatus(episodeUuid: String): Flow<TranscriptionStatus> = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWorkFlow(TranscribeEpisodeWorker.episodeTag(episodeUuid))
        .map(::mapToStatus)

    override fun cancelTranscription(episodeUuid: String) {
        WorkManager.getInstance(context).cancelUniqueWork(TranscribeEpisodeWorker.episodeTag(episodeUuid))
    }

    override fun observeJobs(): Flow<List<TranscriptionJob>> = combine(
        WorkManager.getInstance(context).getWorkInfosByTagFlow(TranscribeEpisodeWorker.WORKER_TAG),
        dismissedJobIds,
    ) { infos, dismissed ->
        infos.filterNot { it.id in dismissed }.mapNotNull(::mapToJob)
    }

    override fun dismissJob(jobId: UUID) {
        dismissedJobIds.update { it + jobId }
    }

    override fun downloadModel() {
        DownloadModelWorker.enqueue(context)
    }

    override fun cancelModelDownload() {
        WorkManager.getInstance(context).cancelUniqueWork(DownloadModelWorker.WORK_NAME)
    }

    override fun observeModelDownload(): Flow<ModelDownloadState> = combine(
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(DownloadModelWorker.WORK_NAME),
        modelManager.downloadProgress,
    ) { infos, progress ->
        modelDownloadState(infos, progress)
    }

    private fun automaticConstraints(): Constraints = automaticConstraints(settings.autoTranscribeOnlyWhenCharging.value)
}

internal fun automaticConstraints(onlyWhenCharging: Boolean): Constraints = Constraints.Builder()
    .setRequiresCharging(onlyWhenCharging)
    .build()

/**
 * REPLACE only while the existing job is waiting, so a manual transcription
 * starts now without ever cancelling a running one; KEEP also starts finished
 * work again.
 */
internal fun manualEnqueuePolicy(infos: List<WorkInfo>): ExistingWorkPolicy = if (infos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }) {
    ExistingWorkPolicy.REPLACE
} else {
    ExistingWorkPolicy.KEEP
}

internal sealed interface AutomaticJobUpdate {
    val episodeUuid: String

    data class Cancel(override val episodeUuid: String) : AutomaticJobUpdate

    data class Reenqueue(override val episodeUuid: String, val constraints: Constraints) : AutomaticJobUpdate
}

/**
 * The action for a waiting job that is automatic or left over from a version
 * that waited for Wi-Fi, or null when the job must be left alone.
 */
internal fun automaticJobUpdate(info: WorkInfo, onlyWhenCharging: Boolean, modelReady: Boolean): AutomaticJobUpdate? {
    val isWaiting = info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED
    val isAutomaticOrLegacy = info.tags.contains(TranscribeEpisodeWorker.AUTOMATIC_TAG) ||
        info.constraints.requiredNetworkType == NetworkType.UNMETERED
    if (!isWaiting || !isAutomaticOrLegacy) {
        return null
    }
    val episodeUuid = info.tags
        .firstOrNull { it.startsWith(TranscribeEpisodeWorker.EPISODE_TAG_PREFIX) }
        ?.removePrefix(TranscribeEpisodeWorker.EPISODE_TAG_PREFIX)
        ?: return null
    if (!modelReady) {
        return AutomaticJobUpdate.Cancel(episodeUuid)
    }
    val constraints = automaticConstraints(onlyWhenCharging)
    return if (info.constraints == constraints) {
        null
    } else {
        AutomaticJobUpdate.Reenqueue(episodeUuid, constraints)
    }
}

/**
 * An enqueued job with a charging constraint is waiting for charging when it has not run
 * yet, or when a previous run was stopped by the constraint (e.g. the phone was unplugged
 * mid-run) and WorkManager put it back to ENQUEUED keeping the stop reason. A retry after
 * an error reports [WorkInfo.STOP_REASON_NOT_STOPPED] and stays a plain queued job.
 */
internal fun isWaitingForCharging(info: WorkInfo): Boolean {
    if (info.state != WorkInfo.State.ENQUEUED || !info.constraints.requiresCharging()) {
        return false
    }
    if (info.runAttemptCount == 0) {
        return true
    }
    // WorkInfo.stopReason is only available from API 31; before that the stop reason of a
    // run is unknown and a stopped run keeps looking like a plain retry.
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        info.stopReason == WorkInfo.STOP_REASON_CONSTRAINT_CHARGING
}

/** An enqueued job that [TranscribeEpisodeWorker.enqueue] tagged while the episode was still downloading. */
internal fun isWaitingForDownload(info: WorkInfo): Boolean = info.state == WorkInfo.State.ENQUEUED && TranscribeEpisodeWorker.WAITING_FOR_DOWNLOAD_TAG in info.tags

internal fun mapToStatus(infos: List<WorkInfo>): TranscriptionStatus {
    val info = infos.firstOrNull() ?: return TranscriptionStatus.Idle
    return when (info.state) {
        WorkInfo.State.SUCCEEDED -> TranscriptionStatus.Completed

        WorkInfo.State.FAILED -> TranscriptionStatus.Failed(info.outputData.getString(TranscribeEpisodeWorker.KEY_ERROR))

        WorkInfo.State.RUNNING -> {
            val progressPercent = info.progress.getInt(TranscribeEpisodeWorker.KEY_PROGRESS, -1)
            val remainingMs = info.progress.getLong(TranscribeEpisodeWorker.KEY_REMAINING_MS, -1L).takeIf { it >= 0 }
            when (info.progress.getInt(TranscribeEpisodeWorker.KEY_PHASE, TranscribeEpisodeWorker.PHASE_WAITING)) {
                TranscribeEpisodeWorker.PHASE_MODEL_DOWNLOAD -> TranscriptionStatus.InProgress(
                    phase = TranscriptionStatus.InProgress.Phase.MODEL_DOWNLOAD,
                    progressPercent = progressPercent,
                    remainingMs = remainingMs,
                )

                TranscribeEpisodeWorker.PHASE_PREPARING -> TranscriptionStatus.InProgress(
                    phase = TranscriptionStatus.InProgress.Phase.PREPARING,
                    progressPercent = progressPercent,
                    remainingMs = remainingMs,
                )

                // Waiting for another job's transcriber mutex; not running yet.
                TranscribeEpisodeWorker.PHASE_WAITING -> TranscriptionStatus.Queued

                else -> TranscriptionStatus.InProgress(
                    phase = TranscriptionStatus.InProgress.Phase.TRANSCRIBING,
                    progressPercent = progressPercent,
                    remainingMs = remainingMs,
                )
            }
        }

        // Not started yet; see isWaitingForCharging and isWaitingForDownload for when it still counts as waiting.
        WorkInfo.State.ENQUEUED ->
            when {
                isWaitingForDownload(info) -> TranscriptionStatus.WaitingForDownload
                isWaitingForCharging(info) -> TranscriptionStatus.WaitingForCharging
                else -> TranscriptionStatus.Queued
            }

        WorkInfo.State.BLOCKED -> TranscriptionStatus.Queued

        WorkInfo.State.CANCELLED -> TranscriptionStatus.Idle
    }
}

internal fun mapToJob(info: WorkInfo): TranscriptionJob? {
    // WorkInfo (WorkManager 2.12) does not expose the worker's input data; the
    // episode uuid travels in the per-episode tag instead.
    val episodeUuid = info.tags
        .firstOrNull { it.startsWith(TranscribeEpisodeWorker.EPISODE_TAG_PREFIX) }
        ?.removePrefix(TranscribeEpisodeWorker.EPISODE_TAG_PREFIX)
        ?: return null
    val phase = info.progress.getInt(TranscribeEpisodeWorker.KEY_PHASE, TranscribeEpisodeWorker.PHASE_WAITING)
    val state = when (info.state) {
        // BLOCKED means waiting on a prerequisite in a work chain.
        WorkInfo.State.ENQUEUED ->
            when {
                isWaitingForDownload(info) -> TranscriptionJobState.WAITING_FOR_DOWNLOAD
                isWaitingForCharging(info) -> TranscriptionJobState.WAITING_FOR_CHARGING
                else -> TranscriptionJobState.QUEUED
            }

        WorkInfo.State.BLOCKED -> TranscriptionJobState.QUEUED

        WorkInfo.State.RUNNING ->
            when (phase) {
                TranscribeEpisodeWorker.PHASE_MODEL_DOWNLOAD -> TranscriptionJobState.DOWNLOADING_MODEL

                TranscribeEpisodeWorker.PHASE_PREPARING -> TranscriptionJobState.PREPARING

                // Waiting for another job's transcriber mutex; not running yet.
                TranscribeEpisodeWorker.PHASE_WAITING -> TranscriptionJobState.QUEUED

                else -> TranscriptionJobState.TRANSCRIBING
            }

        WorkInfo.State.FAILED -> TranscriptionJobState.FAILED

        WorkInfo.State.SUCCEEDED -> TranscriptionJobState.SUCCEEDED

        WorkInfo.State.CANCELLED -> TranscriptionJobState.CANCELLED
    }
    return TranscriptionJob(
        id = info.id,
        episodeUuid = episodeUuid,
        state = state,
        progressPercent = info.progress.getInt(TranscribeEpisodeWorker.KEY_PROGRESS, -1),
        remainingMs = info.progress.getLong(TranscribeEpisodeWorker.KEY_REMAINING_MS, -1L).takeIf { it >= 0 },
        errorMessage = info.outputData.getString(TranscribeEpisodeWorker.KEY_ERROR)?.takeIf { state == TranscriptionJobState.FAILED },
    )
}

/**
 * The model download state from the unique download work combined with the
 * live [WhisperModelManager.downloadProgress], which is also set while a
 * transcription job downloads the model.
 */
internal fun modelDownloadState(infos: List<WorkInfo>, progress: Int?): ModelDownloadState {
    val info = infos.firstOrNull() ?: return progress?.let { ModelDownloadState.Downloading(it, isCancellable = false) } ?: ModelDownloadState.Idle
    return when (info.state) {
        WorkInfo.State.RUNNING -> ModelDownloadState.Downloading(
            percent = progress ?: info.progress.getInt(DownloadModelWorker.KEY_PROGRESS, -1).takeIf { it >= 0 },
            isCancellable = true,
        )

        // ENQUEUED also covers waiting for a retry after a failed attempt.
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> ModelDownloadState.WaitingForNetwork

        // WorkManager keeps finished work for about a day; non-null progress there means a
        // transcription job is downloading the model right now.
        WorkInfo.State.FAILED, WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED ->
            progress?.let { ModelDownloadState.Downloading(it, isCancellable = false) }
                ?: if (info.state == WorkInfo.State.FAILED) {
                    ModelDownloadState.Failed(info.outputData.getString(DownloadModelWorker.KEY_ERROR))
                } else {
                    ModelDownloadState.Idle
                }
    }
}
