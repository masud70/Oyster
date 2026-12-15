package app.oyster.terminal

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.oyster.terminal.vault.SecretStore
import app.oyster.terminal.vault.SshAgentServer
import app.oyster.terminal.vault.SshKeyStore
import app.oyster.terminal.vault.SshReader
import app.oyster.terminal.vault.SshWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs inside the app's process on a device and exercises the real Android
 * Keystore. Every test cleans up after itself: nothing is left in the
 * user's vault.
 */
@RunWith(AndroidJUnit4::class)
class VaultDeviceTest {
    private val keys = SshKeyStore()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun agentSignsWithEcdsaKey() {
        val signature = signWithTemporaryKey("unit-test-ec", SshKeyStore.Type.ECDSA, flags = 0)
        assertEquals("ecdsa-sha2-nistp256", String(signature.string()))
    }

    @Test
    fun agentSignsWithRsaSha512() {
        val signature = signWithTemporaryKey("unit-test-rsa", SshKeyStore.Type.RSA, flags = 4)
        assertEquals("rsa-sha2-512", String(signature.string()))
    }

    @Test
    fun agentRefusesUnknownKey() {
        val agent = SshAgentServer(File("/dev/null"), keys)
        val request = SshWriter().byte(SshAgentServer.SIGN_REQUEST).string(byteArrayOf(1, 2, 3)).string("hello".toByteArray()).u32(0).bytes()
        assertEquals(SshAgentServer.FAILURE, SshReader(agent.handle(request)).byte())
    }

    @Test
    fun secretsSurviveReopening() {
        val dir = File(context.cacheDir, "vault-test-reopen")
        try {
            SecretStore(dir).put("TOKEN", "value-1")
            val reopened = SecretStore(dir)
            assertEquals(listOf("TOKEN"), reopened.names())
            assertEquals("value-1", reopened.get("TOKEN"))
            reopened.remove("TOKEN")
            assertNull(SecretStore(dir).get("TOKEN"))
        } finally {
            dir.makeWritableAndDelete()
        }
    }

    @Test
    fun secretExportImportRoundTrip() {
        val dir = File(context.cacheDir, "vault-test-export")
        try {
            val store = SecretStore(dir)
            store.put("A", "one")
            store.put("B", "two")
            val blob = store.export("correct horse".toCharArray())
            store.remove("A"); store.remove("B")
            assertEquals(2, store.import(blob, "correct horse".toCharArray()))
            assertEquals("one", store.get("A"))
            assertTrue(runCatching { store.import(blob, "wrong pass".toCharArray()) }.isFailure)
        } finally {
            dir.makeWritableAndDelete()
        }
    }

    /** Signs "hello" through the agent with a key that exists only for this test. */
    private fun signWithTemporaryKey(name: String, type: SshKeyStore.Type, flags: Int): SshReader {
        keys.list().filter { it.name == name }.forEach { keys.delete(it.alias) }
        val key = keys.generate(name, type)
        try {
            val agent = SshAgentServer(File("/dev/null"), keys)
            val ids = SshReader(agent.handle(byteArrayOf(SshAgentServer.REQUEST_IDENTITIES.toByte())))
            assertEquals(SshAgentServer.IDENTITIES_ANSWER, ids.byte())
            assertTrue(ids.u32() >= 1)

            val request = SshWriter().byte(SshAgentServer.SIGN_REQUEST).string(key.blob).string("hello".toByteArray()).u32(flags).bytes()
            val reply = SshReader(agent.handle(request))
            assertEquals(SshAgentServer.SIGN_RESPONSE, reply.byte())
            return SshReader(reply.string())
        } finally {
            keys.delete(key.alias)
        }
    }

    /** The store keeps its folder read-only, so open it up before deleting. */
    private fun File.makeWritableAndDelete() {
        walkTopDown().forEach { it.setWritable(true, true) }
        deleteRecursively()
    }
}
