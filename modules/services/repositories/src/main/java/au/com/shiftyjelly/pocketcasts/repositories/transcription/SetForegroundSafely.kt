package au.com.shiftyjelly.pocketcasts.repositories.transcription

import kotlinx.coroutines.CancellationException
import timber.log.Timber

/**
 * Runs [setForeground], which on Android 12+ throws
 * ForegroundServiceStartNotAllowedException when the app is in the background.
 * In that case it logs and returns false so the job can continue in the
 * background; cancellation is rethrown.
 */
internal suspend fun setForegroundSafely(setForeground: suspend () -> Unit): Boolean = try {
    setForeground()
    true
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Timber.e(error, "Failed to move the transcription job to the foreground, continuing in the background")
    false
}
