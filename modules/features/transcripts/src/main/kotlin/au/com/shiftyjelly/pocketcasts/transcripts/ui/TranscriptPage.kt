package au.com.shiftyjelly.pocketcasts.transcripts.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import au.com.shiftyjelly.pocketcasts.compose.KeepScreenOnEffect
import au.com.shiftyjelly.pocketcasts.compose.loading.LoadingView
import au.com.shiftyjelly.pocketcasts.deeplink.ChangeBookmarkTitleDeepLink
import au.com.shiftyjelly.pocketcasts.models.to.Transcript
import au.com.shiftyjelly.pocketcasts.models.to.TranscriptEntry
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionStatus
import au.com.shiftyjelly.pocketcasts.transcripts.TranscriptMessage
import au.com.shiftyjelly.pocketcasts.transcripts.TranscriptState
import au.com.shiftyjelly.pocketcasts.transcripts.TranscriptViewModel
import au.com.shiftyjelly.pocketcasts.transcripts.UiState
import au.com.shiftyjelly.pocketcasts.utils.SourceView
import au.com.shiftyjelly.pocketcasts.utils.featureflag.Feature
import au.com.shiftyjelly.pocketcasts.utils.featureflag.FeatureFlag
import au.com.shiftyjelly.pocketcasts.utils.search.SearchCoordinates
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@Composable
fun TranscriptPage(
    uiState: UiState,
    onClickClose: () -> Unit,
    onClickReload: () -> Unit,
    onUpdateSearchTerm: (String) -> Unit,
    onClearSearchTerm: () -> Unit,
    onSelectPreviousSearch: () -> Unit,
    onSelectNextSearch: () -> Unit,
    onShowSearchBar: () -> Unit,
    onHideSearchBar: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TranscriptViewModel? = null,
    playbackManager: PlaybackManager? = null,
    toolbarPadding: PaddingValues = PaddingValues(0.dp),
    transcriptPadding: PaddingValues = PaddingValues(0.dp),
    isBackHandlerEnabled: Boolean = true,
    toolbarTrailingContent: (@Composable (ToolbarColors) -> Unit)? = null,
) {
    val theme = rememberTranscriptTheme()
    val listState = rememberLazyListState()

    var highlightState by remember { mutableStateOf(HighlightState()) }
    var hasInitiallyScrolled by remember { mutableStateOf(false) }
    var isAutoScrollSuppressed by remember { mutableStateOf(false) }
    var pendingSeek by remember { mutableStateOf<PendingTapSeek?>(null) }
    var forceScrollIndex by remember { mutableStateOf<Int?>(null) }
    val playbackState by remember(playbackManager) {
        playbackManager?.playbackStateFlow ?: flowOf(null)
    }.collectAsState(initial = null)
    val isPlaying = playbackState?.isPlaying == true
    val isSearching = uiState.searchState.isSearchOpen

    Box(modifier = modifier.background(theme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Toolbar(
                searchState = uiState.searchState,
                hideSearchBar = !uiState.isTextTranscriptLoaded,
                onClickClose = onClickClose,
                onUpdateSearchTerm = onUpdateSearchTerm,
                onClearSearchTerm = onClearSearchTerm,
                onSelectPreviousSearch = onSelectPreviousSearch,
                onSelectNextSearch = onSelectNextSearch,
                onShowSearchBar = onShowSearchBar,
                onHideSearchBar = onHideSearchBar,
                colors = theme.toolbarColors,
                trailingContent = toolbarTrailingContent,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(toolbarPadding),
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val tapToSeekHandler: ((TranscriptEntry, Int) -> Unit)? =
                    if (uiState.isTapToSeekAvailable && viewModel != null) {
                        { entry, index ->
                            when (val result = viewModel.seekToTranscriptEntry(entry)) {
                                is TranscriptViewModel.TapSeekResult.Seeked -> {
                                    // Hold the tapped row lit until the seek settles.
                                    highlightState = HighlightState(entryIndex = index)
                                    pendingSeek = PendingTapSeek(positionMs = result.positionMs, entryIndex = index)
                                    if (!isPlaying) {
                                        forceScrollIndex = index
                                    }
                                }

                                TranscriptViewModel.TapSeekResult.Unavailable -> Unit
                            }
                        }
                    } else {
                        null
                    }

                val onBookmarkText: ((String) -> Unit)? =
                    if (viewModel != null && uiState.isBookmarkFromSelectionAvailable && FeatureFlag.isEnabled(Feature.SMART_BOOKMARKS)) {
                        viewModel::createBookmarkFromSelection
                    } else {
                        null
                    }

                TranscriptContent(
                    uiState = uiState,
                    listState = listState,
                    theme = theme,
                    onClickReload = onClickReload,
                    onGenerateTranscript = viewModel?.let { { it.generateTranscript() } },
                    onCancelTranscription = viewModel?.let { { it.cancelTranscription() } },
                    highlightState = highlightState,
                    onEntryClick = tapToSeekHandler,
                    onBookmarkText = onBookmarkText,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .padding(transcriptPadding),
                )
            }
        }
    }

    BackHandler(enabled = isSearching && isBackHandlerEnabled) {
        onHideSearchBar()
    }

    ScrollToItemEffect(
        searchCoordinates = uiState.searchState.matches.selectedCoordinate,
        listState = listState,
    )

    HighlightEffect(
        uiState = uiState,
        playbackManager = playbackManager,
        pendingSeek = pendingSeek,
        onConsumePendingSeek = { pendingSeek = null },
        onHighlightChange = { highlightState = it },
    )

    AutoScrollEffect(
        highlightIndex = highlightState.entryIndex,
        listState = listState,
        isSearching = isSearching,
        isPlaying = isPlaying,
        isAutoScrollSuppressed = isAutoScrollSuppressed,
        animate = hasInitiallyScrolled,
        forceScrollIndex = forceScrollIndex,
        onConsumeForceScroll = { forceScrollIndex = null },
        onScroll = { hasInitiallyScrolled = true },
    )

    UserScrollDetectionEffect(
        listState = listState,
        onSuppressScroll = { isAutoScrollSuppressed = true },
        onResumeScroll = { isAutoScrollSuppressed = false },
    )

    KeepScreenOnEffect(keepOn = uiState.isTimingActive)

    TranscriptMessageEffect(viewModel = viewModel)
}

