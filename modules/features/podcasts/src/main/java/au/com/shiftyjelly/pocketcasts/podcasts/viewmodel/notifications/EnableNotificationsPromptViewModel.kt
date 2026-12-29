package au.com.shiftyjelly.pocketcasts.podcasts.viewmodel.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class EnableNotificationsPromptViewModel @Inject constructor(
    private val settings: Settings,
) : ViewModel() {

    private var _stateFlow: MutableStateFlow<UiState> = MutableStateFlow(UiState.PreNewOnboarding)
    val stateFlow: StateFlow<UiState> = _stateFlow

    private var _messagesFlow: MutableSharedFlow<UiMessage> = MutableSharedFlow()
    val messagesFlow: SharedFlow<UiMessage> = _messagesFlow

    init {
        viewModelScope.launch {
            _stateFlow.update {
                UiState.NewOnboarding(
                    notificationsEnabled = true,
                )
            }
        }
    }

    fun handleCtaClick() {
        when (val state = stateFlow.value) {
            is UiState.PreNewOnboarding -> {
                viewModelScope.launch {
                    _messagesFlow.emit(UiMessage.RequestPermission)
                }
            }

            is UiState.NewOnboarding -> {
                viewModelScope.launch {
                    _messagesFlow.emit(
                        if (state.notificationsEnabled) {
                            UiMessage.RequestPermission
                        } else {
                            UiMessage.Dismiss
                        },
                    )
                }
            }
        }
    }

    fun handleDismissedByUser() {
        settings.notificationsPromptAcknowledged.set(value = true, updateModifiedAt = true)
    }

    fun changeNotificationsEnabled(areEnabled: Boolean) {
        _stateFlow.update {
            (it as? UiState.NewOnboarding)?.copy(notificationsEnabled = areEnabled) ?: it
        }
    }

    sealed interface UiState {
        object PreNewOnboarding : UiState
        data class NewOnboarding(
            val notificationsEnabled: Boolean,
        ) : UiState
    }

    sealed interface UiMessage {
        object RequestPermission : UiMessage
        object Dismiss : UiMessage
    }
}
