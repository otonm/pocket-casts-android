package au.com.shiftyjelly.pocketcasts.component

import au.com.shiftyjelly.pocketcasts.analytics.SourceView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TvEpisodeActionTypeTest {

    @Test
    fun `every action context maps to the matching source`() {
        val expected = mapOf(
            TvEpisodeActionContext.PodcastDetails to SourceView.PODCAST_SCREEN,
            TvEpisodeActionContext.SearchResults to SourceView.SEARCH_RESULTS,
            TvEpisodeActionContext.Playlist to SourceView.FILTERS,
            TvEpisodeActionContext.UpNext to SourceView.UP_NEXT,
            TvEpisodeActionContext.NowPlaying to SourceView.PLAYER,
            TvEpisodeActionContext.Starred to SourceView.STARRED,
            TvEpisodeActionContext.ListeningHistory to SourceView.LISTENING_HISTORY,
            TvEpisodeActionContext.Files to SourceView.FILES,
        )

        assertEquals(TvEpisodeActionContext.entries.toSet(), expected.keys)
        TvEpisodeActionContext.entries.forEach { context ->
            assertEquals(expected.getValue(context), context.source)
        }
    }

    @Test
    fun `podcast details shows played and archive toggles but no go to podcast`() {
        val actions = tvEpisodeActionTypes(TvEpisodeActionContext.PodcastDetails, showGoToPodcast = false)

        assertEquals(
            listOf(
                TvEpisodeActionType.Play,
                TvEpisodeActionType.Details,
                TvEpisodeActionType.PlayNext,
                TvEpisodeActionType.PlayLast,
                TvEpisodeActionType.TogglePlayed,
                TvEpisodeActionType.ToggleArchived,
            ),
            actions,
        )
    }

    @Test
    fun `search results uses the search results analytics source`() {
        assertEquals(SourceView.SEARCH_RESULTS, TvEpisodeActionContext.SearchResults.source)
    }

    @Test
    fun `playlist shows go to podcast alongside played and archive toggles`() {
        val actions = tvEpisodeActionTypes(TvEpisodeActionContext.Playlist, showGoToPodcast = true)

        assertEquals(
            listOf(
                TvEpisodeActionType.Play,
                TvEpisodeActionType.Details,
                TvEpisodeActionType.GoToPodcast,
                TvEpisodeActionType.PlayNext,
                TvEpisodeActionType.PlayLast,
                TvEpisodeActionType.TogglePlayed,
                TvEpisodeActionType.ToggleArchived,
            ),
            actions,
        )
    }

    @Test
    fun `up next shows remove instead of played and archive toggles`() {
        val actions = tvEpisodeActionTypes(TvEpisodeActionContext.UpNext, showGoToPodcast = true)

        assertEquals(
            listOf(
                TvEpisodeActionType.Play,
                TvEpisodeActionType.Details,
                TvEpisodeActionType.GoToPodcast,
                TvEpisodeActionType.PlayNext,
                TvEpisodeActionType.PlayLast,
                TvEpisodeActionType.RemoveFromUpNext,
            ),
            actions,
        )
    }

    @Test
    fun `now playing shows the current episode actions without play or queue actions`() {
        val actions = tvEpisodeActionTypes(TvEpisodeActionContext.NowPlaying, showGoToPodcast = true)

        assertEquals(
            listOf(
                TvEpisodeActionType.TogglePlayed,
                TvEpisodeActionType.ToggleArchived,
                TvEpisodeActionType.GoToPodcast,
            ),
            actions,
        )
    }

    @Test
    fun `listening history shows played and archive toggles but no go to podcast`() {
        val actions = tvEpisodeActionTypes(TvEpisodeActionContext.ListeningHistory, showGoToPodcast = false)

        assertEquals(
            listOf(
                TvEpisodeActionType.Play,
                TvEpisodeActionType.Details,
                TvEpisodeActionType.PlayNext,
                TvEpisodeActionType.PlayLast,
                TvEpisodeActionType.TogglePlayed,
                TvEpisodeActionType.ToggleArchived,
            ),
            actions,
        )
    }

    @Test
    fun `go to podcast is hidden when no navigation is available`() {
        val actions = tvEpisodeActionTypes(TvEpisodeActionContext.Playlist, showGoToPodcast = false)

        assertFalse(actions.contains(TvEpisodeActionType.GoToPodcast))
    }

    @Test
    fun `files shows play, queue and played actions only`() {
        val actions = tvEpisodeActionTypes(TvEpisodeActionContext.Files, showGoToPodcast = true)

        assertEquals(
            listOf(
                TvEpisodeActionType.Play,
                TvEpisodeActionType.PlayNext,
                TvEpisodeActionType.PlayLast,
                TvEpisodeActionType.TogglePlayed,
            ),
            actions,
        )
    }

    @Test
    fun `uploaded files in up next hide podcast only actions`() {
        val actions = tvEpisodeActionTypes(
            actionContext = TvEpisodeActionContext.UpNext,
            showGoToPodcast = true,
            isPodcastEpisode = false,
        )

        assertEquals(
            listOf(
                TvEpisodeActionType.Play,
                TvEpisodeActionType.PlayNext,
                TvEpisodeActionType.PlayLast,
                TvEpisodeActionType.RemoveFromUpNext,
            ),
            actions,
        )
    }

    @Test
    fun `uploaded file now playing hides archive and go to podcast`() {
        val actions = tvEpisodeActionTypes(
            actionContext = TvEpisodeActionContext.NowPlaying,
            showGoToPodcast = true,
            isPodcastEpisode = false,
        )

        assertEquals(listOf(TvEpisodeActionType.TogglePlayed), actions)
    }
}
