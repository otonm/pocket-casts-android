package au.com.shiftyjelly.pocketcasts.transcripts

import android.content.Context
import app.cash.turbine.test
import au.com.shiftyjelly.pocketcasts.models.entity.Bookmark
import au.com.shiftyjelly.pocketcasts.models.entity.PodcastEpisode
import au.com.shiftyjelly.pocketcasts.models.to.Transcript
import au.com.shiftyjelly.pocketcasts.models.to.TranscriptEntry
import au.com.shiftyjelly.pocketcasts.models.to.TranscriptType
import au.com.shiftyjelly.pocketcasts.models.type.EpisodeDownloadStatus
import au.com.shiftyjelly.pocketcasts.repositories.bookmark.BookmarkManager
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackState
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.transcript.TranscriptManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelDownloadState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionJob
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionStatus
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import au.com.shiftyjelly.pocketcasts.sharing.SharingRequest
import au.com.shiftyjelly.pocketcasts.sharing.SharingResponse
import au.com.shiftyjelly.pocketcasts.utils.search.SearchCoordinates
import au.com.shiftyjelly.pocketcasts.utils.search.SearchMatches
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import timber.log.Timber

@OptIn(ExperimentalCoroutinesApi::class)
class TranscriptViewModelTest {
    @get:Rule
    val coroutineRule = MainCoroutineRule()

    private val transcriptManager = TestTranscriptManager()
    private val transcriptionManager = TestTranscriptionManager()
    private val playbackStateFlow = MutableStateFlow(PlaybackState(episodeUuid = ""))
    private val playbackManager = mock<PlaybackManager> {
        on { playbackStateFlow } doReturn playbackStateFlow
    }
    private val episodeManager = mock<EpisodeManager>()
    private val bookmarkManager = mock<BookmarkManager>()
    private val context = mock<Context> {
        on { getString(any()) } doReturn "Bookmark"
    }

    lateinit var viewModel: TranscriptViewModel

    @Before
    fun setUp() {
        whenever(episodeManager.findByUuidFlow(any())).thenReturn(emptyFlow())
        viewModel = createViewModel()
    }

    private fun createViewModel(
        source: TranscriptViewModel.Source = TranscriptViewModel.Source.Player,
    ) = TranscriptViewModel(
        context = context,
        transcriptManager = transcriptManager,
        episodeManager = episodeManager,
        transcriptionManager = transcriptionManager,
        source = source,
        sharingClient = object : TranscriptSharingClient {
            override suspend fun shareTranscript(request: SharingRequest): SharingResponse {
                Timber.i("Sharing transcript with request: $request")
                return SharingResponse(isSuccessful = true, feedbackMessage = null, error = null)
            }
        },
        bookmarkManager = bookmarkManager,
        playbackManager = playbackManager,
    )

    @Test
    fun `create bookmark from a transcript selection`() = runTest {
        val selected = "The AI revolution is underhyped."
        transcriptManager.avaiableTranscript = Transcript.Text(
            entries = listOf(TranscriptEntry.Text(selected, startTimeMs = 10_000)),
            type = TranscriptType.Vtt,
            url = "https://example.com/transcript.vtt",
            isGenerated = true,
            episodeUuid = "episode-id",
            podcastUuid = "podcast-id",
        )
        whenever(episodeManager.findByUuid("episode-id"))
            .thenReturn(PodcastEpisode(uuid = "episode-id", podcastUuid = "podcast-id", publishedDate = Date()))
        whenever(
            bookmarkManager.add(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()),
        ).thenReturn(Bookmark(uuid = "bookmark-id"))

        viewModel.loadTranscript("episode-id")
        runCurrent()

        viewModel.messages.test {
            viewModel.createBookmarkFromSelection(selected)
            assertEquals(TranscriptMessage.OpenBookmarkEditor("bookmark-id", isNewBookmark = true, fromEpisode = false), awaitItem())
        }

        // Generated (Whisper) timestamps are playback positions: 10s in, 10s bookmarked.
        verify(bookmarkManager).add(
            episode = any(),
            timeSecs = eq(10),
            title = any(),
            addedAt = any(),
            passage = eq(selected),
            passageLocation = eq(0),
            referenceTime = eq(10),
        )
    }

