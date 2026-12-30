package au.com.shiftyjelly.pocketcasts.repositories.transcription

import androidx.work.ListenableWorker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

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

    @Test
    fun `estimates remaining time from the start of a resumed run`() {
        // Resumed at 40%, ran for a minute and reached 60%: 20% took a minute, so 40% remain.
        assertEquals(120_000L, TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 60, startPercent = 40))
        assertNull(TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 40, startPercent = 40))
        assertNull(TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 30, startPercent = 40))
        assertNull(TranscribeEpisodeWorker.estimateRemainingMs(elapsedMs = 60_000L, progressPercent = 100, startPercent = 40))
    }

    @Test
    fun `an automatic job without the model fails and never downloads it`() = runTest {
        val modelManager = mock<WhisperModelManager>()
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)

        val result = TranscribeEpisodeWorker.automaticModelFailure(automatic = true, modelManager = modelManager)

        assertTrue(result is ListenableWorker.Result.Failure)
        assertEquals(
            "Download the transcription model first",
            (result as ListenableWorker.Result.Failure).outputData.getString(TranscribeEpisodeWorker.KEY_ERROR),
        )
        verify(modelManager, never()).ensureModel(any())
    }

    @Test
    fun `an automatic job with the model ready proceeds`() = runTest {
        val modelManager = mock<WhisperModelManager>()
        whenever(modelManager.modelState()).thenReturn(ModelModelState.READY)

        val result = TranscribeEpisodeWorker.automaticModelFailure(automatic = true, modelManager = modelManager)

        assertNull(result)
    }

    @Test
    fun `a manual job never checks the model state up front`() = runTest {
        val modelManager = mock<WhisperModelManager>()

        val result = TranscribeEpisodeWorker.automaticModelFailure(automatic = false, modelManager = modelManager)

        assertNull(result)
        verify(modelManager, never()).modelState()
    }
}
