package au.com.shiftyjelly.pocketcasts.profile.cloud

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class CloudSettingsViewModel @Inject constructor(
    private val settings: Settings,
) : ViewModel() {

    val uiState: StateFlow<UiState> = combine(
        settings.cloudAddToUpNext.flow,
        settings.deleteLocalFileAfterPlaying.flow,
        ::UiState,
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UiState(
            cloudAddToUpNext = settings.cloudAddToUpNext.value,
            deleteLocalFileAfterPlaying = settings.deleteLocalFileAfterPlaying.value,
        ),
    )

    fun setAddToUpNext(enabled: Boolean) {
        settings.cloudAddToUpNext.set(enabled, updateModifiedAt = true)
    }

    fun setDeleteLocalFileAfterPlaying(enabled: Boolean) {
        settings.deleteLocalFileAfterPlaying.set(enabled, updateModifiedAt = true)
    }

    data class UiState(
        val cloudAddToUpNext: Boolean,
        val deleteLocalFileAfterPlaying: Boolean,
    )
}
