package au.com.shiftyjelly.pocketcasts.selfupdate

import org.junit.Assert.assertEquals
import org.junit.Test

class ApkInstallerTest {

    @Test
    fun `newer version with permission launches installer`() {
        assertEquals(ApkInstaller.Result.Launched, installDecision("8.26.5", "8.26.4", canInstall = true))
    }

    @Test
    fun `older version is blocked even with permission`() {
        assertEquals(ApkInstaller.Result.Blocked, installDecision("8.26.3", "8.26.4", canInstall = true))
    }

    @Test
    fun `equal version is blocked`() {
        assertEquals(ApkInstaller.Result.Blocked, installDecision("8.26.4", "8.26.4", canInstall = true))
    }

    @Test
    fun `newer version without permission needs it`() {
        assertEquals(ApkInstaller.Result.NeedsPermission, installDecision("8.26.5", "8.26.4", canInstall = false))
    }

    @Test
    fun `blocked wins over missing permission`() {
        assertEquals(ApkInstaller.Result.Blocked, installDecision("8.26.3", "8.26.4", canInstall = false))
    }

    @Test
    fun `unparseable downloaded version is blocked`() {
        assertEquals(ApkInstaller.Result.Blocked, installDecision("not-a-version", "8.26.4", canInstall = true))
    }
}
