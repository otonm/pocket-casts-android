package au.com.shiftyjelly.pocketcasts.settings.viewmodel

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.toLiveData
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.models.type.SignInState
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationManager
import au.com.shiftyjelly.pocketcasts.repositories.notification.OnboardingNotificationType
import au.com.shiftyjelly.pocketcasts.repositories.podcast.UserEpisodeManager
import au.com.shiftyjelly.pocketcasts.repositories.user.UserManager
import au.com.shiftyjelly.pocketcasts.ui.helper.AppIcon
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsAppearanceViewModel @Inject constructor(
    userManager: UserManager,
    private val settings: Settings,
    val userEpisodeManager: UserEpisodeManager,
    val theme: Theme,
    private val appIcon: AppIcon,
    private val notificationManager: NotificationManager,
) : ViewModel() {

    val signInState: LiveData<SignInState> = userManager.getSignInState().toLiveData()
    val createAccountState = MutableLiveData<SettingsAppearanceState>().apply { value = SettingsAppearanceState.Empty }
    val showArtworkOnLockScreen = settings.showArtworkOnLockScreen.flow
    val artworkConfiguration = settings.artworkConfiguration.flow

    var changeThemeType: Pair<Theme.ThemeType?, Theme.ThemeType?> = Pair(null, null)
    var changeAppIconType: Pair<AppIcon.AppIconType?, AppIcon.AppIconType?> = Pair(null, null)

    fun onThemeChanged() {
        viewModelScope.launch {
            notificationManager.updateUserFeatureInteraction(OnboardingNotificationType.Themes)
        }
    }

    fun loadThemesAndIcons() {
        createAccountState.postValue(SettingsAppearanceState.ThemesAndIconsLoading)

        createAccountState.postValue(
            SettingsAppearanceState.ThemesAndIconsLoaded(
                theme.activeTheme,
                theme.allThemes.toList(),
                appIcon.activeAppIcon,
                appIcon.allAppIconTypes,
            ),
        )
    }

    fun updateGlobalIcon(appIconType: AppIcon.AppIconType) {
        appIcon.activeAppIcon = appIconType
    }

    fun updateUpNextDarkTheme(value: Boolean) {
        settings.useDarkUpNextTheme.set(value, updateModifiedAt = true)
    }

    fun updateWidgetForDynamicColors(value: Boolean) {
        settings.useDynamicColorsForWidget.set(value, updateModifiedAt = true)
    }

    fun updateShowArtworkOnLockScreen(value: Boolean) {
        settings.showArtworkOnLockScreen.set(value, updateModifiedAt = true)
    }

    fun updateUseEpisodeArtwork(value: Boolean) {
        val currentConfiguration = settings.artworkConfiguration.value
        settings.artworkConfiguration.set(currentConfiguration.copy(useEpisodeArtwork = value), updateModifiedAt = true)
    }

    fun updateChangeThemeType(value: Pair<Theme.ThemeType?, Theme.ThemeType?>) {
        changeThemeType = value
    }

    fun updateChangeAppIconType(value: Pair<AppIcon.AppIconType?, AppIcon.AppIconType?>) {
        changeAppIconType = value
    }

    fun useAndroidLightDarkMode(use: Boolean, activity: AppCompatActivity?) {
        theme.setUseSystemTheme(use, activity)
    }
}

sealed class SettingsAppearanceState {
    object Empty : SettingsAppearanceState()
    object ThemesAndIconsLoading : SettingsAppearanceState()
    data class ThemesAndIconsLoaded(
        val currentThemeType: Theme.ThemeType,
        val themeList: List<Theme.ThemeType>,
        val currentAppIcon: AppIcon.AppIconType,
        val iconList: List<AppIcon.AppIconType>,
    ) : SettingsAppearanceState()
}
