package au.com.shiftyjelly.pocketcasts.settings.onboarding

import android.os.Parcelable
import au.com.shiftyjelly.pocketcasts.payment.BillingCycle
import au.com.shiftyjelly.pocketcasts.payment.SubscriptionTier
import kotlinx.parcelize.Parcelize

@Parcelize
sealed interface OnboardingFlow : Parcelable {
    val source: OnboardingUpgradeSource get() = OnboardingUpgradeSource.UNKNOWN
    val preselectedTier: SubscriptionTier get() = SubscriptionTier.Plus
    val preselectedBillingCycle: BillingCycle get() = BillingCycle.Yearly

    @Parcelize
    data object LoggedOut : OnboardingFlow

    @Parcelize
    data object InitialOnboarding : OnboardingFlow

    @Parcelize
    data object EngageSdk : OnboardingFlow

    @Parcelize
    data object DeviceApproval : OnboardingFlow

    @Parcelize
    data object EpisodeChatSignIn : OnboardingFlow

    @Parcelize
    data class PlusAccountUpgrade(
        override val source: OnboardingUpgradeSource,
        override val preselectedTier: SubscriptionTier,
        override val preselectedBillingCycle: BillingCycle,
    ) : OnboardingFlow

    @Parcelize
    data object PlusAccountUpgradeNeedsLogin : OnboardingFlow

    @Parcelize
    data object ReferralLoginOrSignUp : OnboardingFlow

    @Parcelize
    data class Upsell(
        override val source: OnboardingUpgradeSource,
    ) : OnboardingFlow

    @Parcelize
    data class UpsellSuggestedFolder(
        val action: SuggestedFoldersAction,
    ) : OnboardingFlow {
        override val source get() = OnboardingUpgradeSource.SUGGESTED_FOLDERS
    }

    @Parcelize
    data class PatronAccountUpgrade(
        override val source: OnboardingUpgradeSource,
    ) : OnboardingFlow

    @Parcelize
    data object Welcome : OnboardingFlow

    @Parcelize
    data object AccountEncouragement : OnboardingFlow

    @Parcelize
    data object AccountUpgrade : OnboardingFlow {
        override val source get() = OnboardingUpgradeSource.PROFILE
    }
}

enum class SuggestedFoldersAction {
    UseSuggestion,
    CreateCustom,
}
