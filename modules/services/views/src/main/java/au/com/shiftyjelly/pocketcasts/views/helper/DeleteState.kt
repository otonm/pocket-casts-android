package au.com.shiftyjelly.pocketcasts.views.helper

import android.content.res.Resources
import au.com.shiftyjelly.pocketcasts.localization.extensions.getStringPlural
import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.repositories.playback.PlaybackManager
import au.com.shiftyjelly.pocketcasts.repositories.podcast.UserEpisodeManager
import au.com.shiftyjelly.pocketcasts.views.R
import au.com.shiftyjelly.pocketcasts.views.dialog.ConfirmationDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import au.com.shiftyjelly.pocketcasts.localization.R as LR

sealed class DeleteState {
    object DeviceOnly : DeleteState()
}

object CloudDeleteHelper {
    fun getDeleteState(episode: UserEpisode): DeleteState {
        return DeleteState.DeviceOnly
    }

    fun deleteEpisode(
        episode: UserEpisode,
        playbackManager: PlaybackManager,
        userEpisodeManager: UserEpisodeManager,
        applicationScope: CoroutineScope,
    ) {
        applicationScope.launch {
            userEpisodeManager.delete(episode, playbackManager)
        }
    }

    fun getDeleteDialog(episode: UserEpisode, deleteState: DeleteState, deleteFunction: (UserEpisode, DeleteState) -> Unit, resources: Resources): ConfirmationDialog {
        val listDeleteFunction: (List<UserEpisode>, DeleteState) -> Unit = { episodes, state ->
            deleteFunction(episodes.first(), state)
        }
        return getDeleteDialog(listOf(episode), deleteState, listDeleteFunction, resources)
    }

    fun getDeleteDialog(episodes: List<UserEpisode>, deleteState: DeleteState, deleteFunction: (List<UserEpisode>, DeleteState) -> Unit, resources: Resources): ConfirmationDialog {
        return ConfirmationDialog()
            .setTitle(resources.getString(LR.string.profile_delete_from_device_title))
            .setSummary(resources.getStringPlural(count = episodes.size, singular = LR.string.profile_cloud_delete_files_singular, plural = LR.string.profile_cloud_delete_files_plural))
            .setIconId(R.drawable.ic_delete)
            .setIconTint(null)
            .setButtonType(ConfirmationDialog.ButtonType.Danger(resources.getString(LR.string.profile_delete_from_device)))
            .setOnConfirm { deleteFunction(episodes, DeleteState.DeviceOnly) }
    }
}
