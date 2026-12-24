package au.com.shiftyjelly.pocketcasts.wear

import android.content.Context
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import au.com.shiftyjelly.pocketcasts.wear.networking.ConnectivityStateManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.whenever

/**
 * Unit tests for WearMainActivityViewModel. The watch boots straight to the main UI; the only
 * state it tracks is whether a network connection is available (debounced).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WearMainActivityViewModelTest {
    @get:Rule
    val coroutineRule = MainCoroutineRule(StandardTestDispatcher())

    @Mock
    private lateinit var podcastManager: PodcastManager

    @Mock
    private lateinit var settings: Settings

    @Mock
    private lateinit var context: Context

    @Mock
    private lateinit var connectivityStateManager: ConnectivityStateManager

    private lateinit var viewModel: WearMainActivityViewModel

    private val connectivityFlow = MutableStateFlow(true)

    @Before
    fun setup() {
        MockitoAnnotations.openMocks(this)
        whenever(connectivityStateManager.isConnected).thenReturn(connectivityFlow)
    }

    @Test
    fun `initial state is connected`() = runTest {
        viewModel = createViewModel()
        testScheduler.advanceUntilIdle()

        assertEquals(true, viewModel.state.value.isConnected)
    }

    @Test
    fun `connection loss updates state after debounce`() = runTest {
        viewModel = createViewModel()
        testScheduler.advanceUntilIdle()

        connectivityFlow.value = false
        testScheduler.advanceUntilIdle()

        assertEquals(false, viewModel.state.value.isConnected)
    }

    private fun createViewModel() = WearMainActivityViewModel(
        podcastManager = podcastManager,
        context = context,
        settings = settings,
        connectivityStateManager = connectivityStateManager,
    )
}
