package au.com.shiftyjelly.pocketcasts.settings.viewmodel

import androidx.lifecycle.ViewModel
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class AdvancedSettingsViewModel @Inject constructor(
    private val settings: Settings,
) : ViewModel() {
    private val mutableState = MutableStateFlow(initState())
    val state: StateFlow<State> = mutableState

    private fun initState() = State(
        prioritizeSeekAccuracyState = State.PrioritizeSeekAccuracyState(
            isChecked = settings.prioritizeSeekAccuracy.value,
            onCheckedChange = {
                settings.prioritizeSeekAccuracy.set(it, updateModifiedAt = false)
                updatePrioritizeSeekAccuracyState()
            },
        ),
        cacheEntirePlayingEpisodeState = State.CacheEntirePlayingEpisodeState(
            isChecked = settings.cacheEntirePlayingEpisode.value,
            onCheckedChange = {
                settings.cacheEntirePlayingEpisode.set(it, updateModifiedAt = false)
                updateCacheEntirePlayingEpisodeState()
            },
        ),
    )

    private fun updatePrioritizeSeekAccuracyState() {
        mutableState.value = mutableState.value.copy(
            prioritizeSeekAccuracyState = mutableState.value.prioritizeSeekAccuracyState.copy(
                isChecked = settings.prioritizeSeekAccuracy.value,
            ),
        )
    }

    private fun updateCacheEntirePlayingEpisodeState() {
        mutableState.value = mutableState.value.copy(
            cacheEntirePlayingEpisodeState = mutableState.value.cacheEntirePlayingEpisodeState.copy(
                isChecked = settings.cacheEntirePlayingEpisode.value,
            ),
        )
    }

    data class State(
        val prioritizeSeekAccuracyState: PrioritizeSeekAccuracyState,
        val cacheEntirePlayingEpisodeState: CacheEntirePlayingEpisodeState,
    ) {

        data class PrioritizeSeekAccuracyState(
            val isChecked: Boolean,
            val onCheckedChange: (Boolean) -> Unit,
        )

        data class CacheEntirePlayingEpisodeState(
            val isChecked: Boolean,
            val onCheckedChange: (Boolean) -> Unit,
        )
    }
}
