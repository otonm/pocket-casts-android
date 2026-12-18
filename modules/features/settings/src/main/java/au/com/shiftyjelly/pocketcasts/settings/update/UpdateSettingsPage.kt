package au.com.shiftyjelly.pocketcasts.settings.update

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import au.com.shiftyjelly.pocketcasts.compose.bars.ThemedTopAppBar
import au.com.shiftyjelly.pocketcasts.compose.components.SettingRadioDialogRow
import au.com.shiftyjelly.pocketcasts.compose.components.SettingRow
import au.com.shiftyjelly.pocketcasts.compose.components.SettingRowToggle
import au.com.shiftyjelly.pocketcasts.compose.components.SettingSection
import au.com.shiftyjelly.pocketcasts.compose.theme
import au.com.shiftyjelly.pocketcasts.selfupdate.SelfUpdateManager
import au.com.shiftyjelly.pocketcasts.selfupdate.UpdateCheckInterval
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@Composable
fun UpdateSettingsPage(
    viewModel: UpdateSettingsViewModel,
    selfUpdateManager: SelfUpdateManager,
    onBackPress: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val state: UpdateSettingsViewModel.State by viewModel.state.collectAsState()
    Column(
        modifier = modifier,
    ) {
        ThemedTopAppBar(
            title = stringResource(LR.string.settings_title_update),
            bottomShadow = true,
            onNavigationClick = { onBackPress() },
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = bottomInset),
            modifier = Modifier
                .background(MaterialTheme.theme.colors.primaryUi02)
                .fillMaxHeight(),
        ) {
            item {
                CheckForUpdatesButton(selfUpdateManager = selfUpdateManager)
            }
            item {
                SettingSection(indent = false) {
                    IntervalRow(state = state)
                    NotifyRow(state = state)
                }
            }
        }
    }
}

@Composable
private fun IntervalRow(
    state: UpdateSettingsViewModel.State,
    modifier: Modifier = Modifier,
) {
    val intervalLabels = UpdateCheckInterval.entries.associateWith { stringResource(it.labelRes()) }
    SettingRadioDialogRow(
        primaryText = stringResource(LR.string.settings_update_interval),
        secondaryText = intervalLabels.getValue(state.interval),
        options = UpdateCheckInterval.entries,
        savedOption = state.interval,
        optionToLocalisedString = { intervalLabels.getValue(it) },
        onSave = state.onIntervalChange,
        modifier = modifier,
        indent = false,
    )
}

@Composable
private fun NotifyRow(
    state: UpdateSettingsViewModel.State,
    modifier: Modifier = Modifier,
) {
    SettingRow(
        primaryText = stringResource(LR.string.settings_update_notify),
        toggle = SettingRowToggle.Switch(state.notifyEnabled),
        indent = false,
        modifier = modifier.toggleable(
            value = state.notifyEnabled,
            role = Role.Switch,
            onValueChange = state.onNotifyChange,
        ),
    )
}

@StringRes
private fun UpdateCheckInterval.labelRes(): Int = when (this) {
    UpdateCheckInterval.DAILY -> LR.string.settings_update_interval_daily
    UpdateCheckInterval.WEEKLY -> LR.string.settings_update_interval_weekly
    UpdateCheckInterval.MONTHLY -> LR.string.settings_update_interval_monthly
    UpdateCheckInterval.NEVER -> LR.string.settings_update_interval_never
}
