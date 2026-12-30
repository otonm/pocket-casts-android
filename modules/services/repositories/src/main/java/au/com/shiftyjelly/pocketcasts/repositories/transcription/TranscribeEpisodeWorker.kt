package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import au.com.shiftyjelly.pocketcasts.deeplink.ShowEpisodeDeepLink
import au.com.shiftyjelly.pocketcasts.deeplink.TranscriptionSettingsDeepLink
import au.com.shiftyjelly.pocketcasts.models.entity.PodcastEpisode
import au.com.shiftyjelly.pocketcasts.models.type.EpisodeViewSource
import au.com.shiftyjelly.pocketcasts.repositories.file.FileStorage
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationHelper
import au.com.shiftyjelly.pocketcasts.repositories.podcast.EpisodeManager
import au.com.shiftyjelly.pocketcasts.utils.log.LogBuffer
import com.pocketcasts.whisper.WhisperNative
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import au.com.shiftyjelly.pocketcasts.images.R as IR
import au.com.shiftyjelly.pocketcasts.localization.R as LR

/**
 * Transcribes a downloaded episode on-device in pieces of 5 minutes: local
 * audio → 16 kHz WAV → whisper.cpp → local VTT file + `episode_transcript` row.
 * An interrupted run (charger unplugged, background limit, Stop) continues
 * where it stopped from the piece progress file; that file is deleted once the
 * transcript is saved and kept on failure, so a retry resumes.
 *
 * Enqueued automatically after a download completes (when the
 * `autoTranscribeDownloads` setting is on) and on demand from the transcript
 * UI via [TranscriptionManager].
 *
 * Failures split in two: "episode not downloaded", "no native library for
 * this ABI" and "no speech found" are permanent (no retry), anything else
 * retries with exponential backoff up to [MAX_ATTEMPTS].
 */
