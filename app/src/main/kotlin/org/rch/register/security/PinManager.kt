package org.rch.register.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

fun pbkdf2(secret: CharArray, salt: ByteArray): ByteArray =
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(secret, salt, 210_000, 256)).encoded

data class PinLockState(
    val enabled: Boolean = false,
    val isSet: Boolean = false,
    val biometricEnabled: Boolean = false,
)

class PinManager(context: Context, private val crypto: KeystoreCrypto) {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<PinLockState> = _state.asStateFlow()

    val isSet get() = prefs.contains("hash")
    val isEnabled get() = isSet && prefs.getBoolean("enabled", false)
    val biometricEnabled get() = prefs.getBoolean("bio", false)

    private fun loadState(): PinLockState {
        val hasHash = prefs.contains("hash")
        return PinLockState(
            enabled = hasHash && prefs.getBoolean("enabled", false),
            isSet = hasHash,
            biometricEnabled = prefs.getBoolean("bio", false),
        )
    }

    private fun refresh() {
        _state.value = loadState()
    }

    fun create(pin: String, biometric: Boolean) {
        require(pin.length in 4..6 && pin.all { it.isDigit() })
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        // Salt and hash are Keystore-encrypted, so a short PIN cannot be brute-forced from a copied file.
        prefs.edit()
            .putString(
                "hash",
                android.util.Base64.encodeToString(
                    crypto.encrypt(salt + pbkdf2(pin.toCharArray(), salt)),
                    android.util.Base64.NO_WRAP,
                ),
            )
            .putBoolean("bio", biometric)
            .putBoolean("enabled", true)
            .remove("fails")
            .remove("wait")
            .apply()
        refresh()
    }

    fun setEnabled(enabled: Boolean) {
        if (enabled && !isSet) return
        prefs.edit().putBoolean("enabled", enabled).apply()
        refresh()
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("bio", enabled).apply()
        refresh()
    }

    fun clearPin() {
        prefs.edit()
            .remove("hash")
            .remove("bio")
            .putBoolean("enabled", false)
            .remove("fails")
            .remove("wait")
            .apply()
        refresh()
    }

    /** Counts time since boot, so changing the phone's clock cannot end a lockout. */
    fun secondsLocked(): Long {
        val wait = prefs.getLong("wait", 0)
        if (wait <= 0) return 0
        val now = SystemClock.elapsedRealtime()
        val boot = Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, 0)
        if (prefs.getInt("boot", -1) != boot) {
            // The phone restarted, which resets the timer: the whole wait starts again.
            prefs.edit().putInt("boot", boot).putLong("start", now).apply()
            return (wait + 999) / 1000
        }
        val left = prefs.getLong("start", 0) + wait - now
        if (left <= 0) {
            prefs.edit().remove("wait").apply()
            return 0
        }
        return (left + 999) / 1000
    }

    fun verify(pin: String): Boolean {
        if (secondsLocked() > 0) return false
        val stored = crypto.decrypt(android.util.Base64.decode(prefs.getString("hash", ""), android.util.Base64.NO_WRAP))
        val ok = MessageDigest.isEqual(
            stored.copyOfRange(16, stored.size), pbkdf2(pin.toCharArray(), stored.copyOfRange(0, 16)))
        val fails = if (ok) 0 else prefs.getInt("fails", 0) + 1
        val wait = if (fails >= 5) 30_000L * (fails - 4) else 0L
        // commit(): the count must be saved even if the app is closed straight away.
        prefs.edit().putInt("fails", fails)
            .putLong("wait", wait)
            .putLong("start", SystemClock.elapsedRealtime())
            .putInt("boot", Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, 0))
            .commit()
        return ok
    }
}
