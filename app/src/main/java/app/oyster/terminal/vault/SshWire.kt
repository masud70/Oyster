package app.oyster.terminal.vault

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.math.BigInteger
import java.security.MessageDigest
import java.util.Base64

/** SSH wire-format helpers (RFC 4251) used by the agent. Pure Kotlin so it can be unit-tested. */
class SshWriter {
    private val out = ByteArrayOutputStream()
    fun byte(v: Int) = apply { out.write(v) }
    fun u32(v: Int) = apply {
        out.write(v ushr 24 and 0xFF); out.write(v ushr 16 and 0xFF); out.write(v ushr 8 and 0xFF); out.write(v and 0xFF)
    }
    fun string(bytes: ByteArray) = apply { u32(bytes.size); out.write(bytes) }
    fun string(text: String) = string(text.toByteArray(Charsets.UTF_8))
    fun mpint(v: BigInteger) = string(if (v.signum() == 0) ByteArray(0) else v.toByteArray())
    fun bytes(): ByteArray = out.toByteArray()
}

class SshReader(private val buf: ByteArray, private var pos: Int = 0) {
    fun byte(): Int {
        if (pos >= buf.size) throw EOFException()
        return buf[pos++].toInt() and 0xFF
    }
    fun u32(): Int = (byte() shl 24) or (byte() shl 16) or (byte() shl 8) or byte()
    fun string(): ByteArray {
        val len = u32()
        if (len < 0 || pos + len > buf.size) throw EOFException()
        return buf.copyOfRange(pos, pos + len).also { pos += len }
    }
}

object SshWire {
    const val ECDSA_P256 = "ecdsa-sha2-nistp256"
    const val RSA = "ssh-rsa"

    fun ecdsaP256PublicBlob(x: BigInteger, y: BigInteger): ByteArray {
        val point = byteArrayOf(0x04) + unsigned(x, 32) + unsigned(y, 32)
        return SshWriter().string(ECDSA_P256).string("nistp256").string(point).bytes()
    }

    fun rsaPublicBlob(exponent: BigInteger, modulus: BigInteger): ByteArray =
        SshWriter().string(RSA).mpint(exponent).mpint(modulus).bytes()

    fun keyType(blob: ByteArray): String = String(SshReader(blob).string(), Charsets.UTF_8)

    /** Converts a DER ECDSA signature (SEQUENCE { INTEGER r, INTEGER s }) into SSH's format. */
    fun ecdsaSignature(der: ByteArray): ByteArray {
        val (r, s) = parseDerSignature(der)
        val inner = SshWriter().mpint(r).mpint(s).bytes()
        return SshWriter().string(ECDSA_P256).string(inner).bytes()
    }

    fun rsaSignature(algorithm: String, raw: ByteArray): ByteArray =
        SshWriter().string(algorithm).string(raw).bytes()

    fun authorizedKeysLine(blob: ByteArray, comment: String): String =
        "${keyType(blob)} ${Base64.getEncoder().encodeToString(blob)} $comment".trim()

    fun fingerprint(blob: ByteArray): String =
        "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(blob))

    internal fun parseDerSignature(der: ByteArray): Pair<BigInteger, BigInteger> {
        var pos = 0
        fun readLength(): Int {
            val first = der[pos++].toInt() and 0xFF
            if (first < 0x80) return first
            var len = 0
            repeat(first and 0x7F) { len = (len shl 8) or (der[pos++].toInt() and 0xFF) }
            return len
        }
        fun readInteger(): BigInteger {
            require(der[pos++].toInt() == 0x02) { "expected INTEGER" }
            val len = readLength()
            return BigInteger(1, der.copyOfRange(pos, pos + len)).also { pos += len }
        }
        require(der[pos++].toInt() == 0x30) { "expected SEQUENCE" }
        readLength()
        val r = readInteger()
        val s = readInteger()
        return r to s
    }

    private fun unsigned(v: BigInteger, size: Int): ByteArray {
        val raw = v.toByteArray()
        return when {
            raw.size == size -> raw
            raw.size > size -> raw.copyOfRange(raw.size - size, raw.size)
            else -> ByteArray(size - raw.size) + raw
        }
    }
}
