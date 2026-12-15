package app.oyster.terminal.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Named secrets (API tokens, passwords) encrypted with an AES key held in the Android Keystore.
 *
 * The file lives outside every Linux system's filesystem, and its folder is read-only except while Oyster
 * itself is writing, so `rm` from a shell cannot delete it by accident.
 */
class SecretStore(private val dir: File) {
    private val file = File(dir, "secrets.bin")

    @Synchronized fun names(): List<String> = read().keys.sortedBy { it.lowercase() }

    @Synchronized fun get(name: String): String? = read()[name]

    @Synchronized fun put(name: String, value: String) {
        val clean = name.trim()
        require(NAME_PATTERN.matches(clean)) { "Use letters, numbers, dots, dashes or underscores (up to 64)." }
        write(read() + (clean to value))
    }

    @Synchronized fun remove(name: String) = write(read() - name)

    /** Encrypts all secrets with a passphrase, for a backup the user keeps elsewhere. */
    @Synchronized fun export(passphrase: CharArray): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = passphraseKey(passphrase, salt)
        val cipher = Cipher.getInstance(AES_GCM).apply { init(Cipher.ENCRYPT_MODE, key) }
        val body = cipher.doFinal(toJson(read()).toByteArray(Charsets.UTF_8))
        return MAGIC + salt + cipher.iv + body
    }

    /** Adds the secrets from an [export] file, replacing ones with the same name. Returns how many. */
    @Synchronized fun import(data: ByteArray, passphrase: CharArray): Int {
        require(data.size > MAGIC.size + 28 && data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "This is not an Oyster secrets backup."
        }
        var pos = MAGIC.size
        val salt = data.copyOfRange(pos, pos + 16).also { pos += 16 }
        val iv = data.copyOfRange(pos, pos + 12).also { pos += 12 }
        val key = passphraseKey(passphrase, salt)
        val plain = try {
            Cipher.getInstance(AES_GCM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
                .doFinal(data, pos, data.size - pos)
        } catch (e: Exception) {
            throw IllegalArgumentException("Wrong passphrase, or the file is damaged.")
        }
        val imported = fromJson(String(plain, Charsets.UTF_8))
        write(read() + imported)
        return imported.size
    }

    private fun read(): Map<String, String> {
        if (!file.exists()) return emptyMap()
        val data = file.readBytes()
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, deviceKey(), GCMParameterSpec(128, data, 0, 12))
        return fromJson(String(cipher.doFinal(data, 12, data.size - 12), Charsets.UTF_8))
    }

    private fun write(secrets: Map<String, String>) {
        val cipher = Cipher.getInstance(AES_GCM).apply { init(Cipher.ENCRYPT_MODE, deviceKey()) }
        val body = cipher.iv + cipher.doFinal(toJson(secrets).toByteArray(Charsets.UTF_8))
        dir.mkdirs()
        chmod(dir, 0x1C0) // 0700: writable only for this write
        try {
            val tmp = File(dir, "secrets.bin.tmp")
            tmp.writeBytes(body)
            if (!tmp.renameTo(file)) error("Could not save the vault.")
            chmod(file, 0x100) // 0400
        } finally {
            chmod(dir, 0x140) // 0500: read-only, so rm cannot remove the file
        }
    }

    private fun deviceKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private fun passphraseKey(passphrase: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(raw, "AES")
    }

    private fun toJson(map: Map<String, String>) = JSONObject(map).toString()

    private fun fromJson(text: String): Map<String, String> {
        val json = JSONObject(text)
        return json.keys().asSequence().associateWith { json.getString(it) }
    }

    private fun chmod(f: File, mode: Int) {
        try { Os.chmod(f.path, mode) } catch (_: Exception) {}
    }

    companion object {
        private const val KEY_ALIAS = "oyster-secrets"
        private const val AES_GCM = "AES/GCM/NoPadding"
        private const val PBKDF2_ITERATIONS = 210_000
        private val MAGIC = "OYSTERSECRETS1".toByteArray(Charsets.US_ASCII)
        val NAME_PATTERN = Regex("[A-Za-z0-9._-]{1,64}")
    }
}
