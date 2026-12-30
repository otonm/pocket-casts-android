package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.os.Build
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.workDataOf
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class TranscriptionManagerImplTest {

    @Test
    fun `enqueued work waiting for charging maps to waiting for charging`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            episodeTagged = true,
            constraints = chargingConstraints,
        )
        assertEquals(TranscriptionJobState.WAITING_FOR_CHARGING, mapToJob(info)?.state)
    }

    @Test
    fun `enqueued work with a retry in progress maps to queued even when charging is required`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            episodeTagged = true,
            constraints = chargingConstraints,
            runAttemptCount = 1,
        )
        assertEquals(TranscriptionJobState.QUEUED, mapToJob(info)?.state)
    }

    @Test
    fun `unconstrained enqueued work, blocked work and unmetered work map to queued`() {
        val enqueued = mockWorkInfo(state = WorkInfo.State.ENQUEUED, episodeTagged = true)
        val blocked = mockWorkInfo(state = WorkInfo.State.BLOCKED, episodeTagged = true)
        val unmetered = mockWorkInfo(state = WorkInfo.State.ENQUEUED, episodeTagged = true, constraints = unmeteredConstraints)
        assertEquals(TranscriptionJobState.QUEUED, mapToJob(enqueued)?.state)
        assertEquals(TranscriptionJobState.QUEUED, mapToJob(blocked)?.state)
        assertEquals(TranscriptionJobState.QUEUED, mapToJob(unmetered)?.state)
    }

    @Test
    fun `enqueued and blocked work map to the queued status`() {
        assertEquals(
            TranscriptionStatus.Queued,
            mapToStatus(listOf(mockWorkInfo(state = WorkInfo.State.ENQUEUED))),
        )
        assertEquals(
            TranscriptionStatus.Queued,
            mapToStatus(listOf(mockWorkInfo(state = WorkInfo.State.BLOCKED))),
        )
    }

    @Test
    fun `enqueued work waiting for charging maps to the waiting for charging status`() {
        val info = mockWorkInfo(state = WorkInfo.State.ENQUEUED, constraints = chargingConstraints)
        assertEquals(TranscriptionStatus.WaitingForCharging, mapToStatus(listOf(info)))
    }

    @Test
    fun `enqueued work with a retry in progress maps to the queued status even when charging is required`() {
        val info = mockWorkInfo(state = WorkInfo.State.ENQUEUED, constraints = chargingConstraints, runAttemptCount = 2)
        assertEquals(TranscriptionStatus.Queued, mapToStatus(listOf(info)))
    }

    @Test
    fun `enqueued work waiting for the download maps to waiting for download as a job and a status`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            episodeTagged = true,
            waitingForDownloadTagged = true,
        )
        assertEquals(TranscriptionJobState.WAITING_FOR_DOWNLOAD, mapToJob(info)?.state)
        assertEquals(TranscriptionStatus.WaitingForDownload, mapToStatus(listOf(info)))
    }

    @Test
    fun `a running job without progress data maps to queued instead of transcribing`() {
        val info = mockWorkInfo(state = WorkInfo.State.RUNNING, episodeTagged = true)
        assertEquals(TranscriptionStatus.Queued, mapToStatus(listOf(info)))
        assertEquals(TranscriptionJobState.QUEUED, mapToJob(info)?.state)
    }

    @Test
    fun `cancelled work maps to idle`() {
        assertEquals(TranscriptionStatus.Idle, mapToStatus(listOf(mockWorkInfo(state = WorkInfo.State.CANCELLED))))
    }

    @Test
    fun `a running job waiting for the transcriber maps to queued`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.RUNNING,
            episodeTagged = true,
            progress = workDataOf(
                TranscribeEpisodeWorker.KEY_PHASE to TranscribeEpisodeWorker.PHASE_WAITING,
                TranscribeEpisodeWorker.KEY_PROGRESS to -1,
            ),
        )
        assertEquals(TranscriptionStatus.Queued, mapToStatus(listOf(info)))
        assertEquals(TranscriptionJobState.QUEUED, mapToJob(info)?.state)
    }

    @Test
    fun `a running job preparing the audio maps to preparing with its percent`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.RUNNING,
            episodeTagged = true,
            progress = workDataOf(
                TranscribeEpisodeWorker.KEY_PHASE to TranscribeEpisodeWorker.PHASE_PREPARING,
                TranscribeEpisodeWorker.KEY_PROGRESS to 37,
            ),
        )
        assertEquals(
            TranscriptionStatus.InProgress(TranscriptionStatus.InProgress.Phase.PREPARING, progressPercent = 37),
            mapToStatus(listOf(info)),
        )
        assertEquals(TranscriptionJobState.PREPARING, mapToJob(info)?.state)
    }

    @Test
    fun `failed job carries its error message`() {
        val output = Data.Builder()
            .putString(TranscribeEpisodeWorker.KEY_ERROR, "Whisper transcription failed")
            .build()
        val job = mapToJob(mockWorkInfo(state = WorkInfo.State.FAILED, episodeTagged = true, outputData = output))
        assertEquals(TranscriptionJobState.FAILED, job?.state)
        assertEquals("Whisper transcription failed", job?.errorMessage)
    }

    @Test
    fun `work without an episode tag is skipped`() {
        assertNull(mapToJob(mockWorkInfo(state = WorkInfo.State.SUCCEEDED)))
    }

    @Test
    fun `automatic constraints never require a network or storage regardless of the charging setting`() {
        for (onlyWhenCharging in listOf(true, false)) {
            val constraints = automaticConstraints(onlyWhenCharging)
            assertEquals(onlyWhenCharging, constraints.requiresCharging())
            assertEquals(NetworkType.NOT_REQUIRED, constraints.requiredNetworkType)
            assertTrue(!constraints.requiresStorageNotLow())
        }
    }

    @Test
    fun `a waiting manual job is replaced and any other state keeps the existing work`() {
        assertEquals(
            ExistingWorkPolicy.REPLACE,
            manualEnqueuePolicy(listOf(mockWorkInfo(state = WorkInfo.State.ENQUEUED))),
        )
        assertEquals(
            ExistingWorkPolicy.REPLACE,
            manualEnqueuePolicy(listOf(mockWorkInfo(state = WorkInfo.State.BLOCKED))),
        )
        assertEquals(
            ExistingWorkPolicy.KEEP,
            manualEnqueuePolicy(listOf(mockWorkInfo(state = WorkInfo.State.RUNNING))),
        )
        assertEquals(
            ExistingWorkPolicy.KEEP,
            manualEnqueuePolicy(listOf(mockWorkInfo(state = WorkInfo.State.SUCCEEDED))),
        )
        assertEquals(
            ExistingWorkPolicy.KEEP,
            manualEnqueuePolicy(listOf(mockWorkInfo(state = WorkInfo.State.FAILED))),
        )
        assertEquals(
            ExistingWorkPolicy.KEEP,
            manualEnqueuePolicy(listOf(mockWorkInfo(state = WorkInfo.State.CANCELLED))),
        )
        assertEquals(ExistingWorkPolicy.KEEP, manualEnqueuePolicy(emptyList()))
    }

    @Test
    fun `a leftover unmetered job is re-enqueued without the network requirement`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            episodeTagged = true,
            constraints = unmeteredConstraints,
        )
        val update = automaticJobUpdate(info, onlyWhenCharging = false, modelReady = true)
        assertEquals("episode-uuid", (update as AutomaticJobUpdate.Reenqueue).episodeUuid)
        assertEquals(NetworkType.NOT_REQUIRED, update.constraints.requiredNetworkType)
        assertTrue(!update.constraints.requiresCharging())
    }

    @Test
    fun `an automatic job with outdated charging constraints is re-enqueued`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            episodeTagged = true,
            automaticTagged = true,
            constraints = Constraints.NONE,
        )
        val update = automaticJobUpdate(info, onlyWhenCharging = true, modelReady = true)
        assertEquals("episode-uuid", (update as AutomaticJobUpdate.Reenqueue).episodeUuid)
        assertTrue(update.constraints.requiresCharging())
    }

    @Test
    fun `an up-to-date automatic job is left alone`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            episodeTagged = true,
            automaticTagged = true,
            constraints = chargingConstraints,
        )
        assertNull(automaticJobUpdate(info, onlyWhenCharging = true, modelReady = true))
    }

    @Test
    fun `a manual job is never touched`() {
        val info = mockWorkInfo(state = WorkInfo.State.ENQUEUED, episodeTagged = true)
        assertNull(automaticJobUpdate(info, onlyWhenCharging = true, modelReady = true))
        assertNull(automaticJobUpdate(info, onlyWhenCharging = false, modelReady = true))
    }

    @Test
    fun `a running automatic job is never touched`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.RUNNING,
            episodeTagged = true,
            automaticTagged = true,
            constraints = Constraints.NONE,
        )
        assertNull(automaticJobUpdate(info, onlyWhenCharging = true, modelReady = true))
    }

    @Test
    fun `a waiting automatic job is cancelled when the model is missing`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            episodeTagged = true,
            automaticTagged = true,
            constraints = chargingConstraints,
        )
        val update = automaticJobUpdate(info, onlyWhenCharging = true, modelReady = false)
        assertEquals("episode-uuid", (update as AutomaticJobUpdate.Cancel).episodeUuid)
    }

    @Test
    fun `without the unique work and without progress the model download is idle`() {
        assertEquals(ModelDownloadState.Idle, modelDownloadState(emptyList(), null))
    }

    @Test
    fun `progress without the unique work downloads but cannot be cancelled`() {
        assertEquals(ModelDownloadState.Downloading(percent = 42, isCancellable = false), modelDownloadState(emptyList(), 42))
    }

    @Test
    fun `enqueued work waits for the network, also while a retry is pending`() {
        assertEquals(
            ModelDownloadState.WaitingForNetwork,
            modelDownloadState(listOf(mockWorkInfo(state = WorkInfo.State.ENQUEUED)), null),
        )
        assertEquals(
            ModelDownloadState.WaitingForNetwork,
            modelDownloadState(listOf(mockWorkInfo(state = WorkInfo.State.ENQUEUED, runAttemptCount = 2)), null),
        )
        assertEquals(
            ModelDownloadState.WaitingForNetwork,
            modelDownloadState(listOf(mockWorkInfo(state = WorkInfo.State.BLOCKED)), null),
        )
    }

    @Test
    fun `a running download reports its percent and can be cancelled`() {
        val info = mockWorkInfo(state = WorkInfo.State.RUNNING, progress = workDataOf(DownloadModelWorker.KEY_PROGRESS to 30))
        assertEquals(ModelDownloadState.Downloading(percent = 30, isCancellable = true), modelDownloadState(listOf(info), null))
    }

    @Test
    fun `a running download without a percent still downloads`() {
        val info = mockWorkInfo(state = WorkInfo.State.RUNNING)
        assertEquals(ModelDownloadState.Downloading(percent = null, isCancellable = true), modelDownloadState(listOf(info), null))
    }

    @Test
    fun `failed model download carries its message`() {
        val output = Data.Builder()
            .putString(DownloadModelWorker.KEY_ERROR, "boom")
            .build()
        val info = mockWorkInfo(state = WorkInfo.State.FAILED, outputData = output)
        assertEquals(ModelDownloadState.Failed("boom"), modelDownloadState(listOf(info), null))
    }

    @Test
    fun `succeeded and cancelled model downloads are idle`() {
        assertEquals(ModelDownloadState.Idle, modelDownloadState(listOf(mockWorkInfo(state = WorkInfo.State.SUCCEEDED)), null))
        assertEquals(ModelDownloadState.Idle, modelDownloadState(listOf(mockWorkInfo(state = WorkInfo.State.CANCELLED)), null))
    }

    @Test
    fun `progress on finished work means a transcription job is downloading the model`() {
        // WorkManager keeps finished work for about a day; live progress there is the
        // transcription job's download, not the finished work's.
        val failed = mockWorkInfo(state = WorkInfo.State.FAILED, outputData = Data.Builder().putString(DownloadModelWorker.KEY_ERROR, "boom").build())
        assertEquals(ModelDownloadState.Downloading(percent = 42, isCancellable = false), modelDownloadState(listOf(failed), 42))
        assertEquals(
            ModelDownloadState.Downloading(percent = 42, isCancellable = false),
            modelDownloadState(listOf(mockWorkInfo(state = WorkInfo.State.SUCCEEDED)), 42),
        )
        assertEquals(
            ModelDownloadState.Downloading(percent = 42, isCancellable = false),
            modelDownloadState(listOf(mockWorkInfo(state = WorkInfo.State.CANCELLED)), 42),
        )
    }

    private companion object {
        val chargingConstraints = Constraints.Builder()
            .setRequiresCharging(true)
            .build()
        val unmeteredConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .build()
    }
}

