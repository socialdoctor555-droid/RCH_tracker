package org.rch.register.data.sync

import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Client-side AES-256-GCM end-to-end encryption using a shared Sub-Centre Team Key
 * derived from the ANM's sync passphrase + teamId. Uses only standard JDK/API-26+
 * crypto so Aadhaar numbers and card photos are encrypted before leaving the device.
 */
object TeamE2eeCrypto {
    private val MAGIC = byteArrayOf('J'.code.toByte(), 'E'.code.toByte(), '2'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte())
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 210_000
    private const val STRING_PREFIX = "e2ee:v1:"

    private val random = SecureRandom()

    fun deriveTeamKey(passphrase: CharArray, teamId: String): ByteArray {
        require(passphrase.size >= 8) { "Team passphrase must be at least 8 characters" }
        val cleanTeam = teamId.trim().lowercase()
        require(cleanTeam.isNotEmpty()) { "Team ID is required" }
        val salt = MessageDigest.getInstance("SHA-256")
            .digest("janani-team-e2ee-v1:$cleanTeam".toByteArray(Charsets.UTF_8))
            .copyOf(16)
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            salt.fill(0)
        }
    }

    /** Short non-sensitive hex fingerprint so ANM and ASHAs can verify they entered the same passphrase. */
    fun keyFingerprint(key: ByteArray): String {
        require(key.size == 32) { "Expected 256-bit key" }
        val md = MessageDigest.getInstance("SHA-256")
        md.update("janani-fp-v1:".toByteArray(Charsets.UTF_8))
        md.update(key)
        return md.digest().take(4).joinToString("") { "%02X".format(it) }
    }

    fun encryptBytes(plain: ByteArray, key: ByteArray, aad: String = ""): ByteArray {
        require(key.size == 32) { "Expected 256-bit key" }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            if (aad.isNotEmpty()) updateAAD(aad.toByteArray(Charsets.UTF_8))
        }
        val body = cipher.doFinal(plain)
        return ByteArray(MAGIC.size + IV_LEN + body.size).apply {
            MAGIC.copyInto(this, 0)
            iv.copyInto(this, MAGIC.size)
            body.copyInto(this, MAGIC.size + IV_LEN)
        }
    }

    fun decryptBytes(blob: ByteArray, key: ByteArray, aad: String = ""): ByteArray {
        require(key.size == 32) { "Expected 256-bit key" }
        val headerLen = MAGIC.size + IV_LEN
        if (blob.size < headerLen + 16) throw GeneralSecurityException("Truncated E2EE payload")
        for (i in MAGIC.indices) {
            if (blob[i] != MAGIC[i]) throw GeneralSecurityException("Unknown E2EE header")
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, blob, MAGIC.size, IV_LEN))
            if (aad.isNotEmpty()) updateAAD(aad.toByteArray(Charsets.UTF_8))
        }
        return cipher.doFinal(blob, headerLen, blob.size - headerLen)
    }

    fun encryptString(plain: String, key: ByteArray, aad: String = ""): String {
        val bytes = plain.toByteArray(Charsets.UTF_8)
        return try {
            STRING_PREFIX + Base64.getEncoder().encodeToString(encryptBytes(bytes, key, aad))
        } finally {
            bytes.fill(0)
        }
    }

    fun decryptString(encoded: String, key: ByteArray, aad: String = ""): String {
        if (!encoded.startsWith(STRING_PREFIX)) throw GeneralSecurityException("Unsupported E2EE string format")
        val raw = Base64.getDecoder().decode(encoded.removePrefix(STRING_PREFIX))
        val plain = decryptBytes(raw, key, aad)
        return try {
            String(plain, Charsets.UTF_8)
        } finally {
            plain.fill(0)
        }
    }

    fun isEncryptedString(value: String?): Boolean = value?.startsWith(STRING_PREFIX) == true
}
