package au.com.shiftyjelly.pocketcasts.podcasts.view.components.ratings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import au.com.shiftyjelly.pocketcasts.compose.components.TextP40
import au.com.shiftyjelly.pocketcasts.compose.theme
import au.com.shiftyjelly.pocketcasts.podcasts.viewmodel.PodcastRatingsViewModel.RatingState
import au.com.shiftyjelly.pocketcasts.podcasts.viewmodel.PodcastRatingsViewModel.Star
import au.com.shiftyjelly.pocketcasts.utils.extensions.abbreviated
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@Composable
fun PodcastRating(
    state: RatingState.Loaded,
    modifier: Modifier = Modifier,
) {
    val contentDescription = stringResource(LR.string.podcast_star_rating_content_description) +
        if (state.noRatings) {
            ", ${stringResource(LR.string.no_ratings)}"
        } else {
            ", ${state.roundedAverage}, (${state.total?.abbreviated})"
        }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
            }
            .padding(8.dp),
    ) {
        Stars(
            stars = state.stars,
            color = MaterialTheme.theme.colors.primaryUi05Selected,
        )

        if (!state.noRatings) {
            TextP40(
                text = state.roundedAverage,
                modifier = Modifier.padding(start = 4.dp),
                fontWeight = FontWeight.W700,
            )
        }

        TextP40(
            text = if (state.noRatings) stringResource(LR.string.no_ratings) else "(${state.total?.abbreviated})",
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

@Composable
private fun Stars(
    stars: List<Star>,
    color: Color,
) {
    Row(
        horizontalArrangement = Arrangement.Start,
    ) {
        stars.forEach { star ->
            Icon(
                imageVector = star.icon,
                contentDescription = null,
                tint = color,
            )
        }
    }
}
