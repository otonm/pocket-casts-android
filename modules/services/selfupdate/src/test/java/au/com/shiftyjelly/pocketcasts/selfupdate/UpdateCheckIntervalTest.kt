package au.com.shiftyjelly.pocketcasts.selfupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateCheckIntervalTest {

    @Test
    fun `max age maps to the configured interval`() {
        assertEquals(24 * 60 * 60 * 1000L, UpdateCheckInterval.DAILY.maxAgeMillis)
        assertEquals(7 * 24 * 60 * 60 * 1000L, UpdateCheckInterval.WEEKLY.maxAgeMillis)
        assertEquals(30 * 24 * 60 * 60 * 1000L, UpdateCheckInterval.MONTHLY.maxAgeMillis)
        assertNull(UpdateCheckInterval.NEVER.maxAgeMillis)
    }

    @Test
    fun `fromName round-trips every entry`() {
        UpdateCheckInterval.entries.forEach {
            assertEquals(it, UpdateCheckInterval.fromName(it.name))
        }
    }

    @Test
    fun `fromName falls back to daily for null or unknown values`() {
        assertEquals(UpdateCheckInterval.DAILY, UpdateCheckInterval.fromName(null))
        assertEquals(UpdateCheckInterval.DAILY, UpdateCheckInterval.fromName("hourly"))
    }
}
