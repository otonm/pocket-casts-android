package au.com.shiftyjelly.pocketcasts.profile.cloud

import android.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import au.com.shiftyjelly.pocketcasts.compose.AppTheme
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import au.com.shiftyjelly.pocketcasts.ui.R as UR

@RunWith(RobolectricTestRunner::class)
class CloudSettingsPageTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `renders the two file settings and nothing else`() {
        composeTestRule.setContent {
            ThemedContent {
                CloudSettingsContent(
                    uiState = CloudSettingsViewModel.UiState(
                        cloudAddToUpNext = true,
                        deleteLocalFileAfterPlaying = false,
                    ),
                    bottomInset = 0.dp,
                    onBackPress = {},
                    onAddToUpNextChange = {},
                    onDeleteLocalFileChange = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Files Settings").assertExists()
        composeTestRule.onNodeWithText("Auto add to Up Next").assertExists()
        composeTestRule.onNodeWithText("All files added to your files will be added to Up Next.").assertExists()
        composeTestRule.onNodeWithText("After playing").assertExists()
        composeTestRule.onNodeWithText("Delete local file").assertExists()
        composeTestRule.onNodeWithText("Plus features").assertDoesNotExist()
        composeTestRule.onNodeWithText("Auto upload to cloud").assertDoesNotExist()
    }

    @Composable
    private fun ThemedContent(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalContext provides ContextThemeWrapper(LocalContext.current, UR.style.ThemeLight)) {
            AppTheme(Theme.ThemeType.LIGHT, content)
        }
    }
}