@Composable
private fun TranscriptMessageEffect(viewModel: TranscriptViewModel?) {
    if (viewModel == null) return
    val context = LocalContext.current
    val bookmarkFailedMessage = stringResource(LR.string.bookmark_create_failed)
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            when (message) {
                TranscriptMessage.BookmarkFailed -> {
                    Toast.makeText(context, bookmarkFailedMessage, Toast.LENGTH_SHORT).show()
                }

                is TranscriptMessage.OpenBookmarkEditor -> {
                    context.startActivity(
                        ChangeBookmarkTitleDeepLink(
                            message.bookmarkUuid,
                            isNewBookmark = message.isNewBookmark,
                            fromEpisode = message.fromEpisode,
                            sourceView = SourceView.TRANSCRIPT.key,
                        ).toIntent(context),
                    )
                }
            }
        }
    }
}

@Composable
private fun TranscriptContent(
    uiState: UiState,
    listState: LazyListState,
    theme: TranscriptTheme,
    onClickReload: () -> Unit,
    modifier: Modifier = Modifier,
    onGenerateTranscript: (() -> Unit)? = null,
    onCancelTranscription: (() -> Unit)? = null,
    highlightState: HighlightState = HighlightState(),
    onEntryClick: ((TranscriptEntry, Int) -> Unit)? = null,
    onBookmarkText: ((String) -> Unit)? = null,
) {
    when (val transcriptState = uiState.transcriptState) {
        is TranscriptState.Loading -> {
            LoadingView(
                color = theme.primaryText,
                modifier = modifier,
            )
        }

        is TranscriptState.Loaded -> when (val transcript = transcriptState.transcript) {
            is Transcript.Text -> {
                TranscriptLines(
                    transcript = transcript,
                    searchState = uiState.searchState,
                    highlightState = highlightState,
                    onEntryClick = onEntryClick,
                    state = listState,
                    theme = theme,
                    onBookmarkText = onBookmarkText,
                    modifier = modifier,
                )
            }

            is Transcript.Web -> {
                TranscriptWebView(
                    transcript = transcript,
                    theme = theme,
                    modifier = modifier,
                )
            }
        }

        is TranscriptState.Failure -> {
            TranscriptFailureContent(
                description = stringResource(LR.string.error_transcript_failed_to_load),
                colors = theme.failureColors,
                buttonLabel = stringResource(LR.string.try_again),
                onClickButton = onClickReload,
                modifier = modifier.fillMaxSize(),
            )
        }

        is TranscriptState.NoContent -> {
            val status = uiState.transcriptionStatus
            val isGenerating = isTranscriptionRunning(status)
            val description = noContentDescription(status, uiState.canGenerateTranscript)
            val showStopButton = isGenerating && onCancelTranscription != null
            val showGenerateButton = onGenerateTranscript != null &&
                !isGenerating &&
                uiState.canGenerateTranscript
            TranscriptFailureContent(
                description = description,
                colors = theme.failureColors,
                buttonLabel = when {
                    showStopButton -> stringResource(LR.string.transcription_stop)
                    showGenerateButton -> stringResource(LR.string.transcript_generate)
                    else -> null
                },
                onClickButton = when {
                    showStopButton -> onCancelTranscription
                    showGenerateButton -> onGenerateTranscript
                    else -> null
                },
                modifier = modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Waiting for the download is running: the page offers "Stop" so the user can
 * cancel it. Waiting for charging is not running: the page offers
 * "Generate transcript" so the user can start it now instead of showing "Stop".
 */
internal fun isTranscriptionRunning(status: TranscriptionStatus): Boolean = status is TranscriptionStatus.InProgress ||
    status is TranscriptionStatus.Queued ||
    status is TranscriptionStatus.WaitingForDownload

/** The description resources that don't need formatting; InProgress is resolved in [noContentDescription]. */
internal fun noContentDescriptionRes(status: TranscriptionStatus, canGenerateTranscript: Boolean): Int = when (status) {
    TranscriptionStatus.Queued -> LR.string.transcription_job_queued

    TranscriptionStatus.WaitingForCharging -> LR.string.transcription_job_waiting_charging

    TranscriptionStatus.WaitingForDownload -> LR.string.transcription_job_waiting_download

    is TranscriptionStatus.Failed -> LR.string.transcript_generate_failed

    else -> if (canGenerateTranscript) {
        LR.string.transcript_error_not_available
    } else {
        LR.string.transcript_generate_requires_download
    }
}

@Composable
private fun noContentDescription(status: TranscriptionStatus, canGenerateTranscript: Boolean): String = when (status) {
    is TranscriptionStatus.InProgress -> when (status.phase) {
        TranscriptionStatus.InProgress.Phase.MODEL_DOWNLOAD ->
            stringResource(LR.string.transcript_generating_model, status.progressPercent.coerceAtLeast(0))

        TranscriptionStatus.InProgress.Phase.PREPARING ->
            stringResource(LR.string.transcription_job_preparing_percent, status.progressPercent.coerceAtLeast(0))

        TranscriptionStatus.InProgress.Phase.TRANSCRIBING -> {
            val base = if (status.progressPercent >= 0) {
                stringResource(LR.string.transcription_job_transcribing_percent, status.progressPercent)
            } else {
                stringResource(LR.string.transcript_generating)
            }
            val eta = status.remainingMs?.let { remaining ->
                val minutes = remaining / 60_000
                if (minutes >= 1) stringResource(LR.string.transcription_time_left, minutes) else null
            }
            if (eta != null) "$base · $eta" else base
        }
    }

    else -> stringResource(noContentDescriptionRes(status, canGenerateTranscript))
}

@Composable
private fun ScrollToItemEffect(
    searchCoordinates: SearchCoordinates?,
    listState: LazyListState,
) {
    val scrollOffset = LocalDensity.current.run { 64.dp.roundToPx() }
    if (searchCoordinates != null) {
        LaunchedEffect(searchCoordinates) {
            listState.animateScrollToItem(searchCoordinates.line, -scrollOffset)
        }
    }
}

@Composable
private fun HighlightEffect(
    uiState: UiState,
    playbackManager: PlaybackManager?,
    pendingSeek: PendingTapSeek?,
    onConsumePendingSeek: () -> Unit,
    onHighlightChange: (HighlightState) -> Unit,
) {
    if (playbackManager == null) return

    val transcript = (uiState.transcriptState as? TranscriptState.Loaded)?.transcript as? Transcript.Text ?: return
    val isTimingActive = uiState.isTimingActive
    val latestOnHighlightChanged by rememberUpdatedState(onHighlightChange)
    val latestPendingSeek by rememberUpdatedState(pendingSeek)
    val latestOnConsumePendingSeek by rememberUpdatedState(onConsumePendingSeek)

    val playbackState by remember(playbackManager) {
        playbackManager.playbackStateFlow
    }.collectAsState(initial = null)
    val isPlaying = playbackState?.isPlaying == true

    val cueIndexHolder = remember(transcript.entries) { intArrayOf(0) }

    // A new transcript makes any held tap stale; branch flaps below must not drop it.
    LaunchedEffect(transcript.entries) {
        latestOnConsumePendingSeek()
    }

    if (isPlaying && isTimingActive) {
        LaunchedEffect(transcript.entries) {
            cueIndexHolder[0] = 0
            var wasHighlighting = false
            var settledForSeek: Int? = null
            if (latestPendingSeek == null) {
                latestOnHighlightChanged(HighlightState())
            }
            val episode = playbackManager.getCurrentEpisode()
            while (true) {
                withFrameNanos { }
                val posMs = if (episode != null) {
                    playbackManager.getCurrentTimeMs(episode)
                } else {
                    playbackState?.positionMs ?: continue
                }
                val outcome = resolveHighlight(transcript.entries, posMs, cueIndexHolder[0])

                val pending = latestPendingSeek
                if (pending != null) {
                    // Hold the tapped row until the target is known, the seek settles, and
                    // resolution reaches it.
                    val targetMs = pending.positionMs
                    if (targetMs != null && settledForSeek != targetMs &&
                        TranscriptCueHelper.isSeekSettled(posMs, targetMs)
                    ) {
                        settledForSeek = targetMs
                    }
                    val settled = targetMs != null && settledForSeek == targetMs
                    val reachedRow = TranscriptCueHelper.hasReachedTappedRow(outcome, pending.entryIndex)
                    if (settled && reachedRow) {
                        latestOnConsumePendingSeek()
                        settledForSeek = null
                    } else {
                        wasHighlighting = true
                        continue
                    }
                }

                when (outcome) {
                    is HighlightOutcome.Show -> {
                        cueIndexHolder[0] = outcome.entryIndex
                        latestOnHighlightChanged(HighlightState(entryIndex = outcome.entryIndex, wordIndex = outcome.wordIndex))
                        wasHighlighting = true
                    }

                    HighlightOutcome.Clear -> {
                        if (wasHighlighting) {
                            latestOnHighlightChanged(HighlightState())
                            wasHighlighting = false
                        }
                    }

                    HighlightOutcome.Keep -> Unit
                }
            }
        }
    } else if (isTimingActive) {
        // Paused but synced: no frame loop, so recompute once per position change. A held tap
        // stays lit while the position sits at its target; seeking elsewhere releases it.
        LaunchedEffect(transcript.entries, playbackState?.positionMs) {
            val posMs = playbackState?.positionMs ?: return@LaunchedEffect
            val pending = latestPendingSeek
            if (pending != null) {
                if (!TranscriptCueHelper.isHeldTapStale(posMs, pending.positionMs)) {
                    return@LaunchedEffect
                }
                latestOnConsumePendingSeek()
            }
            when (val outcome = resolveHighlight(transcript.entries, posMs, cueIndexHolder[0])) {
                is HighlightOutcome.Show -> {
                    cueIndexHolder[0] = outcome.entryIndex
                    latestOnHighlightChanged(HighlightState(entryIndex = outcome.entryIndex, wordIndex = outcome.wordIndex))
                }

                HighlightOutcome.Clear -> latestOnHighlightChanged(HighlightState())

                HighlightOutcome.Keep -> Unit
            }
        }
    } else {
        LaunchedEffect(Unit) { latestOnHighlightChanged(HighlightState()) }
    }
}

/**
 * Maps the current playback position to a highlight outcome. Whisper timestamps
 * are playback positions, so the position maps straight through to
 * [TranscriptCueHelper.resolveHighlight].
 */
private fun resolveHighlight(
    entries: List<TranscriptEntry>,
    posMs: Int,
    cachedIndex: Int,
): HighlightOutcome = TranscriptCueHelper.resolveHighlight(entries, posMs.toLong(), cachedIndex)

@Composable
private fun AutoScrollEffect(
    highlightIndex: Int?,
    listState: LazyListState,
    isSearching: Boolean,
    isPlaying: Boolean,
    isAutoScrollSuppressed: Boolean,
    animate: Boolean,
    forceScrollIndex: Int?,
    onConsumeForceScroll: () -> Unit,
    onScroll: () -> Unit,
) {
    val latestOnScroll by rememberUpdatedState(onScroll)
    val latestOnConsumeForceScroll by rememberUpdatedState(onConsumeForceScroll)
    if (highlightIndex != null && isPlaying && !isSearching && !isAutoScrollSuppressed) {
        LaunchedEffect(highlightIndex) {
            if (highlightIndex >= listState.layoutInfo.totalItemsCount) return@LaunchedEffect
            val viewportHeight = listState.layoutInfo.viewportSize.height
            val scrollOffset = (viewportHeight * 0.3f).roundToInt()
            if (animate) {
                listState.animateScrollToItem(highlightIndex, -scrollOffset)
            } else {
                listState.scrollToItem(highlightIndex, -scrollOffset)
            }
            latestOnScroll()
        }
    }

    if (forceScrollIndex != null && !isSearching) {
        LaunchedEffect(forceScrollIndex) {
            if (forceScrollIndex < listState.layoutInfo.totalItemsCount) {
                val viewportHeight = listState.layoutInfo.viewportSize.height
                val scrollOffset = (viewportHeight * 0.3f).roundToInt()
                listState.animateScrollToItem(forceScrollIndex, -scrollOffset)
            }
            latestOnConsumeForceScroll()
        }
    }
}

@Composable
private fun UserScrollDetectionEffect(
    listState: LazyListState,
    onSuppressScroll: () -> Unit,
    onResumeScroll: () -> Unit,
) {
    val latestOnSuppressScroll by rememberUpdatedState(onSuppressScroll)
    val latestOnResumeScroll by rememberUpdatedState(onResumeScroll)
    LaunchedEffect(listState) {
        var resumeJob: Job? = null
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    resumeJob?.cancel()
                    latestOnSuppressScroll()
                }

                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    resumeJob?.cancel()
                    resumeJob = launch {
                        delay(AUTO_SCROLL_BACK_DELAY_MS.milliseconds)
                        latestOnResumeScroll()
                    }
                }
            }
        }
    }
}

internal data class HighlightState(
    val entryIndex: Int? = null,
    val wordIndex: Int? = null,
)

internal data class PendingTapSeek(
    // Null while the bounded resolve is still computing the target position.
    val positionMs: Int?,
    val entryIndex: Int,
)

private const val AUTO_SCROLL_BACK_DELAY_MS = 5000L
