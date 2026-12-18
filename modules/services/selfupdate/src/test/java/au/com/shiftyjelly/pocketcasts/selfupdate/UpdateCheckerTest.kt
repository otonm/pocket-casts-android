package au.com.shiftyjelly.pocketcasts.selfupdate

import au.com.shiftyjelly.pocketcasts.selfupdate.github.GitHubReleasesApi
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class UpdateCheckerTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun checker() = UpdateChecker(
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(GitHubReleasesApi::class.java),
        owner = "otonm",
        repo = "pocket-casts-android",
        installedVersion = "8.26.4",
    )

    private fun enqueue(body: String, code: Int = 200) {
        server.enqueue(
            MockResponse()
                .setResponseCode(code)
                .setHeader("Content-Type", "application/json")
                .setBody(body),
        )
    }

    @Test
    fun `newer release with apk asset returns Available`() = runTest {
        enqueue(
            """
            {
              "tag_name": "v8.26.5",
              "assets": [
                {
                  "name": "notes.txt",
                  "browser_download_url": "https://example.com/notes.txt"
                },
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://example.com/app-release.apk",
                  "digest": "sha256:abc123"
                },
                {
                  "name": "app-release.apk.sha256",
                  "browser_download_url": "https://example.com/app-release.apk.sha256"
                }
              ]
            }
            """.trimIndent(),
        )

        val update = (checker().check() as UpdateState.Available).update
        assertEquals("8.26.5", update.versionName)
        assertEquals("v8.26.5", update.tagName)
        assertEquals("app-release.apk", update.apkName)
        assertEquals("https://example.com/app-release.apk", update.apkDownloadUrl)
        assertEquals("abc123", update.sha256)
        assertEquals("https://example.com/app-release.apk.sha256", update.checksumUrl)
    }

    @Test
    fun `same version as installed returns UpToDate`() = runTest {
        enqueue(releaseJson(tagName = "v8.26.4"))
        assertEquals(UpdateState.UpToDate, checker().check())
    }

    @Test
    fun `older release returns UpToDate`() = runTest {
        enqueue(releaseJson(tagName = "v8.26.3"))
        assertEquals(UpdateState.UpToDate, checker().check())
    }

    @Test
    fun `release without apk asset returns Error`() = runTest {
        enqueue("""{"tag_name": "v8.26.5", "assets": []}""")
        assertTrue(checker().check() is UpdateState.Error)
    }

    @Test
    fun `404 returns Error`() = runTest {
        enqueue("""{"message": "Not Found"}""", code = 404)
        assertTrue(checker().check() is UpdateState.Error)
    }

    @Test
    fun `500 returns Error`() = runTest {
        enqueue("""{"message": "Server Error"}""", code = 500)
        assertTrue(checker().check() is UpdateState.Error)
    }

    @Test
    fun `malformed body returns Error`() = runTest {
        enqueue("this is not json")
        assertTrue(checker().check() is UpdateState.Error)
    }

    @Test
    fun `cancellation propagates instead of becoming an Error`() = runTest {
        // Real dispatcher: the request must reach the server while the test thread waits.
        var result: UpdateState? = null
        val job = launch(Dispatchers.IO) {
            result = runCatching { checker().check() }.getOrThrow()
        }
        // No response enqueued: the request hangs and the coroutine suspends mid-call.
        assertNotNull(server.takeRequest(10, TimeUnit.SECONDS))
        job.cancel()
        job.join()
        assertNull("cancellation must not produce an Error state, got $result", result)
    }

    private fun releaseJson(tagName: String) = """{"tag_name": "$tagName", "assets": [{"name": "app-release.apk", "browser_download_url": "https://example.com/app-release.apk"}]}"""
}
