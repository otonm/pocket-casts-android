package au.com.shiftyjelly.pocketcasts.profile.cloud

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.coroutines.flow.combine
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.user.UserManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.reactive.asFlow

@HiltViewModel
class CloudSettingsViewModel @Inject constructor(
    private val settings: Settings,
    private val userManager: UserManager,
) : ViewModel() {

    private val isUpgradeBannerDismissed = MutableStateFlow(settings.getUpgradeClosedCloudSettings())

    val uiState: StateFlow<UiState> = combine(
        settings.cloudAddToUpNext.flow,
        settings.deleteLocalFileAfterPlaying.flow,
        settings.deleteCloudFileAfterPlaying.flow,
        settings.cloudAutoUpload.flow,
        settings.cloudAutoDownload.flow,
        settings.cloudDownloadOnlyOnWifi.flow,
        userManager.getSignInState().asFlow(),
        isUpgradeBannerDismissed,
        transform = { addToUpNext, deleteLocal, deleteCloud, autoUpload, autoDownload, onlyOnWifi, signInState, bannerDismissed ->
            val isSignedInAsPlusOrPatron = signInState.isSignedInAsPlusOrPatron
            UiState(
                cloudAddToUpNext = addToUpNext,
                deleteLocalFileAfterPlaying = deleteLocal,
                deleteCloudFileAfterPlaying = deleteCloud,
                cloudAutoUpload = autoUpload,
                cloudAutoDownload = autoDownload,
                cloudDownloadOnlyOnWifi = onlyOnWifi,
                isSignedInAsPlusOrPatron = isSignedInAsPlusOrPatron,
                isUpgradeBannerVisible = !isSignedInAsPlusOrPatron && !bannerDismissed,
            )
        },
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UiState(
            cloudAddToUpNext = settings.cloudAddToUpNext.value,
            deleteLocalFileAfterPlaying = settings.deleteLocalFileAfterPlaying.value,
            deleteCloudFileAfterPlaying = settings.deleteCloudFileAfterPlaying.value,
            cloudAutoUpload = settings.cloudAutoUpload.value,
            cloudAutoDownload = settings.cloudAutoDownload.value,
            cloudDownloadOnlyOnWifi = settings.cloudDownloadOnlyOnWifi.value,
        ),
    )

    fun setAddToUpNext(enabled: Boolean) {
        settings.cloudAddToUpNext.set(enabled, updateModifiedAt = true)
    }

    fun setDeleteLocalFileAfterPlaying(enabled: Boolean) {
        settings.deleteLocalFileAfterPlaying.set(enabled, updateModifiedAt = true)
    }

    fun setDeleteCloudFileAfterPlaying(enabled: Boolean) {
        settings.deleteCloudFileAfterPlaying.set(enabled, updateModifiedAt = true)
    }

    fun setCloudAutoUpload(enabled: Boolean) {
        settings.cloudAutoUpload.set(enabled, updateModifiedAt = true)
    }

    fun setCloudAutoDownload(enabled: Boolean) {
        settings.cloudAutoDownload.set(enabled, updateModifiedAt = true)
    }

    fun setCloudOnlyWifi(enabled: Boolean) {
        settings.cloudDownloadOnlyOnWifi.set(enabled, updateModifiedAt = true)
    }

    fun onUpgradeBannerDismissed() {
        settings.setUpgradeClosedCloudSettings(true)
        isUpgradeBannerDismissed.value = true
    }

    data class UiState(
        val cloudAddToUpNext: Boolean,
        val deleteLocalFileAfterPlaying: Boolean,
        val deleteCloudFileAfterPlaying: Boolean,
        val cloudAutoUpload: Boolean,
        val cloudAutoDownload: Boolean,
        val cloudDownloadOnlyOnWifi: Boolean,
        val isSignedInAsPlusOrPatron: Boolean = false,
        val isUpgradeBannerVisible: Boolean = false,
    )
}
