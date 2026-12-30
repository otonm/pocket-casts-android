package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import androidx.room.Room
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.WorkManagerTestInitHelper
import au.com.shiftyjelly.pocketcasts.models.db.AppDatabase
import au.com.shiftyjelly.pocketcasts.models.di.ModelModule
import au.com.shiftyjelly.pocketcasts.models.di.addTypeConverters
import au.com.shiftyjelly.pocketcasts.models.entity.PodcastEpisode
import au.com.shiftyjelly.pocketcasts.models.type.EpisodeDownloadStatus
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.preferences.UserSetting
import com.squareup.moshi.Moshi
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TranscriptionManagerImplWorkTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var appDatabase: AppDatabase
    private val settings: Settings = mock()
    private val modelManager: WhisperModelManager = mock()
    private val onlyWhenCharging: UserSetting<Boolean> = mock()
    private val autoTranscribeDownloads: UserSetting<Boolean> = mock()

    private lateinit var scope: CoroutineScope
    private lateinit var manager: TranscriptionManagerImpl

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        appDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addTypeConverters(ModelModule.provideRoomConverters(Moshi.Builder().build()))
            .allowMainThreadQueries()
            .build()
        whenever(settings.autoTranscribeOnlyWhenCharging) doReturn onlyWhenCharging
        whenever(onlyWhenCharging.value).thenReturn(true)
        whenever(settings.autoTranscribeDownloads) doReturn autoTranscribeDownloads
        whenever(autoTranscribeDownloads.value).thenReturn(false)
        whenever { modelManager.modelState() }.thenReturn(ModelModelState.READY)
        scope = CoroutineScope(Dispatchers.Unconfined)
        manager = TranscriptionManagerImpl(
            context = context,
            settings = settings,
            appDatabase = appDatabase,
            modelManager = modelManager,
            applicationScope = scope,
        )
    }

    @Test
    fun `a manual transcription of a downloading episode waits for the download`() {
        insertEpisode("ep-1", EpisodeDownloadStatus.Downloading)

        manager.enqueueTranscription("ep-1")
        awaitScopeWork()

        val info = singleWorkInfo("ep-1")
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertTrue(info.tags.contains(TranscribeEpisodeWorker.WAITING_FOR_DOWNLOAD_TAG))
        assertEquals(TimeUnit.DAYS.toMillis(365), workSpec("ep-1").initialDelay)
    }

    @Test
    fun `when the download finishes the waiting transcription is replaced by a manual job without delay`() {
        insertEpisode("ep-1", EpisodeDownloadStatus.Downloading)
        manager.enqueueTranscription("ep-1")
        awaitScopeWork()
        markDownloaded("ep-1")

        manager.onEpisodeDownloaded("ep-1")
        awaitScopeWork()

        val info = singleWorkInfo("ep-1")
        assertFalse(info.tags.contains(TranscribeEpisodeWorker.WAITING_FOR_DOWNLOAD_TAG))
        assertEquals(0L, workSpec("ep-1").initialDelay)
    }

    @Test
    fun `when the download finishes automatic transcription enqueues an automatic job with the charging constraint and no network requirement`() {
        insertEpisode("ep-1", EpisodeDownloadStatus.Downloaded)
        whenever(autoTranscribeDownloads.value).thenReturn(true)

        manager.onEpisodeDownloaded("ep-1")
        awaitScopeWork()

        val info = singleWorkInfo("ep-1")
        assertTrue(info.tags.contains(TranscribeEpisodeWorker.AUTOMATIC_TAG))
        assertTrue(info.constraints.requiresCharging())
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
    }

    @Test
    fun `when the download finishes and automatic transcription is off nothing is enqueued`() {
        insertEpisode("ep-1", EpisodeDownloadStatus.Downloaded)

        manager.onEpisodeDownloaded("ep-1")
        awaitScopeWork()

        assertEquals(
            0,
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(TranscribeEpisodeWorker.episodeTag("ep-1"))
                .get()
                .size,
        )
    }

    @Test
    fun `automatic transcription is skipped when the model is not downloaded`() {
        insertEpisode("ep-1", EpisodeDownloadStatus.Downloaded)
        whenever(autoTranscribeDownloads.value).thenReturn(true)
        whenever { modelManager.modelState() }.thenReturn(ModelModelState.NOT_DOWNLOADED)

        manager.onEpisodeDownloaded("ep-1")
        awaitScopeWork()

        assertEquals(
            0,
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(TranscribeEpisodeWorker.episodeTag("ep-1"))
                .get()
                .size,
        )
    }

    @Test
    fun `a uuid that is not a podcast episode is ignored`() {
        manager.onEpisodeDownloaded("local-file-uuid")
        awaitScopeWork()

        assertEquals(
            0,
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(TranscribeEpisodeWorker.episodeTag("local-file-uuid"))
                .get()
                .size,
        )
    }

    @Test
    fun `updateAutomaticConstraints replaces a leftover unmetered job with the current constraints`() {
        // A job enqueued by an earlier version: automatic, waiting for Wi-Fi and charging.
        TranscribeEpisodeWorker.enqueue(
            context = context,
            episodeUuid = "ep-1",
            constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresCharging(true)
                .build(),
            automatic = true,
        )
        whenever(onlyWhenCharging.value).thenReturn(false)

        manager.updateAutomaticConstraints()
        awaitScopeWork()

        val info = singleWorkInfo("ep-1")
        assertTrue(info.tags.contains(TranscribeEpisodeWorker.AUTOMATIC_TAG))
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
        assertTrue(!info.constraints.requiresCharging())
    }

    private fun insertEpisode(uuid: String, downloadStatus: EpisodeDownloadStatus) {
        appDatabase.episodeDao().insertBlocking(
            PodcastEpisode(
                uuid = uuid,
                publishedDate = Date(),
                downloadStatus = downloadStatus,
            ),
        )
    }

    private fun markDownloaded(uuid: String) = runBlocking {
        val episode = appDatabase.episodeDao().findByUuid(uuid) ?: error("episode $uuid is missing")
        appDatabase.episodeDao().update(episode.copy(downloadStatus = EpisodeDownloadStatus.Downloaded))
    }

    /** The manager launches its work on the application scope; wait for it to settle. */
    private fun awaitScopeWork() {
        runBlocking {
            withTimeout(10_000) {
                scope.coroutineContext[Job]?.children?.toList()?.forEach { it.join() }
            }
        }
    }

    /** WorkManager 2.12 looks unique work up through the workname table; the spec id differs from the name. */
    @Suppress("RestrictedApi")
    private fun workSpec(episodeUuid: String): androidx.work.impl.model.WorkSpec {
        val workSpecDao = (WorkManager.getInstance(context) as WorkManagerImpl).workDatabase.workSpecDao()
        val idAndStates = workSpecDao.getWorkSpecIdAndStatesForName(TranscribeEpisodeWorker.episodeTag(episodeUuid))
        assertEquals(1, idAndStates.size)
        return requireNotNull(workSpecDao.getWorkSpec(idAndStates.single().id))
    }

    private fun singleWorkInfo(episodeUuid: String): WorkInfo {
        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(TranscribeEpisodeWorker.episodeTag(episodeUuid))
            .get()
        assertEquals(1, infos.size)
        return infos.single()
    }
}
