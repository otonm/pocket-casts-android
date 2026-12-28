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
