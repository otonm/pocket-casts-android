package au.com.shiftyjelly.pocketcasts.utils

enum class AppPlatform(
    val userAgentValue: String,
) {
    Automotive(
        userAgentValue = "Car",
    ),
    Phone(
        userAgentValue = "Phone",
    ),
    WearOs(
        userAgentValue = "Watch",
    ),
    Tv(
        userAgentValue = "TV",
    ),
}