@Config(sdk = [Build.VERSION_CODES.S])
@RunWith(RobolectricTestRunner::class)
class TranscriptionManagerStopReasonTest {

    @Test
    fun `a run stopped by the charging constraint maps to waiting for charging as a job`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            episodeTagged = true,
            constraints = chargingConstraints,
            runAttemptCount = 1,
            stopReason = WorkInfo.STOP_REASON_CONSTRAINT_CHARGING,
        )
        assertEquals(TranscriptionJobState.WAITING_FOR_CHARGING, mapToJob(info)?.state)
    }

    @Test
    fun `a run stopped by the charging constraint maps to waiting for charging as a status`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            constraints = chargingConstraints,
            runAttemptCount = 1,
            stopReason = WorkInfo.STOP_REASON_CONSTRAINT_CHARGING,
        )
        assertEquals(TranscriptionStatus.WaitingForCharging, mapToStatus(listOf(info)))
    }

    private companion object {
        val chargingConstraints = Constraints.Builder()
            .setRequiresCharging(true)
            .build()
    }
}

private fun mockWorkInfo(
    state: WorkInfo.State,
    episodeTagged: Boolean = false,
    automaticTagged: Boolean = false,
    waitingForDownloadTagged: Boolean = false,
    constraints: Constraints = Constraints.NONE,
    runAttemptCount: Int = 0,
    stopReason: Int = WorkInfo.STOP_REASON_NOT_STOPPED,
    progress: Data = Data.EMPTY,
    outputData: Data = Data.EMPTY,
): WorkInfo = mock {
    on { id } doReturn UUID.randomUUID()
    on { this.state } doReturn state
    on { tags } doReturn buildSet {
        if (episodeTagged) {
            add(TranscribeEpisodeWorker.episodeTag("episode-uuid"))
        }
        if (automaticTagged) {
            add(TranscribeEpisodeWorker.AUTOMATIC_TAG)
        }
        if (waitingForDownloadTagged) {
            add(TranscribeEpisodeWorker.WAITING_FOR_DOWNLOAD_TAG)
        }
    }
    on { this.constraints } doReturn constraints
    on { this.runAttemptCount } doReturn runAttemptCount
    on { this.stopReason } doReturn stopReason
    on { this.progress } doReturn progress
    on { this.outputData } doReturn outputData
}
