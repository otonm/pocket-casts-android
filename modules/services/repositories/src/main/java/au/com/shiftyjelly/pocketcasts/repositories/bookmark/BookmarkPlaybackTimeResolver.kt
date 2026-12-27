package au.com.shiftyjelly.pocketcasts.repositories.bookmark

import au.com.shiftyjelly.pocketcasts.models.entity.BaseEpisode
import javax.inject.Inject

/**
 * Maps a bookmark's reference time onto a playback time. Generated (Whisper)
 * transcript timestamps are playback positions, so the mapping is the identity;
 * bookmarks without a reference time fall back to their stored playback time.
 */
class BookmarkPlaybackTimeResolver @Inject constructor() {
    suspend fun playbackTimeMs(
        episode: BaseEpisode,
        referenceTimeSecs: Int?,
        fallbackTimeSecs: Int,
    ): Int = referenceTimeSecs?.times(1000) ?: fallbackTimeSecs * 1000
}
