package au.com.shiftyjelly.pocketcasts.repositories.transcription

import org.junit.Assert.assertEquals
import org.junit.Test

class WhisperTranscriberTest {

    @Test
    fun `maps piece progress onto the whole episode`() {
        assertEquals(25, WhisperTranscriber.overallPercent(pieceStartMs = 300_000, pieceEndMs = 600_000, piecePercent = 0, durationMs = 1_200_000))
        assertEquals(37, WhisperTranscriber.overallPercent(pieceStartMs = 300_000, pieceEndMs = 600_000, piecePercent = 50, durationMs = 1_200_000))
        assertEquals(50, WhisperTranscriber.overallPercent(pieceStartMs = 300_000, pieceEndMs = 600_000, piecePercent = 100, durationMs = 1_200_000))
    }

    @Test
    fun `returns zero when the duration is unknown`() {
        assertEquals(0, WhisperTranscriber.overallPercent(pieceStartMs = 0, pieceEndMs = 300_000, piecePercent = 50, durationMs = null))
        assertEquals(0, WhisperTranscriber.overallPercent(pieceStartMs = 0, pieceEndMs = 300_000, piecePercent = 50, durationMs = 0))
    }

    @Test
    fun `clamps to 0 to 100`() {
        assertEquals(0, WhisperTranscriber.overallPercent(pieceStartMs = 0, pieceEndMs = 600_000, piecePercent = -50, durationMs = 600_000))
        assertEquals(100, WhisperTranscriber.overallPercent(pieceStartMs = 0, pieceEndMs = 600_000, piecePercent = 150, durationMs = 600_000))
    }
}
