package au.com.shiftyjelly.pocketcasts.podcasts.view.share

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.analytics.SourceView
import au.com.shiftyjelly.pocketcasts.models.entity.Podcast
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import au.com.shiftyjelly.pocketcasts.servers.list.ListServiceManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@HiltViewModel
class ShareListIncomingViewModel
@Inject constructor(
    val podcastManager: PodcastManager,
    val listServiceManager: ListServiceManager,
    val playbackManager: PlaybackManager,
) : ViewModel(),
    CoroutineScope {
    val share = MutableLiveData<ShareState>()
    val subscribedUuids = podcastManager.podcastSubscriptionsFlow().asLiveData()

    override val coroutineContext: CoroutineContext
        get() = Dispatchers.Default

    fun loadShareUrl(url: String) {
        share.postValue(ShareState.Loading)
        val id = listServiceManager.extractShareListIdFromWebUrl(url)
        viewModelScope.launch {
            try {
                val list = listServiceManager.openPodcastList(id)
                share.postValue(ShareState.Loaded(title = list.title, description = list.description, podcasts = list.fullPodcasts))
            } catch (ex: Exception) {
                share.postValue(ShareState.Error)
            }
        }
    }

    fun subscribeToPodcast(uuid: String) {
        launch {
            val podcast = podcastManager.findPodcastByUuid(uuid)
            if (podcast == null || !podcast.isSubscribed) {
                podcastManager.subscribeToPodcast(uuid, true)
            }
        }
    }

    fun unsubscribeFromPodcast(uuid: String) {
        podcastManager.unsubscribeAsync(uuid, SourceView.SHARE_LIST)
    }
}

sealed class ShareState {
    object Loading : ShareState()
    data class Loaded(val title: String?, val description: String?, val podcasts: List<Podcast>?) : ShareState()
    object Error : ShareState()
}
