package au.com.shiftyjelly.pocketcasts.selfupdate

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChecksumVerifierTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val verifier = ChecksumVerifier()

    // Known SHA-256 of "hello": 2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824
    private val helloHash = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"

    @Test
    fun `matching checksum verifies`() = runTest {
        val file = tempFolder.newFile("app.apk").apply { writeBytes("hello".toByteArray()) }
        assertTrue(verifier.verify(file, helloHash))
    }

    @Test
    fun `mismatched checksum fails`() = runTest {
        val file = tempFolder.newFile("app.apk").apply { writeBytes("hello".toByteArray()) }
        assertFalse(verifier.verify(file, "0".repeat(64)))
    }

    @Test
    fun `uppercase hex and sha256 prefix are accepted`() = runTest {
        val file = tempFolder.newFile("app.apk").apply { writeBytes("hello".toByteArray()) }
        assertTrue(verifier.verify(file, "SHA256:${helloHash.uppercase()}"))
    }
}
