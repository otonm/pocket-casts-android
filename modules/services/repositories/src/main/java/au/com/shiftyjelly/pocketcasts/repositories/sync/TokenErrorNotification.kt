package au.com.shiftyjelly.pocketcasts.repositories.sync

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationOpenReceiverActivity
import au.com.shiftyjelly.pocketcasts.utils.AppPlatform
import au.com.shiftyjelly.pocketcasts.utils.Util
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import au.com.shiftyjelly.pocketcasts.images.R as IR
import au.com.shiftyjelly.pocketcasts.localization.R as LR

open class TokenErrorNotification @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun show(intent: Intent) {
        if (Util.isTv(context)) {
            return
        }

        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            val pendingIntent = if (Util.getAppPlatform(context) == AppPlatform.Phone) {
                PendingIntent.getActivity(context, 0, NotificationOpenReceiverActivity.toDeeplinkIntentRelay(context, intent), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            } else {
                PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            val notification = NotificationCompat.Builder(context, Settings.NotificationChannel.NOTIFICATION_CHANNEL_ID_SIGN_IN_ERROR.id)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentTitle(context.getString(LR.string.token_refresh_sign_in_error_title))
                .setContentText(context.getString(LR.string.token_refresh_sign_in_error_description))
                .setAutoCancel(true)
                .setSmallIcon(IR.drawable.ic_failedwarning)
                .setOnlyAlertOnce(true)
                .setContentIntent(pendingIntent)
                .build()
            NotificationManagerCompat.from(context).notify(Settings.NotificationId.SIGN_IN_ERROR.value, notification)
        }
    }
}
