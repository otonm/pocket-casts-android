package au.com.shiftyjelly.pocketcasts.selfupdate

import au.com.shiftyjelly.pocketcasts.selfupdate.github.GitHubReleasesApi
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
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

class UpstreamUpdateCheckerTest {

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

    private fun checker(installedVersion: String = "8.27-rc-3") = UpstreamUpdateChecker(
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(GitHubReleasesApi::class.java),
        owner = "Automattic",
        repo = "pocket-casts-android",
        installedVersion = installedVersion,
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
    fun `differing prerelease tag is reported`() = runTest {
        enqueue("""[{"tag_name": "8.27-rc-4", "assets": []}]""")
        assertEquals("8.27-rc-4", checker().check())
    }

    @Test
    fun `same tag as installed returns null`() = runTest {
        enqueue("""[{"tag_name": "8.27-rc-3", "assets": []}]""")
        assertNull(checker().check())
    }

    @Test
    fun `leading v is stripped`() = runTest {
        enqueue("""[{"tag_name": "v8.27-rc-4", "assets": []}]""")
        assertEquals("8.27-rc-4", checker().check())
    }

    @Test
    fun `fork ahead of upstream returns null`() = runTest {
        enqueue("""[{"tag_name": "8.27-rc-4", "assets": []}]""")
        assertNull(checker(installedVersion = "8.28-rc-1").check())
    }

    @Test
    fun `empty release list returns null`() = runTest {
        enqueue("[]")
        assertNull(checker().check())
    }

    @Test
    fun `404 returns null`() = runTest {
        enqueue("""{"message": "Not Found"}""", code = 404)
        assertNull(checker().check())
    }

    @Test
    fun `malformed body returns null`() = runTest {
        enqueue("this is not json")
        assertNull(checker().check())
    }

    @Test
    fun `only the newest release is considered`() = runTest {
        enqueue("""[{"tag_name": "8.27-rc-4", "assets": []}, {"tag_name": "8.26.4", "assets": []}]""")
        assertEquals("8.27-rc-4", checker().check())
    }

    @Test
    fun `cancellation propagates instead of becoming null`() = runTest {
        // Real dispatcher: the request must reach the server while the test thread waits.
        var result: String? = null
        var threw: Throwable? = null
        val job = launch(Dispatchers.IO) {
            try {
                result = checker().check()
            } catch (exception: Throwable) {
                threw = exception
            }
        }
        // No response enqueued: the request hangs and the coroutine suspends mid-call.
        assertNotNull(server.takeRequest(10, TimeUnit.SECONDS))
        job.cancel()
        job.join()
        // check() returns String?, so a swallowed cancellation would look identical to
        // "no update"; assert the exception itself propagated.
        assertTrue("cancellation must propagate, not return null (result=$result)", threw is CancellationException)
    }
}
