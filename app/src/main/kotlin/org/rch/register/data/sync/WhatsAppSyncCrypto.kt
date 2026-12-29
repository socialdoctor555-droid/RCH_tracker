package org.rch.register.data.sync

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM helpers for .rchsync file encryption, key fingerprinting, filename sanitization,
 * and idempotent timestamp/tombstone merge rules.
 */
object WhatsAppSyncCrypto {
    const val MAGIC = "RCHSYNC1"
    const val FORMAT_VERSION: Byte = 1
    private const val PBKDF2_ITERATIONS = 210_000
    private val MASTER_SALT = MessageDigest.getInstance("SHA-256")
        .digest("emaatrini-wa-sync-master-v1".toByteArray(Charsets.UTF_8))
        .copyOf(16)
    private val NON_ALNUM = Regex("[^A-Za-z0-9]+")

    /** Derives a 256-bit master key from the shared WhatsApp transfer passphrase (8+ chars). */
    fun deriveMasterKey(passphrase: CharArray): ByteArray {
        require(passphrase.size >= 8) { "Transfer passphrase must be at least 8 characters" }
        val spec = PBEKeySpec(passphrase, MASTER_SALT, PBKDF2_ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** Short 8-character uppercase hex fingerprint to detect passphrase mismatches immediately. */
    fun keyFingerprint(masterKey: ByteArray): String = TeamE2eeCrypto.keyFingerprint(masterKey)

    /** Derives a unique one-time 256-bit per-file GCM key from [masterKey] + random [fileSalt]. */
    fun deriveFileKey(masterKey: ByteArray, fileSalt: ByteArray): ByteArray {
        require(masterKey.size == 32) { "Expected 256-bit master key" }
        require(fileSalt.size == 16) { "Expected 16-byte file salt" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(masterKey, "HmacSHA256"))
        mac.update("rchsync1-file-key:".toByteArray(Charsets.UTF_8))
        mac.update(fileSalt)
        return mac.doFinal()
    }

    /**
     * Idempotent conflict rule for .rchsync merge:
     * Accept incoming row (including soft-delete tombstones) only when strictly newer than local.
     */
    fun shouldAcceptIncoming(localUpdatedAt: Long, incomingUpdatedAt: Long): Boolean =
        incomingUpdatedAt > localUpdatedAt

    /** Produces a safe ASCII filename slug from an area name. */
    fun sanitizeAreaSlug(rawName: String): String {
        val cleaned = rawName.trim()
            .replace(NON_ALNUM, "_")
            .trim('_')
            .take(24)
        return cleaned.ifEmpty { "Area" }
    }
}
