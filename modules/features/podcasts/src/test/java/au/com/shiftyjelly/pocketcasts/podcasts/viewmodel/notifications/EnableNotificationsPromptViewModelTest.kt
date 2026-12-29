@file:OptIn(ExperimentalCoroutinesApi::class)

package au.com.shiftyjelly.pocketcasts.podcasts.viewmodel.notifications

import app.cash.turbine.test
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.mockito.Mock
import org.mockito.MockitoAnnotations

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val testDispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }
    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

class EnableNotificationsPromptViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Mock
    lateinit var settings: Settings

    @Before
    fun setup() {
        MockitoAnnotations.openMocks(this)
    }

    @Test
    fun `should return new state with defaults`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.stateFlow.test {
            val state = awaitItem()
            val expectedState = EnableNotificationsPromptViewModel.UiState.NewOnboarding(notificationsEnabled = true)
            assertEquals(expectedState, state)
        }
    }

    @Test
    fun `should update state when notification setting changes`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.changeNotificationsEnabled(false)

        viewModel.stateFlow.test {
            val state = awaitItem()
            val expectedState = EnableNotificationsPromptViewModel.UiState.NewOnboarding(notificationsEnabled = false)
            assertEquals(expectedState, state)
        }
    }

    @Test
    fun `should send message to request notifications when notifications are enabled`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.messagesFlow.test {
            viewModel.handleCtaClick()
            val message = awaitItem()
            assertEquals(EnableNotificationsPromptViewModel.UiMessage.RequestPermission, message)
        }
    }

    @Test
    fun `should send message to dismiss when notifications are disabled`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.messagesFlow.test {
            viewModel.changeNotificationsEnabled(false)
            viewModel.handleCtaClick()
            val message = awaitItem()
            assertEquals(EnableNotificationsPromptViewModel.UiMessage.Dismiss, message)
        }
    }

    private fun createViewModel() = EnableNotificationsPromptViewModel(
        settings = settings,
    )
}