    @Test
    fun `flag the editor as existing when a bookmark already sits at that time`() = runTest {
        val selected = "The AI revolution is underhyped."
        transcriptManager.avaiableTranscript = Transcript.Text(
            entries = listOf(TranscriptEntry.Text(selected, startTimeMs = 10_000)),
            type = TranscriptType.Vtt,
            url = "https://example.com/transcript.vtt",
            isGenerated = true,
            episodeUuid = "episode-id",
            podcastUuid = "podcast-id",
        )
        whenever(episodeManager.findByUuid("episode-id"))
            .thenReturn(PodcastEpisode(uuid = "episode-id", podcastUuid = "podcast-id", publishedDate = Date()))
        whenever(bookmarkManager.findByEpisodeTime(any(), eq(10))).thenReturn(Bookmark(uuid = "bookmark-id"))
        whenever(
            bookmarkManager.add(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()),
        ).thenReturn(Bookmark(uuid = "bookmark-id"))

        viewModel.loadTranscript("episode-id")
        runCurrent()

        viewModel.messages.test {
            viewModel.createBookmarkFromSelection(selected)
            assertEquals(TranscriptMessage.OpenBookmarkEditor("bookmark-id", isNewBookmark = false, fromEpisode = false), awaitItem())
        }
    }

    @Test
    fun `flag the bookmark as created from the episode when the transcript is shown there`() = runTest {
        viewModel = createViewModel(TranscriptViewModel.Source.Episode)
        val selected = "The AI revolution is underhyped."
        transcriptManager.avaiableTranscript = Transcript.Text(
            entries = listOf(TranscriptEntry.Text(selected, startTimeMs = 10_000)),
            type = TranscriptType.Vtt,
            url = "https://example.com/transcript.vtt",
            isGenerated = true,
            episodeUuid = "episode-id",
            podcastUuid = "podcast-id",
        )
        whenever(episodeManager.findByUuid("episode-id"))
            .thenReturn(PodcastEpisode(uuid = "episode-id", podcastUuid = "podcast-id", publishedDate = Date()))
        whenever(
            bookmarkManager.add(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()),
        ).thenReturn(Bookmark(uuid = "bookmark-id"))

        viewModel.loadTranscript("episode-id")
        runCurrent()

        viewModel.messages.test {
            viewModel.createBookmarkFromSelection(selected)
            assertEquals(TranscriptMessage.OpenBookmarkEditor("bookmark-id", isNewBookmark = true, fromEpisode = true), awaitItem())
        }
    }

    @Test
    fun `emit bookmark failed when the selection cannot be located`() = runTest {
        transcriptManager.avaiableTranscript = Transcript.Text(
            entries = listOf(TranscriptEntry.Text("The AI revolution is underhyped.", startTimeMs = 10_000)),
            type = TranscriptType.Vtt,
            url = "https://example.com/transcript.vtt",
            isGenerated = true,
            episodeUuid = "episode-id",
            podcastUuid = "podcast-id",
        )

        viewModel.loadTranscript("episode-id")
        runCurrent()

        viewModel.messages.test {
            viewModel.createBookmarkFromSelection("text that is not in the transcript")
            assertEquals(TranscriptMessage.BookmarkFailed, awaitItem())
        }

        verify(bookmarkManager, never()).add(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull())
    }

    @Test
    fun `bookmark from selection is unavailable for an author transcript`() = runTest {
        transcriptManager.avaiableTranscript = Transcript.TextPreview
        playbackStateFlow.value = PlaybackState(episodeUuid = "episode-uuid", positionMs = 10_000)

        viewModel.uiState.test {
            viewModel.loadTranscript("episode-uuid")
            var state = awaitItem()
            while (!state.isTimingActive) {
                state = awaitItem()
            }
            assertFalse(state.isBookmarkFromSelectionAvailable)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `bookmark from selection becomes available when playback starts after the transcript is loaded`() = runTest {
        transcriptManager.avaiableTranscript = Transcript.TextPreview.copy(isGenerated = true)

        viewModel.uiState.test {
            viewModel.loadTranscript("episode-uuid")
            runCurrent()

            playbackStateFlow.value = PlaybackState(episodeUuid = "episode-uuid", positionMs = 10_000)

            var state = awaitItem()
            while (!state.isBookmarkFromSelectionAvailable) {
                state = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `start with empty state`() = runTest {
        viewModel.uiState.test {
            val state = awaitItem()
            assertEquals(UiState.Empty, state)
        }
    }

    @Test
    fun `load transcript`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            assertEquals(TranscriptState.Loaded(transcriptManager.avaiableTranscript), awaitItem().transcriptState)
        }
    }

    @Test
    fun `load transcript with no content`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            transcriptManager.avaiableTranscript = Transcript.TextPreview.copy(entries = emptyList())
            viewModel.loadTranscript("episode-uuid")
            assertEquals(TranscriptState.NoContent, awaitItem().transcriptState)
        }
    }

    @Test
    fun `requesting an episode without a transcript exposes the requested uuid`() = runTest {
        transcriptManager.isAvailable.value = false

        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            var state = awaitItem()
            while (state.transcriptState !is TranscriptState.NoContent) {
                state = awaitItem()
            }

            assertNull(state.transcriptEpisodeUuid)
            assertEquals("episode-uuid", viewModel.requestedEpisodeUuid.value)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `fail to load transcript`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            transcriptManager.shouldLoadTranscripts = false
            viewModel.loadTranscript("episode-uuid")
            assertEquals(TranscriptState.Failure, awaitItem().transcriptState)
        }
    }

