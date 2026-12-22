package au.com.shiftyjelly.pocketcasts.account.viewmodel

import app.cash.turbine.test
import au.com.shiftyjelly.pocketcasts.payment.BillingCycle
import au.com.shiftyjelly.pocketcasts.payment.FakePaymentDataSource
import au.com.shiftyjelly.pocketcasts.payment.PaymentClient
import au.com.shiftyjelly.pocketcasts.payment.SubscriptionTier
import au.com.shiftyjelly.pocketcasts.repositories.notification.NotificationManager
import au.com.shiftyjelly.pocketcasts.settings.onboarding.OnboardingFlow
import au.com.shiftyjelly.pocketcasts.sharedtest.MainCoroutineRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.Mockito.mock

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingUpgradeFeaturesViewModelTest {
    @get:Rule
    val coroutineRule = MainCoroutineRule()

    private val paymentDataSource = FakePaymentDataSource()
    private val paymentClient = PaymentClient.test(paymentDataSource)
    private val notificationManager = mock<NotificationManager>()
    private val flow = OnboardingFlow.InitialOnboarding

    @Test
    fun `when subscriptions load, then shouldUseInstallmentPlans is false`() = runTest {
        val viewModel = createViewModel()

        viewModel.state.test {
            val state = awaitItem() as? OnboardingUpgradeFeaturesState.Loaded
            assertFalse("Should not use installment plans", state?.shouldUseInstallmentPlans ?: true)
        }
    }

    @Test
    fun `given plus yearly plan selected, then regular plan is used`() = runTest {
        val viewModel = createViewModel()

        viewModel.state.test {
            val state = awaitItem() as? OnboardingUpgradeFeaturesState.Loaded
            val selectedPlan = state?.availablePlans?.firstOrNull {
                it.key.tier == SubscriptionTier.Plus && it.key.billingCycle == BillingCycle.Yearly
            }
            assertFalse("Plus yearly plan should not be installment", selectedPlan?.key?.isInstallment ?: true)
        }
    }

    @Test
    fun `given subscriptions fail to load, when vm init, then state is NoSubscriptions`() = runTest {
        paymentDataSource.loadedProducts = emptyList()

        val viewModel = createViewModel()

        viewModel.state.test {
            val state = awaitItem()
            assertTrue("State should be NoSubscriptions when loading fails", state is OnboardingUpgradeFeaturesState.NoSubscriptions)
        }
    }

    private fun createViewModel(): OnboardingUpgradeFeaturesViewModel {
        return OnboardingUpgradeFeaturesViewModel(
            paymentClient = paymentClient,
            notificationManager = notificationManager,
            flow = flow,
        )
    }
}
