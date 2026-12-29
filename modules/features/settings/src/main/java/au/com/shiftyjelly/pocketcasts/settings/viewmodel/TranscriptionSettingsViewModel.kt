package au.com.shiftyjelly.pocketcasts.settings.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelModelState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionJobState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.WhisperModelManager
import dagger.hilt.android.lifecycle.HiltViewModel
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
) : ViewModel() {

    private val _uiState = MutableStateFlow(UiState())
    val uiState = _uiState.asStateFlow()

    private val titleCache = mutableMapOf<String, String>()

    init {
        _uiState.update { it.copy(modelSizeBytes = modelManager.modelSizeBytes) }
        refreshModelState()
        observeJobs()
    }

    private fun refreshModelState() {
        viewModelScope.launch {
            val state = modelManager.modelState()
            _uiState.update { it.copy(modelState = state, isDeleteEnabled = computeDeleteEnabled(state, it.jobs)) }
            if (state == ModelModelState.READY) {
                _uiState.update { it.copy(isVerifyingModel = true) }
                val isValid = modelManager.verifyModel()
                val verifiedState = if (isValid) ModelModelState.READY else ModelModelState.INVALID
                _uiState.update {
                    it.copy(
                        isVerifyingModel = false,
                        modelState = verifiedState,
                        isDeleteEnabled = computeDeleteEnabled(verifiedState, it.jobs),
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
                            episodeUuid = job.episodeUuid,
                            title = titleFor(job.episodeUuid),
                            state = job.state,
                            progressPercent = job.progressPercent,
                            remainingMs = job.remainingMs,
                            errorMessage = job.errorMessage,
                        )
                    }
                _uiState.update { it.copy(jobs = jobUis, isDeleteEnabled = computeDeleteEnabled(it.modelState, jobUis)) }
            }
        }
    }

    private suspend fun titleFor(episodeUuid: String): String {
        titleCache[episodeUuid]?.let { return it }
        val title = episodeManager.findEpisodeByUuid(episodeUuid)?.title ?: episodeUuid
        titleCache[episodeUuid] = title
        return title
    }

    fun downloadModel() {
        viewModelScope.launch {
            _uiState.update { it.copy(modelDownloadProgress = 0) }
            try {
                modelManager.ensureModel { percent ->
                    _uiState.update { it.copy(modelDownloadProgress = percent) }
                }
            } catch (error: Exception) {
                // Ignored on purpose; refreshModelState() below surfaces the failed model state.
            }
            _uiState.update { it.copy(modelDownloadProgress = null) }
            refreshModelState()
        }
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

    private fun computeDeleteEnabled(modelState: ModelModelState?, jobs: List<JobUi>): Boolean {
        val modelPresent = modelState == ModelModelState.READY || modelState == ModelModelState.INVALID
        return modelPresent && jobs.none { it.state in ACTIVE_STATES }
    }

    data class UiState(
        val modelState: ModelModelState? = null,
        val isVerifyingModel: Boolean = false,
        val modelDownloadProgress: Int? = null,
        val modelSizeBytes: Long = 0L,
        val jobs: List<JobUi> = emptyList(),
        val isDeleteEnabled: Boolean = false,
    )

    data class JobUi(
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
            TranscriptionJobState.WAITING_FOR_CONSTRAINTS,
            TranscriptionJobState.DOWNLOADING_MODEL,
            TranscriptionJobState.TRANSCRIBING,
            TranscriptionJobState.FAILED,
        )

        private val ACTIVE_STATES = setOf(
            TranscriptionJobState.QUEUED,
            TranscriptionJobState.WAITING_FOR_CONSTRAINTS,
            TranscriptionJobState.DOWNLOADING_MODEL,
            TranscriptionJobState.TRANSCRIBING,
        )
    }
}
