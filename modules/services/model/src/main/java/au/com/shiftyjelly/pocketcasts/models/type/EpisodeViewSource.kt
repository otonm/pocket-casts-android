package au.com.shiftyjelly.pocketcasts.models.type

enum class EpisodeViewSource(
    val key: String,
) {
    DISCOVER(
        key = "discover",
    ),
    ENGAGE_SDK_CONTINUATION(
        key = "engage_sdk_continuation",
    ),
    ENGAGE_SDK_FEATURED(
        key = "engage_sdk_featured",
    ),
    ENGAGE_SDK_RECOMMENDATIONS(
        key = "engage_sdk_recommendations",
    ),
    FILES(
        key = "files",
    ),
    FILTERS(
        key = "filters",
    ),
    PODCAST_SCREEN(
        key = "podcast_screen",
    ),
    STARRED(
        key = "starred",
    ),
    DOWNLOADS(
        key = "downloads",
    ),
    LISTENING_HISTORY(
        key = "listening_history",
    ),
    UP_NEXT(
        key = "up_next",
    ),
    SHARE(
        key = "share",
    ),
    NOTIFICATION(
        key = "notification",
    ),
    NOTIFICATION_BOOKMARK(
        key = "notification_bookmark",
    ),
    SEARCH(
        key = "search",
    ),
    SEARCH_HISTORY(
        key = "search_history",
    ),
    NOW_PLAYING(
        key = "now_playing",
    ),
    BOOKMARKS(
        key = "bookmarks",
    ),
    UNKNOWN(
        key = "unknown",
    ),
    ;

    companion object {
        fun fromString(source: String?) = EpisodeViewSource.entries.find { it.key == source } ?: UNKNOWN
    }
}
