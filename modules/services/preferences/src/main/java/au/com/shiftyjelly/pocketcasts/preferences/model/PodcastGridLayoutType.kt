package au.com.shiftyjelly.pocketcasts.preferences.model

enum class PodcastGridLayoutType(
    val id: Int,
    val serverId: Int,
) {
    LARGE_ARTWORK(
        id = 0,
        serverId = 0,
    ),
    SMALL_ARTWORK(
        id = 1,
        serverId = 1,
    ),
    LIST_VIEW(
        id = 2,
        serverId = 2,
    ),
    ;

    companion object {
        val default = LARGE_ARTWORK

        fun fromLayoutId(id: Int) = entries.find { it.id == id } ?: default

        fun fromServerId(serverId: Int) = entries.find { it.serverId == serverId } ?: default
    }
}
