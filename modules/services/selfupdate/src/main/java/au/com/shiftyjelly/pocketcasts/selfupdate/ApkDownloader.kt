package au.com.shiftyjelly.pocketcasts.selfupdate

import au.com.shiftyjelly.pocketcasts.selfupdate.github.SelfUpdateOkHttp
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Streams [url] into [directory]/[fileName], emitting the download fraction (0f..1f)
 * as it goes. Writes to a `.tmp` file and renames on success, so a partial download
 * is never mistaken for a complete APK. Throws [IOException] on HTTP/network failure;
 * cancellation removes the partial file and propagates.
 */
class ApkDownloader @Inject constructor(
    @SelfUpdateOkHttp private val client: OkHttpClient,
) {

    fun download(url: String, directory: File, fileName: String): Flow<Float> = flow {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Download failed: HTTP ${response.code}")
            }
            val body = response.body
            val total = body.contentLength()
            val target = File(directory, fileName)
            val temp = File(directory, "$fileName.tmp")
            try {
                temp.outputStream().use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var downloaded = 0L
                        var lastEmitted = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0 && downloaded - lastEmitted >= total / PROGRESS_STEPS) {
                                lastEmitted = downloaded
                                emit(downloaded.toFloat() / total)
                            }
                        }
                    }
                }
                if (!temp.renameTo(target)) {
                    throw IOException("Could not finalize download: ${temp.absolutePath}")
                }
            } catch (exception: CancellationException) {
                temp.delete()
                throw exception
            } catch (exception: IOException) {
                temp.delete()
                throw exception
            }
            emit(1f)
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        private const val BUFFER_SIZE = 8192
        private const val PROGRESS_STEPS = 100
    }
}
