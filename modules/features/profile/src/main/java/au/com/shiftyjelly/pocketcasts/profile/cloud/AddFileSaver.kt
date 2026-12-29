package au.com.shiftyjelly.pocketcasts.profile.cloud

import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.repositories.file.FileStorage
import au.com.shiftyjelly.pocketcasts.utils.FileUtil
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject

internal enum class ArtworkUpdate { ReplaceImage, RemoveImage, KeepImage }

internal class AddFileSaver @Inject constructor(
    private val fileStorage: FileStorage,
) {
    /**
     * Copies the stream returned by [openInputStream] into [outFile]. If the copy fails, including when the
     * stream cannot be opened at all, the partially written file and [imageFile] are deleted so a failed add
     * leaves nothing behind, then the error is rethrown.
     */
    fun copyToFile(outFile: File, imageFile: File?, openInputStream: () -> InputStream?) {
        try {
            val inputStream = openInputStream() ?: throw IOException("Could not open the file to copy")
            FileOutputStream(outFile).use { fileOutputStream ->
                inputStream.use {
                    val buffer = ByteArray(1024)
                    var length = it.read(buffer)
                    while (length != -1) {
                        fileOutputStream.write(buffer, 0, length)
                        length = it.read(buffer)
                    }
                }
            }
        } catch (t: Throwable) {
            FileUtil.deleteFileByPath(outFile.absolutePath)
            imageFile?.let { FileUtil.deleteFileByPath(it.absolutePath) }
            throw t
        }
    }

    /**
     * Decides how an edit handles the episode's artwork. Only a selected colour may remove the existing
     * image; a custom image whose bitmap has not loaded (or failed) must leave the artwork untouched.
     */
    fun updateArtworkDecision(isCustomImageSelected: Boolean, hasBitmap: Boolean): ArtworkUpdate = when {
        !isCustomImageSelected -> ArtworkUpdate.RemoveImage
        hasBitmap -> ArtworkUpdate.ReplaceImage
        else -> ArtworkUpdate.KeepImage
    }

    /** Deletes the episode's custom image file, but only when it lives inside the app's own cloud image directory. */
    fun deleteCustomImageFile(userEpisode: UserEpisode) {
        val artworkUrl = userEpisode.artworkUrl ?: return
        val cloudImageDir = fileStorage.getOrCreateCloudFileImage(userEpisode.uuid)?.parentFile ?: return
        val oldImageFile = File(artworkUrl)
        if (oldImageFile.parentFile?.canonicalFile == cloudImageDir.canonicalFile) {
            FileUtil.deleteFileByPath(oldImageFile.absolutePath)
        }
    }
}
