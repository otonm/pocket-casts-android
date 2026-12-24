package au.com.shiftyjelly.pocketcasts.wear.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.models.to.RefreshState
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val podcastManager: PodcastManager,
    private val settings: Settings,
) : ViewModel() {

    data class State(
        val refreshState: RefreshState?,
        val showDataWarning: Boolean,
        val refreshInBackground: Boolean,
    )

    private val _state = MutableStateFlow(
        State(
            refreshState = null,
            showDataWarning = settings.warnOnMeteredNetwork.value,
            refreshInBackground = settings.backgroundRefreshPodcasts.value,
        ),
    )
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.refreshStateFlow
                .collectLatest { refreshState ->
                    _state.update { it.copy(refreshState = refreshState) }
                }
        }
        viewModelScope.launch {
            settings.warnOnMeteredNetwork.flow.collectLatest { warnOnMeteredNetwork ->
                _state.update { it.copy(showDataWarning = warnOnMeteredNetwork) }
            }
        }
        viewModelScope.launch {
            settings.backgroundRefreshPodcasts.flow.collectLatest { refreshInBackground ->
                _state.update { it.copy(refreshInBackground = refreshInBackground) }
            }
        }
    }

    fun setWarnOnMeteredNetwork(warnOnMeteredNetwork: Boolean) {
        settings.warnOnMeteredNetwork.set(warnOnMeteredNetwork, updateModifiedAt = true)
    }

    fun setRefreshPodcastsInBackground(isChecked: Boolean) {
        settings.backgroundRefreshPodcasts.set(isChecked, updateModifiedAt = true)
    }

    fun refresh() {
        if (_state.value.refreshState is RefreshState.Refreshing) {
            return
        }
        podcastManager.refreshPodcasts("watch - settings")
    }
}
