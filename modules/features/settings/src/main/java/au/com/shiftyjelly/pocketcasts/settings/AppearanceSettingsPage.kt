package au.com.shiftyjelly.pocketcasts.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import au.com.shiftyjelly.pocketcasts.compose.bars.NavigationButton
import au.com.shiftyjelly.pocketcasts.compose.bars.ThemedTopAppBar
import au.com.shiftyjelly.pocketcasts.compose.components.SettingRow
import au.com.shiftyjelly.pocketcasts.compose.components.SettingRowToggle
import au.com.shiftyjelly.pocketcasts.compose.components.SettingSection
import au.com.shiftyjelly.pocketcasts.compose.theme
import au.com.shiftyjelly.pocketcasts.localization.R as LR

internal data class AppearanceSwitches(
    val useSystemTheme: Boolean,
    val showArtworkOnLockScreen: Boolean,
    val useEpisodeArtwork: Boolean,
    val useDarkUpNext: Boolean,
    val useDynamicColorsForWidget: Boolean,
)

internal interface AppearanceListener {
    fun onNavigationClick()
    fun onUseSystemThemeChange(checked: Boolean)
    fun onShowArtworkOnLockScreenChange(checked: Boolean)
    fun onUseEpisodeArtworkChange(checked: Boolean)
    fun onUseDarkUpNextChange(checked: Boolean)
    fun onUseDynamicColorsForWidgetChange(checked: Boolean)
    fun onEpisodeArtworkConfigurationClick()
    fun onRefreshArtworkClick()
}

@Composable
internal fun AppearanceSettingsPage(
    switches: AppearanceSwitches,
    showWidgetSection: Boolean,
    bottomInset: Dp,
    listener: AppearanceListener,
    themePicker: @Composable () -> Unit,
    appIconPicker: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    toolbarModifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.theme.colors
    Column(modifier = modifier.fillMaxSize()) {
        ThemedTopAppBar(
            title = stringResource(LR.string.settings_title_appearance),
            navigationButton = NavigationButton.Back,
            onNavigationClick = listener::onNavigationClick,
            iconColor = colors.secondaryIcon01,
            textColor = colors.secondaryText01,
            backgroundColor = colors.secondaryUi01,
            modifier = toolbarModifier,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(colors.primaryUi04)
                .verticalScroll(rememberScrollState())
                .padding(bottom = bottomInset),
        ) {
            SettingSection(heading = stringResource(LR.string.settings_theme)) {
                themePicker()
                SwitchRow(
                    title = stringResource(LR.string.settings_use_android_light_dark_mode),
                    checked = switches.useSystemTheme,
                    onCheckedChange = listener::onUseSystemThemeChange,
                )
            }
            SettingSection(heading = stringResource(LR.string.settings_app_icon)) {
                appIconPicker()
            }
            SettingSection(heading = stringResource(LR.string.settings_podcast_artwork)) {
                SwitchRow(
                    title = stringResource(LR.string.settings_show_artwork),
                    details = stringResource(LR.string.settings_show_artwork_details),
                    checked = switches.showArtworkOnLockScreen,
                    onCheckedChange = listener::onShowArtworkOnLockScreenChange,
                )
                SwitchRow(
                    title = stringResource(LR.string.settings_use_episode_artwork),
                    details = stringResource(LR.string.settings_use_episode_artwork_details),
                    checked = switches.useEpisodeArtwork,
                    onCheckedChange = listener::onUseEpisodeArtworkChange,
                )
                SettingRow(
                    primaryText = stringResource(LR.string.settings_use_episode_artwork_advanced),
                    modifier = Modifier.clickable(onClick = listener::onEpisodeArtworkConfigurationClick),
                )
                SettingRow(
                    primaryText = stringResource(LR.string.settings_refresh_all_podcast_artwork),
                    modifier = Modifier.clickable(onClick = listener::onRefreshArtworkClick),
                )
            }
            SettingSection(heading = stringResource(LR.string.up_next)) {
                SwitchRow(
                    title = stringResource(LR.string.settings_use_dark_up_next),
                    details = stringResource(LR.string.settings_use_dark_up_next_details),
                    checked = switches.useDarkUpNext,
                    onCheckedChange = listener::onUseDarkUpNextChange,
                )
            }
            if (showWidgetSection) {
                SettingSection(heading = stringResource(LR.string.widget)) {
                    SwitchRow(
                        title = stringResource(LR.string.settings_use_dynamic_colors_widget),
                        details = stringResource(LR.string.settings_use_dynamic_colors_widget_details),
                        checked = switches.useDynamicColorsForWidget,
                        onCheckedChange = listener::onUseDynamicColorsForWidgetChange,
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    details: String? = null,
) {
    SettingRow(
        primaryText = title,
        secondaryText = details,
        toggle = SettingRowToggle.Switch(checked = checked),
        modifier = Modifier.toggleable(
            value = checked,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        ),
    )
}
