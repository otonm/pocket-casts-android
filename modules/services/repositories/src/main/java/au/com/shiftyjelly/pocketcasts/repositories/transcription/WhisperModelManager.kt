package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import androidx.annotation.VisibleForTesting
import au.com.shiftyjelly.pocketcasts.servers.di.NoCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.invokeOnCancellation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber

/**
 * Owns the on-disk Whisper ggml model: downloads it on first use from
 * Hugging Face, verifies its checksum, and hands the file to the
 * transcription pipeline.
 */
@Singleton
class WhisperModelManager @Inject constructor(
    @NoCache private val okHttpClient: OkHttpClient,
    @ApplicationContext private val context: Context,
) {
    private val downloadMutex = Mutex()

    @VisibleForTesting
    internal var modelUrl = MODEL_URL

    val modelFile: File
        get() = File(context.filesDir, "whisper-models/$MODEL_FILE_NAME")

    suspend fun isModelAvailable(): Boolean = withContext(Dispatchers.IO) {
        val file = modelFile
        file.exists() && file.length() == MODEL_SIZE_BYTES
    }

    /**
     * Returns the local model file, downloading it when missing or corrupt.
     * Concurrent callers serialise on a mutex; the second caller finds the
     * finished file and returns it.
     *
     * @param onProgress receives integer download percentages (0-100).
     */
    suspend fun ensureModel(onProgress: suspend (Int) -> Unit = {}): File = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val file = modelFile
            if (file.exists() && file.length() == MODEL_SIZE_BYTES && sha256(file) == MODEL_SHA256) {
                return@withContext file
            }
            Timber.tag("Whisper").d("Downloading whisper model to ${file.absolutePath}")
            file.parentFile?.mkdirs()
            val tempFile = File(file.parentFile, "$MODEL_FILE_NAME.tmp")
            tempFile.delete()
            try {
                downloadModel(tempFile, onProgress)
                if (sha256(tempFile) != MODEL_SHA256) {
                    throw IOException("Whisper model checksum mismatch")
                }
                if (!tempFile.renameTo(file)) {
                    throw IOException("Could not move whisper model into place")
                }
                file
            } catch (error: Exception) {
                tempFile.delete()
                throw error
            }
        }
    }

    private suspend fun downloadModel(target: File, onProgress: suspend (Int) -> Unit) {
        val request = Request.Builder().url(modelUrl).build()
        val call = okHttpClient.newCall(request)
        // Stop is prompt: cancelling the job cancels the HTTP call instead of
        // letting the download run to completion in the background.
        coroutineContext[Job]?.invokeOnCancellation { call.cancel() }
        call.execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Whisper model download failed with HTTP ${response.code}")
            }
            val body = response.body
            val total = if (body.contentLength() > 0) body.contentLength() else MODEL_SIZE_BYTES
            var downloaded = 0L
            var lastPercent = -1
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) {
                            break
                        }
                        output.write(buffer, 0, read)
                        downloaded += read
                        val percent = (downloaded * 100 / total).toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent)
                        }
                    }
                }
            }
            if (downloaded != total) {
                throw IOException("Whisper model download truncated: $downloaded of $total bytes")
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) {
                    break
                }
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        internal const val MODEL_FILE_NAME = "ggml-base.bin"
        internal const val MODEL_URL = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin"
        internal const val MODEL_SIZE_BYTES = 147_951_465L
        internal const val MODEL_SHA256 = "60ed5bc3dd14eea856493d334349b405782ddcaf0028d4b5df4088345fba2efe"
    }
}
