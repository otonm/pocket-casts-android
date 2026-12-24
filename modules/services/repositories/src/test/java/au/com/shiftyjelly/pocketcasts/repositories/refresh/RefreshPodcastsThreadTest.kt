package au.com.shiftyjelly.pocketcasts.repositories.refresh

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkInfo
import au.com.shiftyjelly.pocketcasts.preferences.Settings
import au.com.shiftyjelly.pocketcasts.repositories.podcast.PodcastManager
import au.com.shiftyjelly.pocketcasts.repositories.sync.data.DataSyncProcess
import au.com.shiftyjelly.pocketcasts.servers.ServiceManager
import dagger.hilt.EntryPoints
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mockConstruction
import org.mockito.Mockito.mockStatic
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(manifest = Config.NONE)
@RunWith(RobolectricTestRunner::class)
class RefreshPodcastsThreadTest {

    private lateinit var context: Context
    private lateinit var settings: Settings
    private lateinit var podcastManager: PodcastManager
    private lateinit var serviceManager: ServiceManager

    @Suppress("DEPRECATION")
    @Before
    fun setup() {
        RefreshPodcastsThread.clearLastRefreshTime()

        context = mock()
        whenever(context.applicationContext).thenReturn(context)
        val connectivityManager = mock<ConnectivityManager>()
        val networkInfo = mock<NetworkInfo>()
        whenever(networkInfo.isConnected).thenReturn(true)
        whenever(connectivityManager.activeNetworkInfo).thenReturn(networkInfo)
        whenever(context.getSystemService(Context.CONNECTIVITY_SERVICE)).thenReturn(connectivityManager)

        settings = mock()
        podcastManager = mock { on { findSubscribedBlocking() } doReturn emptyList() }
        serviceManager = mock()
    }

    @Test
    fun `refreshing podcasts must not start a cloud sync`() {
        runBlocking { whenever(serviceManager.refreshPodcastsSync(any())).thenReturn(Result.success(null)) }

        val entryPoint = mock<RefreshPodcastsThread.RefreshPodcastsThreadEntryPoint> {
            on { settings() } doReturn settings
            on { podcastManager() } doReturn podcastManager
            on { serviceManager() } doReturn serviceManager
        }

        mockConstruction(DataSyncProcess::class.java).use { dataSyncConstructions ->
            mockStatic(EntryPoints::class.java).use { entryPoints ->
                entryPoints.`when`<RefreshPodcastsThread.RefreshPodcastsThreadEntryPoint> {
                    EntryPoints.get(any(), eq(RefreshPodcastsThread.RefreshPodcastsThreadEntryPoint::class.java))
                }.thenReturn(entryPoint)

                RefreshPodcastsThread(context, runNow = true).run()
            }

            runBlocking { verify(serviceManager).refreshPodcastsSync(any()) }
            assertTrue(
                "Refreshing podcasts must not construct DataSyncProcess",
                dataSyncConstructions.constructed().isEmpty(),
            )
        }
    }
}
