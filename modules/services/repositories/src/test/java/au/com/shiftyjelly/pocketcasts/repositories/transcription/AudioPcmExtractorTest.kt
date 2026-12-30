package au.com.shiftyjelly.pocketcasts.repositories.transcription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioPcmExtractorTest {

    @Test
    fun `the percent is the decoded position over the duration as an integer`() {
        assertEquals(0, extractionPercent(positionUs = 0, durationUs = 1_000_000))
        assertEquals(50, extractionPercent(positionUs = 500_000, durationUs = 1_000_000))
        assertEquals(99, extractionPercent(positionUs = 999_999, durationUs = 1_000_000))
        assertEquals(100, extractionPercent(positionUs = 1_000_000, durationUs = 1_000_000))
    }

    @Test
    fun `the percent is clamped to 0 to 100`() {
        assertEquals(0, extractionPercent(positionUs = -5, durationUs = 1_000_000))
        assertEquals(100, extractionPercent(positionUs = 3_000_000, durationUs = 1_000_000))
    }

    @Test
    fun `an unknown duration reports no progress at all`() {
        assertNull(extractionPercent(positionUs = 500_000, durationUs = 0))
        assertNull(extractionPercent(positionUs = 500_000, durationUs = -1))
    }
}
