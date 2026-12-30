package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.preferences.UserSetting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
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
    private val settings: Settings = mock()
    private val modelManager: WhisperModelManager = mock()
    private val onlyWhenCharging: UserSetting<Boolean> = mock()

    private lateinit var scope: CoroutineScope
    private lateinit var manager: TranscriptionManagerImpl

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        whenever(settings.autoTranscribeOnlyWhenCharging) doReturn onlyWhenCharging
        whenever(onlyWhenCharging.value).thenReturn(true)
        whenever { modelManager.modelState() }.thenReturn(ModelModelState.READY)
        scope = CoroutineScope(Dispatchers.Unconfined)
        manager = TranscriptionManagerImpl(
            context = context,
            settings = settings,
            modelManager = modelManager,
            applicationScope = scope,
        )
    }

    @Test
    fun `automatic transcription enqueues an automatic job with the charging constraint and no network requirement`() {
        manager.enqueueAutomaticTranscription("ep-1")
        awaitScopeWork()

        val info = singleWorkInfo("ep-1")
        assertTrue(info.tags.contains(TranscribeEpisodeWorker.AUTOMATIC_TAG))
        assertTrue(info.constraints.requiresCharging())
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
    }

    @Test
    fun `automatic transcription is skipped when the model is not downloaded`() {
        whenever { modelManager.modelState() }.thenReturn(ModelModelState.NOT_DOWNLOADED)

        manager.enqueueAutomaticTranscription("ep-1")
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

    /** The manager launches its work on the application scope; wait for it to settle. */
    private fun awaitScopeWork() {
        runBlocking {
            withTimeout(10_000) {
                scope.coroutineContext[Job]?.children?.toList()?.forEach { it.join() }
            }
        }
    }

    private fun singleWorkInfo(episodeUuid: String): WorkInfo {
        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(TranscribeEpisodeWorker.episodeTag(episodeUuid))
            .get()
        assertEquals(1, infos.size)
        return infos.single()
    }
}
