package au.com.shiftyjelly.pocketcasts.repositories.transcription

import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.WorkInfo
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class TranscriptionManagerImplTest {

    @Test
    fun `enqueued work waiting for an unmetered network maps to waiting for constraints`() {
        val info = mockWorkInfo(
            state = WorkInfo.State.ENQUEUED,
            episodeTagged = true,
            constraints = unmeteredConstraints,
        )
        assertEquals(TranscriptionJobState.WAITING_FOR_CONSTRAINTS, mapToJob(info)?.state)
    }

    @Test
    fun `unconstrained enqueued work and blocked work map to queued`() {
        val enqueued = mockWorkInfo(state = WorkInfo.State.ENQUEUED, episodeTagged = true)
        val blocked = mockWorkInfo(state = WorkInfo.State.BLOCKED, episodeTagged = true)
        assertEquals(TranscriptionJobState.QUEUED, mapToJob(enqueued)?.state)
        assertEquals(TranscriptionJobState.QUEUED, mapToJob(blocked)?.state)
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
    fun `cancelled work maps to idle`() {
        assertEquals(TranscriptionStatus.Idle, mapToStatus(listOf(mockWorkInfo(state = WorkInfo.State.CANCELLED))))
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

    private companion object {
        val unmeteredConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .build()
    }
}

private fun mockWorkInfo(
    state: WorkInfo.State,
    episodeTagged: Boolean = false,
    constraints: Constraints = Constraints.NONE,
    outputData: Data = Data.EMPTY,
): WorkInfo = mock {
    on { id } doReturn UUID.randomUUID()
    on { this.state } doReturn state
    on { tags } doReturn if (episodeTagged) {
        setOf(TranscribeEpisodeWorker.episodeTag("episode-uuid"))
    } else {
        emptySet()
    }
    on { this.constraints } doReturn constraints
    on { progress } doReturn Data.EMPTY
    on { this.outputData } doReturn outputData
}
