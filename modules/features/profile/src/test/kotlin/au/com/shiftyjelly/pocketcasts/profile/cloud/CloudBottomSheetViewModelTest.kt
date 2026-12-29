package au.com.shiftyjelly.pocketcasts.profile.cloud

import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.UserEpisodeManager
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import au.com.shiftyjelly.pocketcasts.utils.SourceView
import au.com.shiftyjelly.pocketcasts.views.helper.DeleteState
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyBlocking

class CloudBottomSheetViewModelTest {
    @get:Rule
    val coroutineRule = MainCoroutineRule()

    private val userEpisodeManager = mock<UserEpisodeManager>()
    private val playbackManager = mock<PlaybackManager>()
    private val episodeManager = mock<EpisodeManager>()
    private val podcastManager = mock<PodcastManager>()
    private val applicationScope = CoroutineScope(Dispatchers.Unconfined)

    private val episode = UserEpisode(uuid = "file-uuid", publishedDate = Date(), title = "My file")

    private lateinit var viewModel: CloudBottomSheetViewModel

    @Before
    fun setUp() {
        viewModel = CloudBottomSheetViewModel(
            userEpisodeManager = userEpisodeManager,
            playbackManager = playbackManager,
            episodeManager = episodeManager,
            podcastManager = podcastManager,
            applicationScope = applicationScope,
        )
    }

    @Test
    fun `playNow and pause reach the playback manager`() {
        viewModel.playNow(episode, forceStream = false)
        viewModel.pause()

        verify(playbackManager).playNow(episode = episode, forceStream = false, sourceView = SourceView.FILES)
        verify(playbackManager).pause(sourceView = SourceView.FILES)
    }

    @Test
    fun `removeFromUpNext reaches the playback manager`() {
        viewModel.removeFromUpNext(episode)

        verify(playbackManager).removeEpisode(episodeToRemove = episode, source = SourceView.FILES)
    }

    @Test
    fun `playNext and playLast reach the playback manager`() {
        viewModel.playNext(episode)
        viewModel.playLast(episode)

        verifyBlocking(playbackManager, timeout(TIMEOUT_MS)) { playNext(episode = episode, source = SourceView.FILES) }
        verifyBlocking(playbackManager, timeout(TIMEOUT_MS)) { playLast(episode = episode, source = SourceView.FILES) }
    }

    @Test
    fun `marking as played and unplayed reaches the episode manager`() {
        viewModel.markAsPlayed(episode)
        viewModel.markAsUnplayed(episode)

        verifyBlocking(episodeManager, timeout(TIMEOUT_MS)) { markAsPlayedBlocking(episode, playbackManager, podcastManager) }
        verifyBlocking(episodeManager, timeout(TIMEOUT_MS)) { markAsNotPlayedBlocking(episode) }
    }

    @Test
    fun `delete removes the local episode without touching the server`() = runTest {
        viewModel.deleteEpisode(episode, DeleteState.DeviceOnly)

        verifyBlocking(userEpisodeManager) { delete(episode, playbackManager) }
        verifyBlocking(episodeManager) { disableAutoDownload(episode) }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
