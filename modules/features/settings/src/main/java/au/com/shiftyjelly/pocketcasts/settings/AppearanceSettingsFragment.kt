package au.com.shiftyjelly.pocketcasts.settings

import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import au.com.shiftyjelly.pocketcasts.compose.AppTheme
import au.com.shiftyjelly.pocketcasts.compose.extensions.contentWithoutConsumedInsets
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.subscription.SubscriptionManager
import au.com.shiftyjelly.pocketcasts.settings.viewmodel.SettingsAppearanceState
import au.com.shiftyjelly.pocketcasts.settings.viewmodel.SettingsAppearanceViewModel
import au.com.shiftyjelly.pocketcasts.ui.helper.AppIcon
import au.com.shiftyjelly.pocketcasts.ui.helper.FragmentHostListener
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import au.com.shiftyjelly.pocketcasts.ui.worker.RefreshArtworkWorker
import au.com.shiftyjelly.pocketcasts.views.fragments.BaseFragment
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@AndroidEntryPoint
class AppearanceSettingsFragment :
    BaseFragment(),
    AppearanceListener {
    companion object {
        fun newInstance(): AppearanceSettingsFragment {
            return AppearanceSettingsFragment()
        }
    }

    @Inject lateinit var settings: Settings

    @Inject lateinit var subscriptionManager: SubscriptionManager

    private val viewModel: SettingsAppearanceViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        useSystemTheme = theme.getUseSystemTheme()
    }
    private var useSystemTheme by mutableStateOf(false)
    private var themes by mutableStateOf(emptyList<Theme.ThemeType>())
    private var selectedTheme by mutableStateOf<Theme.ThemeType?>(null)
    private var appIcons by mutableStateOf(emptyList<AppIcon.AppIconType>())
    private var selectedAppIcon by mutableStateOf<AppIcon.AppIconType?>(null)
    private var themeScrollRequest by mutableIntStateOf(0)
    private var appIconScrollRequest by mutableIntStateOf(0)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = contentWithoutConsumedInsets {
        val bottomInsetPx by settings.bottomInset.collectAsStateWithLifecycle(0)
        val showArtworkOnLockScreen by viewModel.showArtworkOnLockScreen.collectAsStateWithLifecycle()
        val artworkConfiguration by viewModel.artworkConfiguration.collectAsStateWithLifecycle()
        val useDarkUpNext by settings.useDarkUpNextTheme.flow.collectAsStateWithLifecycle()
        val useDynamicColorsForWidget by settings.useDynamicColorsForWidget.flow.collectAsStateWithLifecycle()
        AppTheme(theme.activeTheme) {
            AppearanceSettingsPage(
                switches = AppearanceSwitches(
                    useSystemTheme = useSystemTheme,
                    showArtworkOnLockScreen = showArtworkOnLockScreen,
                    useEpisodeArtwork = artworkConfiguration.useEpisodeArtwork,
                    useDarkUpNext = useDarkUpNext,
                    useDynamicColorsForWidget = useDynamicColorsForWidget,
                ),
                showWidgetSection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                bottomInset = with(LocalDensity.current) { bottomInsetPx.toDp() },
                listener = this,
                themePicker = { ThemePicker() },
                appIconPicker = { AppIconPicker() },
                toolbarModifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(onLongPress = { theme.toggleDarkLightThemeActivity(requireActivity() as AppCompatActivity) })
                },
            )
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel.createAccountState.observe(viewLifecycleOwner) { state ->
            if (state is SettingsAppearanceState.ThemesAndIconsLoaded) {
                themes = state.themeList
                selectedTheme = state.currentThemeType
                appIcons = state.iconList
                selectedAppIcon = state.currentAppIcon
                scrollToCurrentTheme()
                scrollToCurrentAppIcon()
            }
        }

        viewModel.loadThemesAndIcons()
    }

    override fun onNavigationClick() {
        requireActivity().onBackPressedDispatcher.onBackPressed()
    }

    override fun onUseSystemThemeChange(checked: Boolean) {
        useSystemTheme = checked
        viewModel.useAndroidLightDarkMode(checked, activity as? AppCompatActivity)
    }

    override fun onShowArtworkOnLockScreenChange(checked: Boolean) = viewModel.updateShowArtworkOnLockScreen(checked)

    override fun onUseEpisodeArtworkChange(checked: Boolean) = viewModel.updateUseEpisodeArtwork(checked)

    override fun onUseDarkUpNextChange(checked: Boolean) = viewModel.updateUpNextDarkTheme(checked)

    override fun onUseDynamicColorsForWidgetChange(checked: Boolean) = viewModel.updateWidgetForDynamicColors(checked)

    override fun onEpisodeArtworkConfigurationClick() = showEpisodeArtworkConfigurationFragment()

    override fun onRefreshArtworkClick() = refreshArtwork()

    private fun showAppIconUpdatedDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle(LR.string.settings_app_icon_updated)
            .setMessage(LR.string.settings_app_icon_updated_message_v2)
            .setPositiveButton(LR.string.settings_app_icon_ok, null)
            .show()
    }

    private fun scrollToCurrentTheme() {
        themeScrollRequest++
    }

    private fun scrollToCurrentAppIcon() {
        appIconScrollRequest++
    }

    @Composable
    private fun ThemePicker() {
        AppearancePicker(
            options = themes.map { themeType ->
                val isSelected = themeType == selectedTheme
                AppearanceOption(
                    imageResId = themeType.iconResourceId,
                    label = stringResource(themeType.labelId),
                    imageContentDescription = stringResource(LR.string.settings_theme),
                    badgeResId = if (isSelected) R.drawable.ic_circle_tick else null,
                    isSelected = isSelected,
                )
            },
            isTall = true,
            endPadding = 8.dp,
            scrollRequest = themeScrollRequest,
            onClick = { index -> onThemeClick(themes[index]) },
        )
    }

    @Composable
    private fun AppIconPicker() {
        AppearancePicker(
            options = appIcons.map { appIcon ->
                val isSelected = appIcon == selectedAppIcon
                AppearanceOption(
                    imageResId = appIcon.settingsIcon,
                    label = stringResource(appIcon.labelId),
                    imageContentDescription = stringResource(LR.string.settings_app_icon),
                    badgeResId = if (isSelected) R.drawable.ic_circle_tick else null,
                    isSelected = isSelected,
                )
            },
            isTall = false,
            endPadding = 16.dp,
            scrollRequest = appIconScrollRequest,
            onClick = { index -> onAppIconClick(appIcons[index]) },
        )
    }

    private fun onThemeClick(afterThemeType: Theme.ThemeType) {
        selectedTheme = afterThemeType
        (activity as? AppCompatActivity)?.let {
            theme.updateTheme(it, afterThemeType)
            useSystemTheme = theme.getUseSystemTheme() // Update switch if changing the theme updated the setting
            viewModel.onThemeChanged()
        }
    }

    private fun onAppIconClick(afterAppIconType: AppIcon.AppIconType) {
        selectedAppIcon = afterAppIconType
        viewModel.updateGlobalIcon(afterAppIconType)
        showAppIconUpdatedDialog()
    }

    private fun showEpisodeArtworkConfigurationFragment() {
        (activity as? FragmentHostListener)?.addFragment(EpisodeArtworkConfigurationFragment())
    }

    private fun refreshArtwork() {
        val activity = activity ?: return
        AlertDialog.Builder(activity)
            .setTitle(LR.string.settings_refresh_artwork_title)
            .setMessage(LR.string.settings_refresh_artwork_message)
            .setPositiveButton(LR.string.settings_refresh_artwork_ok, null)
            .show()
        RefreshArtworkWorker.start(activity)
    }
}
