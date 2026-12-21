package au.com.shiftyjelly.pocketcasts.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ChatSurveyViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private var isAnswered: Boolean
        get() = savedStateHandle[IS_ANSWERED_KEY] ?: false
        set(value) {
            savedStateHandle[IS_ANSWERED_KEY] = value
        }

    fun onAnswer(isPositive: Boolean): Boolean {
        if (isAnswered) return false
        isAnswered = true
        return true
    }

    private companion object {
        const val IS_ANSWERED_KEY = "is_answered"
    }
}
