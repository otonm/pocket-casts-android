package au.com.shiftyjelly.pocketcasts.selfupdate

import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer

    private val apkBytes = ByteArray(256 * 1024) { (it % 251).toByte() }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun downloader() = ApkDownloader(OkHttpClient())

    @Test
    fun `downloads asset bytes into target file`() = runTest {
        enqueueApk()

        val progress = downloader().download(server.url("/app-release.apk").toString(), tempFolder.root, "app-release.apk").toList()

        val target = File(tempFolder.root, "app-release.apk")
        assertTrue(target.exists())
        assertArrayEquals(apkBytes, target.readBytes())
        assertEquals(1f, progress.last(), 0f)
        assertTrue(!File(tempFolder.root, "app-release.apk.tmp").exists())
    }

    @Test
    fun `emits non-decreasing progress ending at one`() = runTest {
        enqueueApk()

        val progress = downloader().download(server.url("/app-release.apk").toString(), tempFolder.root, "app-release.apk").toList()

        assertTrue(progress.size > 1)
        assertEquals(progress, progress.sorted())
        assertTrue(progress.all { it in 0f..1f })
        assertEquals(1f, progress.last(), 0f)
    }

    @Test
    fun `http error throws and leaves no target file`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))

        val result = runCatching {
            downloader().download(server.url("/app-release.apk").toString(), tempFolder.root, "app-release.apk").toList()
        }

        assertTrue(result.isFailure)
        assertTrue(!File(tempFolder.root, "app-release.apk").exists())
    }

    private fun enqueueApk() {
        server.enqueue(
            MockResponse().setBody(Buffer().write(apkBytes)),
        )
    }
}
