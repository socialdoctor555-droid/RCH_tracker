package org.rch.register.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.InvalidKeyException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM with a non-exportable AndroidKeyStore key. Output is IV (12 bytes) + ciphertext.
 * Caches only the opaque SecretKey handle in memory to avoid repeating KeyStore Binder IPC
 * on every thumbnail, photo, Aadhaar field, or sync token access.
 */
class KeystoreCrypto(private val alias: String = "rch_master") {
    @Volatile
    private var cachedKey: SecretKey? = null

    private fun key(): SecretKey {
        cachedKey?.let { return it }
        return synchronized(this) {
            cachedKey?.let { return@synchronized it }
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val resolved = (store.getKey(alias, null) as SecretKey?) ?: run {
                val spec = KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                    .apply { init(spec) }.generateKey()
            }
            cachedKey = resolved
            resolved
        }
    }

    private fun encryptOnce(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val iv = cipher.iv
        val body = cipher.doFinal(plain)
        return ByteArray(iv.size + body.size).apply {
            iv.copyInto(this, 0)
            body.copyInto(this, iv.size)
        }
    }

    private fun decryptOnce(data: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12)) }
            .doFinal(data, 12, data.size - 12)

    fun encrypt(plain: ByteArray): ByteArray = try {
        encryptOnce(plain)
    } catch (_: InvalidKeyException) {
        cachedKey = null
        encryptOnce(plain)
    }

    fun decrypt(data: ByteArray): ByteArray = try {
        decryptOnce(data)
    } catch (_: InvalidKeyException) {
        cachedKey = null
        decryptOnce(data)
    }

    fun encryptText(text: String): String {
        val plain = text.toByteArray(Charsets.UTF_8)
        return try {
            Base64.encodeToString(encrypt(plain), Base64.NO_WRAP)
        } finally {
            plain.fill(0)
        }
    }

    fun decryptText(text: String): String {
        val plain = decrypt(Base64.decode(text, Base64.NO_WRAP))
        return try {
            String(plain, Charsets.UTF_8)
        } finally {
            plain.fill(0)
        }
    }
}
