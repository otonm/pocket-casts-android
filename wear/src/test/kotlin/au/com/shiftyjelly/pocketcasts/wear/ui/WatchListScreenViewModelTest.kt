package au.com.shiftyjelly.pocketcasts.wear.ui

import au.com.shiftyjelly.pocketcasts.models.to.RefreshState
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.playback.UpNextQueue
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import io.reactivex.Observable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class WatchListScreenViewModelTest {
    @get:Rule
    val coroutineRule = MainCoroutineRule()

    @Mock
    private lateinit var settings: Settings

    @Mock
    private lateinit var episodeManager: EpisodeManager

    @Mock
    private lateinit var playbackManager: PlaybackManager

    @Mock
    private lateinit var podcastManager: PodcastManager

    @Mock
    private lateinit var upNextQueue: UpNextQueue

    private val refreshStateFlow = MutableStateFlow<RefreshState>(RefreshState.Never)

    private lateinit var viewModel: WatchListScreenViewModel

    @Before
    fun setup() {
        MockitoAnnotations.openMocks(this)
        whenever(settings.refreshStateFlow).thenReturn(refreshStateFlow)
        whenever(playbackManager.upNextQueue).thenReturn(upNextQueue)
        whenever(upNextQueue.getChangesObservableWithLiveCurrentEpisode(episodeManager, podcastManager))
            .thenReturn(Observable.never())
        viewModel = WatchListScreenViewModel(
            settings = settings,
            episodeManager = episodeManager,
            playbackManager = playbackManager,
            podcastManager = podcastManager,
        )
    }

    @After
    fun tearDown() = runTest {
        testScheduler.advanceUntilIdle()
    }

    @Test
    fun `refreshPodcasts calls podcastManager refreshPodcasts`() {
        viewModel.refreshPodcasts()
        verify(podcastManager).refreshPodcasts("watch - list screen")
    }

    @Test
    fun `refreshPodcasts does not call podcastManager when already refreshing`() = runTest {
        refreshStateFlow.value = RefreshState.Refreshing
        testScheduler.advanceUntilIdle()

        viewModel.refreshPodcasts()
        verify(podcastManager, never()).refreshPodcasts("watch - list screen")
    }

    @Test
    fun `state reflects refreshState from settings flow`() = runTest {
        refreshStateFlow.value = RefreshState.Refreshing
        testScheduler.advanceUntilIdle()

        assertEquals(RefreshState.Refreshing, viewModel.state.value.refreshState)
    }
}
