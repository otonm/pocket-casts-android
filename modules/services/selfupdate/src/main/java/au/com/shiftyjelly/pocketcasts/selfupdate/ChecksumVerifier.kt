package au.com.shiftyjelly.pocketcasts.selfupdate

import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Verifies a downloaded file against an expected SHA-256 hex digest. */
class ChecksumVerifier @Inject constructor() {

    /** True only when [file] hashes to [expectedSha256] (case-insensitive hex). */
    suspend fun verify(file: File, expectedSha256: String): Boolean = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        // Accept bare hex or "sha256:<hex>" (any case) — hex itself never contains ':'.
        val expected = expectedSha256.trim().substringAfterLast(':')
        return@withContext actual.equals(expected, ignoreCase = true)
    }

    private companion object {
        const val BUFFER_SIZE = 8192
    }
}
