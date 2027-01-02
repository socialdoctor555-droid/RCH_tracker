package org.rch.register.data.sync

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.flow.MutableStateFlow
import org.rch.register.data.photo.PhotoStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.rch.register.security.KeystoreCrypto
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class LoginMethod {
    NEW_ANM_SUBCENTRE,
    INVITE_CODE,
    EMAIL_PASSWORD,
    WHATSAPP_SYNC,
    OFFLINE_ONLY,
}

data class ProfileActivityState(
    val profileKey: String = ProfileActivityStore.DEFAULT_OFFLINE_KEY,
    val registeredAtMs: Long = 0L,
    val loginMethod: LoginMethod = LoginMethod.OFFLINE_ONLY,
    val activeDaysCount: Int = 0,
    val lastActiveDay: String = "",
    val hasSavedTeamPassphrase: Boolean = false,
    val hasSavedWaPassphrase: Boolean = false,
    val hasRecoveryQuestion: Boolean = false,
    val recoveryQuestion: String = "",
    val avatarPhotoPath: String? = null,
)

/**
 * Tracks per-profile registration date, login method, active usage days,
 * recovery-question status cache, and AndroidKeyStore-wrapped passphrases so
 * signed-in ANMs and ASHAs can view/copy their sync passphrase safely from Profile.
 */
