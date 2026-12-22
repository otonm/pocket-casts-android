package au.com.shiftyjelly.pocketcasts.chat

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatFeedbackViewModelTest {
    @get:Rule
    val coroutineRule = MainCoroutineRule()

    private val savedStateHandle = SavedStateHandle()

    private fun createViewModel() = ChatFeedbackViewModel(savedStateHandle = savedStateHandle)

    @Test
    fun `cannot submit without a reason`() = runTest {
        val viewModel = createViewModel()

        assertFalse(viewModel.uiState.value.canSubmit)
        viewModel.submitted.test {
            viewModel.submit()
            expectNoEvents()
        }
    }

    @Test
    fun `details show only for other`() {
        val viewModel = createViewModel()
        viewModel.onReasonSelected(ChatFeedbackReason.WrongFacts)
        assertFalse(viewModel.uiState.value.showDetails)

        viewModel.onReasonSelected(ChatFeedbackReason.Other)
        assertTrue(viewModel.uiState.value.showDetails)
    }

    @Test
    fun `submits only once`() = runTest {
        val viewModel = createViewModel()
        viewModel.onReasonSelected(ChatFeedbackReason.NotInteresting)

        viewModel.submitted.test {
            viewModel.submit()
            awaitItem()

            viewModel.submit()
            viewModel.submit()
            advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun `submitting emits submitted right away`() = runTest {
        val viewModel = createViewModel()
        viewModel.onReasonSelected(ChatFeedbackReason.WrongFacts)

        viewModel.submitted.test {
            viewModel.submit()

            awaitItem()
        }
    }

    @Test
    fun `restored after a successful submit emits submitted again`() = runTest {
        createViewModel().apply {
            onReasonSelected(ChatFeedbackReason.WrongFacts)
            submit()
        }
        advanceUntilIdle()

        createViewModel().submitted.test {
            awaitItem()
        }
    }

    @Test
    fun `details are capped`() {
        val viewModel = createViewModel()
        viewModel.onReasonSelected(ChatFeedbackReason.Other)

        viewModel.onDetailsChange("a".repeat(1_500))

        assertEquals(1_000, viewModel.uiState.value.details.length)
    }
}
