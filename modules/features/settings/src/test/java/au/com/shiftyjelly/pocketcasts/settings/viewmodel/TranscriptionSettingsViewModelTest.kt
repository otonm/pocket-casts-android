package au.com.shiftyjelly.pocketcasts.settings.viewmodel

import au.com.shiftyjelly.pocketcasts.models.entity.PodcastEpisode
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.preferences.UserSetting
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelModelState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionJob
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionJobState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.WhisperModelManager
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import java.io.File
import java.io.IOException
import java.util.Date
import java.util.UUID
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertNull
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(MockitoJUnitRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class TranscriptionSettingsViewModelTest {

    @get:Rule
    val coroutineRule = MainCoroutineRule()

    private val transcriptionManager: TranscriptionManager = mock()
    private val modelManager: WhisperModelManager = mock()
    private val episodeManager: EpisodeManager = mock()
    private val settings: Settings = mock()
    private val autoTranscribeSetting: UserSetting<Boolean> = mock()
    private val onlyWhenChargingSetting: UserSetting<Boolean> = mock()
    private val jobsFlow = MutableStateFlow<List<TranscriptionJob>>(emptyList())

    private val episode = PodcastEpisode(uuid = "ep-1", publishedDate = Date(), title = "Episode One")

    @Test
    fun `succeeded and cancelled jobs are hidden and titles are resolved`() = runTest {
        jobsFlow.value = listOf(
            job(state = TranscriptionJobState.SUCCEEDED),
            job(state = TranscriptionJobState.CANCELLED),
            job(state = TranscriptionJobState.TRANSCRIBING),
        )
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)
        whenever(episodeManager.findEpisodeByUuid("ep-1")).thenReturn(episode)

        val viewModel = createViewModel()

        val jobs = viewModel.uiState.value.jobs
        assertEquals(1, jobs.size)
        assertEquals("Episode One", jobs.single().title)
    }

    @Test
    fun `a missing episode falls back to its uuid`() = runTest {
        jobsFlow.value = listOf(job(state = TranscriptionJobState.QUEUED))
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)

        val viewModel = createViewModel()

        assertEquals("ep-1", viewModel.uiState.value.jobs.single().title)
    }

    @Test
    fun `cancelJob and dismissJob delegate to the manager`() = runTest {
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)

        val viewModel = createViewModel()
        val jobId = UUID.randomUUID()

        viewModel.cancelJob("ep-1")
        viewModel.dismissJob(jobId)

        verify(transcriptionManager).cancelTranscription("ep-1")
        verify(transcriptionManager).dismissJob(jobId)
    }

    @Test
    fun `delete is disabled when the model is not downloaded`() = runTest {
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)

        val viewModel = createViewModel()

        assertFalse(viewModel.uiState.value.isDeleteEnabled)
    }

    @Test
    fun `delete is disabled while a job is active`() = runTest {
        jobsFlow.value = listOf(job(state = TranscriptionJobState.TRANSCRIBING))
        whenever(modelManager.modelState()).thenReturn(ModelModelState.READY)
        whenever(modelManager.verifyModel()).thenReturn(true)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)

        val viewModel = createViewModel()

        assertFalse(viewModel.uiState.value.isDeleteEnabled)
    }

    @Test
    fun `delete is enabled when the model is ready, verified and no job is active`() = runTest {
        whenever(modelManager.modelState()).thenReturn(ModelModelState.READY)
        whenever(modelManager.verifyModel()).thenReturn(true)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)

        val viewModel = createViewModel()

        assertTrue(viewModel.uiState.value.isDeleteEnabled)
    }

    @Test
    fun `a ready model that fails verification becomes invalid`() = runTest {
        whenever(modelManager.modelState()).thenReturn(ModelModelState.READY)
        whenever(modelManager.verifyModel()).thenReturn(false)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)

        val viewModel = createViewModel()

        assertEquals(ModelModelState.INVALID, viewModel.uiState.value.modelState)
    }

    @Test
    fun `a failing download sets the failure flag and starting again clears it`() = runTest {
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)
        whenever(modelManager.ensureModel(any())).thenAnswer { throw IOException("boom") }.thenReturn(File(""))
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)

        val viewModel = createViewModel()

        viewModel.downloadModel()

        assertTrue(viewModel.uiState.value.isModelDownloadFailed)
        assertNull(viewModel.uiState.value.modelDownloadProgress)

        viewModel.downloadModel()

        assertFalse(viewModel.uiState.value.isModelDownloadFailed)
    }

    @Test
    fun `the ui state exposes both automatic transcription settings`() = runTest {
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)
        val viewModel = createViewModel(autoTranscribe = true, onlyWhenCharging = true)

        assertTrue(viewModel.uiState.value.isAutoTranscribeEnabled)
        assertTrue(viewModel.uiState.value.isOnlyWhenChargingEnabled)
    }

    @Test
    fun `changeAutoTranscribeDownloads stores the setting`() = runTest {
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)
        val viewModel = createViewModel()

        viewModel.changeAutoTranscribeDownloads(true)

        verify(autoTranscribeSetting).set(eq(true), eq(true), eq(false), any())
    }

    @Test
    fun `changeOnlyWhenCharging stores the setting and updates the queued jobs`() = runTest {
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)
        val viewModel = createViewModel()

        viewModel.changeOnlyWhenCharging(false)

        verify(onlyWhenChargingSetting).set(eq(false), eq(true), eq(false), any())
        verify(transcriptionManager).updateAutomaticConstraints()
    }

    @Test
    fun `model state is read again when a background job stops downloading the model`() = runTest {
        whenever(modelManager.modelState()).thenReturn(ModelModelState.NOT_DOWNLOADED)
        whenever(transcriptionManager.observeJobs()).thenReturn(jobsFlow)

        createViewModel()

        jobsFlow.value = listOf(job(state = TranscriptionJobState.DOWNLOADING_MODEL))
        jobsFlow.value = listOf(job(state = TranscriptionJobState.TRANSCRIBING))

        verify(modelManager, times(2)).modelState()
    }

    private fun createViewModel(
        autoTranscribe: Boolean = false,
        onlyWhenCharging: Boolean = false,
    ): TranscriptionSettingsViewModel {
        whenever(settings.autoTranscribeDownloads).thenReturn(autoTranscribeSetting)
        whenever(settings.autoTranscribeOnlyWhenCharging).thenReturn(onlyWhenChargingSetting)
        whenever(autoTranscribeSetting.flow).thenReturn(MutableStateFlow(autoTranscribe))
        whenever(onlyWhenChargingSetting.flow).thenReturn(MutableStateFlow(onlyWhenCharging))
        return TranscriptionSettingsViewModel(
            transcriptionManager = transcriptionManager,
            modelManager = modelManager,
            episodeManager = episodeManager,
            settings = settings,
        )
    }

    private fun job(state: TranscriptionJobState) = TranscriptionJob(
        id = UUID.randomUUID(),
        episodeUuid = "ep-1",
        state = state,
        progressPercent = 0,
        remainingMs = null,
        errorMessage = null,
    )
}
