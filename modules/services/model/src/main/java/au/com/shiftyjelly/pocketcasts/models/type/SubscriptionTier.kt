package au.com.shiftyjelly.pocketcasts.models.type

import androidx.annotation.Keep

@Keep
enum class SubscriptionTier {
    Plus,
    Patron,
}

@Keep
enum class BillingCycle {
    Monthly,
    Yearly,
}
