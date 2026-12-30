package au.com.shiftyjelly.pocketcasts.settings.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelDownloadState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelModelState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionJobState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.WhisperModelManager
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class TranscriptionSettingsViewModel @Inject constructor(
    private val transcriptionManager: TranscriptionManager,
    private val modelManager: WhisperModelManager,
    private val episodeManager: EpisodeManager,
    private val settings: Settings,
) : ViewModel() {

    private val _uiState = MutableStateFlow(UiState())
    val uiState = _uiState.asStateFlow()

    private val titleCache = mutableMapOf<String, String>()

    init {
        _uiState.update { it.copy(modelSizeBytes = modelManager.modelSizeBytes) }
        refreshModelState()
        observeJobs()
        observeModelDownload()
        viewModelScope.launch {
            settings.autoTranscribeDownloads.flow.collect { enabled ->
                _uiState.update { it.copy(isAutoTranscribeEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            settings.autoTranscribeOnlyWhenCharging.flow.collect { enabled ->
                _uiState.update { it.copy(isOnlyWhenChargingEnabled = enabled) }
            }
        }
    }

    private fun refreshModelState() {
        viewModelScope.launch {
            val state = modelManager.modelState()
            _uiState.update { it.copy(modelState = state) }
            if (state == ModelModelState.READY) {
                _uiState.update { it.copy(isVerifyingModel = true) }
                val isValid = modelManager.verifyModel()
                val verifiedState = if (isValid) ModelModelState.READY else ModelModelState.INVALID
                _uiState.update {
                    it.copy(
                        isVerifyingModel = false,
                        modelState = verifiedState,
                    )
                }
            }
        }
    }

    private fun observeJobs() {
        viewModelScope.launch {
            transcriptionManager.observeJobs().collect { jobs ->
                val jobUis = jobs
                    .filter { it.state in VISIBLE_STATES }
                    .map { job ->
                        JobUi(
                            id = job.id,
                            episodeUuid = job.episodeUuid,
                            title = titleFor(job.episodeUuid),
                            state = job.state,
                            progressPercent = job.progressPercent,
                            remainingMs = job.remainingMs,
                            errorMessage = job.errorMessage,
                        )
                    }
                _uiState.update { it.copy(jobs = jobUis) }
            }
        }
    }

    private fun observeModelDownload() {
        var previous: ModelDownloadState = ModelDownloadState.Idle
        viewModelScope.launch {
            transcriptionManager.observeModelDownload().collect { state ->
                _uiState.update { it.copy(modelDownloadState = state) }
                // The download may have finished or failed after downloading the model inside
                // a transcription job, so re-read the model state whenever an active download ends.
                val wasDownloading =
                    previous is ModelDownloadState.Downloading || previous is ModelDownloadState.WaitingForNetwork
                if (wasDownloading &&
                    state !is ModelDownloadState.Downloading &&
                    state !is ModelDownloadState.WaitingForNetwork
                ) {
                    refreshModelState()
                }
                previous = state
            }
        }
    }

    private suspend fun titleFor(episodeUuid: String): String {
        titleCache[episodeUuid]?.let { return it }
        val title = episodeManager.findEpisodeByUuid(episodeUuid)?.title ?: return episodeUuid
        titleCache[episodeUuid] = title
        return title
    }

    fun downloadModel() {
        val state = _uiState.value.modelDownloadState
        if (state is ModelDownloadState.Downloading || state is ModelDownloadState.WaitingForNetwork) {
            return
        }
        transcriptionManager.downloadModel()
    }

    fun cancelModelDownload() {
        transcriptionManager.cancelModelDownload()
    }

    fun deleteModel() {
        viewModelScope.launch {
            modelManager.deleteModel()
            refreshModelState()
        }
    }

    fun cancelJob(episodeUuid: String) {
        transcriptionManager.cancelTranscription(episodeUuid)
    }

    fun dismissJob(jobId: UUID) {
        transcriptionManager.dismissJob(jobId)
    }

    fun changeAutoTranscribeDownloads(enabled: Boolean) {
        settings.autoTranscribeDownloads.set(enabled, updateModifiedAt = true)
    }

    fun changeOnlyWhenCharging(enabled: Boolean) {
        settings.autoTranscribeOnlyWhenCharging.set(enabled, updateModifiedAt = true)
        transcriptionManager.updateAutomaticConstraints()
    }

    data class UiState(
        val modelState: ModelModelState? = null,
        val isVerifyingModel: Boolean = false,
        val modelDownloadState: ModelDownloadState = ModelDownloadState.Idle,
        val modelSizeBytes: Long = 0L,
        val jobs: List<JobUi> = emptyList(),
        val isAutoTranscribeEnabled: Boolean = false,
        val isOnlyWhenChargingEnabled: Boolean = false,
    ) {
        private val isModelDownloadActive: Boolean
            get() = modelDownloadState is ModelDownloadState.Downloading ||
                modelDownloadState is ModelDownloadState.WaitingForNetwork

        val isDeleteEnabled: Boolean
            get() {
                val modelPresent = modelState == ModelModelState.READY || modelState == ModelModelState.INVALID
                return modelPresent &&
                    !isVerifyingModel &&
                    !isModelDownloadActive &&
                    jobs.none { it.state in ACTIVE_STATES }
            }

        val isDownloadEnabled: Boolean
            get() = !isModelDownloadActive && jobs.none { it.state == TranscriptionJobState.DOWNLOADING_MODEL }
    }

    data class JobUi(
        val id: UUID,
        val episodeUuid: String,
        val title: String,
        val state: TranscriptionJobState,
        val progressPercent: Int,
        val remainingMs: Long?,
        val errorMessage: String?,
    )

    companion object {
        private val VISIBLE_STATES = setOf(
            TranscriptionJobState.QUEUED,
            TranscriptionJobState.WAITING_FOR_CHARGING,
            TranscriptionJobState.WAITING_FOR_DOWNLOAD,
            TranscriptionJobState.DOWNLOADING_MODEL,
            TranscriptionJobState.PREPARING,
            TranscriptionJobState.TRANSCRIBING,
            TranscriptionJobState.FAILED,
        )

        private val ACTIVE_STATES = setOf(
            TranscriptionJobState.QUEUED,
            TranscriptionJobState.WAITING_FOR_CHARGING,
            TranscriptionJobState.WAITING_FOR_DOWNLOAD,
            TranscriptionJobState.DOWNLOADING_MODEL,
            TranscriptionJobState.PREPARING,
            TranscriptionJobState.TRANSCRIBING,
        )
    }
}
