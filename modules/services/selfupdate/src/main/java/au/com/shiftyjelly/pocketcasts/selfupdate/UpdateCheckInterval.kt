package au.com.shiftyjelly.pocketcasts.selfupdate

/** How often the silent launch check may hit GitHub. NEVER disables it. */
enum class UpdateCheckInterval(val maxAgeMillis: Long?) {
    DAILY(24 * 60 * 60 * 1000L),
    WEEKLY(7 * 24 * 60 * 60 * 1000L),
    MONTHLY(30 * 24 * 60 * 60 * 1000L),
    NEVER(null),
    ;

    companion object {
        fun fromName(name: String?): UpdateCheckInterval = entries.firstOrNull { it.name == name } ?: DAILY
    }
}
