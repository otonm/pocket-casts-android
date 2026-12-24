package au.com.shiftyjelly.pocketcasts.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import au.com.shiftyjelly.pocketcasts.BuildConfig
import au.com.shiftyjelly.pocketcasts.component.TvModal
import au.com.shiftyjelly.pocketcasts.component.TvModalButton
import au.com.shiftyjelly.pocketcasts.component.TvModalSurface
import au.com.shiftyjelly.pocketcasts.theme.TvTheme
import au.com.shiftyjelly.pocketcasts.theme.tvColors
import au.com.shiftyjelly.pocketcasts.theme.tvTypography
import au.com.shiftyjelly.pocketcasts.images.R as IR
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@Composable
fun TvProfileModal(
    onDismissRequest: () -> Unit,
    onStarredEpisodes: () -> Unit,
    onListeningHistory: () -> Unit,
    onFiles: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvModal(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) {
        TvProfileModalContent(
            onStarredEpisodes = {
                dismiss()
                onStarredEpisodes()
            },
            onListeningHistory = {
                dismiss()
                onListeningHistory()
            },
            onFiles = {
                dismiss()
                onFiles()
            },
            onSettings = {
                dismiss()
                onSettings()
            },
        )
    }
}

@Composable
private fun ColumnScope.TvProfileModalContent(
    onStarredEpisodes: () -> Unit,
    onListeningHistory: () -> Unit,
    onFiles: () -> Unit,
    onSettings: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    TvProfileModalAvatarPlaceholder(modifier = Modifier.size(AvatarSize))
    TvModalButton(
        text = stringResource(LR.string.tv_profile_starred_episodes),
        onClick = onStarredEpisodes,
        modifier = Modifier.focusRequester(focusRequester),
    )
    TvModalButton(
        text = stringResource(LR.string.profile_navigation_listening_history),
        onClick = onListeningHistory,
    )
    TvModalButton(
        text = stringResource(LR.string.profile_navigation_files),
        onClick = onFiles,
    )
    TvModalButton(
        text = stringResource(LR.string.settings),
        onClick = onSettings,
    )

    Text(
        text = stringResource(
            LR.string.settings_version,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE.toString(),
        ),
        color = MaterialTheme.tvColors.textSecondary,
        style = MaterialTheme.tvTypography.caption1,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun TvProfileModalAvatarPlaceholder(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(MaterialTheme.tvColors.backgroundOverlay, CircleShape),
    ) {
        Icon(
            painter = painterResource(IR.drawable.ic_profile),
            contentDescription = null,
            tint = MaterialTheme.tvColors.textPrimary,
            modifier = Modifier.size(27.dp),
        )
    }
}

private val AvatarSize = 60.dp

@Preview
@Composable
private fun TvProfileModalPreview() {
    TvTheme {
        TvModalSurface {
            TvProfileModalContent(
                onStarredEpisodes = {},
                onListeningHistory = {},
                onFiles = {},
                onSettings = {},
            )
        }
    }
}
