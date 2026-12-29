package org.rch.register.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.rch.register.R
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

const val PIN_MIN_LENGTH = 4
const val PIN_MAX_LENGTH = 6
const val PIN_MAX_ATTEMPTS = 4

val RECOVERY_QUESTION_RES: List<Int> = listOf(
    R.string.pin_q_1,
    R.string.pin_q_2,
    R.string.pin_q_3,
    R.string.pin_q_4,
    R.string.pin_q_5,
    R.string.pin_q_6,
)

fun pbkdf2(secret: CharArray, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(secret, salt, 210_000, 256)
    return try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        spec.clearPassword()
    }
}

data class PinLockState(
    val enabled: Boolean = false,
    val isSet: Boolean = false,
    val pinLength: Int = 0, // 4..6 when known; 0 for legacy pre-update PINs until first unlock
    val biometricEnabled: Boolean = false,
    val hasRecovery: Boolean = false,
    val recoveryQuestionIndex: Int = -1,
    val failedAttempts: Int = 0,
)

class PinManager(context: Context, private val crypto: KeystoreCrypto) {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<PinLockState> = _state.asStateFlow()

    val isSet get() = prefs.contains("hash")
    val isEnabled get() = isSet && prefs.getBoolean("enabled", false)
    val biometricEnabled get() = prefs.getBoolean("bio", false)
    val pinLength get() = prefs.getInt("len", 0).takeIf { it in PIN_MIN_LENGTH..PIN_MAX_LENGTH } ?: 0
    val hasRecovery get() = prefs.getInt("rq_idx", -1) in RECOVERY_QUESTION_RES.indices && prefs.contains("rq_hash")
    val recoveryQuestionIndex get() = prefs.getInt("rq_idx", -1)
    val failedAttempts get() = prefs.getInt("fails", 0)
    val remainingAttempts get() = (PIN_MAX_ATTEMPTS - failedAttempts).coerceAtLeast(0)

    private fun loadState(): PinLockState {
        val hasHash = prefs.contains("hash")
        val qIdx = prefs.getInt("rq_idx", -1)
        val hasRec = qIdx in RECOVERY_QUESTION_RES.indices && prefs.contains("rq_hash")
        val len = prefs.getInt("len", 0).takeIf { it in PIN_MIN_LENGTH..PIN_MAX_LENGTH } ?: 0
        return PinLockState(
            enabled = hasHash && prefs.getBoolean("enabled", false),
            isSet = hasHash,
            pinLength = len,
            biometricEnabled = prefs.getBoolean("bio", false),
            hasRecovery = hasRec,
            recoveryQuestionIndex = if (hasRec) qIdx else -1,
            failedAttempts = prefs.getInt("fails", 0),
        )
    }

    private fun refresh() {
        _state.value = loadState()
    }

    private fun normalizeAnswer(answer: String): String =
        answer.trim().lowercase().replace(MULTI_SPACE_REGEX, " ")

