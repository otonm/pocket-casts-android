package au.com.shiftyjelly.pocketcasts.selfupdate

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * User-facing update preferences, stored in the module's own SharedPreferences
 * next to the check timestamp and notified-version dedupe key.
 */
@Singleton
class SelfUpdatePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun getInterval(): UpdateCheckInterval = UpdateCheckInterval.fromName(
        preferences.getString(KEY_INTERVAL, null),
    )

    fun setInterval(interval: UpdateCheckInterval) {
        preferences.edit().putString(KEY_INTERVAL, interval.name).apply()
    }

    fun isNotifyEnabled(): Boolean = preferences.getBoolean(KEY_NOTIFY_ENABLED, true)

    fun setNotifyEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_NOTIFY_ENABLED, enabled).apply()
    }

    private val preferences by lazy { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) }

    private companion object {
        const val PREFERENCES_NAME = "selfupdate"
        const val KEY_INTERVAL = "update_interval"
        const val KEY_NOTIFY_ENABLED = "notify_enabled"
    }
}
