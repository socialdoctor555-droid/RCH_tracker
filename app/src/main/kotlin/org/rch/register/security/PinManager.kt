package org.rch.register.security

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

fun pbkdf2(secret: CharArray, salt: ByteArray): ByteArray =
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(secret, salt, 210_000, 256)).encoded

class PinManager(context: Context, private val crypto: KeystoreCrypto) {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)
    val isSet get() = prefs.contains("hash")
    val biometricEnabled get() = prefs.getBoolean("bio", false)

    fun create(pin: String, biometric: Boolean) {
        require(pin.length in 4..6 && pin.all { it.isDigit() })
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        // Salt and hash are Keystore-encrypted, so a short PIN cannot be brute-forced from a copied file.
        prefs.edit().putString("hash", android.util.Base64.encodeToString(
            crypto.encrypt(salt + pbkdf2(pin.toCharArray(), salt)), android.util.Base64.NO_WRAP))
            .putBoolean("bio", biometric).apply()
    }

    fun secondsLocked(): Long =
        ((prefs.getLong("until", 0) - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)

    fun verify(pin: String): Boolean {
        if (secondsLocked() > 0) return false
        val stored = crypto.decrypt(android.util.Base64.decode(prefs.getString("hash", ""), android.util.Base64.NO_WRAP))
        val ok = MessageDigest.isEqual(
            stored.copyOfRange(16, stored.size), pbkdf2(pin.toCharArray(), stored.copyOfRange(0, 16)))
        val fails = if (ok) 0 else prefs.getInt("fails", 0) + 1
        val wait = if (fails >= 5) 30_000L * (fails - 4) else 0L
        prefs.edit().putInt("fails", fails)
            .putLong("until", if (wait > 0) System.currentTimeMillis() + wait else 0).apply()
        return ok
    }
}
