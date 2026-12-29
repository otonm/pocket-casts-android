package au.com.shiftyjelly.pocketcasts.profile.cloud

import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.repositories.file.FileStorage
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class AddFileSaverTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val fileStorage = mock<FileStorage>()
    private val addFileSaver = AddFileSaver(fileStorage)

    private val episode = UserEpisode(uuid = "file-uuid", publishedDate = Date())

    @Test
    fun `a null input stream fails and leaves no files behind`() {
        val outFile = tempFolder.newFile("episode.mp3")
        val imageFile = tempFolder.newFile("image.png")

        try {
            addFileSaver.copyToFile(outFile, imageFile) { null }
            fail("Expected the copy to fail")
        } catch (e: IOException) {
            // expected
        }

        assertFalse(outFile.exists())
        assertFalse(imageFile.exists())
    }

    @Test
    fun `an opener that throws leaves no files behind, including the image`() {
        val outFile = tempFolder.newFile("episode.mp3")
        val imageFile = tempFolder.newFile("image.png")

        try {
            addFileSaver.copyToFile(outFile, imageFile) { throw FileNotFoundException("no access") }
            fail("Expected the copy to fail")
        } catch (e: FileNotFoundException) {
            // expected
        }

        assertFalse(outFile.exists())
        assertFalse(imageFile.exists())
    }

    @Test
    fun `a failed copy leaves no output or image file behind`() {
        val outFile = tempFolder.newFile("episode.mp3")
        val imageFile = tempFolder.newFile("image.png")

        try {
            addFileSaver.copyToFile(outFile, imageFile) { failingStream(bytesBeforeFailure = 0) }
            fail("Expected the copy to fail")
        } catch (e: IllegalStateException) {
            // expected
        }

        assertFalse(outFile.exists())
        assertFalse(imageFile.exists())
    }

    @Test
    fun `a copy that fails after writing some bytes leaves no output or image file behind`() {
        val outFile = tempFolder.newFile("episode.mp3")
        val imageFile = tempFolder.newFile("image.png")

        try {
            addFileSaver.copyToFile(outFile, imageFile) { failingStream(bytesBeforeFailure = 2048) }
            fail("Expected the copy to fail")
        } catch (e: IllegalStateException) {
            // expected
        }

        assertFalse(outFile.exists())
        assertFalse(imageFile.exists())
    }

    @Test
    fun `a successful copy writes the content and keeps the image file`() {
        val outFile = File(tempFolder.root, "episode.mp3")
        val imageFile = tempFolder.newFile("image.png")
        val content = ByteArray(5000) { it.toByte() }

        addFileSaver.copyToFile(outFile, imageFile) { content.inputStream() }

        assertTrue(outFile.exists())
        assertTrue(outFile.readBytes().contentEquals(content))
        assertTrue(imageFile.exists())
    }

    @Test
    fun `a selected colour removes the existing image`() {
        assertEquals(ArtworkUpdate.RemoveImage, addFileSaver.updateArtworkDecision(isCustomImageSelected = false, hasBitmap = true))
    }

    @Test
    fun `a selected colour removes the image even when no image exists`() {
        assertEquals(ArtworkUpdate.RemoveImage, addFileSaver.updateArtworkDecision(isCustomImageSelected = false, hasBitmap = false))
    }

    @Test
    fun `a custom image with a bitmap replaces the image`() {
        assertEquals(ArtworkUpdate.ReplaceImage, addFileSaver.updateArtworkDecision(isCustomImageSelected = true, hasBitmap = true))
    }

    @Test
    fun `a custom image without a bitmap keeps the image untouched`() {
        assertEquals(ArtworkUpdate.KeepImage, addFileSaver.updateArtworkDecision(isCustomImageSelected = true, hasBitmap = false))
    }

    @Test
    fun `replacing a custom image removes the old image file from the cloud image directory`() {
        val cloudDir = tempFolder.newFolder("cloud")
        whenever(fileStorage.getOrCreateCloudFileImage(episode.uuid)).thenReturn(File(cloudDir, "${episode.uuid}_imagefile"))
        val oldImageFile = File(cloudDir, "old_imagefile").apply { writeText("old") }
        episode.artworkUrl = oldImageFile.absolutePath

        addFileSaver.deleteCustomImageFile(episode)

        assertFalse(oldImageFile.exists())
    }

    @Test
    fun `an image outside the cloud image directory is never deleted`() {
        val cloudDir = tempFolder.newFolder("cloud")
        whenever(fileStorage.getOrCreateCloudFileImage(episode.uuid)).thenReturn(File(cloudDir, "${episode.uuid}_imagefile"))
        val outsideFile = File(tempFolder.newFolder("other"), "image.png").apply { writeText("keep me") }
        episode.artworkUrl = outsideFile.absolutePath

        addFileSaver.deleteCustomImageFile(episode)

        assertTrue(outsideFile.exists())
    }

    @Test
    fun `a server image url is never deleted as a file`() {
        val cloudDir = tempFolder.newFolder("cloud")
        whenever(fileStorage.getOrCreateCloudFileImage(episode.uuid)).thenReturn(File(cloudDir, "${episode.uuid}_imagefile"))
        episode.artworkUrl = "https://example.com/image.png"

        addFileSaver.deleteCustomImageFile(episode)

        // nothing local was touched
        assertEquals(0, cloudDir.listFiles()?.size)
    }

    private fun failingStream(bytesBeforeFailure: Int): InputStream {
        return object : InputStream() {
            private var supplied = 0

            override fun read(): Int {
                if (supplied >= bytesBeforeFailure) {
                    throw IllegalStateException("copy failed")
                }
                supplied++
                return 1
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (supplied >= bytesBeforeFailure) {
                    throw IllegalStateException("copy failed")
                }
                val count = minOf(len, bytesBeforeFailure - supplied)
                supplied += count
                for (i in 0 until count) {
                    b[off + i] = i.toByte()
                }
                return count
            }
        }
    }
}
