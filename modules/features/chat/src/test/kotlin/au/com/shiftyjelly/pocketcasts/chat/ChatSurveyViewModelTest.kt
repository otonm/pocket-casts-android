package au.com.shiftyjelly.pocketcasts.chat

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSurveyViewModelTest {
    private val savedStateHandle = SavedStateHandle()

    private fun createViewModel() = ChatSurveyViewModel(savedStateHandle = savedStateHandle)

    @Test
    fun `accepts an answer only once`() {
        val viewModel = createViewModel()

        assertTrue(viewModel.onAnswer(isPositive = false))
        assertFalse(viewModel.onAnswer(isPositive = true))
    }

    @Test
    fun `answer state survives recreation`() {
        assertTrue(createViewModel().onAnswer(isPositive = true))
        assertFalse(createViewModel().onAnswer(isPositive = true))
    }
}
