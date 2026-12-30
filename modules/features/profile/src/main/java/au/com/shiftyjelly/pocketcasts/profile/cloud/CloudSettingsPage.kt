package au.com.shiftyjelly.pocketcasts.profile.cloud

import android.annotation.SuppressLint
import android.widget.Switch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import au.com.shiftyjelly.pocketcasts.compose.AppThemeWithBackground
import au.com.shiftyjelly.pocketcasts.compose.PreviewRegularDevice
import au.com.shiftyjelly.pocketcasts.compose.bars.ThemedTopAppBar
import au.com.shiftyjelly.pocketcasts.compose.preview.ThemePreviewParameterProvider
import au.com.shiftyjelly.pocketcasts.compose.theme
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@Composable
fun CloudSettingsPage(
    bottomInset: Dp,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CloudSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    CloudSettingsContent(
        uiState = uiState,
        bottomInset = bottomInset,
        onBackPress = onBackPress,
        onAddToUpNextChange = viewModel::setAddToUpNext,
        onDeleteLocalFileChange = viewModel::setDeleteLocalFileAfterPlaying,
        modifier = modifier,
    )
}

@Composable
internal fun CloudSettingsContent(
    uiState: CloudSettingsViewModel.UiState,
    bottomInset: Dp,
    onBackPress: () -> Unit,
    onAddToUpNextChange: (Boolean) -> Unit,
    onDeleteLocalFileChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        ThemedTopAppBar(
            title = stringResource(LR.string.profile_cloud_settings_title),
            onNavigationClick = onBackPress,
            windowInsets = WindowInsets.statusBars,
        )
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = bottomInset),
        ) {
            FileSettingsSection(
                uiState = uiState,
                onAddToUpNextChange = onAddToUpNextChange,
                onDeleteLocalFileChange = onDeleteLocalFileChange,
            )
        }
    }
}

@Composable
private fun FileSettingsSection(
    uiState: CloudSettingsViewModel.UiState,
    onAddToUpNextChange: (Boolean) -> Unit,
    onDeleteLocalFileChange: (Boolean) -> Unit,
) {
    Column {
        SwitchRow(
            primaryText = stringResource(LR.string.profile_cloud_auto_add_to_up_next),
            secondaryText = stringResource(LR.string.profile_cloud_all_files_added),
            checked = uiState.cloudAddToUpNext,
            onCheckedChange = onAddToUpNextChange,
            modifier = Modifier.padding(top = 32.dp),
        )
        SettingsText(
            text = stringResource(LR.string.profile_cloud_after_playing),
            color = MaterialTheme.theme.colors.primaryInteractive01,
            modifier = Modifier.padding(start = 72.dp, top = 32.dp),
        )
        SwitchRow(
            primaryText = stringResource(LR.string.profile_cloud_delete_local_file),
            checked = uiState.deleteLocalFileAfterPlaying,
            onCheckedChange = onDeleteLocalFileChange,
            modifier = Modifier.padding(top = 16.dp),
        )
        Divider(
            color = MaterialTheme.theme.colors.primaryUi05,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
private fun SwitchRow(
    primaryText: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    secondaryText: String? = null,
    enabled: Boolean = true,
) {
    Layout(
        content = {
            Column {
                SettingsText(
                    text = primaryText,
                    color = MaterialTheme.theme.colors.primaryText01,
                )
                if (secondaryText != null) {
                    SettingsText(
                        text = secondaryText,
                        color = MaterialTheme.theme.colors.primaryText02,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            LegacySwitch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = onCheckedChange,
            )
        },
        modifier = modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val startPadding = 72.dp.roundToPx()
        val textEndPadding = 16.dp.roundToPx()
        val switchEndPadding = 32.dp.roundToPx()
        val switch = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val textWidth = (constraints.maxWidth - startPadding - textEndPadding - switch.width - switchEndPadding).coerceAtLeast(0)
        val text = measurables[0].measure(constraints.copy(minWidth = textWidth, maxWidth = textWidth, minHeight = 0))
        val height = text.height
        layout(constraints.maxWidth, height) {
            text.place(startPadding, 0)
            switch.place(constraints.maxWidth - switchEndPadding - switch.width, 0)
        }
    }
}

@SuppressLint("UseSwitchCompatOrMaterialCode")
@Composable
private fun LegacySwitch(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    AndroidView(
        factory = { context -> Switch(context) },
        update = { switch ->
            switch.setOnCheckedChangeListener(null)
            switch.isChecked = checked
            switch.isEnabled = enabled
            switch.setOnCheckedChangeListener { _, isChecked -> onCheckedChange(isChecked) }
        },
    )
}

@Composable
private fun SettingsText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 15.sp,
    textAlign: TextAlign? = null,
) {
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
        textAlign = textAlign,
        style = LocalTextStyle.current.copy(
            lineHeight = TextUnit.Unspecified,
            lineBreak = LineBreak.Paragraph,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        ),
        modifier = modifier,
    )
}

@Composable
private fun Divider(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color),
    )
}

@PreviewRegularDevice
@Composable
private fun CloudSettingsPagePreview(
    @PreviewParameter(ThemePreviewParameterProvider::class) themeType: Theme.ThemeType,
) {
    AppThemeWithBackground(themeType) {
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
