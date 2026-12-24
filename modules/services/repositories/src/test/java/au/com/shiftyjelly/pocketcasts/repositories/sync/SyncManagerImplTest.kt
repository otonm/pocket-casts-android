package au.com.shiftyjelly.pocketcasts.repositories.sync

import android.content.Context
import au.com.shiftyjelly.pocketcasts.models.entity.UserEpisode
import au.com.shiftyjelly.pocketcasts.preferences.AccessToken
import au.com.shiftyjelly.pocketcasts.preferences.RefreshToken
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.servers.sync.FileAccount
import au.com.shiftyjelly.pocketcasts.servers.sync.FilePost
import au.com.shiftyjelly.pocketcasts.servers.sync.PodcastEpisodesResponse
import au.com.shiftyjelly.pocketcasts.servers.sync.SyncServiceManager
import au.com.shiftyjelly.pocketcasts.servers.sync.UserChangeResponse
import com.squareup.moshi.Moshi
import java.util.Date
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.HttpException
import retrofit2.Response

@RunWith(MockitoJUnitRunner::class)
class SyncManagerImplTest {

    @Mock
    private lateinit var context: Context

    @Mock
    private lateinit var settings: Settings

    @Mock
    private lateinit var syncAccountManager: SyncAccountManager

    @Mock
    private lateinit var syncServiceManager: SyncServiceManager

    @Mock
    private lateinit var moshi: Moshi

    private lateinit var syncManager: SyncManagerImpl

    @Before
    fun setUp() {
        MockitoAnnotations.openMocks(this)

        syncManager = SyncManagerImpl(
            context = context,
            settings = settings,
            syncAccountManager = syncAccountManager,
            syncServiceManager = syncServiceManager,
            moshi = moshi,
        )
    }

    @Test
    fun `deleting the account returns the server response on success`() = runTest {
        val response = UserChangeResponse(success = true, message = null)
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(AccessToken("access-token"))
        whenever(syncServiceManager.deleteAccount(AccessToken("access-token"))).thenReturn(response)

        assertEquals(response, syncManager.deleteAccount())
    }

    @Test
    fun `deleting the account returns the server response on failure`() = runTest {
        val response = UserChangeResponse(success = false, message = "error")
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(AccessToken("access-token"))
        whenever(syncServiceManager.deleteAccount(AccessToken("access-token"))).thenReturn(response)

        assertEquals(response, syncManager.deleteAccount())
    }

    @Test
    fun `signed playback url is fetched with the cached token`() = runTest {
        val episode = UserEpisode(uuid = "episode-uuid", publishedDate = Date())
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(AccessToken("access-token"))
        whenever(syncServiceManager.getSignedPlaybackUrl(episode, AccessToken("access-token"))).thenReturn("https://files.example.com/signed")

        assertEquals("https://files.example.com/signed", syncManager.getSignedPlaybackUrl(episode))
    }

    @Test
    fun `signed playback url is retried with a refreshed token when unauthorized`() = runTest {
        val episode = UserEpisode(uuid = "episode-uuid", publishedDate = Date())
        val expiredToken = AccessToken("expired-access-token")
        val freshToken = AccessToken("fresh-access-token")
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(expiredToken, freshToken)
        whenever(syncServiceManager.getSignedPlaybackUrl(episode, expiredToken))
            .thenThrow(HttpException(Response.error<String>(401, "".toResponseBody())))
        whenever(syncServiceManager.getSignedPlaybackUrl(episode, freshToken)).thenReturn("https://files.example.com/signed")

        assertEquals("https://files.example.com/signed", syncManager.getSignedPlaybackUrl(episode))
        verify(syncAccountManager).invalidateAccessToken()
    }

    @Test
    fun `file is deleted from the server with the cached token`() = runTest {
        val episode = UserEpisode(uuid = "episode-uuid", publishedDate = Date())
        val response = Response.success<Void>(null)
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(AccessToken("access-token"))
        whenever(syncServiceManager.deleteFromServer(episode, AccessToken("access-token"))).thenReturn(response)

        assertEquals(response, syncManager.deleteFromServer(episode))
    }

    @Test
    fun `file image is deleted from the server with the cached token`() = runTest {
        val episode = UserEpisode(uuid = "episode-uuid", publishedDate = Date())
        val response = Response.success<Void>(null)
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(AccessToken("access-token"))
        whenever(syncServiceManager.deleteImageFromServer(episode, AccessToken("access-token"))).thenReturn(response)

        assertEquals(response, syncManager.deleteImageFromServer(episode))
    }

    @Test
    fun `unauthorized file delete response is returned without refreshing the token`() = runTest {
        val episode = UserEpisode(uuid = "episode-uuid", publishedDate = Date())
        val response = Response.error<Void>(401, "".toResponseBody())
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(AccessToken("access-token"))
        whenever(syncServiceManager.deleteFromServer(episode, AccessToken("access-token"))).thenReturn(response)

        assertEquals(response, syncManager.deleteFromServer(episode))
        verify(syncAccountManager, never()).invalidateAccessToken()
    }

    @Test
    fun `files are posted with the cached token`() = runTest {
        val files = listOf(FilePost(uuid = "episode-uuid", title = "title", colour = 0, playedUpTo = 0, playingStatus = 1, duration = 60, hasCustomImage = false))
        val response = Response.success<Void>(null)
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(AccessToken("access-token"))
        whenever(syncServiceManager.postFiles(files, AccessToken("access-token"))).thenReturn(response)

        assertEquals(response, syncManager.postFiles(files))
        verify(syncAccountManager, never()).invalidateAccessToken()
    }

    @Test
    fun `podcast episodes are fetched with the cached token`() = runTest {
        val response = PodcastEpisodesResponse(episodesSortOrder = 1, autoStartFrom = 0, subscribed = true, episodes = emptyList())
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(AccessToken("access-token"))
        whenever(syncServiceManager.getPodcastEpisodes("podcast-uuid", AccessToken("access-token"))).thenReturn(response)

        assertEquals(response, syncManager.getPodcastEpisodes("podcast-uuid"))
        verify(syncAccountManager, never()).invalidateAccessToken()
    }

    @Test
    fun `file usage is fetched with the cached token`() = runTest {
        val usage = FileAccount(totalFiles = 2, totalSize = 1024, usedSize = 512)
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(AccessToken("access-token"))
        whenever(syncServiceManager.getFileUsage(AccessToken("access-token"))).thenReturn(usage)

        assertEquals(usage, syncManager.getFileUsage())
        verify(syncAccountManager, never()).invalidateAccessToken()
    }

    @Test
    fun `file usage is fetched with a refreshed token when nothing is cached`() = runTest {
        val usage = FileAccount(totalFiles = 2, totalSize = 1024, usedSize = 512)
        val freshToken = AccessToken("fresh-access-token")
        whenever(syncAccountManager.isLoggedIn()).thenReturn(true)
        whenever(syncAccountManager.getAccessToken()).thenReturn(null, freshToken)
        whenever(syncServiceManager.getFileUsage(freshToken)).thenReturn(usage)

        assertEquals(usage, syncManager.getFileUsage())
        verify(syncAccountManager).invalidateAccessToken()
    }
}
