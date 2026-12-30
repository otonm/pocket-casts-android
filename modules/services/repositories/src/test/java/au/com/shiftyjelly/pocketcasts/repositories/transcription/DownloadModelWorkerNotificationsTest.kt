package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.app.NotificationCompat
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationHelper
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DownloadModelWorkerNotificationsTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val modelManager = mock<WhisperModelManager>()
    private val notificationHelper = mock<NotificationHelper>()
    private val notificationManager = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val notificationId = Settings.NotificationId.TRANSCRIPTION_MODEL.value

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        // The worker's content intent resolves the app's launch activity, which the test app lacks.
        val launcher = ComponentName(context, "Launcher")
        shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(launcher)
            addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        whenever(notificationHelper.transcriptionChannelBuilder()).thenAnswer {
            NotificationCompat.Builder(context, "test_transcription")
        }
    }

    @Test
    fun `a successful download leaves no untagged notification and posts the tagged result`() {
        runBlocking {
            whenever(modelManager.ensureModel(any())).thenAnswer { invocation ->
                val onProgress = invocation.getArgument<suspend (Int) -> Unit>(0)
                runBlocking { onProgress(50) }
                File("model")
            }
        }

        val result = runWorker()

        assertTrue(result is ListenableWorker.Result.Success)
        assertNull(notificationManager.getNotification(notificationId))
        assertNotNull(notificationManager.getNotification(DownloadModelWorker.RESULT_TAG, notificationId))
    }

    @Test
    fun `a retry removes the progress notification`() {
        runBlocking {
            whenever(modelManager.ensureModel(any())).thenAnswer { invocation ->
                val onProgress = invocation.getArgument<suspend (Int) -> Unit>(0)
                runBlocking { onProgress(50) }
                throw IOException("boom")
            }
        }

        val result = runWorker()

        assertTrue(result is ListenableWorker.Result.Retry)
        assertNull(notificationManager.getNotification(notificationId))
        assertNull(notificationManager.getNotification(DownloadModelWorker.RESULT_TAG, notificationId))
    }

    @Test
    fun `cancellation removes the progress notification`() {
        runBlocking {
            whenever(modelManager.ensureModel(any())).thenAnswer { invocation ->
                val onProgress = invocation.getArgument<suspend (Int) -> Unit>(0)
                runBlocking { onProgress(50) }
                throw CancellationException("cancelled")
            }
        }

        val outcome = runCatching { runWorker() }

        // The cancellation surfaces as a failed future; the cleanup below is the point.
        assertTrue(outcome.isFailure)
        assertNull(notificationManager.getNotification(notificationId))
        assertNull(notificationManager.getNotification(DownloadModelWorker.RESULT_TAG, notificationId))
    }

    private fun runWorker(): ListenableWorker.Result {
        val workerFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): DownloadModelWorker = DownloadModelWorker(appContext, workerParameters, modelManager, notificationHelper)
        }
        return TestListenableWorkerBuilder.from(context, DownloadModelWorker::class.java)
            .setWorkerFactory(workerFactory)
            .build()
            .startWork()
            .get()
    }
}
