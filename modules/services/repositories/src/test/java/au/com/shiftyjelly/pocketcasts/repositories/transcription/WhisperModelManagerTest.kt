package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private lateinit var manager: WhisperModelManager

    @Before
    fun setUp() {
        val context = mock(Context::class.java)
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
            val result = runCatching { manager.ensureModel() }

            assertTrue(result.isFailure)
            assertEquals("Whisper model checksum mismatch", result.exceptionOrNull()?.message)
            assertEquals(ModelModelState.NOT_DOWNLOADED, manager.modelState())
            assertEquals(0, File(tempFolder.root, "whisper-models").list()?.size ?: 0)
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
        RandomAccessFile(modelFile, "rw").use { it.setLength(WhisperModelManager.MODEL_SIZE_BYTES) }

        assertEquals(ModelModelState.READY, manager.modelState())
    }

    @Test
    fun `modelState is INVALID for a wrong-size file`() = runTest {
        val modelsDir = File(tempFolder.root, "whisper-models")
        modelsDir.mkdirs()
        val modelFile = File(modelsDir, WhisperModelManager.MODEL_FILE_NAME)
        RandomAccessFile(modelFile, "rw").use { it.setLength(100) }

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
}
