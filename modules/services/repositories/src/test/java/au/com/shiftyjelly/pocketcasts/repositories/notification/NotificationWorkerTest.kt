package au.com.shiftyjelly.pocketcasts.repositories.notification

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.preferences.UserSetting
import au.com.shiftyjelly.pocketcasts.repositories.podcast.SuggestedFoldersManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class NotificationWorkerTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private val settings = mock<Settings>()
    private val notificationHelper = mock<NotificationHelper>()
    private val notificationManager = mock<NotificationManager>()
    private val suggestedFoldersManager = mock<SuggestedFoldersManager>()

    @Before
    fun setup() {
        // build the helper mocks first: creating a mock inside an unfinished stubbing throws
        val dailyReminders = booleanSetting(true)

        whenever(settings.dailyRemindersNotification) doReturn dailyReminders
        whenever(notificationHelper.dailyRemindersChannelBuilder()).thenAnswer {
            NotificationCompat.Builder(context, "test_daily_reminders")
        }
        runBlocking { whenever(notificationManager.hasUserInteractedWithFeature(any())) doReturn false }
    }

    @Test
    fun `account and upsell subcategories never schedule a notification`() {
        // subcategories of the removed Sync, PlusUpsell, UpgradeNow and Recommendations types
        listOf("sync", "plus_upsell", "upgrade_now", "recommendations").forEach { subcategory ->
            assertEquals(
                "subcategory '$subcategory' must not schedule a notification",
                Result.failure(),
                runWorker(subcategory),
            )
        }
    }

    @Test
    fun `daily reminder notifications are still scheduled`() {
        assertEquals(Result.success(), runWorker(OnboardingNotificationType.Import.subcategory))
    }

    private fun runWorker(subcategory: String): Result {
        val workerFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): NotificationWorker {
                return NotificationWorker(
                    appContext,
                    workerParameters,
                    settings,
                    notificationHelper,
                    notificationManager,
                    suggestedFoldersManager,
                )
            }
        }
        return TestListenableWorkerBuilder.from(context, NotificationWorker::class.java)
            .setInputData(workDataOf(NotificationWorker.SUBCATEGORY to subcategory))
            .setWorkerFactory(workerFactory)
            .build()
            .startWork()
            .get()
    }

    private fun booleanSetting(settingValue: Boolean): UserSetting<Boolean> = mock {
        on { value } doReturn settingValue
    }
}
