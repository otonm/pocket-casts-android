package au.com.shiftyjelly.pocketcasts.utils

enum class SourceView(
    val key: String,
) {
    AUTO_PAUSE(
        key = "auto_pause",
    ),
    AUTO_PLAY(
        key = "auto_play",
    ),
    AUTO_DOWNLOAD(
        key = "auto_download",
    ),
    ANDROID_AUTO(
        key = "android_auto",
    ),
    AUTOMOTIVE(
        key = "automotive",
    ),
    BLOGS(
        key = "blogs",
    ),
    BOTTOM_SHELF(
        key = "bottom_shelf",
    ),
    CLIP_SHARING(
        key = "clip_sharing",
    ),
    CHROMECAST(
        key = "chromecast",
    ),
    DISCOVER(
        key = "discover",
    ),
    DISCOVER_PLAIN_LIST(
        key = "discover_plain_list",
    ),
    DISCOVER_PODCAST_LIST(
        key = "discover_podcast_list",
    ),
    DISCOVER_RANKED_LIST(
        key = "discover_ranked_list",
    ),
    DOWNLOADS(
        key = "downloads",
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
    ENGAGE_SDK_SIGN_IN(
        key = "engage_sdk_sign_in",
    ),
    EPISODE_DETAILS(
        key = "episode_details",
    ),
    EPISODE_SWIPE_ACTION(
        key = "episode_swipe_action",
    ),
    EPISODE_TRANSCRIPT(
        key = "episode_transcript",
    ),
    FILES(
        key = "files",
    ),
    FILES_SETTINGS(
        key = "files_settings",
    ),
    FILTERS(
        key = "filters",
    ),
    FULL_SCREEN_VIDEO(
        key = "full_screen_video",
    ),
    HEADPHONES(
        key = "headphones",
    ),
    LISTENING_HISTORY(
        key = "listening_history",
    ),
    MEDIA_BUTTON_BROADCAST_ACTION(
        key = "media_button_broadcast_action",
    ),
    MEDIA_BUTTON_BROADCAST_SEARCH_ACTION(
        key = "media_button_broadcast_search_action",
    ),
    METERED_NETWORK_CHANGE(
        key = "metered_network_change",
    ),
    MINIPLAYER(
        key = "miniplayer",
    ),
    MULTI_SELECT(
        key = "multi_select",
    ),
    NOTIFICATION(
        key = "notification",
    ),
    NOTIFICATION_BOOKMARK(
        key = "notification_bookmark",
    ),
    ONBOARDING_RECOMMENDATIONS(
        key = "onboarding_recommendations",
    ),
    ONBOARDING_RECOMMENDATIONS_SEARCH(
        key = "onboarding_recommendations_search",
    ),
    PLAYER(
        key = "player",
    ),
    PLAYER_BROADCAST_ACTION(
        key = "player_broadcast_action",
    ),
    PLAYER_PLAYBACK_EFFECTS(
        key = "player_playback_effects",
    ),
    PODCAST_LIST(
        key = "podcast_list",
    ),
    PODCAST_SCREEN(
        key = "podcast_screen",
    ),
    PODCAST_SETTINGS(
        key = "podcast_settings",
    ),
    PROFILE(
        key = "profile",
    ),
    REFERRALS(
        key = "referrals",
    ),
    SEARCH(
        key = "search",
    ),
    SEARCH_RESULTS(
        key = "search_results",
    ),
    SHARE_LIST(
        key = "share_list",
    ),
    STARRED(
        key = "starred",
    ),
    STATS(
        key = "stats",
    ),
    TASKER(
        key = "tasker",
    ),
    TRANSCRIPT(
        key = "transcript",
    ),
    UNKNOWN(
        key = "unknown",
    ),
    UP_NEXT(
        key = "up_next",
    ),
    UP_NEXT_HISTORY(
        key = "up_next_history",
    ),
    WHATS_NEW(
        key = "whats_new",
    ),
    ABOUT(
        key = "about",
    ),
    APPEARANCE(
        key = "appearance_settings",
    ),
    STORAGE_AND_DATA_USAGE(
        key = "storage_and_data_usage",
    ),
    WIDGET_PLAYER_LARGE(
        key = "widget_player_large",
    ),
    WIDGET_PLAYER_MEDIUM(
        key = "widget_player_medium",
    ),
    WIDGET_PLAYER_OLD(
        key = "widget_player_old",
    ),
    WIDGET_PLAYER_SMALL(
        key = "widget_player_small",
    ),
    ;

    companion object {
        fun fromString(source: String?) = SourceView.entries.find { it.key == source } ?: UNKNOWN
    }
}
