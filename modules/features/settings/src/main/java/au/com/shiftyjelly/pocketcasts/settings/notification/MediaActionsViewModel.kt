package au.com.shiftyjelly.pocketcasts.settings.notification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.compose.rearrange.MenuAction
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.preferences.Settings.MediaNotificationControls
import au.com.shiftyjelly.pocketcasts.utils.featureflag.Feature
import au.com.shiftyjelly.pocketcasts.utils.featureflag.FeatureFlag
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import timber.log.Timber

@HiltViewModel
class MediaActionsViewModel @Inject constructor(
    val settings: Settings,
) : ViewModel() {

    data class State(
        val customActionsVisibility: Boolean = false,
        val nextPreviousTrackSkipButtons: Boolean = false,
        val actions: List<MenuAction> = emptyList(),
        val isBookmarkEnabled: Boolean = FeatureFlag.isEnabled(Feature.MEDIA_ACTION_BOOKMARK),
    ) {
        val chooseCount get() = MediaNotificationControls.maxVisibleOptions(isBookmarkEnabled)
    }

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                settings.mediaControlItems.flow,
                settings.customMediaActionsVisibility.flow,
                settings.nextPreviousTrackSkipButtons.flow,
                FeatureFlag.isEnabledFlow(Feature.MEDIA_ACTION_BOOKMARK),
            ) { items, visibility, skipButtons, isBookmarkEnabled ->
                State(
                    customActionsVisibility = visibility,
                    nextPreviousTrackSkipButtons = skipButtons,
                    actions = items
                        .filter { isBookmarkEnabled || it != MediaNotificationControls.Bookmark }
                        .map {
                            MenuAction(
                                key = it.key,
                                name = it.controlName,
                                icon = it.iconRes,
                                showPlusBadge = it == MediaNotificationControls.Bookmark,
                            )
                        },
                    isBookmarkEnabled = isBookmarkEnabled,
                )
            }
                .catch { e -> Timber.e(e, "Error reading settings") }
                .collect { mutableState.value = it }
        }
    }

    fun setShowCustomActionsChanged(visibility: Boolean) {
        settings.customMediaActionsVisibility.set(visibility, updateModifiedAt = true)
    }

    fun setNextPreviousTrackSkipButtonsChanged(enabled: Boolean) {
        settings.nextPreviousTrackSkipButtons.set(enabled, updateModifiedAt = true)
    }

    fun onActionsOrderChanged(menuActions: List<MenuAction>) {
        val mediaNotificationControls = menuActions.mapNotNull { MediaNotificationControls.itemForId(it.key) }
        settings.mediaControlItems.set(mediaNotificationControls, updateModifiedAt = true)
    }
}
