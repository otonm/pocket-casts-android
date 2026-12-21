package au.com.shiftyjelly.pocketcasts.profile.cloud

import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.toLiveData
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.analytics.SourceView
import au.com.shiftyjelly.pocketcasts.coroutines.di.ApplicationScope
import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.repositories.download.DownloadQueue
import au.com.shiftyjelly.pocketcasts.repositories.download.DownloadType
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.playback.containsUuid
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.UserEpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.user.UserManager
import au.com.shiftyjelly.pocketcasts.views.helper.CloudDeleteHelper
import au.com.shiftyjelly.pocketcasts.views.helper.DeleteState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

@HiltViewModel
class CloudBottomSheetViewModel @Inject constructor(
    private val userEpisodeManager: UserEpisodeManager,
    private val playbackManager: PlaybackManager,
    private val episodeManager: EpisodeManager,
    private val downloadQueue: DownloadQueue,
    private val podcastManager: PodcastManager,
    @ApplicationScope private val applicationScope: CoroutineScope,
    userManager: UserManager,
) : ViewModel() {
    lateinit var state: LiveData<BottomSheetState>
    var signInState = userManager.getSignInState().toLiveData()
    private val source = SourceView.FILES

    fun setup(uuid: String) {
        val isPlayingFlow = playbackManager.playbackStateFlow
            .filter { it.episodeUuid == uuid }
            .map { it.isPlaying }
            .onStart { emit(false) }
        val inUpNextFlow = playbackManager.upNextQueue.changesFlow.containsUuid(uuid)
        // Room emits null once the file is deleted, keep showing the last known episode instead
        val episodeFlow = userEpisodeManager.episodeFlow(uuid).filterNotNull()
        state = combine(episodeFlow, inUpNextFlow, isPlayingFlow, ::BottomSheetState)
            .distinctUntilChanged()
            .asLiveData()
    }

    fun getDeleteStateOnDeleteClick(episode: UserEpisode): DeleteState {
        return CloudDeleteHelper.getDeleteState(episode)
    }

    fun deleteEpisode(episode: UserEpisode, deleteState: DeleteState) {
        CloudDeleteHelper.deleteEpisode(
            episode = episode,
            deleteState = deleteState,
            sourceView = source,
            downloadQueue = downloadQueue,
            playbackManager = playbackManager,
            userEpisodeManager = userEpisodeManager,
            applicationScope = applicationScope,
        )
        viewModelScope.launch {
            episodeManager.disableAutoDownload(episode)
        }
    }

    fun uploadEpisode(episode: UserEpisode) {
        userEpisodeManager.uploadToServer(episode, waitForWifi = false)
    }

    fun removeEpisode(episode: UserEpisode) {
        userEpisodeManager.removeFromCloud(episode)
    }

    fun cancelUpload(episode: UserEpisode) {
        userEpisodeManager.cancelUpload(episode)
    }

    fun cancelDownload(episode: UserEpisode) {
        downloadQueue.cancel(episode.uuid, source)
    }

    fun download(episode: UserEpisode) {
        downloadQueue.enqueue(episode.uuid, DownloadType.UserTriggered(waitForWifi = false), source)
    }

    fun removeFromUpNext(episode: UserEpisode) {
        playbackManager.removeEpisode(episodeToRemove = episode, source = source)
    }

    fun playNext(episode: UserEpisode) {
        applicationScope.launch(Dispatchers.Default) {
            playbackManager.playNext(episode = episode, source = source)
        }
    }

    fun playLast(episode: UserEpisode) {
        applicationScope.launch(Dispatchers.Default) {
            playbackManager.playLast(episode = episode, source = source)
        }
    }

    fun markAsPlayed(episode: UserEpisode) {
        viewModelScope.launch(Dispatchers.Default) {
            episodeManager.markAsPlayedBlocking(episode, playbackManager, podcastManager)
        }
    }

    fun markAsUnplayed(episode: UserEpisode) {
        viewModelScope.launch(Dispatchers.Default) {
            episodeManager.markAsNotPlayedBlocking(episode)
        }
    }

    fun playNow(episode: UserEpisode, forceStream: Boolean) {
        playbackManager.playNow(episode = episode, forceStream = forceStream, sourceView = source)
    }

    fun pause() {
        playbackManager.pause(sourceView = source)
    }
}

data class BottomSheetState(
    val episode: UserEpisode,
    val inUpNext: Boolean,
    val isPlaying: Boolean,
)
