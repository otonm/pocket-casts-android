package au.com.shiftyjelly.pocketcasts.views.multiselect

import au.com.shiftyjelly.pocketcasts.analytics.SourceView
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import au.com.shiftyjelly.pocketcasts.localization.R as LR

class MultiSelectRearrangeStateTest {
    private val settings = mock<Settings>()

    private fun createState(showRemoveListeningHistory: Boolean = false) = MultiSelectRearrangeState(
        settings = settings,
        maxToolbarIcons = 4,
        source = SourceView.PODCAST_SCREEN,
        shouldShowRemoveListeningHistory = showRemoveListeningHistory,
    ).apply { onSettingsChanged(emptyList()) }

    @Test
    fun `places the shown header first and the hidden header after the toolbar icons`() {
        val items = createState().items.value

        assertEquals(MultiSelectRearrangeTitle(LR.string.multiselect_actions_shown), items[0])
        assertEquals(MultiSelectRearrangeTitle(LR.string.multiselect_actions_hidden), items[5])
        assertEquals(10, items.size)
    }

    @Test
    fun `shows remove listening history only when asked`() {
        assertTrue(createState(showRemoveListeningHistory = true).items.value.contains(MultiSelectEpisodeAction.RemoveListeningHistory))
        assertFalse(createState().items.value.contains(MultiSelectEpisodeAction.RemoveListeningHistory))
    }

    @Test
    fun `dropping persists the order`() {
        val state = createState()

        state.onItemStartDrag(1)
        state.onItemMove(fromPosition = 1, toPosition = 2)
        state.onItemTouchFinished(2)

        verify(settings).setMultiSelectItems(listOf("archive", "download", "mark_as_played", "play_next", "add_to_playlist", "play_last", "star", "share"))
    }

    @Test
    fun `moving into the overflow persists the order and keeps the absolute position quirk`() {
        val state = createState()

        state.onItemStartDrag(1)
        state.onItemMove(fromPosition = 1, toPosition = 6)
        state.onItemTouchFinished(5)

        verify(settings).setMultiSelectItems(listOf("archive", "mark_as_played", "play_next", "add_to_playlist", "download", "play_last", "star", "share"))
    }

    @Test
    fun `the saved order rebuild moves the hidden header back after a drag`() {
        val state = createState()
        val hiddenHeader = MultiSelectRearrangeTitle(LR.string.multiselect_actions_hidden)

        state.onItemMove(fromPosition = 1, toPosition = 2)
        assertEquals(hiddenHeader, state.items.value[6])

        state.onItemTouchFinished(2)
        state.onSettingsChanged(state.items.value.filterIsInstance<MultiSelectAction>().map { it.groupId })

        assertEquals(hiddenHeader, state.items.value[5])
    }

    @Test
    fun `saved order rebuilds the headers around the toolbar actions`() {
        val state = createState()

        state.onSettingsChanged(listOf("archive", "mark_as_played", "play_next", "add_to_playlist", "download"))

        val items = state.items.value
        assertEquals(MultiSelectEpisodeAction.AddToPlaylist, items[4])
        assertEquals(MultiSelectRearrangeTitle(LR.string.multiselect_actions_hidden), items[5])
        assertEquals(MultiSelectEpisodeAction.Download, items[6])
    }

    @Test
    fun `a drop without a handle drag persists`() {
        val state = createState()

        state.onItemMove(fromPosition = 2, toPosition = 1)
        state.onItemTouchFinished(1)

        verify(settings).setMultiSelectItems(listOf("archive", "download", "mark_as_played", "play_next", "add_to_playlist", "play_last", "star", "share"))
    }
}
