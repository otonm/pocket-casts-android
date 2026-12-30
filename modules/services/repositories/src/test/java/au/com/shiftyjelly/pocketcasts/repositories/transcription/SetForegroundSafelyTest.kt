package au.com.shiftyjelly.pocketcasts.repositories.transcription

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetForegroundSafelyTest {

    @Test
    fun `a successful promotion returns true`() = runTest {
        assertTrue(setForegroundSafely { })
    }

    @Test
    fun `a failing setForeground returns false instead of throwing`() = runTest {
        // Android 12+ throws ForegroundServiceStartNotAllowedException when the app is in the background.
        assertFalse(setForegroundSafely { throw IllegalStateException("Not allowed to start service") })
    }

    @Test
    fun `cancellation is rethrown`() = runTest {
        val error = runCatching { setForegroundSafely { throw CancellationException("cancelled") } }.exceptionOrNull()
        assertTrue(error is CancellationException)
    }
}
