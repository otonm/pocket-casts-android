package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.content.getSystemService
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationHelper
import au.com.shiftyjelly.pocketcasts.utils.extensions.getLaunchActivityPendingIntent
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import au.com.shiftyjelly.pocketcasts.images.R as IR
import au.com.shiftyjelly.pocketcasts.localization.R as LR

/**
 * Downloads the Whisper model in the background so it survives leaving the
 * settings screen, with a silent foreground notification, a Cancel action and
 * a result notification when it finishes.
 */
@HiltWorker
class DownloadModelWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val modelManager: WhisperModelManager,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val notificationManager = context.getSystemService<NotificationManager>()
        // Drop the result notification of a previous attempt so it doesn't linger.
        notificationManager?.cancel(RESULT_TAG, NOTIFICATION_ID)
        // Android 12+ refuses a foreground start while the app is in the background;
        // the download then continues without the foreground service.
        setForegroundSafely { setForeground(buildForegroundInfo(progressPercent = null)) }
        var lastNotifiedPercent = -1
        try {
            val outcome = downloadModelSafely(modelManager, runAttemptCount) { percent ->
                if (percent != lastNotifiedPercent) {
                    lastNotifiedPercent = percent
                    setProgress(workDataOf(KEY_PROGRESS to percent))
                    updateProgressNotification(percent)
                }
            }
            return when (outcome) {
                ModelDownloadOutcome.Success -> {
                    notifyResult(LR.string.notification_model_download_complete, null)
                    ListenableWorker.Result.success()
                }

                is ModelDownloadOutcome.Failed -> {
                    notifyResult(LR.string.notification_model_download_failed, outcome.message)
                    ListenableWorker.Result.failure(workDataOf(KEY_ERROR to outcome.message))
                }

                // Retries and cancellations post no result notification.
                ModelDownloadOutcome.Retry -> ListenableWorker.Result.retry()
            }
        } finally {
            // Nothing else removes the ongoing progress notification when the work ends,
            // on success, failure, retry and cancellation alike.
            notificationManager?.cancel(NOTIFICATION_ID)
        }
    }

    private fun updateProgressNotification(percent: Int) {
        val manager = context.getSystemService<NotificationManager>() ?: return
        manager.notify(NOTIFICATION_ID, buildForegroundInfo(percent).notification)
    }

    private fun buildForegroundInfo(progressPercent: Int?): ForegroundInfo {
        val builder = notificationHelper.transcriptionChannelBuilder()
            .setSmallIcon(IR.drawable.notification)
            .setContentTitle(context.getString(LR.string.notification_model_download_title))
            .setContentIntent(context.getLaunchActivityPendingIntent())
            .setOngoing(true)
            // This notification is re-posted on every percent; on a DEFAULT channel it would alert on every re-post.
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .addAction(
                IR.drawable.ic_cancel,
                context.getString(LR.string.cancel),
                WorkManager.getInstance(context).createCancelPendingIntent(id),
            )
        if (progressPercent != null) {
            builder
                .setContentText(context.getString(LR.string.notification_transcription_model_downloading, progressPercent))
                .setProgress(100, progressPercent, false)
        } else {
            builder.setProgress(0, 0, true)
        }
        val notification = builder.build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun notifyResult(titleRes: Int, message: String?) {
        val manager = context.getSystemService<NotificationManager>() ?: return
        val notification = notificationHelper.transcriptionChannelBuilder()
            .setSmallIcon(IR.drawable.notification)
            .setContentTitle(context.getString(titleRes))
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(context.getLaunchActivityPendingIntent())
            .build()
        // Tagged so the result notification does not disappear with the untagged foreground one.
        manager.notify(RESULT_TAG, NOTIFICATION_ID, notification)
    }

    companion object {
        const val WORK_NAME = "WhisperModelDownload"
        internal const val KEY_PROGRESS = "progress"
        internal const val KEY_ERROR = "error"
        private const val MAX_ATTEMPTS = 5
        internal const val RESULT_TAG = "WhisperModelDownloadResult"
        private val NOTIFICATION_ID = Settings.NotificationId.TRANSCRIPTION_MODEL.value

        /**
         * Runs the download, mapping failures: storage and checksum problems never
         * retry, an [IOException] retries up to [MAX_ATTEMPTS] attempts, and
         * cancellation is rethrown.
         */
        internal suspend fun downloadModelSafely(
            modelManager: WhisperModelManager,
            runAttemptCount: Int,
            onProgress: suspend (Int) -> Unit = {},
        ): ModelDownloadOutcome = try {
            modelManager.ensureModel(onProgress)
            ModelDownloadOutcome.Success
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            modelDownloadResult(error, runAttemptCount)
        }

        internal fun modelDownloadResult(error: Exception, runAttemptCount: Int): ModelDownloadOutcome {
            val isRetryable = error is IOException &&
                error !is NotEnoughStorageException &&
                error !is ModelChecksumMismatchException &&
                runAttemptCount + 1 < MAX_ATTEMPTS
            if (isRetryable) {
                return ModelDownloadOutcome.Retry
            }
            Timber.e(error, "Whisper model download failed")
            return ModelDownloadOutcome.Failed(error.message ?: "Model download failed")
        }

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<DownloadModelWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}

/**
 * The download's outcome before it becomes a [androidx.work.ListenableWorker.Result], so the
 * worker can decide on notifications without touching WorkManager's restricted result types.
 */
internal sealed interface ModelDownloadOutcome {
    data object Success : ModelDownloadOutcome
    data class Failed(val message: String) : ModelDownloadOutcome
    data object Retry : ModelDownloadOutcome
}
