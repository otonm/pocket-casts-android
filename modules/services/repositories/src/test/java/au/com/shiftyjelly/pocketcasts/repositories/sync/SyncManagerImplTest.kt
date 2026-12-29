package au.com.shiftyjelly.pocketcasts.repositories.sync

import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.servers.sync.SyncServiceManager
import java.util.Date
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@RunWith(MockitoJUnitRunner::class)
class SyncManagerImplTest {

    @Mock
    private lateinit var syncServiceManager: SyncServiceManager

    private lateinit var syncManager: SyncManagerImpl

    @Before
    fun setUp() {
        MockitoAnnotations.openMocks(this)

        syncManager = SyncManagerImpl(
            syncServiceManager = syncServiceManager,
        )
    }

    @Test
    fun `the app reports itself signed out`() {
        assertFalse(syncManager.isLoggedIn())
        assertEquals(false, syncManager.isLoggedInObservable.value)
    }

    @Test
    fun `there is no email to report`() {
        assertNull(syncManager.getEmail())
    }

    @Test
    fun `getting a user episode returns null without a server call`() = runTest {
        assertNull(syncManager.getUserEpisode("episode-uuid"))

        verifyNoInteractions(syncServiceManager)
    }

    @Test
    fun `the playback url is built without a token`() {
        val episode = UserEpisode(uuid = "episode-uuid", publishedDate = Date())
        whenever(syncServiceManager.getPlaybackUrl(episode)).thenReturn("https://example.com/files/url/token/episode-uuid")

        assertEquals("https://example.com/files/url/token/episode-uuid", syncManager.getPlaybackUrl(episode))
    }

    @Test
    fun `server calls fail because there is no access token`() = runTest {
        val episode = UserEpisode(uuid = "episode-uuid", publishedDate = Date())

        val error = runCatching { syncManager.getSignedPlaybackUrl(episode) }.exceptionOrNull()

        assertEquals("Failed to get access token", error?.message)
    }
}
