package au.com.shiftyjelly.pocketcasts.transcripts

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.models.entity.Bookmark
import au.com.shiftyjelly.pocketcasts.models.to.Transcript
import au.com.shiftyjelly.pocketcasts.models.to.TranscriptEntry
import au.com.shiftyjelly.pocketcasts.repositories.bookmark.BookmarkManager
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.transcript.BookmarkTranscript
import au.com.shiftyjelly.pocketcasts.repositories.transcript.TranscriptManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionStatus
import au.com.shiftyjelly.pocketcasts.sharing.SharingRequest
import au.com.shiftyjelly.pocketcasts.utils.search.SearchCoordinates
import au.com.shiftyjelly.pocketcasts.utils.search.SearchMatches
import au.com.shiftyjelly.pocketcasts.utils.search.kmpSearch
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@HiltViewModel(assistedFactory = TranscriptViewModel.Factory::class)
class TranscriptViewModel @AssistedInject constructor(
    @Assisted private val source: Source,
    @ApplicationContext private val context: Context,
    private val transcriptManager: TranscriptManager,
    private val episodeManager: EpisodeManager,
    private val transcriptionManager: TranscriptionManager,
    private val sharingClient: TranscriptSharingClient,
    private val bookmarkManager: BookmarkManager,
    val playbackManager: PlaybackManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(UiState.Empty)
    val uiState = _uiState.asStateFlow()

    private val _messages = Channel<TranscriptMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        observePlaybackState()
    }

    private var episodeUuid: String? = null
    private var podcastUuid: String? = null

    private val _requestedEpisodeUuid = MutableStateFlow<String?>(null)

    /** The episode whose transcript was requested, set as soon as the load starts so callers can
     * tell which episode the open page belongs to even while there is no transcript yet. */
    val requestedEpisodeUuid = _requestedEpisodeUuid.asStateFlow()

    private var loadTranscriptJob: Job? = null
    private var searchJob: Job? = null
    private var transcriptionStatusJob: Job? = null

    fun loadTranscript(episodeUuid: String) {
        _requestedEpisodeUuid.value = episodeUuid
        loadTranscriptJob?.cancel()
        transcriptionStatusJob?.cancel()
        loadTranscriptJob = viewModelScope.launch {
            searchJob?.cancelAndJoin()

            _uiState.update { state ->
                state.copy(
                    transcriptState = TranscriptState.Loading,
                    searchState = SearchState.Empty,
                )
            }

            updateEpisodeMetadata(episodeUuid)
            observeTranscriptionStatus(episodeUuid)

            // Read the download state once before following the flow, so the first NoContent
            // emission already carries the right flag. findByUuidFlow never emits an episode
            // that is missing from the database.
            _uiState.update { state ->
                val episode = episodeManager.findByUuid(episodeUuid)
                val canGenerate = episode != null && (episode.isDownloaded || episode.isDownloadCancellable)
                state.copy(canGenerateTranscript = canGenerate)
            }
            launch {
                episodeManager.findByUuidFlow(episodeUuid)
                    .map { it.isDownloaded || it.isDownloadCancellable }
                    .distinctUntilChanged()
                    .collect { canGenerate ->
                        _uiState.update { state -> state.copy(canGenerateTranscript = canGenerate) }
                    }
            }

            // The load can wait up to a minute for a transcript row, so availability drives the
            // state: no row means NoContent (with the Generate button), and a row arriving later
            // loads as soon as it shows up.
            transcriptManager.observeIsTranscriptAvailable(episodeUuid)
                .distinctUntilChanged()
                .collectLatest { isAvailable ->
                    if (!isAvailable) {
                        _uiState.update { state ->
                            state.copy(transcriptState = TranscriptState.NoContent)
                        }
                    } else {
                        _uiState.update { state -> state.copy(transcriptState = TranscriptState.Loading) }
                        val transcriptState = when (val transcript = transcriptManager.loadTranscript(episodeUuid)) {
                            is Transcript.Text -> if (transcript.entries.isNotEmpty()) {
                                TranscriptState.Loaded(transcript)
                            } else {
                                TranscriptState.NoContent
                            }

                            is Transcript.Web -> {
                                TranscriptState.Loaded(transcript)
                            }

                            null -> {
                                TranscriptState.Failure
                            }
                        }
                        _uiState.update { state ->
                            state.copy(transcriptState = transcriptState)
                        }
                    }
                }
        }
    }

    /** Queues on-device Whisper transcription for the open episode. */
    fun generateTranscript() {
        val uuid = episodeUuid ?: return
        transcriptionManager.enqueueTranscription(uuid)
    }

    /** Cancels any queued or running transcription for the open episode. */
    fun cancelTranscription() {
        val uuid = episodeUuid ?: return
        transcriptionManager.cancelTranscription(uuid)
    }

    private fun observeTranscriptionStatus(episodeUuid: String) {
        transcriptionStatusJob?.cancel()
        transcriptionStatusJob = viewModelScope.launch {
            var previousStatus: TranscriptionStatus? = null
            transcriptionManager.observeStatus(episodeUuid).collect { status ->
                // WorkManager keeps finished work for about a day, so the first emission can be a
                // leftover Completed. Reloading on it would loop forever once the transcript row is gone.
                val isLiveCompletion = status == TranscriptionStatus.Completed &&
                    previousStatus != null &&
                    previousStatus != status
                previousStatus = status
                _uiState.update { state -> state.copy(transcriptionStatus = status) }
                // Transcription finished while the dialog was open: show the new transcript.
                if (isLiveCompletion &&
                    _uiState.value.transcriptState !is TranscriptState.Loaded
                ) {
                    reloadTranscript()
                }
            }
        }
    }

    private fun observePlaybackState() {
        viewModelScope.launch {
            playbackManager.playbackStateFlow.collect { playbackState ->
                _uiState.update { state ->
                    state.copy(playingEpisodeUuid = playbackState.episodeUuid.ifEmpty { null })
                }
            }
        }
    }

    sealed interface TapSeekResult {
        data class Seeked(val positionMs: Int) : TapSeekResult
        data object Unavailable : TapSeekResult
    }

    /**
     * Seeks playback to the tapped transcript [entry]. Whisper timestamps are
     * playback positions, so the seek is direct; returns the position sought
     * to so the caller can hold the tapped row lit until the seek settles.
     */
    fun seekToTranscriptEntry(entry: TranscriptEntry): TapSeekResult {
        val textEntry = entry as? TranscriptEntry.Text ?: return TapSeekResult.Unavailable
        if (textEntry.startTimeMs < 0) return TapSeekResult.Unavailable
        if (!_uiState.value.isTapToSeekAvailable) return TapSeekResult.Unavailable

        val seekTimeMs = textEntry.startTimeMs.toInt()
        performTapSeek(seekTimeMs)
        return TapSeekResult.Seeked(seekTimeMs)
    }

    private fun performTapSeek(seekTimeMs: Int) {
        playbackManager.seekToTimeMs(seekTimeMs)
    }

    override fun onCleared() {
        super.onCleared()
        loadTranscriptJob?.cancel()
        transcriptionStatusJob?.cancel()
    }

    fun reloadTranscript() {
        // loadTranscriptJob stays active for as long as the dialog is open, so the state is the guard.
        if (_uiState.value.transcriptState is TranscriptState.Loading) {
            return
        }

        episodeUuid?.let { uuid ->
            transcriptManager.resetInvalidTranscripts(uuid)
            loadTranscript(uuid)
        }
    }

    fun openSearch() {
        _uiState.update { state ->
            state.copy(searchState = state.searchState.copy(isSearchOpen = true))
        }
    }

    fun hideSearch() {
        viewModelScope.launch {
            searchJob?.cancelAndJoin()
            _uiState.update { state ->
                state.copy(
                    searchState = SearchState.Empty,
                )
            }
        }
    }

    fun searchInTranscript(searchTerm: String) {
        _uiState.update { state ->
            state.copy(searchState = state.searchState.copy(searchTerm = searchTerm))
        }

        val loadedTranscript = uiState.value.transcriptState as? TranscriptState.Loaded ?: return
        val transcript = loadedTranscript.transcript as? Transcript.Text ?: return

        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.Default) {
            delay(300)

            val textLines = transcript.entries.map { entry ->
                when (entry) {
                    is TranscriptEntry.Speaker -> entry.name
                    is TranscriptEntry.Text -> entry.value
                }
            }
            val matchingCoordinates = textLines.kmpSearch(searchTerm)
            val firstCooridantes = matchingCoordinates.entries.firstOrNull()?.let { (line, matches) ->
                matches.firstOrNull()?.let { match -> SearchCoordinates(line, match) }
            }
            val searchMatches = SearchMatches(
                selectedCoordinate = firstCooridantes,
                matchingCoordinates = matchingCoordinates,
            )

            _uiState.update { state ->
                val searchState = state.searchState.copy(
                    isSearchOpen = true,
                    matches = searchMatches,
                )
                state.copy(searchState = searchState)
            }
        }
    }

    fun clearSearch() {
        viewModelScope.launch {
            searchJob?.cancelAndJoin()
            _uiState.update { state ->
                val isSearchOpen = state.searchState.isSearchOpen
                state.copy(
                    searchState = SearchState.Empty.copy(isSearchOpen = isSearchOpen),
                )
            }
        }
    }

    fun selectPreviousSearchMatch() {
        _uiState.update { state ->
            val previousMatches = state.searchState.matches.previous()
            state.copy(searchState = state.searchState.copy(matches = previousMatches))
        }
    }

    fun selectNextSearchMatch() {
        _uiState.update { state ->
            val nextMatches = state.searchState.matches.next()
            state.copy(searchState = state.searchState.copy(matches = nextMatches))
        }
    }

    fun shareTranscript() {
        val transcriptState = uiState.value.transcriptState as? TranscriptState.Loaded ?: return
        val transcript = transcriptState.transcript as? Transcript.Text ?: return

        viewModelScope.launch(Dispatchers.Default) {
            val text = transcript.buildString()
            if (text.isBlank()) return@launch

            val episode = episodeManager.findByUuid(transcript.episodeUuid)

            val request = SharingRequest
                .transcript(
                    podcastUuid = episode?.podcastUuid.orEmpty(),
                    episodeUuid = transcript.episodeUuid,
                    episodeTitle = episode?.title.orEmpty(),
                    transcript = text,
                )
                .build()

            sharingClient.shareTranscript(request)
        }
    }

    fun createBookmarkFromSelection(selectedText: String) {
        val transcript = (uiState.value.transcriptState as? TranscriptState.Loaded)?.transcript as? Transcript.Text ?: return
        viewModelScope.launch {
            val result = buildBookmarkFromSelection(transcript, selectedText)
            if (result == null) {
                _messages.send(TranscriptMessage.BookmarkFailed)
            } else {
                val (bookmark, isNew) = result
                _messages.send(TranscriptMessage.OpenBookmarkEditor(bookmark.uuid, isNewBookmark = isNew, fromEpisode = source == Source.Episode))
            }
        }
    }

    private suspend fun buildBookmarkFromSelection(transcript: Transcript.Text, selectedText: String): Pair<Bookmark, Boolean>? {
        if (!transcript.isGenerated) return null
        val model = BookmarkTranscript.from(transcript)
        val span = model.selectionDisplaySpan(selectedText) ?: return null
        val passage = model.passage(span)
        if (passage.text.isEmpty()) return null
        val referenceTimeMs = model.referenceTimeMsAt(span.start) ?: return null
        val episode = episodeManager.findByUuid(transcript.episodeUuid) ?: return null

        // Generated (Whisper) timestamps are playback positions; no mapping needed.
        val timeSecs = (referenceTimeMs / 1000).toInt()
        val referenceTimeSecs = (referenceTimeMs / 1000).toInt()

        val isNew = bookmarkManager.findByEpisodeTime(episode, timeSecs) == null
        val bookmark = bookmarkManager.add(
            episode = episode,
            timeSecs = timeSecs,
            title = context.getString(LR.string.bookmark),
            passage = passage.text,
            passageLocation = passage.location,
            referenceTime = referenceTimeSecs,
        )
        return bookmark to isNew
    }

    private suspend fun updateEpisodeMetadata(episodeUuid: String) {
        if (this.episodeUuid != episodeUuid) {
            this.episodeUuid = episodeUuid
            this.podcastUuid = episodeManager.findByUuid(episodeUuid)?.podcastUuid
        }
    }

    enum class Source {
        Episode,
        Player,
    }

    @AssistedFactory
    interface Factory {
        fun create(source: Source): TranscriptViewModel
    }
}

