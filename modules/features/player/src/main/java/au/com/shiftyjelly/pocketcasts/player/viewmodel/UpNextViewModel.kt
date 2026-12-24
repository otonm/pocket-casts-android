package au.com.shiftyjelly.pocketcasts.player.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.models.type.UpNextSortType
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.playback.UpNextQueue
import au.com.shiftyjelly.pocketcasts.utils.featureflag.Feature
import au.com.shiftyjelly.pocketcasts.utils.featureflag.FeatureFlag
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class UpNextViewModel @Inject constructor(
    private val upNextQueue: UpNextQueue,
    private val settings: Settings,
) : ViewModel() {
    private val _isUpNextVisible = MutableStateFlow(false)

    val showSortDurationTooltip: StateFlow<Boolean> = combine(
        settings.showUpNextSortDurationTooltip.flow,
        _isUpNextVisible,
    ) { shouldShowTooltip, isUpNextVisible ->
        shouldShowTooltip && isUpNextVisible && FeatureFlag.isEnabled(Feature.UP_NEXT_SORT)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun sortUpNext(sortType: UpNextSortType) {
        upNextQueue.sortUpNext(sortType)
    }

    fun setUpNextVisible(visible: Boolean) {
        _isUpNextVisible.value = visible
    }

    fun onSortClick() {
        dismissSortDurationTooltip()
    }

    fun onUpNextScrolled() {
        dismissSortDurationTooltip()
    }

    fun onSortTooltipTapped() {
        dismissSortDurationTooltip()
    }

    private fun dismissSortDurationTooltip() {
        if (showSortDurationTooltip.value) {
            settings.showUpNextSortDurationTooltip.set(false, updateModifiedAt = false)
        }
    }
}
