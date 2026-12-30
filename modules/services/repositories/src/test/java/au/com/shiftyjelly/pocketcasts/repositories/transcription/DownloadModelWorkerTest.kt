package au.com.shiftyjelly.pocketcasts.repositories.transcription

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class DownloadModelWorkerTest {

    @Test
    fun `a completed download succeeds`() = runTest {
        val modelManager = mock<WhisperModelManager>()
        whenever(modelManager.ensureModel(any())).thenReturn(File("model"))

        val result = DownloadModelWorker.downloadModelSafely(modelManager, runAttemptCount = 0)

        assertTrue(result is ModelDownloadOutcome.Success)
    }

    @Test
    fun `an io error retries while attempts remain`() = runTest {
        val modelManager = mock<WhisperModelManager>()
        whenever(modelManager.ensureModel(any())).thenAnswer { throw IOException("boom") }

        val result = DownloadModelWorker.downloadModelSafely(modelManager, runAttemptCount = 3)

        assertTrue(result is ModelDownloadOutcome.Retry)
    }

    @Test
    fun `the last allowed attempt fails with the error message`() = runTest {
        val modelManager = mock<WhisperModelManager>()
        whenever(modelManager.ensureModel(any())).thenAnswer { throw IOException("boom") }

        val result = DownloadModelWorker.downloadModelSafely(modelManager, runAttemptCount = 4) as ModelDownloadOutcome.Failed

        assertEquals("boom", result.message)
    }

    @Test
    fun `not enough storage fails without retrying`() = runTest {
        val modelManager = mock<WhisperModelManager>()
        whenever(modelManager.ensureModel(any())).thenAnswer { throw NotEnoughStorageException() }

        val result = DownloadModelWorker.downloadModelSafely(modelManager, runAttemptCount = 0) as ModelDownloadOutcome.Failed

        assertEquals(NotEnoughStorageException().message, result.message)
    }

    @Test
    fun `a checksum mismatch fails without retrying`() = runTest {
        val modelManager = mock<WhisperModelManager>()
        whenever(modelManager.ensureModel(any())).thenAnswer { throw ModelChecksumMismatchException() }

        val result = DownloadModelWorker.downloadModelSafely(modelManager, runAttemptCount = 0) as ModelDownloadOutcome.Failed

        assertEquals(ModelChecksumMismatchException().message, result.message)
    }

    @Test
    fun `cancellation is rethrown and never retried`() = runTest {
        val modelManager = mock<WhisperModelManager>()
        whenever(modelManager.ensureModel(any())).thenThrow(CancellationException("cancelled"))

        val error = runCatching { DownloadModelWorker.downloadModelSafely(modelManager, runAttemptCount = 0) }.exceptionOrNull()

        assertTrue(error is CancellationException)
    }
}
