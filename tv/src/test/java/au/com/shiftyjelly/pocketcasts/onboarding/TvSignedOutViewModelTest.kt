package au.com.shiftyjelly.pocketcasts.onboarding

import au.com.shiftyjelly.pocketcasts.auth.TvSignOutManager
import au.com.shiftyjelly.pocketcasts.onboarding.signedout.TvSignedOutViewModel
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

class TvSignedOutViewModelTest {

    private val signOutManager = mock<TvSignOutManager>()

    @Test
    fun `logOut wipes the local data`() {
        viewModel().logOut()

        verify(signOutManager).signOutAndWipeData(wasInitiatedByUser = false)
    }

    private fun viewModel() = TvSignedOutViewModel(signOutManager)
}
