package au.com.shiftyjelly.pocketcasts.repositories.transcription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranscribeEpisodeWorkerTest {

    @Test
    fun `estimates remaining time linearly from the completed percentage`() {
        assertEquals(60_000L, TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 50))
        assertEquals(180_000L, TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 25))
        assertEquals(20_000L, TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 75))
    }

    @Test
    fun `returns null when the percentage is unknown or the work is done`() {
        assertNull(TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 0))
        assertNull(TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = -1))
        assertNull(TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 100))
        assertNull(TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 101))
    }
}
