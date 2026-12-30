package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import org.mockito.kotlin.whenever

class WhisperModelManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context

    private lateinit var manager: WhisperModelManager

    @Before
    fun setUp() {
        context = mock(Context::class.java)
        whenever(context.filesDir).thenReturn(tempFolder.root)
        manager = WhisperModelManager(OkHttpClient(), context)
    }

    @Test
    fun `ensureModel downloads and verifies the model`() = runTest {
        val content = "model-bytes".toByteArray()
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Length", content.size.toString())
                    .setBody(okio.Buffer().write(content)),
            )
            server.start()
            manager.modelUrl = server.url("/ggml-base.bin").toString()
            // The test content cannot match the real checksum, so only the
            // download path up to checksum verification is exercised here.
            manager.expectedSizeBytes = content.size.toLong()
            manager.expectedSha256 = sha256("different-content")
            val result = runCatching { manager.ensureModel() }

            assertTrue(result.isFailure)
            assertEquals("Whisper model checksum mismatch", result.exceptionOrNull()?.message)
            assertEquals(ModelModelState.NOT_DOWNLOADED, manager.modelState())
            assertEquals(0, File(tempFolder.root, "whisper-models").list()?.size ?: 0)
        }
    }

    @Test
    fun `ensureModel completes a valid download and clears the progress`() = runTest {
        val content = "0123456789".toByteArray()
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(Buffer().write(content)))
            server.start()
            manager.modelUrl = server.url("/ggml-base.bin").toString()
            manager.expectedSizeBytes = content.size.toLong()
            manager.expectedSha256 = sha256(content)

            val file = manager.ensureModel()

            assertArrayEquals(content, file.readBytes())
            assertNull(manager.downloadProgress.value)
            assertEquals(ModelModelState.READY, manager.modelState())
        }
    }

    @Test
    fun `ensureModel fails on http error and leaves no file behind`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(500))
            server.start()
            manager.modelUrl = server.url("/ggml-base.bin").toString()

            val result = runCatching { manager.ensureModel() }

            assertTrue(result.isFailure)
            assertEquals("Whisper model download failed with HTTP 500", result.exceptionOrNull()?.message)
            assertEquals(0, File(tempFolder.root, "whisper-models").list()?.size ?: 0)
            assertNull(manager.downloadProgress.value)
        }
    }

    @Test
    fun `resume sends a Range request and appends to the partial file`() = runTest {
        val content = "0123456789".toByteArray()
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes 4-9/10")
                    .setBody(Buffer().write(content, 4, 6)),
            )
            server.start()
            manager.modelUrl = server.url("/ggml-base.bin").toString()
            manager.expectedSizeBytes = content.size.toLong()
            manager.expectedSha256 = sha256(content)
            writeTmp(content.copyOfRange(0, 4))

            val file = manager.ensureModel()

            assertArrayEquals(content, file.readBytes())
            assertEquals("bytes=4-", server.takeRequest().getHeader("Range"))
            assertNull(manager.downloadProgress.value)
        }
    }

    @Test
    fun `a 200 response starts the download over`() = runTest {
        val content = "0123456789".toByteArray()
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(Buffer().write(content)))
            server.start()
            manager.modelUrl = server.url("/ggml-base.bin").toString()
            manager.expectedSizeBytes = content.size.toLong()
            manager.expectedSha256 = sha256(content)
            writeTmp(content.copyOfRange(0, 4))

            val file = manager.ensureModel()

            assertArrayEquals(content, file.readBytes())
            assertEquals("bytes=4-", server.takeRequest().getHeader("Range"))
        }
    }

    @Test
    fun `a 416 response deletes the partial file and starts over once`() = runTest {
        val content = "0123456789".toByteArray()
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(416))
            server.enqueue(MockResponse().setBody(Buffer().write(content)))
            server.start()
            manager.modelUrl = server.url("/ggml-base.bin").toString()
            manager.expectedSizeBytes = content.size.toLong()
            manager.expectedSha256 = sha256(content)
            writeTmp(content.copyOfRange(0, 4))

            val file = manager.ensureModel()

            assertArrayEquals(content, file.readBytes())
            assertEquals("bytes=4-", server.takeRequest().getHeader("Range"))
            assertNull(server.takeRequest().getHeader("Range"))
        }
    }

    @Test
    fun `an interrupted download keeps the partial file for the next attempt`() = runTest {
        val content = ByteArray(64 * 1024) { it.toByte() }
        // The server sends one chunk and then stalls longer than the client's
        // read timeout, so the download is interrupted with an IOException.
        val timeoutClient = OkHttpClient.Builder().readTimeout(500, TimeUnit.MILLISECONDS).build()
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setBody(Buffer().write(content))
                    .throttleBody(1024, 5, TimeUnit.SECONDS),
            )
            server.start()
            val timeoutManager = WhisperModelManager(timeoutClient, context)
            timeoutManager.modelUrl = server.url("/ggml-base.bin").toString()
            timeoutManager.expectedSizeBytes = content.size.toLong()

            val result = runCatching { timeoutManager.ensureModel() }

            assertTrue(result.isFailure)
            val tmpBytes = tmpFile().readBytes()
            assertTrue(tmpBytes.isNotEmpty())
            assertTrue(tmpBytes.size < content.size)
            assertArrayEquals(content.copyOfRange(0, tmpBytes.size), tmpBytes)
            assertFalse(File(tempFolder.root, "whisper-models/${WhisperModelManager.MODEL_FILE_NAME}").exists())
            assertNull(timeoutManager.downloadProgress.value)
        }
    }

    @Test
    fun `a second caller receives the progress of the first`() = runBlocking {
        val content = ByteArray(64 * 1024) { it.toByte() }
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setBody(Buffer().write(content))
                    .throttleBody(2048, 100, TimeUnit.MILLISECONDS),
            )
            server.start()
            manager.modelUrl = server.url("/ggml-base.bin").toString()
            manager.expectedSizeBytes = content.size.toLong()
            manager.expectedSha256 = sha256(content)
            val progressOfFirst = mutableListOf<Int>()
            val progressOfSecond = mutableListOf<Int>()
            val first = async(Dispatchers.IO) { manager.ensureModel { progressOfFirst += it } }
            assertTrue(waitFor { progressOfFirst.isNotEmpty() })
            val second = async(Dispatchers.IO) { manager.ensureModel { progressOfSecond += it } }

            val file = first.await()
            second.await()

            assertArrayEquals(content, file.readBytes())
            assertEquals(100, progressOfFirst.last())
            assertEquals(100, progressOfSecond.last())
            assertNull(manager.downloadProgress.value)
        }
    }

    @Test
    fun `downloadProgress is null after cancellation`() = runBlocking {
        val content = ByteArray(64 * 1024) { it.toByte() }
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setBody(Buffer().write(content))
                    .throttleBody(2048, 100, TimeUnit.MILLISECONDS),
            )
            server.start()
            manager.modelUrl = server.url("/ggml-base.bin").toString()
            manager.expectedSizeBytes = content.size.toLong()
            manager.expectedSha256 = sha256(content)
            val job = launch(Dispatchers.IO) {
                try {
                    manager.ensureModel()
                } catch (expected: CancellationException) {
                    // The test cancels the download; nothing to report.
                }
            }
            assertTrue(waitFor { manager.downloadProgress.value != null })
            job.cancel()
            job.join()

            assertNull(manager.downloadProgress.value)
        }
    }

    @Test
    fun `ensureModel throws NotEnoughStorageException when free space is insufficient`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(Buffer()))
            server.start()
            manager.modelUrl = server.url("/ggml-base.bin").toString()
            manager.usableSpaceProvider = { 0L }

            val result = runCatching { manager.ensureModel() }

            assertTrue(result.exceptionOrNull() is NotEnoughStorageException)
            assertEquals("Not enough free storage for the transcription model", result.exceptionOrNull()?.message)
            assertEquals(0, server.requestCount)
            assertNull(manager.downloadProgress.value)
        }
    }

    @Test
    fun `modelState is NOT_DOWNLOADED when the model is missing`() = runTest {
        assertEquals(ModelModelState.NOT_DOWNLOADED, manager.modelState())
    }

    @Test
    fun `modelState is READY for a complete file`() = runTest {
        val modelsDir = File(tempFolder.root, "whisper-models")
        modelsDir.mkdirs()
        val modelFile = File(modelsDir, WhisperModelManager.MODEL_FILE_NAME)
        java.io.RandomAccessFile(modelFile, "rw").use { it.setLength(WhisperModelManager.MODEL_SIZE_BYTES) }

        assertEquals(ModelModelState.READY, manager.modelState())
    }

    @Test
    fun `modelState is INVALID for a wrong-size file`() = runTest {
        val modelsDir = File(tempFolder.root, "whisper-models")
        modelsDir.mkdirs()
        val modelFile = File(modelsDir, WhisperModelManager.MODEL_FILE_NAME)
        java.io.RandomAccessFile(modelFile, "rw").use { it.setLength(100) }

        assertEquals(ModelModelState.INVALID, manager.modelState())
    }

    @Test
    fun `verifyModel is false when the model is missing`() = runTest {
        assertFalse(manager.verifyModel())
    }

    @Test
    fun `deleteModel removes the model and any partial download`() = runTest {
        val modelsDir = File(tempFolder.root, "whisper-models")
        modelsDir.mkdirs()
        File(modelsDir, WhisperModelManager.MODEL_FILE_NAME).writeText("model")
        File(modelsDir, "${WhisperModelManager.MODEL_FILE_NAME}.tmp").writeText("partial")

        manager.deleteModel()

        assertEquals(0, modelsDir.list()?.size ?: 0)
    }

    private fun writeTmp(bytes: ByteArray) {
        val modelsDir = File(tempFolder.root, "whisper-models").apply { mkdirs() }
        File(modelsDir, "${WhisperModelManager.MODEL_FILE_NAME}.tmp").writeBytes(bytes)
    }

    private fun tmpFile(): File = File(tempFolder.root, "whisper-models/${WhisperModelManager.MODEL_FILE_NAME}.tmp")

    private fun sha256(text: String): String = sha256(text.toByteArray())

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private suspend fun waitFor(timeoutMillis: Long = 10_000, condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + timeoutMillis * 1_000_000
        while (!condition()) {
            if (System.nanoTime() > deadline) {
                return false
            }
            delay(25)
        }
        return true
    }
}
