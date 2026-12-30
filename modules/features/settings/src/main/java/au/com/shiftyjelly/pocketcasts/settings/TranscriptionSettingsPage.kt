package au.com.shiftyjelly.pocketcasts.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.Button
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import au.com.shiftyjelly.pocketcasts.compose.AppThemeWithBackground
import au.com.shiftyjelly.pocketcasts.compose.bars.ThemedTopAppBar
import au.com.shiftyjelly.pocketcasts.compose.components.SettingRow
import au.com.shiftyjelly.pocketcasts.compose.components.SettingRowToggle
import au.com.shiftyjelly.pocketcasts.compose.preview.ThemePreviewParameterProvider
import au.com.shiftyjelly.pocketcasts.compose.theme
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelDownloadState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelModelState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionJobState
import au.com.shiftyjelly.pocketcasts.settings.viewmodel.TranscriptionSettingsViewModel.JobUi
import au.com.shiftyjelly.pocketcasts.settings.viewmodel.TranscriptionSettingsViewModel.UiState
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import au.com.shiftyjelly.pocketcasts.utils.Util
import java.util.UUID
import au.com.shiftyjelly.pocketcasts.images.R as IR
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@Composable
internal fun TranscriptionSettingsPage(
    uiState: UiState,
    onDownloadModel: () -> Unit,
    onCancelModelDownload: () -> Unit,
    onDeleteModel: () -> Unit,
    onAutoTranscribeChange: (Boolean) -> Unit,
    onOnlyWhenChargingChange: (Boolean) -> Unit,
    onCancelJob: (String) -> Unit,
    onDismissJob: (UUID) -> Unit,
    onBackPress: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        ThemedTopAppBar(
            title = stringResource(LR.string.settings_title_transcription),
            bottomShadow = true,
            onNavigationClick = onBackPress,
        )
        LazyColumn(
            contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset + 8.dp),
            modifier = Modifier
                .weight(1f)
                .background(MaterialTheme.theme.colors.primaryUi02),
        ) {
            item {
                ModelRow(
                    uiState = uiState,
                    onDownloadModel = onDownloadModel,
                    onCancelModelDownload = onCancelModelDownload,
                    onDeleteModel = onDeleteModel,
                )
            }
            item {
                AutomaticRows(
                    uiState = uiState,
                    onAutoTranscribeChange = onAutoTranscribeChange,
                    onOnlyWhenChargingChange = onOnlyWhenChargingChange,
                )
            }
            item {
                Text(
                    text = stringResource(LR.string.transcription_jobs_title),
                    style = MaterialTheme.typography.subtitle2,
                    color = MaterialTheme.theme.colors.primaryText02,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                )
            }
            if (uiState.jobs.isEmpty()) {
                item {
                    Text(
                        text = stringResource(LR.string.transcription_jobs_empty),
                        style = MaterialTheme.typography.body2,
                        color = MaterialTheme.theme.colors.primaryText02,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            } else {
                items(
                    items = uiState.jobs,
                    key = { it.id.toString() },
                ) { job ->
                    JobRow(
                        job = job,
                        onCancelJob = onCancelJob,
                        onDismissJob = onDismissJob,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelRow(
    uiState: UiState,
    onDownloadModel: () -> Unit,
    onCancelModelDownload: () -> Unit,
    onDeleteModel: () -> Unit,
) {
    // A stale failure must not be shown once the model is ready.
    val downloadState = uiState.modelDownloadState.takeUnless {
        it is ModelDownloadState.Failed && uiState.modelState == ModelModelState.READY
    } ?: ModelDownloadState.Idle
    // While a download is queued or running, Cancel (or nothing, for a transcription
    // job's download) takes the Download button's place.
    val isDownloadActive = downloadState is ModelDownloadState.Downloading ||
        downloadState is ModelDownloadState.WaitingForNetwork
    val showDownload = (
        uiState.modelState == ModelModelState.NOT_DOWNLOADED ||
            uiState.modelState == ModelModelState.INVALID ||
            downloadState is ModelDownloadState.Failed
        ) && !isDownloadActive
    val showDelete = uiState.modelState == ModelModelState.READY || uiState.modelState == ModelModelState.INVALID
    val showCancel = downloadState is ModelDownloadState.WaitingForNetwork ||
        (downloadState is ModelDownloadState.Downloading && downloadState.isCancellable)
    SettingRow(
        primaryText = stringResource(LR.string.transcription_model_title),
        secondaryText = modelStateText(uiState, downloadState),
        icon = painterResource(IR.drawable.ic_transcript_24),
        additionalContent = {
            if (showDownload || showDelete || showCancel || downloadState is ModelDownloadState.Downloading) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    if (downloadState is ModelDownloadState.Downloading) {
                        downloadState.percent?.let { percent ->
                            LinearProgressIndicator(
                                progress = percent / 100f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 16.dp),
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = if (downloadState is ModelDownloadState.Downloading) 8.dp else 0.dp),
                    ) {
                        if (showCancel) {
                            OutlinedButton(onClick = onCancelModelDownload) {
                                Text(text = stringResource(LR.string.cancel))
                            }
                        } else if (showDownload) {
                            Button(
                                onClick = onDownloadModel,
                                enabled = uiState.isDownloadEnabled,
                            ) {
                                Text(text = stringResource(LR.string.transcription_download_model))
                            }
                        }
                        if (showDelete) {
                            OutlinedButton(
                                onClick = onDeleteModel,
                                enabled = uiState.isDeleteEnabled,
                            ) {
                                Text(text = stringResource(LR.string.transcription_delete_model))
                            }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun AutomaticRows(
    uiState: UiState,
    onAutoTranscribeChange: (Boolean) -> Unit,
    onOnlyWhenChargingChange: (Boolean) -> Unit,
) {
    val needsModel = uiState.modelState == ModelModelState.NOT_DOWNLOADED || uiState.modelState == ModelModelState.INVALID
    Column {
        SettingRow(
            primaryText = stringResource(LR.string.settings_auto_transcribe_downloads),
            secondaryText = stringResource(
                if (uiState.isAutoTranscribeEnabled && needsModel) {
                    LR.string.transcription_auto_needs_model
                } else {
                    LR.string.settings_auto_transcribe_downloads_description
                },
            ),
            toggle = SettingRowToggle.Switch(
                checked = uiState.isAutoTranscribeEnabled,
            ),
            modifier = Modifier.toggleable(
                value = uiState.isAutoTranscribeEnabled,
                role = Role.Switch,
                onValueChange = onAutoTranscribeChange,
            ),
        )
        SettingRow(
            primaryText = stringResource(LR.string.transcription_only_when_charging),
            secondaryText = stringResource(LR.string.transcription_only_when_charging_description),
            enabled = uiState.isAutoTranscribeEnabled,
            toggle = SettingRowToggle.Switch(
                checked = uiState.isOnlyWhenChargingEnabled,
                enabled = uiState.isAutoTranscribeEnabled,
            ),
            modifier = Modifier.toggleable(
                value = uiState.isOnlyWhenChargingEnabled,
                enabled = uiState.isAutoTranscribeEnabled,
                role = Role.Switch,
                onValueChange = onOnlyWhenChargingChange,
            ),
        )
    }
}

@Composable
private fun modelStateText(uiState: UiState, downloadState: ModelDownloadState): String {
    if (downloadState is ModelDownloadState.Downloading) {
        val percent = downloadState.percent
        return if (percent != null) {
            stringResource(LR.string.transcript_generating_model, percent)
        } else {
            stringResource(LR.string.notification_model_download_title)
        }
    }
    if (downloadState is ModelDownloadState.WaitingForNetwork) {
        return stringResource(LR.string.transcription_model_waiting_network)
    }
    if (downloadState is ModelDownloadState.Failed) {
        return downloadState.message ?: stringResource(LR.string.transcription_model_download_failed)
    }
    return when (uiState.modelState) {
        null -> stringResource(LR.string.transcription_model_checking)

        ModelModelState.NOT_DOWNLOADED -> stringResource(LR.string.transcription_model_not_downloaded)

        ModelModelState.INVALID -> stringResource(LR.string.transcription_model_invalid)

        ModelModelState.READY ->
            if (uiState.isVerifyingModel) {
                stringResource(LR.string.transcription_model_checking)
            } else {
                stringResource(
                    LR.string.transcription_model_ready,
                    Util.formattedBytes(uiState.modelSizeBytes, LocalContext.current),
                )
            }
    }
}

@Composable
private fun JobRow(
    job: JobUi,
    onCancelJob: (String) -> Unit,
    onDismissJob: (UUID) -> Unit,
) {
    SettingRow(
        primaryText = job.title,
        secondaryText = jobStateText(job),
        indent = false,
        additionalContent = {
            Row(modifier = Modifier.padding(top = 8.dp)) {
                if (job.state == TranscriptionJobState.FAILED) {
                    TextButton(onClick = { onDismissJob(job.id) }) {
                        Text(text = stringResource(LR.string.transcription_dismiss))
                    }
                } else {
                    OutlinedButton(onClick = { onCancelJob(job.episodeUuid) }) {
                        Text(text = stringResource(LR.string.transcription_stop))
                    }
                }
            }
        },
    )
}

@Composable
private fun jobStateText(job: JobUi): String {
    val base = when (job.state) {
        TranscriptionJobState.QUEUED -> stringResource(LR.string.transcription_job_queued)

        TranscriptionJobState.WAITING_FOR_CHARGING -> stringResource(LR.string.transcription_job_waiting_charging)

        TranscriptionJobState.WAITING_FOR_DOWNLOAD -> stringResource(LR.string.transcription_job_waiting_download)

        TranscriptionJobState.DOWNLOADING_MODEL ->
            stringResource(LR.string.transcript_generating_model, job.progressPercent.coerceAtLeast(0))

        TranscriptionJobState.PREPARING ->
            stringResource(LR.string.transcription_job_preparing_percent, job.progressPercent.coerceAtLeast(0))

        TranscriptionJobState.TRANSCRIBING ->
            if (job.progressPercent >= 0) {
                stringResource(LR.string.transcription_job_transcribing_percent, job.progressPercent)
            } else {
                stringResource(LR.string.transcript_generating)
            }

        TranscriptionJobState.FAILED ->
            job.errorMessage?.let { "${stringResource(LR.string.transcript_generate_failed)}: $it" }
                ?: stringResource(LR.string.transcript_generate_failed)

        TranscriptionJobState.SUCCEEDED,
        TranscriptionJobState.CANCELLED,
        -> ""
    }
    val eta = job.remainingMs?.let { remaining ->
        val minutes = remaining / 60_000
        if (minutes >= 1) stringResource(LR.string.transcription_time_left, minutes) else null
    }
    return if (eta != null) "$base · $eta" else base
}

@Preview
@Composable
private fun TranscriptionSettingsPagePreview(
    @PreviewParameter(ThemePreviewParameterProvider::class) themeType: Theme.ThemeType,
) {
    AppThemeWithBackground(themeType) {
        TranscriptionSettingsPage(
            uiState = UiState(
                modelState = ModelModelState.READY,
                modelSizeBytes = 147_951_465L,
                jobs = listOf(
                    JobUi(
                        id = UUID.randomUUID(),
                        episodeUuid = "ep-1",
                        title = "Episode One",
                        state = TranscriptionJobState.TRANSCRIBING,
                        progressPercent = 42,
                        remainingMs = 120_000,
                        errorMessage = null,
                    ),
                    JobUi(
                        id = UUID.randomUUID(),
                        episodeUuid = "ep-2",
                        title = "Episode Two",
                        state = TranscriptionJobState.FAILED,
                        progressPercent = -1,
                        remainingMs = null,
                        errorMessage = "Transcription worker stopped unexpectedly",
                    ),
                ),
            ),
            onDownloadModel = {},
            onCancelModelDownload = {},
            onDeleteModel = {},
            onAutoTranscribeChange = {},
            onOnlyWhenChargingChange = {},
            onCancelJob = {},
            onDismissJob = {},
            onBackPress = {},
            bottomInset = 0.dp,
        )
    }
}
