package au.com.shiftyjelly.pocketcasts.podcasts.view.podcast

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import au.com.shiftyjelly.pocketcasts.compose.AppTheme
import au.com.shiftyjelly.pocketcasts.models.entity.PodcastRatings
import au.com.shiftyjelly.pocketcasts.podcasts.viewmodel.PodcastRatingsViewModel.RatingState
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PodcastRatingOrSpacingTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `loading renders without crashing and shows no rating`() {
        setContent(RatingState.Loading)

        composeTestRule.onNodeWithContentDescription("Podcast Star Rating").assertDoesNotExist()
    }

    @Test
    fun `error renders without crashing and shows no rating`() {
        setContent(RatingState.Error)

        composeTestRule.onNodeWithContentDescription("Podcast Star Rating").assertDoesNotExist()
    }

    @Test
    fun `loaded without ratings shows the no ratings text and is not clickable`() {
        setContent(RatingState.Loaded(PodcastRatings(podcastUuid = "1", average = null, total = null)))

        // SubcomposeLayout also composes a measurement dummy, so there are two identical rating nodes.
        composeTestRule.onAllNodesWithText("No ratings")[0].assertExists()
        composeTestRule
            .onAllNodesWithContentDescription("Podcast Star Rating, No ratings")[0]
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @Test
    fun `loaded with ratings shows the average and count and is not clickable`() {
        setContent(RatingState.Loaded(PodcastRatings(podcastUuid = "1", average = 4.5, total = 1200)))

        composeTestRule.onNodeWithText("4.5").assertExists()
        composeTestRule.onNodeWithText("(1.2K)").assertExists()
        composeTestRule
            .onNodeWithContentDescription("Podcast Star Rating, 4.5, (1.2K)")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    private fun setContent(rating: RatingState) {
        composeTestRule.setContent {
            AppTheme(Theme.ThemeType.LIGHT) {
                PodcastRatingOrSpacing(rating = rating)
            }
        }
    }
}