class ProfileActivityStore(
    context: Context,
    private val crypto: KeystoreCrypto,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    @Volatile private var lastRecordedKeyDay: String = ""
    @Volatile private var currentKey: String = prefs.getString(K_LAST_KEY, DEFAULT_OFFLINE_KEY) ?: DEFAULT_OFFLINE_KEY

    private val _state = MutableStateFlow(loadForKey(currentKey))
    val state: StateFlow<ProfileActivityState> = _state.asStateFlow()

    fun profileKeyFor(session: SyncSessionState): String = when (session.syncMode) {
        SyncMode.SUPABASE_SYNC -> session.profile?.userId?.takeIf { it.isNotBlank() }?.let { "sb_$it" } ?: DEFAULT_OFFLINE_KEY
        SyncMode.WHATSAPP_SYNC -> DEFAULT_WHATSAPP_KEY
        SyncMode.OFFLINE_ONLY -> DEFAULT_OFFLINE_KEY
    }

    fun selectProfile(profileKey: String) {
        synchronized(lock) {
            currentKey = profileKey
            prefs.edit().putString(K_LAST_KEY, profileKey).apply()
            _state.value = loadForKey(profileKey)
        }
    }

    /** Records today's calendar date once per day per profile key (zero I/O on repeat calls). */
    fun recordActiveToday(profileKey: String, defaultMethod: LoginMethod? = null) {
        val today = LocalDate.now().toString()
        val guard = "$profileKey|$today"
        if (lastRecordedKeyDay == guard && currentKey == profileKey) return
        synchronized(lock) {
            val daysKey = k(profileKey, "days")
            val regKey = k(profileKey, "reg")
            val methodKey = k(profileKey, "method")
            val existingDays = prefs.getStringSet(daysKey, emptySet()).orEmpty()
            val updatedDays = HashSet<String>(existingDays.size + 1).apply {
                addAll(existingDays)
                add(today)
            }
            val edit = prefs.edit()
                .putString(K_LAST_KEY, profileKey)
                .putStringSet(daysKey, updatedDays)
                .putString(k(profileKey, "last_day"), today)
            if (prefs.getLong(regKey, 0L) <= 0L) {
                edit.putLong(regKey, System.currentTimeMillis())
            }
            if (defaultMethod != null && !prefs.contains(methodKey)) {
                edit.putString(methodKey, defaultMethod.name)
            }
            edit.apply()
            currentKey = profileKey
            lastRecordedKeyDay = guard
            _state.value = loadForKey(profileKey)
        }
    }

    fun recordSupabaseLogin(
        userId: String,
        method: LoginMethod,
        createdAtIso: String,
    ) {
        val key = "sb_$userId"
        val parsedCreatedMs = parseIsoToEpochMillis(createdAtIso)
        synchronized(lock) {
            val regKey = k(key, "reg")
            val methodKey = k(key, "method")
            val existingReg = prefs.getLong(regKey, 0L)
            val resolvedReg = when {
                parsedCreatedMs != null && parsedCreatedMs > 0L -> parsedCreatedMs
                existingReg > 0L -> existingReg
                else -> System.currentTimeMillis()
            }
            val existingMethod = prefs.getString(methodKey, null)
            // Keep original onboarding method (New ANM / Invite Code) if user later signs back in via Email/Password.
            val finalMethod = when {
                method == LoginMethod.NEW_ANM_SUBCENTRE || method == LoginMethod.INVITE_CODE -> method.name
                !existingMethod.isNullOrBlank() -> existingMethod
                else -> method.name
            }
            val today = LocalDate.now().toString()
            val daysKey = k(key, "days")
            val updatedDays = HashSet<String>(prefs.getStringSet(daysKey, emptySet()).orEmpty()).apply { add(today) }
            prefs.edit()
                .putString(K_LAST_KEY, key)
                .putLong(regKey, resolvedReg)
                .putString(methodKey, finalMethod)
                .putStringSet(daysKey, updatedDays)
                .putString(k(key, "last_day"), today)
                .apply()
            currentKey = key
            lastRecordedKeyDay = "$key|$today"
            _state.value = loadForKey(key)
        }
    }

    fun recordRegisteredAtIfKnown(userId: String, createdAtIso: String) {
        val parsedMs = parseIsoToEpochMillis(createdAtIso) ?: return
        if (parsedMs <= 0L) return
        val key = "sb_$userId"
        synchronized(lock) {
            val regKey = k(key, "reg")
            val current = prefs.getLong(regKey, 0L)
            if (current <= 0L || parsedMs < current) {
                prefs.edit().putLong(regKey, parsedMs).apply()
                if (currentKey == key) _state.value = loadForKey(key)
            }
        }
    }

    fun saveTeamPassphrasePlain(userId: String, passphrase: CharArray) {
        if (passphrase.isEmpty()) return
        val enc = runCatching { crypto.encryptText(String(passphrase)) }.getOrNull() ?: return
        val key = "sb_$userId"
        synchronized(lock) {
            prefs.edit().putString(k(key, "team_pass_enc"), enc).apply()
            if (currentKey == key) _state.value = loadForKey(key)
        }
    }

    fun revealTeamPassphrase(userId: String): String? {
        val enc = prefs.getString(k("sb_$userId", "team_pass_enc"), null) ?: return null
        return runCatching { crypto.decryptText(enc) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    fun clearTeamPassphrase(userId: String? = null) {
        synchronized(lock) {
            val edit = prefs.edit()
            if (!userId.isNullOrBlank()) {
                edit.remove(k("sb_$userId", "team_pass_enc"))
            } else {
                prefs.all.keys.filter { it.endsWith("_team_pass_enc") }.forEach { edit.remove(it) }
            }
            edit.apply()
            _state.value = loadForKey(currentKey)
        }
    }

    fun saveWhatsAppPassphrasePlain(passphrase: CharArray) {
        if (passphrase.isEmpty()) return
        val enc = runCatching { crypto.encryptText(String(passphrase)) }.getOrNull() ?: return
        synchronized(lock) {
            val regKey = k(DEFAULT_WHATSAPP_KEY, "reg")
            val edit = prefs.edit()
                .putString(K_WA_PASS_ENC, enc)
                .putString(k(DEFAULT_WHATSAPP_KEY, "method"), LoginMethod.WHATSAPP_SYNC.name)
            if (prefs.getLong(regKey, 0L) <= 0L) {
                edit.putLong(regKey, System.currentTimeMillis())
            }
            edit.apply()
            _state.value = loadForKey(currentKey)
        }
    }

    fun revealWhatsAppPassphrase(): String? {
        val enc = prefs.getString(K_WA_PASS_ENC, null) ?: return null
        return runCatching { crypto.decryptText(enc) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    fun saveRecoveryStatus(userId: String, hasRecovery: Boolean, question: String) {
        val key = "sb_$userId"
        synchronized(lock) {
            prefs.edit()
                .putBoolean(k(key, "has_rec"), hasRecovery)
                .putString(k(key, "rec_q"), if (hasRecovery) question else "")
                .apply()
            if (currentKey == key) _state.value = loadForKey(key)
        }
    }

    fun saveAvatarPath(profileKey: String, photoName: String?) {
        synchronized(lock) {
            val key = k(profileKey, "avatar")
            val edit = prefs.edit()
            if (photoName.isNullOrBlank()) edit.remove(key) else edit.putString(key, photoName)
            edit.apply()
            if (currentKey == profileKey) _state.value = loadForKey(profileKey)
        }
    }

    /**
     * Imports a staff (ANM/ASHA) profile photo from a gallery Uri in compact medium-low quality
     * (max 480 px, JPEG q=65, ~18-35 KB) so it stays sharp in avatars while saving storage.
     */
    fun importCompactAvatar(context: Context, photos: PhotoStore, uri: Uri, profileKey: String): String {
        val temp = photos.newTempFile()
        try {
            checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                temp.outputStream().use { input.copyTo(it, bufferSize = 16_384) }
            }
            return importCompactAvatar(photos, temp, profileKey)
        } finally {
            temp.delete()
        }
    }

    /**
     * Takes ownership of [temp] and always deletes it. Compresses to max 480 px / JPEG 65,
     * encrypts in [PhotoStore], removes any previous staff avatar file, and updates state.
     */
    fun importCompactAvatar(photos: PhotoStore, temp: File, profileKey: String): String {
        var source: Bitmap? = null
        var fixed: Bitmap? = null
        var jpegBytes: ByteArray? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.path, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            check(maxDim > 0) { "Not a valid image" }
            var sample = 1
            while (maxDim / (sample * 2) >= AVATAR_MAX_PX) sample *= 2
            val decoded = checkNotNull(
                BitmapFactory.decodeFile(
                    temp.path,
                    BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.RGB_565
                    },
                ),
            ) { "Not a valid image" }
            source = decoded
            val exif = runCatching { ExifInterface(temp) }.getOrNull()
            val scale = minOf(1f, AVATAR_MAX_PX.toFloat() / maxOf(decoded.width, decoded.height))
            val matrix = Matrix().apply {
                postScale(scale, scale)
                if (exif?.isFlipped == true) postScale(-1f, 1f)
                val rot = exif?.rotationDegrees ?: 0
                if (rot != 0) postRotate(rot.toFloat())
            }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            fixed = rotated
            if (rotated !== decoded) {
                decoded.recycle()
                source = null
            }
            val encoded = ByteArrayOutputStream(24 * 1024).also {
                rotated.compress(Bitmap.CompressFormat.JPEG, AVATAR_JPEG_QUALITY, it)
            }.toByteArray()
            jpegBytes = encoded
            rotated.recycle()
            fixed = null

            val newName = "${UUID.randomUUID()}.enc"
            photos.write(newName, encoded)
            val oldName = prefs.getString(k(profileKey, "avatar"), null)
            saveAvatarPath(profileKey, newName)
            if (!oldName.isNullOrBlank() && oldName != newName) {
                runCatching { photos.delete(oldName) }
            }
            return newName
        } finally {
            jpegBytes?.fill(0)
            val f = fixed
            if (f != null && !f.isRecycled) f.recycle()
            val s = source
            if (s != null && !s.isRecycled) s.recycle()
            temp.delete()
        }
    }

    fun removeAvatar(photos: PhotoStore, profileKey: String) {
        val oldName = prefs.getString(k(profileKey, "avatar"), null)
        saveAvatarPath(profileKey, null)
        if (!oldName.isNullOrBlank()) {
            runCatching { photos.delete(oldName) }
        }
    }

    fun snapshotFor(profileKey: String): ProfileActivityState = synchronized(lock) {
        loadForKey(profileKey)
    }

    private fun loadForKey(profileKey: String): ProfileActivityState {
        val regMs = prefs.getLong(k(profileKey, "reg"), 0L)
        val fallbackMethod = when {
            profileKey.startsWith("sb_") -> LoginMethod.EMAIL_PASSWORD
            profileKey == DEFAULT_WHATSAPP_KEY -> LoginMethod.WHATSAPP_SYNC
            else -> LoginMethod.OFFLINE_ONLY
        }
        val method = runCatching {
            LoginMethod.valueOf(prefs.getString(k(profileKey, "method"), fallbackMethod.name) ?: fallbackMethod.name)
        }.getOrDefault(fallbackMethod)
        val days = prefs.getStringSet(k(profileKey, "days"), emptySet()).orEmpty()
        val lastDay = prefs.getString(k(profileKey, "last_day"), "").orEmpty()
        val hasTeamPass = !prefs.getString(k(profileKey, "team_pass_enc"), null).isNullOrBlank()
        val hasWaPass = !prefs.getString(K_WA_PASS_ENC, null).isNullOrBlank()
        val hasRec = prefs.getBoolean(k(profileKey, "has_rec"), false)
        val recQ = prefs.getString(k(profileKey, "rec_q"), "").orEmpty()
        val avatar = prefs.getString(k(profileKey, "avatar"), null)?.takeIf { it.isNotBlank() }
        return ProfileActivityState(
            profileKey = profileKey,
            registeredAtMs = regMs,
            loginMethod = method,
            activeDaysCount = days.size,
            lastActiveDay = lastDay,
            hasSavedTeamPassphrase = hasTeamPass,
            hasSavedWaPassphrase = hasWaPass,
            hasRecoveryQuestion = hasRec,
            recoveryQuestion = recQ,
            avatarPhotoPath = avatar,
        )
    }

    private fun k(profileKey: String, suffix: String): String = "${profileKey}_$suffix"

    companion object {
        const val PREFS_NAME = "profile_meta"
        const val DEFAULT_OFFLINE_KEY = "offline_local"
        const val DEFAULT_WHATSAPP_KEY = "whatsapp_local"
        private const val K_LAST_KEY = "last_profile_key"
        private const val K_WA_PASS_ENC = "wa_pass_enc"
        private const val AVATAR_MAX_PX = 480
        private const val AVATAR_JPEG_QUALITY = 65

        fun parseIsoToEpochMillis(iso: String?): Long? {
            if (iso.isNullOrBlank()) return null
            val trimmed = iso.trim()
            return runCatching { Instant.parse(trimmed).toEpochMilli() }.getOrElse {
                runCatching { java.time.OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }.getOrNull()
            }
        }

        fun inclusiveDaysSince(registeredAtMs: Long, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Int {
            if (registeredAtMs <= 0L) return 1
            val regDate = Instant.ofEpochMilli(registeredAtMs).atZone(zone).toLocalDate()
            val diff = ChronoUnit.DAYS.between(regDate, today)
            return (diff.coerceAtLeast(0L) + 1L).toInt()
        }

        fun isLocalOnlyLoginId(email: String): Boolean {
            val lower = email.trim().lowercase()
            return lower.endsWith(".local") || lower.endsWith("@maatrini.local") || lower.endsWith("@emaatrini.local") || lower.endsWith("@janani.local")
        }
    }
}
