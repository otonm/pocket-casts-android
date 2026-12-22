package au.com.shiftyjelly.pocketcasts.settings.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import au.com.shiftyjelly.pocketcasts.coroutines.di.ApplicationScope
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationHelper
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationScheduler
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import au.com.shiftyjelly.pocketcasts.settings.notifications.data.NotificationsPreferenceRepository
import au.com.shiftyjelly.pocketcasts.settings.notifications.model.NotificationPreferenceCategory
import au.com.shiftyjelly.pocketcasts.settings.notifications.model.NotificationPreferenceType
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
internal class NotificationsSettingsViewModel @Inject constructor(
    private val preferenceRepository: NotificationsPreferenceRepository,
    private val podcastManager: PodcastManager,
    private val notificationHelper: NotificationHelper,
    private val notificationScheduler: NotificationScheduler,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val _state = MutableStateFlow(
        State(
            areSystemNotificationsEnabled = notificationHelper.hasNotificationsPermission(),
            categories = emptyList(),
        ),
    )
    val state: StateFlow<State> = _state

    init {
        loadPreferences()
    }

    internal fun loadPreferences() = viewModelScope.launch {
        _state.update { it.copy(categories = preferenceRepository.getPreferenceCategories()) }
    }

    internal fun onPreferenceChanged(preference: NotificationPreferenceType) {
        viewModelScope.launch {
            when (preference) {
                is NotificationPreferenceType.NotifyMeOnNewEpisodes -> {
                    preferenceRepository.setPreference(preference)
                }

                is NotificationPreferenceType.HidePlaybackNotificationOnPause -> {
                    preferenceRepository.setPreference(preference)
                }

                is NotificationPreferenceType.PlayOverNotifications -> {
                    preferenceRepository.setPreference(preference)
                }

                is NotificationPreferenceType.NotificationVibration -> {
                    preferenceRepository.setPreference(preference)
                }

                is NotificationPreferenceType.AdvancedSettings -> Unit

                is NotificationPreferenceType.NotificationActions -> {
                    val previousValue = state.value.categories
                        .flatMap { it.preferences }
                        .find { it is NotificationPreferenceType.NotificationActions }
                    if ((previousValue as? NotificationPreferenceType.NotificationActions)?.value != preference.value) {
                        preferenceRepository.setPreference(preference)
                    }
                }

                is NotificationPreferenceType.NotificationSoundPreference -> {
                    preferenceRepository.setPreference(preference)
                }

                is NotificationPreferenceType.EnableDailyReminders -> {
                    preferenceRepository.setPreference(preference)
                    if (preference.isEnabled) {
                        notificationScheduler.setupOnboardingNotifications()
                        notificationScheduler.setupReEngagementNotification()
                    } else {
                        notificationScheduler.cancelScheduledOnboardingNotifications()
                        notificationScheduler.cancelScheduledReEngagementNotifications()
                    }
                }

                is NotificationPreferenceType.DailyReminderSettings -> Unit

                is NotificationPreferenceType.EnableRecommendations -> {
                    preferenceRepository.setPreference(preference)
                    if (preference.isEnabled) {
                        notificationScheduler.setupTrendingAndRecommendationsNotifications()
                    } else {
                        notificationScheduler.cancelScheduledTrendingAndRecommendationsNotifications()
                    }
                }

                is NotificationPreferenceType.RecommendationSettings -> Unit

                is NotificationPreferenceType.EnableNewFeaturesAndTips -> {
                    preferenceRepository.setPreference(preference)
                    if (preference.isEnabled) {
                        notificationScheduler.setupNewFeaturesAndTipsNotifications()
                    } else {
                        notificationScheduler.cancelScheduledNewFeaturesAndTipsNotifications()
                    }
                }

                is NotificationPreferenceType.NewFeaturesAndTipsSettings -> Unit

                is NotificationPreferenceType.EnableOffers -> {
                    preferenceRepository.setPreference(preference)
                    if (preference.isEnabled) {
                        notificationScheduler.setupOffersNotifications()
                    } else {
                        notificationScheduler.cancelScheduledOffersNotifications()
                    }
                }

                is NotificationPreferenceType.OffersSettings -> Unit

                is NotificationPreferenceType.NotifyOnThesePodcasts -> Unit
            }
            loadPreferences()
        }
    }

    internal fun checkNotificationPermission() {
        _state.update {
            it.copy(areSystemNotificationsEnabled = notificationHelper.hasNotificationsPermission())
        }
    }

    internal fun onSelectedPodcastsChanged(newSelection: List<String>) {
        // Persist outside of viewModelScope so leaving the screen can't cancel a half-applied selection
        val updateJob = applicationScope.launch {
            podcastManager.updateShowNotificationsForSubscribed(newSelection)
        }
        viewModelScope.launch {
            updateJob.join()
            loadPreferences()
        }
    }

    internal suspend fun getSelectedPodcastIds(): List<String> {
        return podcastManager.findSubscribedNoOrder().filter { it.isShowNotifications }.map { it.uuid }
    }

    internal data class State(
        val areSystemNotificationsEnabled: Boolean,
        val categories: List<NotificationPreferenceCategory>,
    )
}
