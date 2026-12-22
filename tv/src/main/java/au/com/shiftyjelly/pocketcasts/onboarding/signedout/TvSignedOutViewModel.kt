package au.com.shiftyjelly.pocketcasts.onboarding.signedout

import androidx.lifecycle.ViewModel
import au.com.shiftyjelly.pocketcasts.auth.TvSignOutManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class TvSignedOutViewModel @Inject constructor(
    private val signOutManager: TvSignOutManager,
) : ViewModel() {

    fun logOut() {
        signOutManager.signOutAndWipeData(wasInitiatedByUser = false)
    }
}
