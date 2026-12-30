package au.com.shiftyjelly.pocketcasts.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import au.com.shiftyjelly.pocketcasts.compose.AppThemeWithBackground
import au.com.shiftyjelly.pocketcasts.compose.extensions.contentWithoutConsumedInsets
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.di.NotificationPermissionChecker
import au.com.shiftyjelly.pocketcasts.settings.viewmodel.TranscriptionSettingsViewModel
import au.com.shiftyjelly.pocketcasts.utils.extensions.pxToDp
import au.com.shiftyjelly.pocketcasts.views.fragments.BaseFragment
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class TranscriptionSettingsFragment : BaseFragment() {

    @Inject lateinit var settings: Settings

    private val viewModel by viewModels<TranscriptionSettingsViewModel>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ) = contentWithoutConsumedInsets {
        val bottomInset = settings.bottomInset.collectAsStateWithLifecycle(initialValue = 0)
        AppThemeWithBackground(theme.activeTheme) {
            val uiState by viewModel.uiState.collectAsState()
            TranscriptionSettingsPage(
                uiState = uiState,
                onDownloadModel = {
                    // The download must not wait for the permission answer.
                    viewModel.downloadModel()
                    (activity as? NotificationPermissionChecker)?.checkNotificationPermission {}
                },
                onCancelModelDownload = viewModel::cancelModelDownload,
                onDeleteModel = viewModel::deleteModel,
                onAutoTranscribeChange = viewModel::changeAutoTranscribeDownloads,
                onOnlyWhenChargingChange = viewModel::changeOnlyWhenCharging,
                onCancelJob = viewModel::cancelJob,
                onDismissJob = viewModel::dismissJob,
                onBackPress = {
                    activity?.onBackPressedDispatcher?.onBackPressed()
                },
                bottomInset = bottomInset.value.pxToDp(LocalContext.current).dp,
            )
        }
    }
}
