package app.oyster.terminal.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.ECGenParameterSpec

/**
 * SSH keys kept in the Android Keystore. Private keys are generated inside the phone's secure
 * hardware (where available) and cannot be read or copied out, even by Oyster: the app can only
 * ask the Keystore to sign with them.
 */
class SshKeyStore {

    enum class Type(val label: String) {
        ECDSA("ECDSA P-256"),
        RSA("RSA 3072"),
    }

    data class SshKey(
        val alias: String,
        val name: String,
        val type: Type,
        val blob: ByteArray,
        val hardwareBacked: Boolean,
    ) {
        val publicLine: String get() = SshWire.authorizedKeysLine(blob, "$name@oyster")
        val fingerprint: String get() = SshWire.fingerprint(blob)
    }

    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    @Synchronized
    fun list(): List<SshKey> =
        keyStore.aliases().toList()
            .filter { it.startsWith(PREFIX) }
            .mapNotNull { alias -> runCatching { load(alias) }.getOrNull() }
            .sortedBy { it.name.lowercase() }

    @Synchronized
    fun generate(name: String, type: Type): SshKey {
        val clean = name.trim()
        require(NAME_PATTERN.matches(clean)) { "Use letters, numbers, dots, dashes or underscores (up to 40)." }
        val alias = PREFIX + clean
        require(!keyStore.containsAlias(alias)) { "A key named \"$clean\" already exists." }
        val generator = when (type) {
            Type.ECDSA -> KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE).apply {
                initialize(
                    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build(),
                )
            }
            Type.RSA -> KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE).apply {
                initialize(
                    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                        .setKeySize(3072)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                        .build(),
                )
            }
        }
        generator.generateKeyPair()
        return load(alias)
    }

    @Synchronized
    fun delete(alias: String) {
        if (alias.startsWith(PREFIX)) keyStore.deleteEntry(alias)
    }

    /** Signs [data] with the key whose public blob is [blob], as the SSH agent protocol asks. */
    @Synchronized
    fun sign(blob: ByteArray, data: ByteArray, flags: Int): ByteArray? {
        val key = list().firstOrNull { it.blob.contentEquals(blob) } ?: return null
        val privateKey = keyStore.getKey(key.alias, null) as? PrivateKey ?: return null
        return when (key.type) {
            Type.ECDSA -> {
                val der = Signature.getInstance("SHA256withECDSA").run {
                    initSign(privateKey); update(data); sign()
                }
                SshWire.ecdsaSignature(der)
            }
            Type.RSA -> {
                val (algorithm, jca) = when {
                    flags and SSH_AGENT_RSA_SHA2_512 != 0 -> "rsa-sha2-512" to "SHA512withRSA"
                    flags and SSH_AGENT_RSA_SHA2_256 != 0 -> "rsa-sha2-256" to "SHA256withRSA"
                    else -> return null // legacy SHA-1 "ssh-rsa" signatures are not supported
                }
                val raw = Signature.getInstance(jca).run { initSign(privateKey); update(data); sign() }
                SshWire.rsaSignature(algorithm, raw)
            }
        }
    }

    private fun load(alias: String): SshKey {
        val cert = keyStore.getCertificate(alias) ?: error("no public key for $alias")
        val (type, blob) = when (val pub = cert.publicKey) {
            is ECPublicKey -> Type.ECDSA to SshWire.ecdsaP256PublicBlob(pub.w.affineX, pub.w.affineY)
            is RSAPublicKey -> Type.RSA to SshWire.rsaPublicBlob(pub.publicExponent, pub.modulus)
            else -> error("unsupported key")
        }
        val hardware = runCatching {
            val key = keyStore.getKey(alias, null) as PrivateKey
            val info = KeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE).getKeySpec(key, KeyInfo::class.java)
            @Suppress("DEPRECATION")
            info.isInsideSecureHardware
        }.getOrDefault(false)
        return SshKey(alias, alias.removePrefix(PREFIX), type, blob, hardware)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val PREFIX = "oyster-ssh:"
        val NAME_PATTERN = Regex("[A-Za-z0-9._-]{1,40}")
        const val SSH_AGENT_RSA_SHA2_256 = 2
        const val SSH_AGENT_RSA_SHA2_512 = 4
    }
}
