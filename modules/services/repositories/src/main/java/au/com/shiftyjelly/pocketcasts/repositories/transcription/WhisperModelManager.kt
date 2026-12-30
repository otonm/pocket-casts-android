package au.com.shiftyjelly.pocketcasts.repositories.transcription

import android.content.Context
import androidx.annotation.VisibleForTesting
import au.com.shiftyjelly.pocketcasts.servers.di.NoCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber

/**
 * Owns the on-disk Whisper ggml model: downloads it on first use from
 * Hugging Face, verifies its checksum, and hands the file to the
 * transcription pipeline. Interrupted downloads resume from the partial
 * file left behind.
 */
@Singleton
class WhisperModelManager @Inject constructor(
    @NoCache private val okHttpClient: OkHttpClient,
    @ApplicationContext private val context: Context,
) {
    private val downloadMutex = Mutex()

    private val _downloadProgress = MutableStateFlow<Int?>(null)

    @VisibleForTesting
    internal var modelUrl = MODEL_URL

    /** Expected size of the downloaded model, for display. */
    val modelSizeBytes: Long
        get() = expectedSizeBytes

    /** Download percentage (0-100) while any caller is downloading, null otherwise. */
    val downloadProgress: StateFlow<Int?> = _downloadProgress.asStateFlow()

    @VisibleForTesting
    internal var expectedSizeBytes: Long = MODEL_SIZE_BYTES

    @VisibleForTesting
    internal var expectedSha256: String = MODEL_SHA256

    @VisibleForTesting
    internal var usableSpaceProvider: (File) -> Long = { it.usableSpace }

    val modelFile: File
        get() = File(context.filesDir, "whisper-models/$MODEL_FILE_NAME")

    /** Fast state for the settings UI: presence + size only, no checksum. */
    suspend fun modelState(): ModelModelState = withContext(Dispatchers.IO) {
        val file = modelFile
        when {
            !file.exists() -> ModelModelState.NOT_DOWNLOADED
            file.length() != expectedSizeBytes -> ModelModelState.INVALID
            else -> ModelModelState.READY
        }
    }

    /** Deep validity check (sha256); ~1-2s for the 148 MB model. */
    suspend fun verifyModel(): Boolean = withContext(Dispatchers.IO) {
        val file = modelFile
        file.exists() && file.length() == expectedSizeBytes && sha256(file) == expectedSha256
    }

    /** Deletes the model + any partial download; the next transcription re-downloads it. */
    suspend fun deleteModel() {
        withContext(Dispatchers.IO) {
            modelFile.delete()
            File(modelFile.parentFile, "$MODEL_FILE_NAME.tmp").delete()
        }
    }

    /**
     * Returns the local model file, downloading it when missing or corrupt.
     * Concurrent callers serialise on a mutex; the second caller finds the
     * finished file and returns it. Progress is published on [downloadProgress]
     * and forwarded to [onProgress], including while a caller waits for the mutex.
     *
     * @param onProgress receives integer download percentages (0-100).
     */
    suspend fun ensureModel(onProgress: suspend (Int) -> Unit = {}): File = coroutineScope {
        val forwardProgress = launch {
            _downloadProgress.collect { percent ->
                if (percent != null) {
                    onProgress(percent)
                }
            }
        }
        try {
            withContext(Dispatchers.IO) {
                downloadMutex.withLock {
                    try {
                        val file = modelFile
                        if (file.exists() && file.length() == expectedSizeBytes && sha256(file) == expectedSha256) {
                            return@withContext file
                        }
                        Timber.tag("Whisper").d("Downloading whisper model to ${file.absolutePath}")
                        val modelsDir = file.parentFile!!
                        modelsDir.mkdirs()
                        val tempFile = File(modelsDir, "$MODEL_FILE_NAME.tmp")
                        if (tempFile.exists() && tempFile.length() >= expectedSizeBytes) {
                            tempFile.delete()
                        }
                        val remainingBytes = expectedSizeBytes - tempFile.length()
                        if (usableSpaceProvider(modelsDir) < remainingBytes + STORAGE_HEADROOM_BYTES) {
                            throw NotEnoughStorageException()
                        }
                        // On failure the temp file is kept so the next attempt can resume it.
                        downloadModel(tempFile)
                        if (sha256(tempFile) != expectedSha256) {
                            tempFile.delete()
                            throw ModelChecksumMismatchException()
                        }
                        if (!tempFile.renameTo(file)) {
                            throw IOException("Could not move whisper model into place")
                        }
                        file
                    } finally {
                        _downloadProgress.value = null
                    }
                }
            }
        } finally {
            forwardProgress.cancel()
        }
    }

    private suspend fun downloadModel(target: File) {
        var resumeFrom = target.length()
        var retried = false
        download@ while (true) {
            val request = Request.Builder().url(modelUrl).apply {
                if (resumeFrom > 0) {
                    header("Range", "bytes=$resumeFrom-")
                }
            }.build()
            // Cancellation is handled by the ensureActive() check in the read loop
            // below: a cancelled job throws there and the `use` blocks close the
            // response, aborting the connection.
            okHttpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> resumeFrom = 0

                    // The server ignored the range; start over.
                    206 -> {
                        val contentRange = response.header("Content-Range")
                        if (contentRange == null || !contentRange.startsWith("bytes $resumeFrom-")) {
                            if (retried) {
                                throw IOException("Whisper model download got unexpected Content-Range: $contentRange")
                            }
                            retried = true
                            target.delete()
                            resumeFrom = 0
                            return@use
                        }
                    }

                    416 -> {
                        if (retried) {
                            throw IOException("Whisper model download failed with HTTP 416")
                        }
                        retried = true
                        target.delete()
                        resumeFrom = 0
                        return@use
                    }

                    else -> throw IOException("Whisper model download failed with HTTP ${response.code}")
                }
                val body = response.body
                if (resumeFrom > 0) {
                    _downloadProgress.value = percentOf(resumeFrom)
                }
                var downloaded = 0L
                body.byteStream().use { input ->
                    FileOutputStream(target, resumeFrom > 0).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) {
                                break
                            }
                            output.write(buffer, 0, read)
                            downloaded += read
                            _downloadProgress.value = percentOf(resumeFrom + downloaded)
                        }
                    }
                }
                val received = resumeFrom + downloaded
                if (received != expectedSizeBytes) {
                    throw IOException("Whisper model download truncated: $received of $expectedSizeBytes bytes")
                }
                break@download
            }
        }
    }

    private fun percentOf(bytes: Long): Int = (bytes * 100L / expectedSizeBytes).toInt().coerceIn(0, 100)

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
        private const val STORAGE_HEADROOM_BYTES = 20L * 1024 * 1024
    }
}

enum class ModelModelState {
    NOT_DOWNLOADED,
    READY,
    INVALID,
}

/**
 * Thrown when the target directory has less free space than the remaining
 * model bytes plus a headroom. Callers must not retry.
 */
class NotEnoughStorageException : IOException("Not enough free storage for the transcription model")

/**
 * Thrown when the downloaded model does not match its checksum. Callers must not retry.
 */
class ModelChecksumMismatchException : IOException("Whisper model checksum mismatch")
