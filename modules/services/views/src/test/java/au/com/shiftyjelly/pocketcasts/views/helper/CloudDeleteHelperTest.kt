package au.com.shiftyjelly.pocketcasts.views.helper

import android.os.Looper
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.models.type.EpisodeDownloadStatus
import au.com.shiftyjelly.pocketcasts.models.type.UserEpisodeServerStatus
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.UserEpisodeManager
import au.com.shiftyjelly.pocketcasts.views.dialog.HiltShimActivity
import au.com.shiftyjelly.pocketcasts.views.dialog.HiltShimApplication
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyBlocking
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import au.com.shiftyjelly.pocketcasts.localization.R as LR

@RunWith(RobolectricTestRunner::class)
@Config(application = HiltShimApplication::class)
class CloudDeleteHelperTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val playbackManager = mock<PlaybackManager>()
    private val userEpisodeManager = mock<UserEpisodeManager>()

    @Test
    fun `delete state is device only whatever the server status`() {
        assertEquals(DeleteState.DeviceOnly, CloudDeleteHelper.getDeleteState(userEpisode(downloaded = true, uploaded = true)))
        assertEquals(DeleteState.DeviceOnly, CloudDeleteHelper.getDeleteState(userEpisode(downloaded = true, uploaded = false)))
        assertEquals(DeleteState.DeviceOnly, CloudDeleteHelper.getDeleteState(userEpisode(downloaded = false, uploaded = true)))
    }

    @Test
    fun `deleting a local episode removes the file and its row`() {
        val episode = userEpisode(downloaded = true, uploaded = false)

        delete(episode)

        verifyBlocking(userEpisodeManager) { delete(episode, playbackManager) }
    }

    @Test
    fun `deleting an uploaded episode still removes the file and its row without the server`() {
        val episode = userEpisode(downloaded = true, uploaded = true)

        delete(episode)

        verifyBlocking(userEpisodeManager) { delete(episode, playbackManager) }
    }

    @Test
    fun `delete dialog offers only the device action and never mentions the cloud`() {
        val chosenStates = mutableListOf<DeleteState>()
        val episodes = listOf(userEpisode(downloaded = true, uploaded = true))
        val controller = Robolectric.buildActivity(HiltShimActivity::class.java).setup()
        val fragmentManager = controller.get().supportFragmentManager
        val resources = controller.get().resources

        val dialog = CloudDeleteHelper.getDeleteDialog(episodes, DeleteState.DeviceOnly, { _, state -> chosenStates += state }, resources)
        dialog.show(fragmentManager, "delete_warning")
        shadowOf(Looper.getMainLooper()).idle()

        composeRule.onNodeWithText(resources.getString(LR.string.profile_delete_from_cloud_title)).assertDoesNotExist()
        composeRule.onNodeWithText(resources.getString(LR.string.profile_delete_from_cloud)).assertDoesNotExist()
        composeRule.onNodeWithText(resources.getString(LR.string.profile_delete_everywhere)).assertDoesNotExist()

        composeRule.onNodeWithText(resources.getString(LR.string.profile_delete_from_device)).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf(DeleteState.DeviceOnly), chosenStates)
    }

    private fun delete(episode: UserEpisode) {
        CloudDeleteHelper.deleteEpisode(
            episode = episode,
            playbackManager = playbackManager,
            userEpisodeManager = userEpisodeManager,
            applicationScope = CoroutineScope(Dispatchers.Unconfined),
        )
    }

    private fun userEpisode(downloaded: Boolean, uploaded: Boolean) = UserEpisode(
        uuid = "file",
        publishedDate = Date(),
        downloadStatus = if (downloaded) EpisodeDownloadStatus.Downloaded else EpisodeDownloadStatus.DownloadNotRequested,
        serverStatus = if (uploaded) UserEpisodeServerStatus.UPLOADED else UserEpisodeServerStatus.LOCAL,
    )
}
