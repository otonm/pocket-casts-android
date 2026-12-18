package au.com.shiftyjelly.pocketcasts.settings.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import au.com.shiftyjelly.pocketcasts.compose.components.DialogButtonProperties
import au.com.shiftyjelly.pocketcasts.compose.components.ProgressDialog
import au.com.shiftyjelly.pocketcasts.compose.components.SimpleDialog
import au.com.shiftyjelly.pocketcasts.selfupdate.ApkInstaller
import au.com.shiftyjelly.pocketcasts.selfupdate.SelfUpdateManager
import au.com.shiftyjelly.pocketcasts.selfupdate.UpdateInfo
import au.com.shiftyjelly.pocketcasts.selfupdate.UpdateState
import au.com.shiftyjelly.pocketcasts.settings.components.RowTextButton
import java.io.File
import kotlinx.coroutines.launch
import au.com.shiftyjelly.pocketcasts.localization.R as LR

/**
 * "Check for updates" row with its dialogs: check → available → download (with
 * progress) → system installer. All update logic lives in [SelfUpdateManager];
 * this only renders its results.
 */
@Composable
fun CheckForUpdatesButton(selfUpdateManager: SelfUpdateManager) {
    val scope = rememberCoroutineScope()
    val updateErrorTitle = stringResource(LR.string.settings_about_update_error)
    val downloadFailedTitle = stringResource(LR.string.settings_about_download_failed)
    var uiState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Hidden) }
    // Keeps the downloaded APK so a retry after granting install permission skips the download.
    var downloadedApk by remember { mutableStateOf<Pair<String, File>?>(null) }
    val progress by selfUpdateManager.downloadProgress.collectAsState()

    val startInstall: (UpdateInfo) -> Unit = { update ->
        uiState = UpdateUiState.Downloading(update)
        scope.launch {
            val apk = downloadedApk?.takeIf { it.first == update.versionName && it.second.exists() }?.second
                ?: selfUpdateManager.download(update)?.also { downloadedApk = update.versionName to it }
            if (apk == null) {
                uiState = UpdateUiState.Failed(
                    title = downloadFailedTitle,
                    message = "",
                )
            } else if (selfUpdateManager.install(update, apk) == ApkInstaller.Result.NeedsPermission) {
                selfUpdateManager.openInstallPermissionSettings()
                uiState = UpdateUiState.NeedsPermission(update)
            } else {
                uiState = UpdateUiState.Hidden
            }
        }
    }

    RowTextButton(
        text = stringResource(LR.string.settings_about_check_for_updates),
        onClick = {
            uiState = UpdateUiState.Checking
            scope.launch {
                uiState = when (val state = selfUpdateManager.check()) {
                    UpdateState.UpToDate -> UpdateUiState.UpToDate

                    is UpdateState.Available -> UpdateUiState.Available(state.update)

                    is UpdateState.Error -> UpdateUiState.Failed(
                        title = updateErrorTitle,
                        message = state.message,
                    )
                }
            }
        },
    )

    when (val state = uiState) {
        UpdateUiState.Hidden -> Unit

        UpdateUiState.Checking -> ProgressDialog(
            text = stringResource(LR.string.settings_about_checking_for_updates),
        )

        UpdateUiState.UpToDate -> SimpleDialog(
            title = stringResource(LR.string.settings_about_up_to_date),
            body = "",
            buttonProperties = listOf(
                DialogButtonProperties(
                    text = stringResource(LR.string.ok),
                    onClick = { uiState = UpdateUiState.Hidden },
                ),
            ),
            onDismissRequest = { uiState = UpdateUiState.Hidden },
        )

        is UpdateUiState.Available -> SimpleDialog(
            title = stringResource(LR.string.settings_about_update_available),
            body = stringResource(LR.string.settings_about_update_available_message, state.update.versionName),
            buttonProperties = listOf(
                DialogButtonProperties(
                    text = stringResource(LR.string.cancel),
                    onClick = { uiState = UpdateUiState.Hidden },
                ),
                DialogButtonProperties(
                    text = stringResource(LR.string.settings_about_install),
                    onClick = { startInstall(state.update) },
                ),
            ),
            onDismissRequest = { uiState = UpdateUiState.Hidden },
        )

        is UpdateUiState.NeedsPermission -> SimpleDialog(
            title = stringResource(LR.string.settings_update_permission_required),
            body = stringResource(LR.string.settings_update_permission_message),
            buttonProperties = listOf(
                DialogButtonProperties(
                    text = stringResource(LR.string.cancel),
                    onClick = { uiState = UpdateUiState.Hidden },
                ),
                DialogButtonProperties(
                    text = stringResource(LR.string.settings_about_install),
                    onClick = { startInstall(state.update) },
                ),
            ),
            onDismissRequest = { uiState = UpdateUiState.Hidden },
        )

        is UpdateUiState.Downloading -> ProgressDialog(
            text = stringResource(LR.string.settings_about_downloading, ((progress ?: 0f) * 100).toInt()),
        )

        is UpdateUiState.Failed -> SimpleDialog(
            title = state.title,
            body = state.message,
            buttonProperties = listOf(
                DialogButtonProperties(
                    text = stringResource(LR.string.ok),
                    onClick = { uiState = UpdateUiState.Hidden },
                ),
            ),
            onDismissRequest = { uiState = UpdateUiState.Hidden },
        )
    }
}

private sealed interface UpdateUiState {
    data object Hidden : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val update: UpdateInfo) : UpdateUiState
    data class NeedsPermission(val update: UpdateInfo) : UpdateUiState
    data class Downloading(val update: UpdateInfo) : UpdateUiState
    data class Failed(val title: String, val message: String) : UpdateUiState
}
