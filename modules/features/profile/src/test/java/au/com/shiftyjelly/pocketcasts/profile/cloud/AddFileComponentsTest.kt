package au.com.shiftyjelly.pocketcasts.profile.cloud

import android.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import au.com.shiftyjelly.pocketcasts.compose.AppTheme
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import au.com.shiftyjelly.pocketcasts.ui.R as UR

@RunWith(RobolectricTestRunner::class)
class AddFileComponentsTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val colours = listOf(
        AddFileColour(1, 0xFF8F97A4.toInt(), false),
        AddFileColour(2, 0xFFF43E37.toInt(), true),
    )

    @Test
    fun `colour picker forwards a click for every colour`() {
        val selected = mutableListOf<Int>()
        composeTestRule.setContent {
            ThemedContent {
                AddFileColourPicker(
                    colours = colours,
                    imageItem = null,
                    selectedIndex = 1,
                    onColourClick = { selected += it },
                )
            }
        }

        // The hidden image swatch is not clickable, so only the two colours are
        val clickable = composeTestRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals(2, clickable.size)
        composeTestRule.onAllNodes(hasClickAction())[0].performClick()
        composeTestRule.onAllNodes(hasClickAction())[1].performClick()

        assertEquals(listOf(1, 2), selected)
    }

    @Test
    fun `colour picker shows a clickable image swatch when an image is selected`() {
        val selected = mutableListOf<Int>()
        val bitmap = android.graphics.Bitmap.createBitmap(10, 10, android.graphics.Bitmap.Config.ARGB_8888)
        composeTestRule.setContent {
            ThemedContent {
                AddFileColourPicker(
                    colours = colours,
                    imageItem = bitmap,
                    selectedIndex = 1,
                    onColourClick = { selected += it },
                )
            }
        }

        // The image swatch plus the two colours are all clickable
        val clickable = composeTestRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals(3, clickable.size)
        composeTestRule.onAllNodes(hasClickAction())[0].performClick()

        assertEquals(listOf(0), selected)
    }

    @Test
    fun `image button forwards clicks`() {
        var clicks = 0
        composeTestRule.setContent {
            ThemedContent {
                AddFileImageButton(text = "Add Custom Image", onClick = { clicks++ })
            }
        }

        composeTestRule.onNodeWithText("Add Custom Image").performClick()
        assertEquals(1, clicks)
    }

    @Composable
    private fun ThemedContent(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalContext provides ContextThemeWrapper(LocalContext.current, UR.style.ThemeLight)) {
            AppTheme(Theme.ThemeType.LIGHT, content)
        }
    }
}