@HiltWorker
class TranscribeEpisodeWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val episodeManager: EpisodeManager,
    private val fileStorage: FileStorage,
    private val modelManager: WhisperModelManager,
    private val transcriber: WhisperTranscriber,
    private val transcriptStore: TranscriptStore,
    private val partialTranscriptStore: PartialTranscriptStore,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(context, params) {

    // The progress builder runs about twice a second; keep one PendingIntent for the whole job.
    private val settingsPendingIntent: PendingIntent by lazy {
        PendingIntent.getActivity(
            context,
            0,
            TranscriptionSettingsDeepLink.toIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override suspend fun doWork(): Result {
        val episodeUuid = inputData.getString(INPUT_EPISODE_UUID) ?: return Result.failure()
        // Drop the result notification of a previous failed attempt so it doesn't linger.
        context.getSystemService<NotificationManager>()?.cancel(episodeUuid, NOTIFICATION_ID)
        val result = try {
            transcribeEpisode(episodeUuid)
        } finally {
            // Nothing else removes the ongoing progress notification when the job ends,
            // on success, failure, retry and cancellation alike.
            context.getSystemService<NotificationManager>()?.cancel(NOTIFICATION_ID)
        }
        return result
    }

    private suspend fun transcribeEpisode(episodeUuid: String): Result {
        // When the app is in the background Android 12+ refuses the foreground service;
        // the job then continues without it instead of failing.
        setForegroundSafely { setForeground(buildForegroundInfo(LR.string.notification_transcription_preparing)) }

        val episode = episodeManager.findByUuid(episodeUuid) ?: return Result.failure()

        // Automatic jobs never download the model; manual jobs fetch it below via ensureModel.
        automaticModelFailure(automatic = inputData.getBoolean(INPUT_AUTOMATIC, false), modelManager = modelManager)?.let {
            return it
        }

        // Devices without a packaged native ABI can't transcribe; fail permanently.
        try {
            WhisperNative.load()
        } catch (error: UnsupportedOperationException) {
            LogBuffer.e(LogBuffer.TAG_BACKGROUND_TASKS, error, "Whisper unavailable, skipping transcription of $episodeUuid")
            val message = "Transcription is not supported on this device"
            notifyResult(episode, context.getString(LR.string.transcript_generate_failed), "${episode.title}: $message")
            return Result.failure(workDataOf(KEY_ERROR to message))
        }

        val audioFile = fileStorage.getOrCreatePodcastEpisodeFile(episode)?.takeIf { it.isFile }
        if (audioFile == null) {
            notifyResult(episode, context.getString(LR.string.transcript_generate_failed), "${episode.title}: Episode is not downloaded")
            return Result.failure(workDataOf(KEY_ERROR to "Episode is not downloaded"))
        }

        return try {
            modelManager.ensureModel { percent ->
                updateProgress(phase = PHASE_MODEL_DOWNLOAD, progressPercent = percent)
            }
            currentCoroutineContext().ensureActive()
            // Only setProgress while waiting: another job owns the shared notification
            // until this one gets the transcriber's mutex.
            setProgress(workDataOf(KEY_PHASE to PHASE_WAITING, KEY_PROGRESS to -1, KEY_REMAINING_MS to -1L))
            var preparingStartedAt = 0L
            // The ETA measures from the first percent of this run, so the time left
            // stays right after a resume that starts partway through the episode.
            var transcribeStartedAt = 0L
            var startPercent = 0
            val result = transcriber.transcribe(
                episodeUuid = episodeUuid,
                episodeAudio = audioFile,
                onProgress = { percent ->
                    val now = System.currentTimeMillis()
                    if (transcribeStartedAt == 0L) {
                        transcribeStartedAt = now
                        startPercent = percent
                    }
                    updateProgress(
                        phase = PHASE_TRANSCRIBING,
                        progressPercent = percent,
                        remainingMs = estimateRemainingMs(now - transcribeStartedAt, percent, startPercent),
                    )
                },
                onPreparing = { percent ->
                    if (preparingStartedAt == 0L) {
                        preparingStartedAt = System.currentTimeMillis()
                    }
                    updateProgress(phase = PHASE_PREPARING, progressPercent = percent)
                },
            )
            transcriptStore.saveTranscript(episode, result.segments, result.language)
            // The transcript is saved, so the piece progress is no longer needed.
            partialTranscriptStore.delete(episodeUuid)
            val now = System.currentTimeMillis()
            // The preparing time ends when the first transcription percent arrives.
            val preparingSeconds = if (transcribeStartedAt > 0 && preparingStartedAt > 0) (transcribeStartedAt - preparingStartedAt) / 1000 else 0
            val transcribeSeconds = if (transcribeStartedAt > 0) (now - transcribeStartedAt) / 1000 else 0
            LogBuffer.i(
                LogBuffer.TAG_BACKGROUND_TASKS,
                "Transcribed episode $episodeUuid (${result.segments.size} segments, " +
                    "preparing ${preparingSeconds}s, transcribing ${transcribeSeconds}s)",
            )
            notifyResult(episode, context.getString(LR.string.notification_transcription_complete), episode.title)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // A cancelled job surfaces here as an IOException (e.g. from
            // call.cancel() during the model download); never retry a cancellation.
            currentCoroutineContext().ensureActive()
            LogBuffer.e(LogBuffer.TAG_BACKGROUND_TASKS, error, "Failed to transcribe episode $episodeUuid")
            val isTransient = error is IOException && runAttemptCount < MAX_ATTEMPTS
            if (isTransient) {
                Result.retry()
            } else {
                val message = error.message ?: "Transcription failed"
                notifyResult(episode, context.getString(LR.string.transcript_generate_failed), "${episode.title}: $message")
                Result.failure(workDataOf(KEY_ERROR to message))
            }
        }
    }

    private suspend fun updateProgress(phase: Int, progressPercent: Int, remainingMs: Long? = null) {
        setProgress(workDataOf(KEY_PHASE to phase, KEY_PROGRESS to progressPercent, KEY_REMAINING_MS to (remainingMs ?: -1L)))
        val builder = progressChannelBuilder()
        when (phase) {
            PHASE_MODEL_DOWNLOAD -> {
                val percent = progressPercent.coerceAtLeast(0)
                builder
                    .setContentText(context.getString(LR.string.notification_transcription_model_downloading, percent))
                    .setProgress(100, percent, false)
            }

            PHASE_PREPARING -> {
                val percent = progressPercent.coerceAtLeast(0)
                builder
                    .setContentText(context.getString(LR.string.transcription_job_preparing_percent, percent))
                    .setProgress(100, percent, false)
            }

            else -> {
                if (progressPercent >= 0) {
                    val minutes = remainingMs?.let { it / 60_000 } ?: 0
                    val text = buildString {
                        append(context.getString(LR.string.transcription_job_transcribing_percent, progressPercent))
                        if (minutes >= 1) {
                            append(" · ")
                            append(context.getString(LR.string.transcription_time_left, minutes))
                        }
                    }
                    builder.setContentText(text).setProgress(100, progressPercent, false)
                } else {
                    builder
                        .setContentText(context.getString(LR.string.notification_transcription_in_progress))
                        .setProgress(0, 0, true)
                }
            }
        }
        val manager = context.getSystemService<NotificationManager>() ?: return
        manager.notify(NOTIFICATION_ID, builder.build())
    }

    private fun buildForegroundInfo(messageRes: Int): ForegroundInfo {
        val notification = progressChannelBuilder()
            .setContentText(context.getString(messageRes))
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun progressChannelBuilder(): NotificationCompat.Builder = notificationHelper.transcriptionChannelBuilder()
        .setSmallIcon(IR.drawable.notification)
        .setContentTitle(context.getString(LR.string.notification_transcription_title))
        .setOngoing(true)
        // This notification is re-posted about twice a second; on a DEFAULT channel it would alert on every re-post.
        .setSilent(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(settingsPendingIntent)

    private fun notifyResult(episode: PodcastEpisode, title: String, text: String) {
        val manager = context.getSystemService<NotificationManager>() ?: return
        val intent = ShowEpisodeDeepLink(
            episodeUuid = episode.uuid,
            podcastUuid = episode.podcastUuid,
            sourceView = EpisodeViewSource.NOTIFICATION.key,
            autoPlay = false,
        ).toIntent(context)
        // The episode uuid as request code keeps each episode's PendingIntent unique.
        val pendingIntent = PendingIntent.getActivity(
            context,
            episode.uuid.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = notificationHelper.transcriptionChannelBuilder()
            .setSmallIcon(IR.drawable.notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        // Tagged by episode so result notifications don't replace each other or die with the untagged foreground notification.
        manager.notify(episode.uuid, NOTIFICATION_ID, notification)
    }

    companion object {
        internal const val WORKER_TAG = "TranscribeEpisodeTask"
        internal const val EPISODE_TAG_PREFIX = "$WORKER_TAG:Episode:"
        internal const val AUTOMATIC_TAG = "$WORKER_TAG:Automatic"
        internal const val WAITING_FOR_DOWNLOAD_TAG = "$WORKER_TAG:WaitingForDownload"
        const val INPUT_EPISODE_UUID = "episode_uuid"
        internal const val INPUT_AUTOMATIC = "automatic"
        internal const val KEY_PHASE = "phase"
        internal const val KEY_PROGRESS = "progress"
        internal const val KEY_REMAINING_MS = "remaining_ms"
        internal const val KEY_ERROR = "error"
        internal const val PHASE_MODEL_DOWNLOAD = 0
        internal const val PHASE_TRANSCRIBING = 1
        internal const val PHASE_WAITING = 2
        internal const val PHASE_PREPARING = 3
        internal const val ERROR_MODEL_NOT_READY = "Download the transcription model first"
        private val NOTIFICATION_ID = au.com.shiftyjelly.pocketcasts.preferences.Settings.NotificationId.TRANSCRIPTION.value
        private const val MAX_ATTEMPTS = 3

        fun episodeTag(episodeUuid: String) = "$EPISODE_TAG_PREFIX$episodeUuid"

        /**
         * Automatic transcription must never use the network, so an automatic job
         * fails when the model is missing instead of downloading it. Returns null
         * when the job can proceed.
         */
        internal suspend fun automaticModelFailure(
            automatic: Boolean,
            modelManager: WhisperModelManager,
        ): ListenableWorker.Result? {
            if (!automatic || modelManager.modelState() == ModelModelState.READY) {
                return null
            }
            return ListenableWorker.Result.failure(workDataOf(KEY_ERROR to ERROR_MODEL_NOT_READY))
        }

        /**
         * Linear ETA from elapsed time and completed percentage; [startPercent] is
         * the first percentage reported in this run, so the estimate stays right
         * after a resume. Null when the percentage is unknown (<= [startPercent])
         * or the work is done (>= 100).
         */
        internal fun estimateRemainingMs(elapsedMs: Long, progressPercent: Int, startPercent: Int = 0): Long? {
            if (progressPercent <= startPercent || progressPercent >= 100) {
                return null
            }
            return elapsedMs * (100 - progressPercent) / (progressPercent - startPercent)
        }

        fun enqueue(
            context: Context,
            episodeUuid: String,
            constraints: Constraints = Constraints.NONE,
            automatic: Boolean = false,
            waitForDownload: Boolean = false,
            policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP,
        ): Operation {
            val data = Data.Builder()
                .putString(INPUT_EPISODE_UUID, episodeUuid)
                .putBoolean(INPUT_AUTOMATIC, automatic)
                .build()
            val builder = OneTimeWorkRequestBuilder<TranscribeEpisodeWorker>()
                .setInputData(data)
                .addTag(episodeUuid)
                .addTag(WORKER_TAG)
                .addTag(episodeTag(episodeUuid))
            if (automatic) {
                builder.addTag(AUTOMATIC_TAG)
            }
            if (waitForDownload) {
                builder.addTag(WAITING_FOR_DOWNLOAD_TAG)
                // A year keeps the job alive until the download completes; onEpisodeDownloaded replaces it without the delay.
                builder.setInitialDelay(365, TimeUnit.DAYS)
            }
            val request = builder
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            return WorkManager.getInstance(context)
                .enqueueUniqueWork(episodeTag(episodeUuid), policy, request)
        }
    }
}
