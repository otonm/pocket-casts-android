package au.com.shiftyjelly.pocketcasts.selfupdate

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import au.com.shiftyjelly.pocketcasts.localization.R as LR
import au.com.shiftyjelly.pocketcasts.selfupdate.R as SR

/**
 * Posts the "update available" notification for the silent launch check.
 * Self-contained: creates its own channel (house channels hardcode English
 * names too) and only notifies once per version, so an ignored update does
 * not nag daily.
 */
class UpdateNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: SelfUpdatePreferences,
) {

    fun showUpdateAvailable(info: UpdateInfo) {
        if (!preferences.isNotifyEnabled()) {
            return
        }
        val sharedPreferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        if (sharedPreferences.getString(KEY_NOTIFIED_VERSION, null) == info.versionName) {
            return
        }
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "App updates", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(SR.drawable.ic_update_available)
            .setContentTitle(context.getString(LR.string.settings_about_update_available))
            .setContentText(context.getString(LR.string.update_notification_message, info.versionName))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        sharedPreferences.edit().putString(KEY_NOTIFIED_VERSION, info.versionName).apply()
    }

    fun showUpstreamUpdateAvailable(version: String) {
        if (!preferences.isNotifyEnabled()) {
            return
        }
        val sharedPreferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        if (sharedPreferences.getString(KEY_NOTIFIED_UPSTREAM_VERSION, null) == version) {
            return
        }
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "App updates", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(SR.drawable.ic_update_available)
            .setContentTitle(context.getString(LR.string.settings_upstream_update_available))
            .setContentText(context.getString(LR.string.update_upstream_notification_message, version))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(UPSTREAM_NOTIFICATION_ID, notification)
        sharedPreferences.edit().putString(KEY_NOTIFIED_UPSTREAM_VERSION, version).apply()
    }

    private companion object {
        const val CHANNEL_ID = "selfUpdate"
        const val NOTIFICATION_ID = 87654321
        const val UPSTREAM_NOTIFICATION_ID = 87654322
        const val PREFERENCES_NAME = "selfupdate"
        const val KEY_NOTIFIED_VERSION = "notified_version"
        const val KEY_NOTIFIED_UPSTREAM_VERSION = "notified_upstream_version"
    }
}
