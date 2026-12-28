package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class TranscriptionManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : TranscriptionManager {

    override fun enqueueTranscription(episodeUuid: String) {
        TranscribeEpisodeWorker.enqueue(context, episodeUuid)
    }

    override fun observeStatus(episodeUuid: String): Flow<TranscriptionStatus> = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWorkFlow(TranscribeEpisodeWorker.episodeTag(episodeUuid))
        .map(::mapToStatus)

    override fun cancelTranscription(episodeUuid: String) {
        WorkManager.getInstance(context).cancelUniqueWork(TranscribeEpisodeWorker.episodeTag(episodeUuid))
    }

    override fun observeJobs(): Flow<List<TranscriptionJob>> = WorkManager.getInstance(context)
        .getWorkInfosByTagFlow(TranscribeEpisodeWorker.WORKER_TAG)
        .map { infos -> infos.mapNotNull(::mapToJob) }
}

private fun mapToStatus(infos: List<WorkInfo>): TranscriptionStatus {
    val info = infos.firstOrNull() ?: return TranscriptionStatus.Idle
    return when (info.state) {
        WorkInfo.State.SUCCEEDED -> TranscriptionStatus.Completed

        WorkInfo.State.FAILED -> TranscriptionStatus.Failed(info.outputData.getString(TranscribeEpisodeWorker.KEY_ERROR))

        WorkInfo.State.RUNNING -> TranscriptionStatus.InProgress(
            phase = if (info.progress.getInt(TranscribeEpisodeWorker.KEY_PHASE, TranscribeEpisodeWorker.PHASE_TRANSCRIBING) ==
                TranscribeEpisodeWorker.PHASE_MODEL_DOWNLOAD
            ) {
                TranscriptionStatus.InProgress.Phase.MODEL_DOWNLOAD
            } else {
                TranscriptionStatus.InProgress.Phase.TRANSCRIBING
            },
            progressPercent = info.progress.getInt(TranscribeEpisodeWorker.KEY_PROGRESS, -1),
            remainingMs = info.progress.getLong(TranscribeEpisodeWorker.KEY_REMAINING_MS, -1L).takeIf { it >= 0 },
        )

        // QUEUED and BLOCKED (e.g. waiting for Wi-Fi) both mean "nothing happening yet".
        else -> TranscriptionStatus.Idle
    }
}

private fun mapToJob(info: WorkInfo): TranscriptionJob? {
    // WorkInfo (WorkManager 2.12) does not expose the worker's input data; the
    // episode uuid travels in the per-episode tag instead.
    val episodeUuid = info.tags
        .firstOrNull { it.startsWith(TranscribeEpisodeWorker.EPISODE_TAG_PREFIX) }
        ?.removePrefix(TranscribeEpisodeWorker.EPISODE_TAG_PREFIX)
        ?: return null
    val phase = info.progress.getInt(TranscribeEpisodeWorker.KEY_PHASE, TranscribeEpisodeWorker.PHASE_TRANSCRIBING)
    val state = when (info.state) {
        WorkInfo.State.ENQUEUED -> TranscriptionJobState.QUEUED
        WorkInfo.State.BLOCKED -> TranscriptionJobState.WAITING_FOR_CONSTRAINTS
        WorkInfo.State.RUNNING ->
            if (phase == TranscribeEpisodeWorker.PHASE_MODEL_DOWNLOAD) {
                TranscriptionJobState.DOWNLOADING_MODEL
            } else {
                TranscriptionJobState.TRANSCRIBING
            }
        WorkInfo.State.FAILED -> TranscriptionJobState.FAILED
        WorkInfo.State.SUCCEEDED -> TranscriptionJobState.SUCCEEDED
        WorkInfo.State.CANCELLED -> TranscriptionJobState.CANCELLED
    }
    return TranscriptionJob(
        episodeUuid = episodeUuid,
        state = state,
        progressPercent = info.progress.getInt(TranscribeEpisodeWorker.KEY_PROGRESS, -1),
        remainingMs = info.progress.getLong(TranscribeEpisodeWorker.KEY_REMAINING_MS, -1L).takeIf { it >= 0 },
        errorMessage = info.outputData.getString(TranscribeEpisodeWorker.KEY_ERROR)?.takeIf { state == TranscriptionJobState.FAILED },
    )
}
