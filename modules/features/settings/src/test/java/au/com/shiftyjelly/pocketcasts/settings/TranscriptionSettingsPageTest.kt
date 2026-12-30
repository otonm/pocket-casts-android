package au.com.shiftyjelly.pocketcasts.settings

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import au.com.shiftyjelly.pocketcasts.compose.AppTheme
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelDownloadState
import au.com.shiftyjelly.pocketcasts.repositories.transcription.ModelModelState
import au.com.shiftyjelly.pocketcasts.settings.viewmodel.TranscriptionSettingsViewModel.UiState
import au.com.shiftyjelly.pocketcasts.ui.theme.Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TranscriptionSettingsPageTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val autoTranscribeChanges = mutableListOf<Boolean>()
    private val chargingChanges = mutableListOf<Boolean>()
    private var cancelModelDownloadClicks = 0

    @Test
    fun `shows the automatic transcription switches`() {
        setContent()

        composeTestRule.onNodeWithText("Auto-transcribe downloads").assertExists()
        composeTestRule.onNodeWithText("Only when charging").assertExists()
    }

    @Test
    fun `the model hint replaces the description while auto-transcribe is on and the model is missing`() {
        setContent(modelState = ModelModelState.NOT_DOWNLOADED, isAutoTranscribeEnabled = true)

        composeTestRule.onNodeWithText("Download the model to transcribe automatically").assertExists()
        composeTestRule.onNodeWithText("Transcribe downloaded episodes on this device").assertDoesNotExist()
    }

    @Test
    fun `the normal description shows while auto-transcribe is off`() {
        setContent(modelState = ModelModelState.NOT_DOWNLOADED, isAutoTranscribeEnabled = false)

        composeTestRule.onNodeWithText("Transcribe downloaded episodes on this device").assertExists()
        composeTestRule.onNodeWithText("Download the model to transcribe automatically").assertDoesNotExist()
    }

    @Test
    fun `the charging switch is disabled while auto-transcribe is off`() {
        setContent(isAutoTranscribeEnabled = false)

        composeTestRule.onNodeWithText("Only when charging").assertIsNotEnabled()
    }

    @Test
    fun `the charging switch is enabled while auto-transcribe is on`() {
        setContent(isAutoTranscribeEnabled = true)

        composeTestRule.onNodeWithText("Only when charging").assertIsEnabled()
    }

    @Test
    fun `tapping the auto-transcribe switch passes the new value`() {
        setContent(isAutoTranscribeEnabled = false)

        composeTestRule.onNodeWithText("Auto-transcribe downloads").performScrollTo().performClick()

        assertEquals(listOf(true), autoTranscribeChanges)
    }

    @Test
    fun `tapping the charging switch passes the new value while auto-transcribe is on`() {
        setContent(isAutoTranscribeEnabled = true, isOnlyWhenChargingEnabled = false)

        composeTestRule.onNodeWithText("Only when charging").performScrollTo().performClick()

        assertEquals(listOf(true), chargingChanges)
    }

    @Test
    fun `the download button shows while the model is missing and no download runs`() {
        setContent(modelState = ModelModelState.NOT_DOWNLOADED)

        composeTestRule.onNodeWithText("Download").assertExists()
        composeTestRule.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun `a waiting download shows the waiting text and a cancel button instead of download`() {
        setContent(
            modelState = ModelModelState.NOT_DOWNLOADED,
            downloadState = ModelDownloadState.WaitingForNetwork,
        )

        composeTestRule.onNodeWithText("Waiting for a connection").assertExists()
        composeTestRule.onNodeWithText("Cancel").assertExists()
        composeTestRule.onNodeWithText("Download").assertDoesNotExist()
    }

    @Test
    fun `tapping cancel on a waiting download passes the click`() {
        setContent(
            modelState = ModelModelState.NOT_DOWNLOADED,
            downloadState = ModelDownloadState.WaitingForNetwork,
        )

        composeTestRule.onNodeWithText("Cancel").performClick()

        assertEquals(1, cancelModelDownloadClicks)
    }

    @Test
    fun `a cancellable download shows the percentage, a determinate progress bar and cancel`() {
        setContent(
            modelState = ModelModelState.NOT_DOWNLOADED,
            downloadState = ModelDownloadState.Downloading(percent = 42, isCancellable = true),
        )

        composeTestRule.onNodeWithText("Downloading transcription model… 42%").assertExists()
        composeTestRule.onNode(isDeterminateProgressBar()).assertExists()
        composeTestRule.onNodeWithText("Cancel").assertExists()
        composeTestRule.onNodeWithText("Download").assertDoesNotExist()
    }

    @Test
    fun `a download started by a transcription job shows no cancel button`() {
        setContent(
            modelState = ModelModelState.NOT_DOWNLOADED,
            downloadState = ModelDownloadState.Downloading(percent = 42, isCancellable = false),
        )

        composeTestRule.onNodeWithText("Downloading transcription model… 42%").assertExists()
        composeTestRule.onNode(isDeterminateProgressBar()).assertExists()
        composeTestRule.onNodeWithText("Cancel").assertDoesNotExist()
        composeTestRule.onNodeWithText("Download").assertDoesNotExist()
    }

    @Test
    fun `a failed download shows its message and the download button to try again`() {
        setContent(
            modelState = ModelModelState.NOT_DOWNLOADED,
            downloadState = ModelDownloadState.Failed("boom"),
        )

        composeTestRule.onNodeWithText("boom").assertExists()
        composeTestRule.onNodeWithText("Download").assertExists()
        composeTestRule.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun `a stale failed download is not shown once the model is ready`() {
        setContent(
            modelState = ModelModelState.READY,
            downloadState = ModelDownloadState.Failed("boom"),
        )

        composeTestRule.onNodeWithText("boom").assertDoesNotExist()
        composeTestRule.onNodeWithText("Download").assertDoesNotExist()
    }

    private fun isDeterminateProgressBar() = SemanticsMatcher("has a determinate progress bar") {
        val info = it.config.getOrElseNullable(SemanticsProperties.ProgressBarRangeInfo) { null }
        info != null && info !== ProgressBarRangeInfo.Indeterminate
    }

    private fun setContent(
        modelState: ModelModelState? = ModelModelState.NOT_DOWNLOADED,
        isAutoTranscribeEnabled: Boolean = false,
        isOnlyWhenChargingEnabled: Boolean = false,
        downloadState: ModelDownloadState = ModelDownloadState.Idle,
    ) {
        composeTestRule.setContent {
            AppTheme(Theme.ThemeType.LIGHT) {
                TranscriptionSettingsPage(
                    uiState = UiState(
                        modelState = modelState,
                        isAutoTranscribeEnabled = isAutoTranscribeEnabled,
                        isOnlyWhenChargingEnabled = isOnlyWhenChargingEnabled,
                        modelDownloadState = downloadState,
                    ),
                    onDownloadModel = {},
                    onCancelModelDownload = { cancelModelDownloadClicks++ },
                    onDeleteModel = {},
                    onAutoTranscribeChange = { autoTranscribeChanges += it },
                    onOnlyWhenChargingChange = { chargingChanges += it },
                    onCancelJob = {},
                    onDismissJob = {},
                    onBackPress = {},
                    bottomInset = 0.dp,
                )
            }
        }
    }
}
