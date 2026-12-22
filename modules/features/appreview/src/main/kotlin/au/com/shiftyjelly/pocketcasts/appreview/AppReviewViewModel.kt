package au.com.shiftyjelly.pocketcasts.appreview

import android.app.Activity
import androidx.lifecycle.ViewModel
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.review.ReviewInfo
import com.google.android.play.core.review.ReviewManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import timber.log.Timber

@HiltViewModel(assistedFactory = AppReviewViewModel.Factory::class)
class AppReviewViewModel @AssistedInject constructor(
    private val settings: Settings,
    private val clock: Clock,
    private val reviewManager: ReviewManager,
) : ViewModel() {
    fun declineAppReview() {
        val newTimestamps = buildList {
            addAll(settings.appReviewLastDeclineTimestamps.value.takeLast(1))
            add(clock.instant())
        }
        settings.appReviewLastDeclineTimestamps.set(newTimestamps, updateModifiedAt = false)
    }

    suspend fun launchReview(activity: Activity, reviewInfo: ReviewInfo) {
        runCatching { reviewManager.launchReview(activity, reviewInfo) }.onFailure { Timber.e(it, "Failed to launch app review") }
    }

    @AssistedFactory
    interface Factory {
        fun create(): AppReviewViewModel
    }
}
