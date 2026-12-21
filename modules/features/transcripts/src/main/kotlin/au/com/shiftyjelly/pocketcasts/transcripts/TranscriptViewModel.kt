package au.com.shiftyjelly.pocketcasts.transcripts

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.analytics.SourceView
import au.com.shiftyjelly.pocketcasts.analytics.experiments.Experiment
import au.com.shiftyjelly.pocketcasts.analytics.experiments.ExperimentProvider
import au.com.shiftyjelly.pocketcasts.analytics.experiments.Variation
import au.com.shiftyjelly.pocketcasts.models.entity.Bookmark
import au.com.shiftyjelly.pocketcasts.models.to.Transcript
import au.com.shiftyjelly.pocketcasts.models.to.TranscriptEntry
import au.com.shiftyjelly.pocketcasts.payment.BillingCycle
import au.com.shiftyjelly.pocketcasts.payment.PaymentClient
import au.com.shiftyjelly.pocketcasts.payment.SubscriptionOffer
import au.com.shiftyjelly.pocketcasts.payment.SubscriptionPlan
import au.com.shiftyjelly.pocketcasts.payment.SubscriptionPlans
import au.com.shiftyjelly.pocketcasts.payment.SubscriptionTier
import au.com.shiftyjelly.pocketcasts.payment.getOrNull
import au.com.shiftyjelly.pocketcasts.repositories.bookmark.BookmarkManager
import au.com.shiftyjelly.pocketcasts.repositories.fingerprint.ChapterSeekResult
import au.com.shiftyjelly.pocketcasts.repositories.fingerprint.FingerprintTimingManager
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.transcript.BookmarkTranscript
import au.com.shiftyjelly.pocketcasts.repositories.transcript.TranscriptManager
import au.com.shiftyjelly.pocketcasts.repositories.user.UserManager
import au.com.shiftyjelly.pocketcasts.sharing.SharingRequest
import au.com.shiftyjelly.pocketcasts.utils.featureflag.Feature
import au.com.shiftyjelly.pocketcasts.utils.featureflag.FeatureFlag
import au.com.shiftyjelly.pocketcasts.utils.search.SearchCoordinates
import au.com.shiftyjelly.pocketcasts.utils.search.SearchMatches
import au.com.shiftyjelly.pocketcasts.utils.search.kmpSearch
import com.automattic.eventhorizon.BookmarkSourceType
import com.automattic.eventhorizon.GeneratedChaptersDownloadTriggerType
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.reactive.asFlow
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@HiltViewModel(assistedFactory = TranscriptViewModel.Factory::class)
class TranscriptViewModel @AssistedInject constructor(
    @Assisted private val source: Source,
    @ApplicationContext private val context: Context,
    private val transcriptManager: TranscriptManager,
    private val episodeManager: EpisodeManager,
    private val userManager: UserManager,
    private val paymentClient: PaymentClient,
    private val experimentProvider: ExperimentProvider,
    private val sharingClient: TranscriptSharingClient,
    private val bookmarkManager: BookmarkManager,
    val fingerprintTimingManager: FingerprintTimingManager,
    val playbackManager: PlaybackManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(UiState.Empty)
    val uiState = _uiState.asStateFlow()

    private val _messages = Channel<TranscriptMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        viewModelScope.launch {
            val subscriptionPlans = paymentClient.loadSubscriptionPlans().getOrNull()
            val isInstallment = FeatureFlag.isEnabled(Feature.NEW_INSTALLMENT_PLAN) &&
                experimentProvider.getVariation(Experiment.YearlyInstallments) is Variation.Treatment
            val paywallOffer = subscriptionPlans?.let { findPaywallOffer(it, isInstallment) } ?: PaywallOffer.None
            _uiState.update { state ->
                state.copy(paywallOffer = paywallOffer)
            }
        }
        viewModelScope.launch {
            userManager.getSignInState().asFlow().collect { signInState ->
                _uiState.update { state ->
                    state.copy(isPlusUser = signInState.isSignedInAsPlusOrPatron)
                }
            }
        }
        viewModelScope.launch {
            playbackManager.userSeeks.collect { activeTapResolve?.cancel() }
        }
        observePlaybackState()
    }

    private var episodeUuid: String? = null
    private var podcastUuid: String? = null

    private var loadTranscriptJob: Job? = null
    private var searchJob: Job? = null

    fun loadTranscript(episodeUuid: String) {
        loadTranscriptJob?.cancel()
        syncedStateJob?.cancel()
        syncedPlaybackJob?.cancel()
        loadTranscriptJob = viewModelScope.launch {
            searchJob?.cancelAndJoin()

            _uiState.update { state ->
                state.copy(
                    transcriptState = TranscriptState.Loading,
                    searchState = SearchState.Empty,
                    syncedState = FingerprintTimingManager.State.Idle,
                )
            }

            updateEpisodeMetadata(episodeUuid)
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
            _uiState.update { state -> state.copy(transcriptState = transcriptState) }

            if (transcriptState is TranscriptState.Loaded && transcriptState.transcript is Transcript.Text) {
                observeSyncedState()
                // Playback can start after the transcript is shown, for example from the episode details toolbar.
                observePlaybackForSyncing(episodeUuid)
            }
        }
    }

    private var syncedStateJob: Job? = null
    private var syncedPlaybackJob: Job? = null

    private fun observeSyncedState() {
        syncedStateJob?.cancel()
        syncedStateJob = viewModelScope.launch {
            fingerprintTimingManager.stateFlow.collect { syncedState ->
                _uiState.update { state -> state.copy(syncedState = syncedState) }
            }
        }
    }

    private fun observePlaybackForSyncing(episodeUuid: String) {
        syncedPlaybackJob?.cancel()
        syncedPlaybackJob = viewModelScope.launch {
            playbackManager.playbackStateFlow
                .map { it.episodeUuid }
                .distinctUntilChanged()
                .collect { playingEpisodeUuid ->
                    if (playingEpisodeUuid == episodeUuid) {
                        fingerprintTimingManager.onTranscriptShown(episodeUuid)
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
        data object Resolving : TapSeekResult
        data object Unavailable : TapSeekResult
    }

    /**
     * Seeks playback to the tapped transcript [entry]. Seeks immediately when the mapping is dense
     * around the entry; otherwise reports [TapSeekResult.Resolving] and the caller follows up with
     * [resolveAndSeekToEntry]. The caller uses the returned position to drive the highlight
     * directly rather than re-deriving it from the (lossy) playback position.
     */
    fun seekToTranscriptEntry(entry: TranscriptEntry): TapSeekResult {
        val textEntry = entry as? TranscriptEntry.Text ?: return TapSeekResult.Unavailable
        if (textEntry.startTimeMs < 0) return TapSeekResult.Unavailable
        val currentState = _uiState.value
        if (!currentState.isTapToSeekAvailable) return TapSeekResult.Unavailable

        val episodeUuid = currentState.transcriptEpisodeUuid ?: return TapSeekResult.Unavailable
        val densePlayback = if (currentState.isSyncedActive) {
            fingerprintTimingManager.densePlaybackTime(episodeUuid, textEntry.startTimeMs.milliseconds)
        } else {
            null
        }
        if (densePlayback == null) return TapSeekResult.Resolving

        val seekTimeMs = densePlayback.inWholeMilliseconds.toInt()
        performTapSeek(seekTimeMs)
        return TapSeekResult.Seeked(seekTimeMs)
    }

    private var activeTapResolve: Job? = null

    /**
     * Bounded on-demand resolve for entries outside the dense mapping, mirroring generated chapter
     * seeks. Returns the playback position (ms) sought to, or `null` when the resolve failed.
     * Last tap wins.
     */
    suspend fun resolveAndSeekToEntry(entry: TranscriptEntry): Int? {
        val textEntry = entry as? TranscriptEntry.Text ?: return null
        val currentState = _uiState.value
        val episodeUuid = currentState.transcriptEpisodeUuid ?: return null

        val myJob = currentCoroutineContext().job
        activeTapResolve?.takeIf { it !== myJob }?.cancel()
        activeTapResolve = myJob
        try {
            val episode = episodeManager.findByUuid(episodeUuid)
            if (episode == null) {
                notifyTapToSeekUnavailable(currentState.syncedState)
                return null
            }
            val result = fingerprintTimingManager.resolvePlaybackTime(episode, textEntry.startTimeMs.milliseconds, GeneratedChaptersDownloadTriggerType.TranscriptView)
            return when (result) {
                is ChapterSeekResult.Resolved -> {
                    // Resolving can take seconds; drop the seek if the episode changed meanwhile.
                    if (playbackManager.getCurrentEpisode()?.uuid != episodeUuid) return null
                    val seekTimeMs = result.playbackTime.inWholeMilliseconds.toInt()
                    performTapSeek(seekTimeMs)
                    seekTimeMs
                }

                is ChapterSeekResult.Unresolved -> {
                    notifyTapToSeekUnavailable(currentState.syncedState)
                    null
                }
            }
        } finally {
            if (activeTapResolve === myJob) activeTapResolve = null
        }
    }

    private fun performTapSeek(seekTimeMs: Int) {
        playbackManager.seekToTimeMs(seekTimeMs)
    }

    // Prompt to download only when it could help, not if already downloaded or sync is unavailable.
    private fun notifyTapToSeekUnavailable(syncedState: FingerprintTimingManager.State) {
        if (syncedState is FingerprintTimingManager.State.Unavailable) return
        val uuid = episodeUuid ?: return
        viewModelScope.launch {
            val episode = episodeManager.findByUuid(uuid)
            if (episode?.isDownloaded == true) return@launch
            _messages.send(TranscriptMessage.TapToSeekStreamingUnavailable)
        }
    }

    override fun onCleared() {
        super.onCleared()
        loadTranscriptJob?.cancel()
        syncedStateJob?.cancel()
        syncedPlaybackJob?.cancel()
    }

    fun reloadTranscript() {
        if (loadTranscriptJob?.isActive == true) {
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
                state.copy(searchState = SearchState.Empty)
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
                state.copy(searchState = SearchState.Empty.copy(isSearchOpen = isSearchOpen))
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

            val sourceView = when (source) {
                Source.Episode -> SourceView.EPISODE_DETAILS
                Source.Player -> SourceView.PLAYER
            }

            val request = SharingRequest
                .transcript(
                    podcastUuid = episode?.podcastUuid.orEmpty(),
                    episodeUuid = transcript.episodeUuid,
                    episodeTitle = episode?.title.orEmpty(),
                    transcript = text,
                    source = sourceView,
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

        val playbackMs = fingerprintTimingManager.playbackTimeMs(forReferenceTime = referenceTimeMs / 1000.0) ?: return null
        val timeSecs = playbackMs / 1000
        val referenceTimeSecs = (referenceTimeMs / 1000).toInt()

        val isNew = bookmarkManager.findByEpisodeTime(episode, timeSecs) == null
        val bookmark = bookmarkManager.add(
            episode = episode,
            timeSecs = timeSecs,
            title = context.getString(LR.string.bookmark),
            creationSource = BookmarkSourceType.Transcript,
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
    data object TapToSeekStreamingUnavailable : TranscriptMessage
    data object BookmarkFailed : TranscriptMessage
    data class OpenBookmarkEditor(val bookmarkUuid: String, val isNewBookmark: Boolean, val fromEpisode: Boolean) : TranscriptMessage
}

data class UiState(
    val transcriptState: TranscriptState,
    val searchState: SearchState,
    val isPlusUser: Boolean,
    val paywallOffer: PaywallOffer,
    val syncedState: FingerprintTimingManager.State = FingerprintTimingManager.State.Idle,
    val playingEpisodeUuid: String? = null,
) {
    val isPaywallVisible get() = !isPlusUser && (transcriptState as? TranscriptState.Loaded)?.transcript?.isGenerated == true

    val isTextTranscriptLoaded get() = (transcriptState as? TranscriptState.Loaded)?.transcript is Transcript.Text

    val transcriptEpisodeUuid get() = (transcriptState as? TranscriptState.Loaded)?.transcript?.episodeUuid

    val isSyncedActive get() = syncedState is FingerprintTimingManager.State.Active &&
        transcriptEpisodeUuid != null &&
        transcriptEpisodeUuid == playingEpisodeUuid

    val isGeneratedTextTranscript get() = ((transcriptState as? TranscriptState.Loaded)?.transcript as? Transcript.Text)?.isGenerated == true

    val isTapToSeekAvailable get() = isGeneratedTextTranscript &&
        !isPaywallVisible &&
        transcriptEpisodeUuid != null &&
        transcriptEpisodeUuid == playingEpisodeUuid

    // Passages only exist against the generated transcript, which needs the fingerprint mapping
    // (playing + synced) to place the bookmark on the audio.
    val isBookmarkFromSelectionAvailable get() = isPlusUser &&
        isGeneratedTextTranscript &&
        isSyncedActive

    companion object {
        val Empty = UiState(
            transcriptState = TranscriptState.Loading,
            searchState = SearchState.Empty,
            isPlusUser = false,
            paywallOffer = PaywallOffer.None,
        )
    }
}

sealed interface PaywallOffer {
    data object None : PaywallOffer

    data object FreeTrial : PaywallOffer

    data class IntroOffer(val discountPercent: Int) : PaywallOffer
}

// Mirrors the offer the upsell flow selects, so the paywall CTA matches what the user sees next
private fun findPaywallOffer(subscriptionPlans: SubscriptionPlans, isInstallment: Boolean): PaywallOffer {
    val isIntroOffer = FeatureFlag.isEnabled(Feature.INTRO_PLUS_OFFER_ENABLED)
    val offer = if (isIntroOffer) SubscriptionOffer.IntroOffer else SubscriptionOffer.Trial
    val offerPlan = subscriptionPlans
        .findOfferPlan(SubscriptionTier.Plus, BillingCycle.Yearly, offer, isInstallment)
        .getOrNull()
        ?: return PaywallOffer.None
    if (!isIntroOffer) return PaywallOffer.FreeTrial
    return offerPlan.introDiscountPercent()?.let(PaywallOffer::IntroOffer) ?: PaywallOffer.None
}

private fun SubscriptionPlan.WithOffer.introDiscountPercent(): Int? {
    if (pricingPhases.size < 2) return null
    val regularPrice = recurringPrice.amount
    if (regularPrice.signum() <= 0) return null
    val introFraction = pricingPhases.first().price.amount.divide(regularPrice, 4, RoundingMode.HALF_UP)
    return BigDecimal.ONE.minus(introFraction).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toInt()
        .takeIf { it > 0 }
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
