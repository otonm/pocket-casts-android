package au.com.shiftyjelly.pocketcasts.player.viewmodel

import app.cash.turbine.test
import au.com.shiftyjelly.pocketcasts.models.entity.BaseEpisode
import au.com.shiftyjelly.pocketcasts.models.entity.PodcastEpisode
import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.models.to.Chapter
import au.com.shiftyjelly.pocketcasts.models.to.Chapters
import au.com.shiftyjelly.pocketcasts.player.view.chapters.ChaptersViewModel
import au.com.shiftyjelly.pocketcasts.player.view.chapters.ChaptersViewModel.ChapterState
import au.com.shiftyjelly.pocketcasts.player.view.chapters.ChaptersViewModel.Mode
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackState
import au.com.shiftyjelly.pocketcasts.repositories.podcast.ChapterManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import java.util.Date
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyBlocking
import org.mockito.kotlin.whenever

@ExperimentalCoroutinesApi
class ChaptersViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val coroutineRule = MainCoroutineRule(testDispatcher)

    private val chapterManager = mock<ChapterManager>()
    private val playbackManager = mock<PlaybackManager>()
    private val episodeManager = mock<EpisodeManager>()

    private val episode = PodcastEpisode(uuid = "id", publishedDate = Date())
    private val chapters = Chapters(
        listOf(
            Chapter("1", 0.milliseconds, 100.milliseconds, selected = true, index = 0, uiIndex = 1),
            Chapter("2", 101.milliseconds, 200.milliseconds, selected = true, index = 1, uiIndex = 2),
            Chapter("3", 201.milliseconds, 300.milliseconds, selected = true, index = 2, uiIndex = 3),
        ),
    )

    private val playbackStateFlow = MutableStateFlow(PlaybackState(episodeUuid = "id"))
    private val episodeFlow = MutableStateFlow<BaseEpisode>(episode)
    private val chaptersFlow = MutableStateFlow(chapters)

    private lateinit var chaptersViewModel: ChaptersViewModel

    @Before
    fun setup() {
        whenever(playbackManager.playbackStateFlow).thenReturn(playbackStateFlow)
        whenever(episodeManager.findEpisodeByUuidFlow(any())).thenReturn(emptyFlow())
        whenever(episodeManager.findEpisodeByUuidFlow("id")).thenReturn(episodeFlow)
        whenever(chapterManager.observerChaptersForEpisode("id")).thenReturn(chaptersFlow)

        chaptersViewModel = ChaptersViewModel(
            mode = Mode.Episode(episode.uuid),
            chapterManager = chapterManager,
            playbackManager = playbackManager,
            episodeManager = episodeManager,
            ioDispatcher = testDispatcher,
        )
    }

    @Test
    fun `episode mode combines episode and chapters into the ui state`() = runTest {
        chaptersViewModel.uiState.test {
            val state = awaitItem()
            assertEquals("id", state.episodeUuid)
            assertEquals(3, state.chaptersCount)
            assertTrue(state.showChaptersTab)
            assertTrue(state.showHeader)
            assertEquals(3, state.chapters.size)
        }
    }

    @Test
    fun `chapter states follow the playback position`() = runTest {
        playbackStateFlow.value = PlaybackState(state = PlaybackState.State.PLAYING, episodeUuid = "id", positionMs = 150)

        chaptersViewModel.uiState.test {
            val states = awaitItem().chapters
            assertTrue(states[0] is ChapterState.Played)
            assertTrue(states[1] is ChapterState.Playing)
            assertTrue(states[2] is ChapterState.NotPlayed)
        }
    }

    @Test
    fun `unselected chapters are hidden unless toggling is enabled`() = runTest {
        chaptersFlow.value = Chapters(
            listOf(
                chapters[0],
                chapters[1].copy(selected = false),
                chapters[2],
            ),
        )

        chaptersViewModel.uiState.test {
            val state = awaitItem()
            assertEquals(3, state.chaptersCount)
            assertEquals(2, state.chapters.size)

            chaptersViewModel.enableToggling(true)
            assertEquals(3, awaitItem().chapters.size)
        }
    }

    @Test
    fun `episode mode uses the stored position when another episode is playing`() = runTest {
        episode.playedUpToMs = 150
        playbackStateFlow.value = PlaybackState(state = PlaybackState.State.PAUSED, episodeUuid = "other")

        chaptersViewModel.uiState.test {
            val states = awaitItem().chapters
            assertTrue(states[1] is ChapterState.Playing)
        }
    }

    @Test
    fun `player mode follows the playing episode`() = runTest {
        val otherEpisode = PodcastEpisode(uuid = "other", publishedDate = Date())
        val otherChapters = Chapters(listOf(Chapter("only", 0.milliseconds, 100.milliseconds, selected = true, index = 0, uiIndex = 1)))
        whenever(episodeManager.findEpisodeByUuidFlow("other")).thenReturn(MutableStateFlow(otherEpisode))
        whenever(chapterManager.observerChaptersForEpisode("other")).thenReturn(MutableStateFlow(otherChapters))

        val viewModel = ChaptersViewModel(
            mode = Mode.Player,
            chapterManager = chapterManager,
            playbackManager = playbackManager,
            episodeManager = episodeManager,
            ioDispatcher = testDispatcher,
        )

        viewModel.uiState.test {
            assertEquals("id", awaitItem().episodeUuid)

            playbackStateFlow.value = PlaybackState(state = PlaybackState.State.PLAYING, episodeUuid = "other")
            val state = awaitItem()
            assertEquals("other", state.episodeUuid)
            assertEquals(1, state.chaptersCount)
        }
    }

    @Test
    fun `selectChapter delegates to the chapter manager`() = runTest {
        chaptersViewModel.selectChapter(select = true, chapter = chapters[1])

        verifyBlocking(chapterManager) { selectChapter("id", 1, true) }
    }

    @Test
    fun `playChapter seeks within the playing episode`() = runTest {
        playbackStateFlow.value = PlaybackState(state = PlaybackState.State.PLAYING, episodeUuid = "id", positionMs = 0)

        chaptersViewModel.playChapter(chapters[1])

        verify(playbackManager).skipToChapter(chapters[1])
        verifyBlocking(playbackManager, never()) { playNowSuspend("id") }
    }

    @Test
    fun `playChapter resumes playback when paused`() = runTest {
        playbackStateFlow.value = PlaybackState(state = PlaybackState.State.PAUSED, episodeUuid = "id", positionMs = 0)

        chaptersViewModel.playChapter(chapters[1])

        verify(playbackManager).skipToChapter(chapters[1])
        verifyBlocking(playbackManager) { playNowSuspend("id") }
    }

    @Test
    fun `playChapter shows the player when the chapter is already playing`() = runTest {
        playbackStateFlow.value = PlaybackState(state = PlaybackState.State.PLAYING, episodeUuid = "id", positionMs = 50)

        chaptersViewModel.showPlayer.test {
            chaptersViewModel.playChapter(chapters[0])
            awaitItem()
        }

        verify(playbackManager, never()).skipToChapter(any<Chapter>())
    }

    @Test
    fun `playChapter switches episode and rewinds to the chapter start`() = runTest {
        playbackStateFlow.value = PlaybackState(state = PlaybackState.State.PAUSED, episodeUuid = "other")
        doSuspendableAnswer { episode }.whenever(episodeManager).findEpisodeByUuid("id")

        chaptersViewModel.playChapter(chapters[1])

        assertEquals(101, episode.playedUpToMs)
        verify(episodeManager).updatePlayedUpToBlocking(episode, 0.0, forceUpdate = true)
        verifyBlocking(playbackManager) { playNowSuspend(episode) }
    }

    @Test
    fun `scrollToChapter emits the chapter`() = runTest {
        chaptersViewModel.scrollToChapter.test {
            chaptersViewModel.scrollToChapter(chapters[2])
            assertEquals(chapters[2], awaitItem())
        }
    }

    @Test
    fun `user episodes do not show the header`() = runTest {
        episodeFlow.value = UserEpisode(uuid = "id", publishedDate = Date())

        chaptersViewModel.uiState.test {
            assertFalse(awaitItem().showHeader)
        }
    }
}
