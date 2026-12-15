package app.oyster.terminal.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class SshWireTest {

    @Test
    fun mpintEncodingFollowsRfc4251() {
        // Examples from RFC 4251 section 5.
        assertArrayEquals(bytes(0, 0, 0, 0), SshWriter().mpint(BigInteger.ZERO).bytes())
        assertArrayEquals(
            bytes(0, 0, 0, 8, 0x09, 0xa3, 0x78, 0xf9, 0xb2, 0xe3, 0x32, 0xa7),
            SshWriter().mpint(BigInteger("9a378f9b2e332a7", 16)).bytes(),
        )
        assertArrayEquals(bytes(0, 0, 0, 2, 0x00, 0x80), SshWriter().mpint(BigInteger.valueOf(0x80)).bytes())
    }

    @Test
    fun ecdsaPublicBlobMatchesOpenSshLayout() {
        val pub = ecKeyPair().public as ECPublicKey
        val blob = SshWire.ecdsaP256PublicBlob(pub.w.affineX, pub.w.affineY)
        val r = SshReader(blob)
        assertEquals("ecdsa-sha2-nistp256", String(r.string()))
        assertEquals("nistp256", String(r.string()))
        val point = r.string()
        assertEquals(65, point.size)
        assertEquals(0x04, point[0].toInt())
        assertEquals(pub.w.affineX, BigInteger(1, point.copyOfRange(1, 33)))
        assertEquals(pub.w.affineY, BigInteger(1, point.copyOfRange(33, 65)))
        assertEquals("ecdsa-sha2-nistp256", SshWire.keyType(blob))
        val line = SshWire.authorizedKeysLine(blob, "test@oyster")
        assertTrue(line.startsWith("ecdsa-sha2-nistp256 AAAAE2VjZHNhLXNoYTItbmlzdHAyNTYAAAAIbmlzdHAyNTYAAABB"))
        assertTrue(line.endsWith(" test@oyster"))
    }

    @Test
    fun ecdsaSignatureRoundTripsAndVerifies() {
        val pair = ecKeyPair()
        val data = "session data to sign".toByteArray()
        val der = Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(data); sign() }
        val sshSig = SshWire.ecdsaSignature(der)

        val outer = SshReader(sshSig)
        assertEquals("ecdsa-sha2-nistp256", String(outer.string()))
        val inner = SshReader(outer.string())
        val r = BigInteger(inner.string())
        val s = BigInteger(inner.string())
        assertTrue(r.signum() > 0 && s.signum() > 0)

        // Re-encode (r, s) as DER and verify with the public key.
        val derAgain = derSequence(r, s)
        val ok = Signature.getInstance("SHA256withECDSA").run { initVerify(pair.public); update(data); verify(derAgain) }
        assertTrue(ok)
    }

    @Test
    fun fingerprintIsUnpaddedSha256() {
        val fp = SshWire.fingerprint(byteArrayOf(1, 2, 3))
        assertTrue(fp.startsWith("SHA256:"))
        assertTrue(!fp.endsWith("="))
        assertEquals(43, fp.removePrefix("SHA256:").length)
        Base64.getDecoder().decode(fp.removePrefix("SHA256:") + "=")
    }

    private fun ecKeyPair() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private fun derSequence(r: BigInteger, s: BigInteger): ByteArray {
        fun int(v: BigInteger): ByteArray { val b = v.toByteArray(); return byteArrayOf(0x02, b.size.toByte()) + b }
        val body = int(r) + int(s)
        return byteArrayOf(0x30, body.size.toByte()) + body
    }

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
}
