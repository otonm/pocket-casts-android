package au.com.shiftyjelly.pocketcasts.player.view.bookmark

import au.com.shiftyjelly.pocketcasts.models.entity.PodcastEpisode
import au.com.shiftyjelly.pocketcasts.repositories.bookmark.BookmarkPlaybackTimeResolver
import java.util.Date
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkPlaybackTimeResolverTest {

    private val episode = PodcastEpisode(uuid = "episode", publishedDate = Date())
    private val resolver = BookmarkPlaybackTimeResolver()

    @Test
    fun `reference time is the playback position for generated transcripts`() = runTest {
        val result = resolver.playbackTimeMs(episode, referenceTimeSecs = 25, fallbackTimeSecs = 10)

        assertEquals(25_000, result)
    }

    @Test
    fun `falls back to the stored time when there is no reference time`() = runTest {
        val result = resolver.playbackTimeMs(episode, referenceTimeSecs = null, fallbackTimeSecs = 10)

        assertEquals(10_000, result)
    }
}
