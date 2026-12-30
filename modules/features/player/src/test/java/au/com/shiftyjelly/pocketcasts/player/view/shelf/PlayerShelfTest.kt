package au.com.shiftyjelly.pocketcasts.player.view.shelf

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import au.com.shiftyjelly.pocketcasts.compose.AppTheme
import au.com.shiftyjelly.pocketcasts.player.viewmodel.ShelfSharedViewModel.PlayerShelfData
import au.com.shiftyjelly.pocketcasts.preferences.model.ShelfItem
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlayerShelfTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `the transcript button fires its callback for an episode without a transcript`() {
        var transcriptClicks = 0
        composeTestRule.setContent {
            AppTheme(Theme.ThemeType.DARK) {
                PlayerShelfContent(
                    shelfItems = listOf(ShelfItem.Transcript),
                    isVideoEnabled = false,
                    playerShelfData = PlayerShelfData(),
                    onEffectsClick = {},
                    onSleepClick = {},
                    onStarClick = {},
                    onShareClick = {},
                    onShowPodcast = {},
                    onPlayedClick = {},
                    onArchiveClick = {},
                    onDownloadClick = {},
                    onAddBookmarkClick = {},
                    onTranscriptClick = { transcriptClicks++ },
                    onVideoToggleClick = {},
                    onAddToPlaylistClick = {},
                    onMoreClick = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Transcript").performClick()

        assertEquals(1, transcriptClicks)
    }
}
