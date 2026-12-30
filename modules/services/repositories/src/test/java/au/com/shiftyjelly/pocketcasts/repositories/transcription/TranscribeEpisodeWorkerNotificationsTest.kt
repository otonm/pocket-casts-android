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
import androidx.work.workDataOf
import au.com.shiftyjelly.pocketcasts.models.entity.PodcastEpisode
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.file.FileStorage
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationHelper
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import java.util.Date
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class TranscribeEpisodeWorkerNotificationsTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val episodeManager = mock<EpisodeManager>()
    private val fileStorage = mock<FileStorage>()
    private val modelManager = mock<WhisperModelManager>()
    private val transcriber = mock<WhisperTranscriber>()
    private val transcriptStore = mock<TranscriptStore>()
    private val partialTranscriptStore = mock<PartialTranscriptStore>()
    private val notificationHelper = mock<NotificationHelper>()
    private val notificationManager = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val notificationId = Settings.NotificationId.TRANSCRIPTION.value

    private val episode = PodcastEpisode(uuid = "ep-1", publishedDate = Date(), title = "Episode One")

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        // The worker's result notification opens the episode via a deep link that resolves the launch activity.
        val launcher = ComponentName(context, "Launcher")
        shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(launcher)
            addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        whenever(notificationHelper.transcriptionChannelBuilder()).thenAnswer {
            NotificationCompat.Builder(context, "test_transcription")
        }
        runBlocking { whenever(episodeManager.findByUuid(episode.uuid)).thenReturn(episode) }
    }

    @Test
    fun `a finished job posts its tagged result and leaves no untagged notification`() {
        // The JVM has no native whisper library, so the job fails on the way; the
        // untagged progress notification must not survive the job either way.
        val result = runWorker()

        assertTrue(result is ListenableWorker.Result.Failure)
        assertNull(notificationManager.getNotification(notificationId))
        assertNotNull(notificationManager.getNotification(episode.uuid, notificationId))
    }

    private fun runWorker(): ListenableWorker.Result {
        val workerFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): TranscribeEpisodeWorker = TranscribeEpisodeWorker(
                appContext,
                workerParameters,
                episodeManager,
                fileStorage,
                modelManager,
                transcriber,
                transcriptStore,
                partialTranscriptStore,
                notificationHelper,
            )
        }
        return TestListenableWorkerBuilder.from(context, TranscribeEpisodeWorker::class.java)
            .setInputData(workDataOf(TranscribeEpisodeWorker.INPUT_EPISODE_UUID to episode.uuid))
            .setWorkerFactory(workerFactory)
            .build()
            .startWork()
            .get()
    }
}
