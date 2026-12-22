package au.com.shiftyjelly.pocketcasts.selfupdate

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    @Test
    fun `compares numeric segments numerically not as strings`() {
        assertTrue(VersionComparator.isNewer("8.26.10", "8.26.5"))
        assertFalse(VersionComparator.isNewer("8.26.5", "8.26.10"))
    }

    @Test
    fun `higher minor version is newer`() {
        assertTrue(VersionComparator.isNewer("8.27.0", "8.26.99"))
    }

    @Test
    fun `strips leading v from release tags`() {
        assertTrue(VersionComparator.isNewer("v8.26.5", "8.26.4"))
        assertTrue(VersionComparator.isNewer("V8.26.5", "8.26.4"))
    }

    @Test
    fun `equal versions are not newer`() {
        assertFalse(VersionComparator.isNewer("8.26.4", "8.26.4"))
    }

    @Test
    fun `missing trailing segments are treated as zero`() {
        assertFalse(VersionComparator.isNewer("8.26", "8.26.0"))
        assertTrue(VersionComparator.isNewer("8.26.1", "8.26"))
    }

    @Test
    fun `blank version is not newer and does not crash`() {
        assertFalse(VersionComparator.isNewer("", "8.26.4"))
        assertFalse(VersionComparator.isNewer("   ", "8.26.4"))
    }

    @Test
    fun `unparseable version is not newer and does not crash`() {
        assertFalse(VersionComparator.isNewer("abc", "8.26.4"))
        assertFalse(VersionComparator.isNewer("8.26.x", "8.26.4"))
    }

    @Test
    fun `rc-suffixed versions order by rc number within the same integer`() {
        // version.properties at merge time: versionName=8.27-rc-3
        assertTrue(VersionComparator.isNewer("8.27-rc-4", "8.27-rc-3"))
        assertFalse(VersionComparator.isNewer("8.27-rc-3", "8.27-rc-4"))
        assertFalse(VersionComparator.isNewer("8.27-rc-3", "8.27-rc-3"))
    }

    @Test
    fun `versions without rc suffix outrank rc of the same series`() {
        assertTrue(VersionComparator.isNewer("8.27.1", "8.27-rc-3"))
        assertTrue(VersionComparator.isNewer("8.27", "8.27-rc-3"))
        assertTrue(VersionComparator.isNewer("v8.28.0", "8.27-rc-3"))
        assertFalse(VersionComparator.isNewer("8.26.5", "8.27-rc-3"))
    }
}