    private fun encodeSecretHash(secret: CharArray): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(secret, salt)
        secret.fill('\u0000')
        return android.util.Base64.encodeToString(
            crypto.encrypt(salt + hash),
            android.util.Base64.NO_WRAP,
        )
    }

    private fun matchesEncodedHash(encoded: String?, candidate: CharArray): Boolean {
        if (encoded.isNullOrBlank()) {
            candidate.fill('\u0000')
            return false
        }
        return try {
            val stored = crypto.decrypt(android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP))
            if (stored.size <= 16) false
            else MessageDigest.isEqual(
                stored.copyOfRange(16, stored.size),
                pbkdf2(candidate, stored.copyOfRange(0, 16)),
            )
        } catch (_: Exception) {
            false
        } finally {
            candidate.fill('\u0000')
        }
    }

    fun create(
        pin: String,
        biometric: Boolean,
        recoveryQuestionIdx: Int? = null,
        recoveryAnswer: String? = null,
    ) {
        require(pin.length in PIN_MIN_LENGTH..PIN_MAX_LENGTH && pin.all { it.isDigit() })
        val editor = prefs.edit()
            .putString("hash", encodeSecretHash(pin.toCharArray()))
            .putInt("len", pin.length)
            .putBoolean("bio", biometric)
            .putBoolean("enabled", true)
            .putInt("fails", 0)
            .remove("wait")

        val cleanAnswer = recoveryAnswer?.let(::normalizeAnswer).orEmpty()
        if (recoveryQuestionIdx != null &&
            recoveryQuestionIdx in RECOVERY_QUESTION_RES.indices &&
            cleanAnswer.length >= 2
        ) {
            editor.putInt("rq_idx", recoveryQuestionIdx)
                .putString("rq_hash", encodeSecretHash(cleanAnswer.toCharArray()))
        } else {
            editor.remove("rq_idx").remove("rq_hash")
        }
        editor.commit()
        refresh()
    }

    fun updateRecovery(questionIdx: Int?, answer: String?) {
        val cleanAnswer = answer?.let(::normalizeAnswer).orEmpty()
        val editor = prefs.edit()
        if (questionIdx != null && questionIdx in RECOVERY_QUESTION_RES.indices && cleanAnswer.length >= 2) {
            editor.putInt("rq_idx", questionIdx)
                .putString("rq_hash", encodeSecretHash(cleanAnswer.toCharArray()))
        } else {
            editor.remove("rq_idx").remove("rq_hash")
        }
        editor.commit()
        refresh()
    }

    fun verifyRecoveryAnswer(answer: String): Boolean {
        if (!hasRecovery) return false
        val clean = normalizeAnswer(answer)
        if (clean.isEmpty()) return false
        val ok = matchesEncodedHash(prefs.getString("rq_hash", null), clean.toCharArray())
        if (ok) {
            // Clear any active PIN lockout so the user can immediately set a new PIN.
            prefs.edit().putInt("fails", 0).remove("wait").commit()
            refresh()
        }
        return ok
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
            .remove("len")
            .remove("bio")
            .remove("rq_idx")
            .remove("rq_hash")
            .putBoolean("enabled", false)
            .putInt("fails", 0)
            .remove("wait")
            .commit()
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

    /**
     * Used only for legacy PINs created before [pinLength] was stored: checks if [pin] matches
     * without recording a failure yet, and records the exact length on match.
     */
    fun tryMatchWithoutPenalty(pin: String): Boolean {
        if (secondsLocked() > 0) return false
        val ok = matchesEncodedHash(prefs.getString("hash", null), pin.toCharArray())
        if (ok) {
            prefs.edit()
                .putInt("len", pin.length)
                .putInt("fails", 0)
                .remove("wait")
                .commit()
            refresh()
        }
        return ok
    }

    fun verify(pin: String): Boolean {
        if (secondsLocked() > 0) return false
        val ok = matchesEncodedHash(prefs.getString("hash", null), pin.toCharArray())
        val fails = if (ok) 0 else prefs.getInt("fails", 0) + 1
        // Maximum 4 wrong attempts before lockout (60s, then doubles per further miss, capped at 16 min).
        val wait = if (!ok && fails >= PIN_MAX_ATTEMPTS) {
            val step = (fails - PIN_MAX_ATTEMPTS).coerceAtMost(4)
            60_000L * (1L shl step)
        } else 0L
        val editor = prefs.edit()
            .putInt("fails", fails)
            .putLong("wait", wait)
            .putLong("start", SystemClock.elapsedRealtime())
            .putInt("boot", Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, 0))
        if (ok && pin.length in PIN_MIN_LENGTH..PIN_MAX_LENGTH) {
            editor.putInt("len", pin.length)
        }
        // commit(): the count must be saved even if the app is closed straight away.
        editor.commit()
        refresh()
        return ok
    }

    companion object {
        private val MULTI_SPACE_REGEX = Regex("""\s+""")
    }
}
