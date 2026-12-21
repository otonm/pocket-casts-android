package au.com.shiftyjelly.pocketcasts.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.analytics.SourceView
import au.com.shiftyjelly.pocketcasts.compose.text.SearchFieldState
import au.com.shiftyjelly.pocketcasts.models.entity.PodcastEpisode
import au.com.shiftyjelly.pocketcasts.models.to.toPodcastEpisodes
import au.com.shiftyjelly.pocketcasts.models.type.PlaylistEpisodeSortType
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.preferences.model.AutoPlaySource
import au.com.shiftyjelly.pocketcasts.preferences.model.SelectedPlaylist
import au.com.shiftyjelly.pocketcasts.repositories.download.DownloadQueue
import au.com.shiftyjelly.pocketcasts.repositories.download.DownloadType
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlayAllHandler
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlayAllResponse
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.playlist.Playlist
import au.com.shiftyjelly.pocketcasts.repositories.playlist.PlaylistManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = PlaylistViewModel.Factory::class)
class PlaylistViewModel @AssistedInject constructor(
    @Assisted private val playlistUuid: String,
    @Assisted private val playlistType: Playlist.Type,
    private val playlistManager: PlaylistManager,
    private val podcastManager: PodcastManager,
    private val episodeManager: EpisodeManager,
    private val playbackManager: PlaybackManager,
    private val downloadQueue: DownloadQueue,
    private val settings: Settings,
    playAllHandlerFactory: PlayAllHandler.Factory,
) : ViewModel() {
    private val playAllHandler = playAllHandlerFactory.create(SourceView.FILTERS)

    val bottomInset = settings.bottomInset

    private val _startMultiSelectingSignal = MutableSharedFlow<Unit>()
    val startMultiSelectingSignal = _startMultiSelectingSignal.asSharedFlow()

    private val _chromeCastSignal = MutableSharedFlow<Unit>()
    val chromeCastSignal = _chromeCastSignal.asSharedFlow()

    private val _playAllResponseSignal = MutableSharedFlow<PlayAllResponse>()
    val playAllResponseSignal = _playAllResponseSignal.asSharedFlow()

    private val _showSettingsSignal = MutableSharedFlow<Unit>()
    val showSettingsSignal = _showSettingsSignal.asSharedFlow()

    private val _upNextSavedAsPlaylistSignal = MutableSharedFlow<Unit>()
    val upNextSavedAsPlaylistSignal = _upNextSavedAsPlaylistSignal.asSharedFlow()

    val searchState = SearchFieldState()

    val saveUpNextDefaultValue get() = settings.saveUpNextAsPlaylist.value

    private val playlistFlow = searchState.textFlow.flatMapLatest { searchTerm ->
        when (playlistType) {
            Playlist.Type.Manual -> playlistManager.manualPlaylistFlow(playlistUuid, searchTerm)
            Playlist.Type.Smart -> playlistManager.smartPlaylistFlow(playlistUuid, searchTerm)
        }
    }

    val uiState = combine(
        playlistFlow,
        podcastManager.countSubscribedFlow(),
    ) { playlist, followedCount ->
        UiState(
            playlist = playlist,
            isAnyPodcastFollowed = followedCount > 0,
        )
    }.stateIn(viewModelScope, SharingStarted.Lazily, initialValue = UiState.Empty)

    private var resolvePlayAllJob: Job? = null

    fun handlePlayAllAction() {
        if (resolvePlayAllJob?.isActive == true) {
            return
        }
        resolvePlayAllJob = viewModelScope.launch {
            val playlistEpisodes = uiState.value.playlist?.episodes.orEmpty()
            val response = playAllHandler.handlePlayAllAction(playlistEpisodes)
            _playAllResponseSignal.emit(response)
        }
    }

    private var saveUpNextJob: Job? = null
    private var playAllJob: Job? = null

    fun saveUpNextAsPlaylist(saveUpNext: Boolean, upNextTranslation: String) {
        settings.saveUpNextAsPlaylist.set(saveUpNext, updateModifiedAt = false)
        if (saveUpNext && saveUpNextJob?.isActive != true) {
            saveUpNextJob = viewModelScope.launch {
                withContext(NonCancellable) {
                    playAllHandler.saveUpNextAsPlaylist(upNextTranslation)
                    _upNextSavedAsPlaylistSignal.emit(Unit)
                }
            }
        }
        if (playAllJob?.isActive != true) {
            playAllJob = viewModelScope.launch {
                withContext(NonCancellable) {
                    playAllHandler.playAllPendingEpisodes()
                }
            }
        }
    }

    fun downloadAll() {
        val episodes = uiState.value.playlist
            ?.episodes
            ?.toPodcastEpisodes()
            ?.take(DOWNLOAD_ALL_LIMIT)
            ?.map(PodcastEpisode::uuid)
            .orEmpty()
        downloadQueue.enqueueAll(episodes, DownloadType.UserTriggered(waitForWifi = false), SourceView.FILTERS)
    }

    fun deleteEpisode(episodeUuid: String) {
        viewModelScope.launch {
            playlistManager.deleteManualEpisode(playlistUuid, episodeUuid)
        }
    }

    fun updateSortType(type: PlaylistEpisodeSortType) {
        viewModelScope.launch {
            playlistManager.updateSortType(playlistUuid, type)
        }
    }

    fun updateAutoDownload(isEnabled: Boolean) {
        viewModelScope.launch {
            playlistManager.updateAutoDownload(playlistUuid, isEnabled)
        }
    }

    fun updateAutoDownloadLimit(limit: Int) {
        viewModelScope.launch {
            playlistManager.updateAutoDownloadLimit(playlistUuid, limit)
        }
    }

    fun updateName(name: String) {
        val sanitizedName = name.trim()
        if (sanitizedName.isEmpty()) {
            return
        }
        viewModelScope.launch {
            playlistManager.updateName(playlistUuid, sanitizedName)
        }
    }

    fun startMultiSelecting() {
        viewModelScope.launch {
            _startMultiSelectingSignal.emit(Unit)
        }
    }

    fun startChromeCast() {
        viewModelScope.launch {
            _chromeCastSignal.emit(Unit)
        }
    }

    fun archiveAllEpisodes() {
        viewModelScope.launch(Dispatchers.Default) {
            val episodes = uiState.value.playlist
                ?.episodes
                ?.toPodcastEpisodes()
                .orEmpty()

            if (episodes.isNotEmpty()) {
                episodeManager.archiveAllInList(episodes, playbackManager)
            }
        }
    }

    fun unarchiveAllEpisodes() {
        viewModelScope.launch(Dispatchers.Default) {
            val episodes = uiState.value.playlist
                ?.episodes
                ?.toPodcastEpisodes()
                .orEmpty()

            if (episodes.isNotEmpty()) {
                episodeManager.unarchiveAllInListBlocking(episodes)
            }
        }
    }

    fun deletePlaylist() {
        viewModelScope.launch {
            withContext(NonCancellable) {
                delay(300) // Some small delay to navigate back to the main UI first.
                playlistManager.deletePlaylist(playlistUuid)
            }
        }
    }

    fun showSettings() {
        viewModelScope.launch {
            _showSettingsSignal.emit(Unit)
        }
    }

    fun toggleShowArchived() {
        viewModelScope.launch {
            playlistManager.toggleShowArchived(playlistUuid)
        }
    }

    fun updateAutoPlaySource() {
        settings.trackingAutoPlaySource.set(AutoPlaySource.fromId(playlistUuid), updateModifiedAt = false)
    }

    fun setSelectedPlaylist() {
        val playlist = SelectedPlaylist(playlistUuid, playlistType.key)
        settings.selectedPlaylist.set(playlist, updateModifiedAt = false)
    }

    fun clearSelectedPlaylist() {
        if (settings.selectedPlaylist.value?.uuid == playlistUuid) {
            settings.selectedPlaylist.set(null, updateModifiedAt = false)
        }
    }

    data class UiState(
        val playlist: Playlist?,
        val isAnyPodcastFollowed: Boolean,
    ) {
        companion object {
            val Empty = UiState(
                playlist = null,
                isAnyPodcastFollowed = false,
            )
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(
            playlistUuid: String,
            playlistType: Playlist.Type,
        ): PlaylistViewModel
    }

    companion object {
        const val DOWNLOAD_ALL_LIMIT = 100
    }
}
