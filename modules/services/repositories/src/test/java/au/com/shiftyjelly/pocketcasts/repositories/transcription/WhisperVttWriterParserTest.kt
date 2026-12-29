package au.com.shiftyjelly.pocketcasts.repositories.transcription

import au.com.shiftyjelly.pocketcasts.models.to.TranscriptEntry
import au.com.shiftyjelly.pocketcasts.repositories.transcript.WebVttParser
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(manifest = Config.NONE)
@RunWith(RobolectricTestRunner::class)
class WhisperVttWriterParserTest {

    @Test
    fun `markup-sensitive text round trips through WebVttParser`() {
        val segments = listOf(
            TranscriptSegment(startMs = 0, endMs = 2_000, text = "Q&A with AT&T today"),
            TranscriptSegment(startMs = 2_000, endMs = 4_000, text = "a < b > c"),
            TranscriptSegment(startMs = 4_000, endMs = 6_000, text = "5 --> 6"),
        )

        val vtt = WhisperVttWriter.write(segments)
        val entries = WebVttParser().parse(Buffer().writeUtf8(vtt)).getOrThrow()
        val texts = entries.filterIsInstance<TranscriptEntry.Text>()

        assertEquals(listOf("Q&A with AT&T today", "a < b > c", "5 --> 6"), texts.map { it.value })
        assertEquals(listOf(0L, 2_000L, 4_000L), texts.map { it.startTimeMs })
    }
}
