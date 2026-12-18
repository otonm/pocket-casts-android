package au.com.shiftyjelly.pocketcasts.selfupdate

import android.content.Context
import au.com.shiftyjelly.pocketcasts.selfupdate.github.SelfUpdateOkHttp
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber

/**
 * Facade over the update components: check for a newer release, download + verify
 * the APK, hand it to the system installer. Stateful only about download progress;
 * callers own the check/install decision flow.
 */
@Singleton
class SelfUpdateManager @Inject constructor(
    private val updateChecker: UpdateChecker,
    private val apkDownloader: ApkDownloader,
    private val checksumVerifier: ChecksumVerifier,
    private val apkInstaller: ApkInstaller,
    @SelfUpdateOkHttp private val okHttpClient: OkHttpClient,
    @ApplicationContext private val context: Context,
) {

    private val _downloadProgress = MutableStateFlow<Float?>(null)

    /** Download fraction 0f..1f while downloading, null otherwise. */
    val downloadProgress: StateFlow<Float?> = _downloadProgress.asStateFlow()

    suspend fun check(): UpdateState = updateChecker.check()

    /**
     * Downloads [info]'s APK into the cache and verifies its SHA-256 — the asset's
     * `digest` when GitHub provides one, else the sibling `.sha256` asset. Returns
     * the verified file, or null on any failure (partial/bad files are deleted).
     */
    suspend fun download(info: UpdateInfo): File? {
        _downloadProgress.value = 0f
        return try {
            val directory = File(context.cacheDir, DOWNLOAD_DIRECTORY).apply { mkdirs() }
            val file = File(directory, info.apkName)
            apkDownloader.download(info.apkDownloadUrl, directory, info.apkName).collect { fraction ->
                _downloadProgress.value = fraction
            }
            val expected = expectedChecksum(info)
            if (expected == null) {
                Timber.w("No checksum available for %s — refusing to install", info.apkName)
                file.delete()
                null
            } else if (!checksumVerifier.verify(file, expected)) {
                Timber.w("Checksum mismatch for %s — refusing to install", info.apkName)
                file.delete()
                null
            } else {
                file
            }
        } catch (exception: Exception) {
            Timber.e(exception, "Update download failed")
            null
        } finally {
            _downloadProgress.value = null
        }
    }

    /** Hands a downloaded APK to the system installer; see [ApkInstaller.Result]. */
    fun install(info: UpdateInfo, apk: File): ApkInstaller.Result = apkInstaller.install(apk, info.versionName)

    private suspend fun expectedChecksum(info: UpdateInfo): String? {
        info.sha256?.let { return it }
        val url = info.checksumUrl ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body.string().trim().substringBefore(' ')
                }
            }
                .onFailure { Timber.w(it, "Could not fetch checksum from %s", url) }
                .getOrNull()
        }
    }

    private companion object {
        const val DOWNLOAD_DIRECTORY = "selfupdate"
    }
}