sealed interface TranscriptMessage {
    data object BookmarkFailed : TranscriptMessage
    data class OpenBookmarkEditor(val bookmarkUuid: String, val isNewBookmark: Boolean, val fromEpisode: Boolean) : TranscriptMessage
}

data class UiState(
    val transcriptState: TranscriptState,
    val searchState: SearchState,
    val transcriptionStatus: TranscriptionStatus = TranscriptionStatus.Idle,
    /** The episode is downloaded or still downloading; transcription can be queued either way. */
    val canGenerateTranscript: Boolean = false,
    val playingEpisodeUuid: String? = null,
) {
    val isTextTranscriptLoaded get() = (transcriptState as? TranscriptState.Loaded)?.transcript is Transcript.Text

    val transcriptEpisodeUuid get() = (transcriptState as? TranscriptState.Loaded)?.transcript?.episodeUuid

    /** True when the transcript's episode is the one playing; drives highlighting and tap-to-seek. */
    val isTimingActive get() = transcriptEpisodeUuid != null &&
        transcriptEpisodeUuid == playingEpisodeUuid

    val isGeneratedTextTranscript get() = ((transcriptState as? TranscriptState.Loaded)?.transcript as? Transcript.Text)?.isGenerated == true

    val isTapToSeekAvailable get() = isGeneratedTextTranscript &&
        transcriptEpisodeUuid != null &&
        transcriptEpisodeUuid == playingEpisodeUuid

    // Passages only exist against the generated (Whisper) transcript, whose
    // timestamps are playback positions.
    val isBookmarkFromSelectionAvailable get() = isGeneratedTextTranscript &&
        isTimingActive

    companion object {
        val Empty = UiState(
            transcriptState = TranscriptState.Loading,
            searchState = SearchState.Empty,
        )
    }
}

sealed interface TranscriptState {
    data object Loading : TranscriptState

    data class Loaded(
        val transcript: Transcript,
    ) : TranscriptState

    data object NoContent : TranscriptState

    data object Failure : TranscriptState
}

data class SearchState(
    val isSearchOpen: Boolean,
    val searchTerm: String,
    val matches: SearchMatches,
) {
    companion object {
        val Empty = SearchState(
            isSearchOpen = false,
            searchTerm = "",
            matches = SearchMatches(
                selectedCoordinate = null,
                matchingCoordinates = emptyMap(),
            ),
        )
    }
}
