package au.com.shiftyjelly.pocketcasts.repositories.transcription

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class WhisperVttWriterTest {

    @Test
    fun `writes header and cues with timestamps`() {
        val segments = listOf(
            TranscriptSegment(startMs = 0, endMs = 1500, text = "Hello there"),
            TranscriptSegment(startMs = 1500, endMs = 65_000, text = "General Kenobi"),
        )

        val vtt = WhisperVttWriter.write(segments)

        assertEquals(
            """
            WEBVTT

            00:00:00.000 --> 00:00:01.500
            Hello there

            00:00:01.500 --> 00:01:05.000
            General Kenobi

            """.trimIndent() + "\n",
            vtt,
        )
    }

    @Test
    fun `skips blank segments and clamps negative times`() {
        val segments = listOf(
            TranscriptSegment(startMs = -500, endMs = 0, text = "   "),
            TranscriptSegment(startMs = 1000, endMs = 2000, text = "Real content"),
        )

        val vtt = WhisperVttWriter.write(segments)

        assertEquals("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nReal content\n\n", vtt)
    }

    @Test
    fun `timestamps use ASCII digits regardless of the default locale`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            val segments = listOf(TranscriptSegment(startMs = 3_661_500, endMs = 3_662_000, text = "Late"))

            val vtt = WhisperVttWriter.write(segments)

            assertEquals("WEBVTT\n\n01:01:01.500 --> 01:01:02.000\nLate\n\n", vtt)
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `formats multi-hour timestamps`() {
        val segments = listOf(TranscriptSegment(startMs = 3_661_500, endMs = 3_662_000, text = "Late"))

        val vtt = WhisperVttWriter.write(segments)

        assertEquals("WEBVTT\n\n01:01:01.500 --> 01:01:02.000\nLate\n\n", vtt)
    }
}
