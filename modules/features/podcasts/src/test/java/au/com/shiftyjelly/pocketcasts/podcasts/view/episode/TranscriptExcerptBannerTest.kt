package au.com.shiftyjelly.pocketcasts.podcasts.view.episode

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import au.com.shiftyjelly.pocketcasts.compose.AppTheme
import au.com.shiftyjelly.pocketcasts.transcripts.ui.TranscriptExcerptBanner
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import au.com.shiftyjelly.pocketcasts.images.R as IR

@RunWith(RobolectricTestRunner::class)
class TranscriptExcerptBannerTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `shows the custom text and leading icon`() {
        var showLeadingIcon by mutableStateOf(true)
        composeTestRule.setContent {
            AppTheme(Theme.ThemeType.LIGHT) {
                TranscriptExcerptBanner(
                    isGenerated = false,
                    text = "Generate transcript",
                    leadingIcon = if (showLeadingIcon) IR.drawable.ic_transcript_24 else null,
                )
            }
        }

        composeTestRule.onNodeWithText("Generate transcript").assertIsDisplayed()
        composeTestRule.onNodeWithText("View transcript").assertDoesNotExist()

        val positionWithIcon = composeTestRule.onNodeWithText("Generate transcript").fetchSemanticsNode().positionInRoot
        showLeadingIcon = false
        composeTestRule.waitForIdle()
        val positionWithoutIcon = composeTestRule.onNodeWithText("Generate transcript").fetchSemanticsNode().positionInRoot

        // The leading icon takes up space in front of the text
        assertTrue(positionWithIcon.x > positionWithoutIcon.x)
    }
}
