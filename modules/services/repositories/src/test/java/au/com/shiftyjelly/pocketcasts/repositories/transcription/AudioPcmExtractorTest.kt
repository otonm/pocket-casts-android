package au.com.shiftyjelly.pocketcasts.repositories.transcription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun `buffers starting before the range start are discarded`() {
        assertTrue(shouldDiscardBuffer(presentationTimeUs = 999_999, startUs = 1_000_000))
        assertFalse(shouldDiscardBuffer(presentationTimeUs = 1_000_000, startUs = 1_000_000))
        assertFalse(shouldDiscardBuffer(presentationTimeUs = 2_000_000, startUs = 1_000_000))
    }

    @Test
    fun `the range is complete once maxDurationMs of samples was written`() {
        assertFalse(isRangeComplete(pcmBytes = 31, maxDurationMs = 1))
        assertTrue(isRangeComplete(pcmBytes = 32, maxDurationMs = 1))
        assertTrue(isRangeComplete(pcmBytes = 64, maxDurationMs = 1))
        assertFalse(isRangeComplete(pcmBytes = Long.MAX_VALUE, maxDurationMs = Long.MAX_VALUE))
    }

    @Test
    fun `the range end is the earlier of the track duration and start plus max duration`() {
        assertEquals(500_000L, rangeEndUs(startUs = 0, maxDurationMs = 500, durationUs = 1_000_000))
        assertEquals(1_000_000L, rangeEndUs(startUs = 0, maxDurationMs = 5_000, durationUs = 1_000_000))
        assertEquals(1_000_000L, rangeEndUs(startUs = 400_000, maxDurationMs = 5_000, durationUs = 1_000_000))
        assertEquals(900_000L, rangeEndUs(startUs = 400_000, maxDurationMs = 500, durationUs = 1_000_000))
        assertEquals(900_000L, rangeEndUs(startUs = 400_000, maxDurationMs = 500, durationUs = -1))
    }

    @Test
    fun `the range end saturates instead of overflowing`() {
        assertEquals(Long.MAX_VALUE, rangeEndUs(startUs = Long.MAX_VALUE - 1, maxDurationMs = 1, durationUs = -1))
        assertEquals(Long.MAX_VALUE, rangeEndUs(startUs = 0, maxDurationMs = Long.MAX_VALUE, durationUs = -1))
    }
}
