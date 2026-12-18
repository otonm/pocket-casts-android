package au.com.shiftyjelly.pocketcasts.settings.update

import androidx.lifecycle.ViewModel
import au.com.shiftyjelly.pocketcasts.selfupdate.SelfUpdatePreferences
import au.com.shiftyjelly.pocketcasts.selfupdate.UpdateCheckInterval
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class UpdateSettingsViewModel @Inject constructor(
    private val preferences: SelfUpdatePreferences,
) : ViewModel() {

    private val mutableState = MutableStateFlow(initState())
    val state: StateFlow<State> = mutableState

    private fun initState() = State(
        interval = preferences.getInterval(),
        notifyEnabled = preferences.isNotifyEnabled(),
        onIntervalChange = {
            preferences.setInterval(it)
            updateIntervalState()
        },
        onNotifyChange = {
            preferences.setNotifyEnabled(it)
            updateNotifyState()
        },
    )

    private fun updateIntervalState() {
        mutableState.value = mutableState.value.copy(interval = preferences.getInterval())
    }

    private fun updateNotifyState() {
        mutableState.value = mutableState.value.copy(notifyEnabled = preferences.isNotifyEnabled())
    }

    data class State(
        val interval: UpdateCheckInterval,
        val notifyEnabled: Boolean,
        val onIntervalChange: (UpdateCheckInterval) -> Unit,
        val onNotifyChange: (Boolean) -> Unit,
    )
}
