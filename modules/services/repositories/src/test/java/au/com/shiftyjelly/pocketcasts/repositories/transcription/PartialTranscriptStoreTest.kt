package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class PartialTranscriptStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var audioFile: File
    private lateinit var store: PartialTranscriptStore

    @Before
    fun setUp() {
        val context = mock<Context>()
        whenever(context.cacheDir).thenReturn(tempFolder.root)
        store = PartialTranscriptStore(context)
        audioFile = tempFolder.newFile("episode.mp3").apply { writeBytes(ByteArray(1024)) }
    }

    @Test
    fun `round trips segments, next start and language`() = runTest {
        val partial = PartialTranscript(
            segments = listOf(
                TranscriptSegment(0, 1500, "Hello"),
                TranscriptSegment(1500, 3000, "world"),
            ),
            nextStartMs = 300_000,
            language = "en",
        )

        store.save("ep-1", audioFile, partial)

        assertEquals(partial, store.load("ep-1", audioFile))
    }

    @Test
    fun `round trips no segments and an empty language`() = runTest {
        val partial = PartialTranscript(segments = emptyList(), nextStartMs = 60_000, language = null)

        store.save("ep-1", audioFile, partial)

        assertEquals(partial, store.load("ep-1", audioFile))
    }

    @Test
    fun `returns null when the audio file changed`() = runTest {
        val partial = PartialTranscript(listOf(TranscriptSegment(0, 1500, "Hello")), 60_000, "en")
        store.save("ep-1", audioFile, partial)

        audioFile.writeBytes(ByteArray(2048))

        assertNull(store.load("ep-1", audioFile))
    }

    @Test
    fun `returns null when the audio file's last modified time changed`() = runTest {
        val partial = PartialTranscript(listOf(TranscriptSegment(0, 1500, "Hello")), 60_000, "en")
        store.save("ep-1", audioFile, partial)

        audioFile.setLastModified(audioFile.lastModified() + 10_000)

        assertNull(store.load("ep-1", audioFile))
    }

    @Test
    fun `returns null when the file is missing`() = runTest {
        assertNull(store.load("ep-1", audioFile))
    }

    @Test
    fun `returns null for a malformed file`() = runTest {
        writeGarbage("not a header")

        assertNull(store.load("ep-1", audioFile))
    }

    @Test
    fun `returns null for a malformed segment row`() = runTest {
        val header = listOf("1", audioFile.length().toString(), audioFile.lastModified().toString(), "60000", "en")
        writeGarbage((header + listOf("missing-tabs")).joinToString("\n"))

        assertNull(store.load("ep-1", audioFile))
    }

    @Test
    fun `delete removes the partial`() = runTest {
        store.save("ep-1", audioFile, PartialTranscript(emptyList(), 60_000, null))

        store.delete("ep-1")

        assertNull(store.load("ep-1", audioFile))
    }

    private fun writeGarbage(content: String) {
        val file = partialFile()
        file.parentFile?.mkdirs()
        file.writeText(content)
    }

    private fun partialFile(): File = File(tempFolder.root, "whisper-transcription/ep-1.partial")
}
