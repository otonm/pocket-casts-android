package au.com.shiftyjelly.pocketcasts.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Button
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import au.com.shiftyjelly.pocketcasts.compose.bars.NavigationButton
import au.com.shiftyjelly.pocketcasts.compose.bars.ThemedTopAppBar
import au.com.shiftyjelly.pocketcasts.compose.components.SettingRow
import au.com.shiftyjelly.pocketcasts.compose.theme
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelModelState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.TranscriptionJobState
import au.com.shiftyjelly.pocketcasts.settings.viewmodel.TranscriptionSettingsViewModel.JobUi
import au.com.shiftyjelly.pocketcasts.settings.viewmodel.TranscriptionSettingsViewModel.UiState
import java.util.Locale
import au.com.shiftyjelly.pocketcasts.images.R as IR
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@Composable
internal fun TranscriptionSettingsPage(
    uiState: UiState,
    onDownloadModel: () -> Unit,
    onDeleteModel: () -> Unit,
    onCancelJob: (String) -> Unit,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        ThemedTopAppBar(
            title = stringResource(LR.string.settings_title_transcription),
            navigationButton = NavigationButton.Back,
            onNavigationClick = onBackPress,
            style = ThemedTopAppBar.Style.Solid,
            windowInsets = WindowInsets.statusBars,
        )
        LazyColumn(
            contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
            modifier = Modifier
                .weight(1f)
                .background(MaterialTheme.theme.colors.primaryUi02),
        ) {
            item {
                ModelRow(
                    uiState = uiState,
                    onDownloadModel = onDownloadModel,
                    onDeleteModel = onDeleteModel,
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
                    key = { it.episodeUuid },
                ) { job ->
                    JobRow(job = job, onCancelJob = onCancelJob)
                }
            }
        }
    }
}

@Composable
private fun ModelRow(
    uiState: UiState,
    onDownloadModel: () -> Unit,
    onDeleteModel: () -> Unit,
) {
    val showDownload = uiState.modelState == ModelModelState.NOT_DOWNLOADED || uiState.modelState == ModelModelState.INVALID
    val showDelete = uiState.modelState == ModelModelState.READY || uiState.modelState == ModelModelState.INVALID
    SettingRow(
        primaryText = stringResource(LR.string.transcription_model_title),
        secondaryText = modelStateText(uiState),
        icon = painterResource(IR.drawable.ic_transcript_24),
        additionalContent = {
            if (showDownload || showDelete) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    if (showDownload) {
                        Button(
                            onClick = onDownloadModel,
                            enabled = uiState.modelDownloadProgress == null,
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
        },
    )
}

@Composable
private fun modelStateText(uiState: UiState): String {
    uiState.modelDownloadProgress?.let { percent ->
        return stringResource(LR.string.transcript_generating_model, percent)
    }
    return when (uiState.modelState) {
        null -> stringResource(LR.string.transcription_model_checking)

        ModelModelState.NOT_DOWNLOADED -> stringResource(LR.string.transcription_model_not_downloaded)

        ModelModelState.INVALID -> stringResource(LR.string.transcription_model_invalid)

        ModelModelState.READY ->
            if (uiState.isVerifyingModel) {
                stringResource(LR.string.transcription_model_checking)
            } else {
                stringResource(LR.string.transcription_model_ready, formatSize(uiState.modelSizeBytes))
            }
    }
}

@Composable
private fun JobRow(job: JobUi, onCancelJob: (String) -> Unit) {
    SettingRow(
        primaryText = job.title,
        secondaryText = jobStateText(job),
        indent = false,
        additionalContent = {
            Row(modifier = Modifier.padding(top = 8.dp)) {
                if (job.state == TranscriptionJobState.FAILED) {
                    TextButton(onClick = { onCancelJob(job.episodeUuid) }) {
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

        TranscriptionJobState.WAITING_FOR_CONSTRAINTS -> stringResource(LR.string.transcription_job_waiting)

        TranscriptionJobState.DOWNLOADING_MODEL ->
            stringResource(LR.string.transcript_generating_model, job.progressPercent.coerceAtLeast(0))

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

private fun formatSize(bytes: Long): String = String.format(Locale.getDefault(), "%.1f MB", bytes / 1_000_000.0)
