package au.com.shiftyjelly.pocketcasts.transcripts.ui

import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import au.com.shiftyjelly.pocketcasts.localization.R as LR

class TranscriptPageStatusTest {

    @Test
    fun `waiting for charging is not treated as running so the generate button can be shown instead of stop`() {
        assertFalse(isTranscriptionRunning(TranscriptionStatus.WaitingForCharging))
        assertFalse(isTranscriptionRunning(TranscriptionStatus.Idle))
        assertTrue(isTranscriptionRunning(TranscriptionStatus.Queued))
        assertTrue(isTranscriptionRunning(TranscriptionStatus.InProgress(TranscriptionStatus.InProgress.Phase.TRANSCRIBING, progressPercent = 0)))
        assertTrue(isTranscriptionRunning(TranscriptionStatus.InProgress(TranscriptionStatus.InProgress.Phase.PREPARING, progressPercent = 0)))
    }

    @Test
    fun `waiting for the download is treated as running so the page offers stop`() {
        assertTrue(isTranscriptionRunning(TranscriptionStatus.WaitingForDownload))
    }

    @Test
    fun `waiting for charging and waiting for the download each have their own description`() {
        assertEquals(
            LR.string.transcription_job_waiting_charging,
            noContentDescriptionRes(TranscriptionStatus.WaitingForCharging, canGenerateTranscript = true),
        )
        assertEquals(
            LR.string.transcription_job_waiting_download,
            noContentDescriptionRes(TranscriptionStatus.WaitingForDownload, canGenerateTranscript = true),
        )
        assertEquals(
            LR.string.transcription_job_queued,
            noContentDescriptionRes(TranscriptionStatus.Queued, canGenerateTranscript = true),
        )
    }
}
