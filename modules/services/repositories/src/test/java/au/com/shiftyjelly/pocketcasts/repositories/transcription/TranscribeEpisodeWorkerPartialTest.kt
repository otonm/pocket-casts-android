package au.com.shiftyjelly.pocketcasts.repositories.transcription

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
import au.com.shiftyjelly.pocketcasts.repositories.file.FileStorage
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationHelper
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import com.pocketcasts.whisper.WhisperNative
import java.io.File
import java.io.IOException
import java.util.Date
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class TranscribeEpisodeWorkerPartialTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val episodeManager = mock<EpisodeManager>()
    private val fileStorage = mock<FileStorage>()
    private val modelManager = mock<WhisperModelManager>()
    private val transcriber = mock<WhisperTranscriber>()
    private val transcriptStore = mock<TranscriptStore>()
    private val partialTranscriptStore = mock<PartialTranscriptStore>()
    private val notificationHelper = mock<NotificationHelper>()

    private val episode = PodcastEpisode(uuid = "ep-1", publishedDate = Date(), title = "Episode One")

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        // The result notification opens the episode via a deep link that resolves the launch activity.
        val launcher = ComponentName(context, "Launcher")
        shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(launcher)
            addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        whenever(notificationHelper.transcriptionChannelBuilder()).thenAnswer {
            NotificationCompat.Builder(context, "test_transcription")
        }
        val audioFile = tempFolder.newFile("episode.mp3")
        runBlocking {
            whenever(episodeManager.findByUuid(episode.uuid)).thenReturn(episode)
            whenever(fileStorage.getOrCreatePodcastEpisodeFile(episode)).thenReturn(audioFile)
            whenever(modelManager.ensureModel(any())).thenReturn(audioFile)
        }
        // Pretend the native library is loaded so the job gets past the ABI check.
        loadedLibraryField().set(WhisperNative, "test")
    }

    @After
    fun tearDown() {
        // Leave the JVM looking like a device without the native library for the other tests.
        loadedLibraryField().set(WhisperNative, null)
    }

    @Test
    fun `deletes the partial transcript once the transcript is saved`() {
        runBlocking {
            whenever(transcriber.transcribe(any(), any(), any(), any()))
                .thenReturn(TranscriptionResult(listOf(TranscriptSegment(0, 1000, "text")), "en"))
        }

        val result = runWorker()

        assertTrue("expected success but was $result", result is ListenableWorker.Result.Success)
        verify(partialTranscriptStore).delete(episode.uuid)
    }

    @Test
    fun `keeps the partial transcript when transcription fails`() {
        runBlocking {
            // thenThrow would reject the checked IOException; the answer throws it anyway.
            whenever(transcriber.transcribe(any(), any(), any(), any()))
                .thenAnswer { throw IOException("boom") }
        }

        val result = runWorker()

        assertTrue("expected retry but was $result", result is ListenableWorker.Result.Retry)
        verify(partialTranscriptStore, never()).delete(any())
    }

    private fun loadedLibraryField() = WhisperNative::class.java.getDeclaredField("loadedLibrary").apply { isAccessible = true }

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
