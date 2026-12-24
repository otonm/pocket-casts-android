package au.com.shiftyjelly.pocketcasts.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.models.type.Subscription
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class TvSettingsViewModel @Inject constructor(
    private val settings: Settings,
) : ViewModel() {

    val uiState: StateFlow<TvSettingsUiState> = combine(
        settings.artworkConfiguration.flow,
        settings.cachedSubscription.flow,
    ) { artworkConfiguration, subscription ->
        TvSettingsUiState(
            useEpisodeArtwork = artworkConfiguration.useEpisodeArtwork,
            subscription = subscription,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = TvSettingsUiState(
            useEpisodeArtwork = settings.artworkConfiguration.value.useEpisodeArtwork,
            subscription = settings.cachedSubscription.value,
        ),
    )

    fun setUseEpisodeArtwork(value: Boolean) {
        val currentConfiguration = settings.artworkConfiguration.value
        settings.artworkConfiguration.set(currentConfiguration.copy(useEpisodeArtwork = value), updateModifiedAt = true)
    }
}

private const val STOP_TIMEOUT_MILLIS = 5_000L

data class TvSettingsUiState(
    val useEpisodeArtwork: Boolean = false,
    val subscription: Subscription? = null,
)