    @Test
    fun `reload transcript`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            transcriptManager.shouldLoadTranscripts = false
            viewModel.loadTranscript("episode-uuid")
            assertEquals(TranscriptState.Failure, awaitItem().transcriptState)

            viewModel.reloadTranscript()
            assertEquals(TranscriptState.Loading, awaitItem().transcriptState)
            assertEquals(TranscriptState.Loaded(transcriptManager.avaiableTranscript), awaitItem().transcriptState)
        }
    }

    @Test
    fun `toggle search`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            viewModel.openSearch()
            assertTrue(awaitItem().searchState.isSearchOpen)

            viewModel.hideSearch()
            assertFalse(awaitItem().searchState.isSearchOpen)
        }
    }

    @Test
    fun `find searched text`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            transcriptManager.avaiableTranscript = Transcript.TextPreview.copy(
                entries = listOf(
                    TranscriptEntry.Text("Some text"),
                    TranscriptEntry.Text("And more"),
                    TranscriptEntry.Text("And even more text"),
                ),
            )
            viewModel.loadTranscript("episode-uuid")
            skipItems(1)

            viewModel.searchInTranscript("text")
            assertEquals(SearchState.Empty.copy(searchTerm = "text"), awaitItem().searchState)
            assertEquals(
                SearchState(
                    isSearchOpen = true,
                    searchTerm = "text",
                    matches = SearchMatches(
                        selectedCoordinate = SearchCoordinates(line = 0, match = 5),
                        matchingCoordinates = mapOf(
                            0 to listOf(5),
                            2 to listOf(14),
                        ),
                    ),
                ),
                awaitItem().searchState,
            )
        }
    }

    @Test
    fun `cycle search matches`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            transcriptManager.avaiableTranscript = Transcript.TextPreview.copy(
                entries = listOf(
                    TranscriptEntry.Text("Some text"),
                    TranscriptEntry.Text("And more text and text"),
                    TranscriptEntry.Text("And even more text"),
                ),
            )
            viewModel.loadTranscript("episode-uuid")
            skipItems(1)

            viewModel.searchInTranscript("text")
            skipItems(1)
            assertEquals(0, awaitItem().searchState.matches.selectedMatchIndex)

            viewModel.selectNextSearchMatch()
            assertEquals(1, awaitItem().searchState.matches.selectedMatchIndex)

            viewModel.selectPreviousSearchMatch()
            assertEquals(0, awaitItem().searchState.matches.selectedMatchIndex)

            viewModel.selectPreviousSearchMatch()
            assertEquals(3, awaitItem().searchState.matches.selectedMatchIndex)

            viewModel.selectNextSearchMatch()
            assertEquals(0, awaitItem().searchState.matches.selectedMatchIndex)
        }
    }

    @Test
    fun `cancel search when loading new transript`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid-1")
            viewModel.openSearch()
            viewModel.searchInTranscript("lorem")
            skipItems(3)

            viewModel.loadTranscript("episode-uuid-2")
            val state = awaitItem()
            assertEquals(SearchState.Empty, state.searchState)
            assertFalse(state.searchState.isSearchOpen)

            assertEquals(TranscriptState.Loaded(transcriptManager.avaiableTranscript), awaitItem().transcriptState)
        }
    }

    @Test
    fun `debounce search`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            skipItems(1)

            viewModel.searchInTranscript("lorem")
            assertEquals("lorem", awaitItem().searchState.searchTerm)
            advanceTimeBy(200)
            expectNoEvents()

            viewModel.searchInTranscript("lore")
            assertEquals("lore", awaitItem().searchState.searchTerm)
            advanceTimeBy(299)
            expectNoEvents()

            viewModel.searchInTranscript("lor")
            assertEquals("lor", awaitItem().searchState.searchTerm)
            advanceTimeBy(300)
            assertTrue(awaitItem().searchState.matches.matchingCoordinates.isNotEmpty())
        }
    }

    @Test
    fun `clear search`() = runTest {
        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            skipItems(1)

            viewModel.searchInTranscript("lorem")
            skipItems(2)

            // Trigger search to make sure that clearing ignores debounce
            // and no search event is emitted afterwards
            viewModel.searchInTranscript("lor")
            skipItems(1)
            advanceTimeBy(200)

            viewModel.clearSearch()
            assertEquals(SearchState.Empty.copy(isSearchOpen = true), awaitItem().searchState)
        }
    }

    @Test
    fun `tap to seek seeks directly to the entry time`() = runTest {
        transcriptManager.avaiableTranscript = Transcript.TextPreview.copy(isGenerated = true)
        playbackStateFlow.value = PlaybackState(episodeUuid = "episode-uuid", positionMs = 10_000)

        awaitUiState { it.isTapToSeekAvailable }

        val result = viewModel.seekToTranscriptEntry(TranscriptEntry.Text("Line", startTimeMs = 30_000))

        assertEquals(TranscriptViewModel.TapSeekResult.Seeked(30_000), result)
        verify(playbackManager).seekToTimeMs(eq(30_000), anyOrNull())
    }

    @Test
    fun `seek is unavailable for non generated transcript`() = runTest {
        transcriptManager.avaiableTranscript = Transcript.TextPreview
        playbackStateFlow.value = PlaybackState(episodeUuid = "episode-uuid", positionMs = 10_000)

        awaitUiState { it.isTimingActive }

        val seekTarget = viewModel.seekToTranscriptEntry(TranscriptEntry.Text("Line", startTimeMs = 30_000))

        assertEquals(TranscriptViewModel.TapSeekResult.Unavailable, seekTarget)
        verify(playbackManager, never()).seekToTimeMs(any(), anyOrNull())
    }

    @Test
    fun `seek is unavailable when transcript episode is not playing`() = runTest {
        transcriptManager.avaiableTranscript = Transcript.TextPreview.copy(isGenerated = true)
        playbackStateFlow.value = PlaybackState(episodeUuid = "other-uuid", positionMs = 10_000)

        awaitUiState { it.transcriptState is TranscriptState.Loaded && it.playingEpisodeUuid == "other-uuid" }

        val seekTarget = viewModel.seekToTranscriptEntry(TranscriptEntry.Text("Line", startTimeMs = 30_000))

        assertEquals(TranscriptViewModel.TapSeekResult.Unavailable, seekTarget)
    }

    @Test
    fun `seek is unavailable for untimed entries`() = runTest {
        transcriptManager.avaiableTranscript = Transcript.TextPreview.copy(isGenerated = true)
        playbackStateFlow.value = PlaybackState(episodeUuid = "episode-uuid", positionMs = 10_000)

        awaitUiState { it.isTapToSeekAvailable }

        assertEquals(TranscriptViewModel.TapSeekResult.Unavailable, viewModel.seekToTranscriptEntry(TranscriptEntry.Speaker("Speaker")))
        assertEquals(TranscriptViewModel.TapSeekResult.Unavailable, viewModel.seekToTranscriptEntry(TranscriptEntry.Text("Line", startTimeMs = -1)))
    }

    @Test
    fun `generate transcript enqueues transcription for the open episode`() = runTest {
        viewModel.loadTranscript("episode-uuid")
        runCurrent()

        viewModel.generateTranscript()

        assertEquals(listOf("episode-uuid"), transcriptionManager.enqueued)
    }

    @Test
    fun `cancel transcription cancels transcription for the open episode`() = runTest {
        viewModel.loadTranscript("episode-uuid")
        runCurrent()

        viewModel.cancelTranscription()

        assertEquals(listOf("episode-uuid"), transcriptionManager.cancelled)
    }

    @Test
    fun `cancel transcription does nothing before an episode is loaded`() = runTest {
        viewModel.cancelTranscription()

        assertTrue(transcriptionManager.cancelled.isEmpty())
    }

    @Test
    fun `transcription status is reflected in ui state`() = runTest {
        viewModel.uiState.test {
            viewModel.loadTranscript("episode-uuid")
            runCurrent()

            transcriptionManager.statusFlow.value = TranscriptionStatus.InProgress(
                phase = TranscriptionStatus.InProgress.Phase.MODEL_DOWNLOAD,
                progressPercent = 42,
            )

            var state = awaitItem()
            while ((state.transcriptionStatus as? TranscriptionStatus.InProgress)?.progressPercent != 42) {
                state = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `queued transcription status is reflected in ui state`() = runTest {
        viewModel.uiState.test {
            viewModel.loadTranscript("episode-uuid")
            runCurrent()

            transcriptionManager.statusFlow.value = TranscriptionStatus.Queued

            var state = awaitItem()
            while (state.transcriptionStatus != TranscriptionStatus.Queued) {
                state = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `episode without a transcript shows no content instead of failure`() = runTest {
        transcriptManager.isAvailable.value = false
        whenever(episodeManager.findByUuid("episode-uuid"))
            .thenReturn(
                PodcastEpisode(
                    uuid = "episode-uuid",
                    podcastUuid = "podcast-id",
                    publishedDate = Date(),
                    downloadStatus = EpisodeDownloadStatus.Downloaded,
                ),
            )

        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            runCurrent()

            val state = expectMostRecentItem()
            assertEquals(TranscriptState.NoContent, state.transcriptState)
            assertTrue(state.canGenerateTranscript)
        }
    }

    @Test
    fun `an episode that is downloading allows generating a transcript`() = runTest {
        transcriptManager.isAvailable.value = false
        val downloading = PodcastEpisode(
            uuid = "episode-uuid",
            podcastUuid = "podcast-id",
            publishedDate = Date(),
            downloadStatus = EpisodeDownloadStatus.Downloading,
        )
        whenever(episodeManager.findByUuid("episode-uuid")).thenReturn(downloading)
        whenever(episodeManager.findByUuidFlow("episode-uuid")).thenReturn(flowOf(downloading))

        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            runCurrent()

            assertTrue(expectMostRecentItem().canGenerateTranscript)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `episode downloaded while the transcript page is open updates canGenerateTranscript`() = runTest {
        transcriptManager.isAvailable.value = false
        val notDownloaded = PodcastEpisode(uuid = "episode-uuid", podcastUuid = "podcast-id", publishedDate = Date())
        val downloadFlow = MutableStateFlow(notDownloaded)
        whenever(episodeManager.findByUuid("episode-uuid")).thenReturn(notDownloaded)
        whenever(episodeManager.findByUuidFlow("episode-uuid")).thenReturn(downloadFlow)

        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            runCurrent()
            val state = expectMostRecentItem()
            assertEquals(TranscriptState.NoContent, state.transcriptState)
            assertFalse(state.canGenerateTranscript)

            downloadFlow.value = notDownloaded.copy(downloadStatus = EpisodeDownloadStatus.Downloaded)
            runCurrent()
            val downloadedState = expectMostRecentItem()
            assertTrue(downloadedState.canGenerateTranscript)
            assertEquals(TranscriptState.NoContent, downloadedState.transcriptState)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `loading another episode stops following the previous one`() = runTest {
        transcriptManager.isAvailable.value = false
        val firstEpisode = PodcastEpisode(uuid = "episode-uuid-1", podcastUuid = "podcast-id", publishedDate = Date())
        val firstFlow = MutableStateFlow(firstEpisode)
        whenever(episodeManager.findByUuid("episode-uuid-1")).thenReturn(firstEpisode)
        whenever(episodeManager.findByUuidFlow("episode-uuid-1")).thenReturn(firstFlow)
        whenever(episodeManager.findByUuid("episode-uuid-2")).thenReturn(
            PodcastEpisode(uuid = "episode-uuid-2", podcastUuid = "podcast-id", publishedDate = Date()),
        )

        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid-1")
            runCurrent()
            assertFalse(viewModel.uiState.value.canGenerateTranscript)

            viewModel.loadTranscript("episode-uuid-2")
            runCurrent()
            assertFalse(viewModel.uiState.value.canGenerateTranscript)

            firstFlow.value = firstEpisode.copy(downloadStatus = EpisodeDownloadStatus.Downloaded)
            runCurrent()
            assertFalse(viewModel.uiState.value.canGenerateTranscript)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `in progress transcription status is shown while no transcript exists`() = runTest {
        transcriptManager.isAvailable.value = false
        transcriptionManager.statusFlow.value = TranscriptionStatus.InProgress(
            phase = TranscriptionStatus.InProgress.Phase.TRANSCRIBING,
            progressPercent = 30,
        )

        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            runCurrent()

            val state = expectMostRecentItem()
            assertEquals(TranscriptState.NoContent, state.transcriptState)
            assertEquals(
                TranscriptionStatus.InProgress(TranscriptionStatus.InProgress.Phase.TRANSCRIBING, 30),
                state.transcriptionStatus,
            )
        }
    }

    @Test
    fun `transcript that becomes available later is loaded`() = runTest {
        transcriptManager.isAvailable.value = false

        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            runCurrent()
            assertEquals(TranscriptState.NoContent, expectMostRecentItem().transcriptState)

            transcriptManager.isAvailable.value = true
            runCurrent()
            assertEquals(TranscriptState.Loaded(transcriptManager.avaiableTranscript), expectMostRecentItem().transcriptState)
        }
    }

    @Test
    fun `completed status left over from an earlier run does not trigger a reload`() = runTest {
        transcriptManager.isAvailable.value = false
        transcriptionManager.statusFlow.value = TranscriptionStatus.Completed

        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            runCurrent()

            var state = awaitItem()
            while (state.transcriptState !is TranscriptState.NoContent) {
                assertFalse(state.transcriptState is TranscriptState.Loaded)
                state = awaitItem()
            }
            assertEquals(0, transcriptManager.loadCount)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `leftover completed status does not loop reloading a failed transcript`() = runTest {
        transcriptManager.shouldLoadTranscripts = false
        transcriptionManager.statusFlow.value = TranscriptionStatus.Completed

        viewModel.uiState.test {
            skipItems(1)

            viewModel.loadTranscript("episode-uuid")
            runCurrent()

            assertEquals(TranscriptState.Failure, expectMostRecentItem().transcriptState)
            assertEquals(1, transcriptManager.loadCount)
        }
    }

    @Test
    fun `completed transcription reloads a failed transcript`() = runTest {
        transcriptManager.shouldLoadTranscripts = false

        viewModel.uiState.test {
            viewModel.loadTranscript("episode-uuid")
            var state = awaitItem()
            while (state.transcriptState !is TranscriptState.Failure) {
                state = awaitItem()
            }

            transcriptManager.shouldLoadTranscripts = true
            transcriptionManager.statusFlow.value = TranscriptionStatus.Completed

            var loaded = false
            while (!loaded) {
                state = awaitItem()
                loaded = state.transcriptState is TranscriptState.Loaded
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun awaitUiState(predicate: (UiState) -> Boolean) {
        viewModel.uiState.test {
            viewModel.loadTranscript("episode-uuid")
            var state = awaitItem()
            while (!predicate(state)) {
                state = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }
}

private class TestTranscriptManager : TranscriptManager {
    var avaiableTranscript: Transcript = Transcript.TextPreview
    var shouldLoadTranscripts = true
    val isAvailable = MutableStateFlow(true)
    var loadCount = 0

    override fun observeIsTranscriptAvailable(episodeUuid: String) = isAvailable

    override fun observeIsGeneratedTranscriptAvailable(episodeUuid: String) = emptyFlow<Boolean>()

    override suspend fun loadTranscript(episodeUuid: String): Transcript? {
        loadCount++
        yield()
        return avaiableTranscript.takeIf { shouldLoadTranscripts }
    }

    override suspend fun loadGeneratedTranscript(episodeUuid: String): Transcript.Text? {
        yield()
        return (avaiableTranscript as? Transcript.Text).takeIf { shouldLoadTranscripts }
    }

    override fun resetInvalidTranscripts(episodeUuid: String) {
        shouldLoadTranscripts = true
    }
}

private class TestTranscriptionManager : TranscriptionManager {
    val statusFlow = MutableStateFlow<TranscriptionStatus>(TranscriptionStatus.Idle)
    val enqueued = mutableListOf<String>()
    val cancelled = mutableListOf<String>()

    override fun enqueueTranscription(episodeUuid: String) {
        enqueued.add(episodeUuid)
    }

    override fun onEpisodeDownloaded(episodeUuid: String) = Unit

    override fun updateAutomaticConstraints() = Unit

    override fun observeStatus(episodeUuid: String) = statusFlow

    override fun cancelTranscription(episodeUuid: String) {
        cancelled.add(episodeUuid)
    }

    override fun observeJobs(): Flow<List<TranscriptionJob>> = emptyFlow()

    override fun dismissJob(jobId: UUID) = Unit

    override fun downloadModel() = Unit

    override fun cancelModelDownload() = Unit

    override fun observeModelDownload(): Flow<ModelDownloadState> = emptyFlow()
}
