package au.com.shiftyjelly.pocketcasts.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

@HiltViewModel
class ChatFeedbackViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        UiState(
            reason = savedStateHandle.get<ChatFeedbackReason>(REASON_KEY),
            details = savedStateHandle[DETAILS_KEY] ?: "",
        ),
    )
    val uiState = _uiState.asStateFlow()

    private val _submitted = Channel<Unit>(Channel.CONFLATED)
    val submitted = _submitted.receiveAsFlow()

    private var isSubmitted: Boolean
        get() = savedStateHandle[IS_SUBMITTED_KEY] ?: false
        set(value) {
            savedStateHandle[IS_SUBMITTED_KEY] = value
        }

    init {
        if (isSubmitted) _submitted.trySend(Unit)
    }

    fun onReasonSelected(reason: ChatFeedbackReason) {
        savedStateHandle[REASON_KEY] = reason
        _uiState.update { it.copy(reason = reason) }
    }

    fun onDetailsChange(details: String) {
        val limited = details.take(MAX_DETAILS_LENGTH)
        savedStateHandle[DETAILS_KEY] = limited
        _uiState.update { it.copy(details = limited) }
    }

    fun submit() {
        val state = _uiState.value
        val reason = state.reason ?: return
        if (isSubmitted) return
        isSubmitted = true
        _submitted.trySend(Unit)
    }

    data class UiState(
        val reason: ChatFeedbackReason? = null,
        val details: String = "",
    ) {
        val canSubmit get() = reason != null
        val showDetails get() = reason == ChatFeedbackReason.Other
    }

    private companion object {
        const val IS_SUBMITTED_KEY = "is_submitted"
        const val REASON_KEY = "reason"
        const val DETAILS_KEY = "details"
        const val MAX_DETAILS_LENGTH = 1000
    }
}
