package org.rch.register.data.sync

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.rch.register.security.KeystoreCrypto
import java.util.UUID

enum class StaffRole { ANM, ASHA }

/** Three mutually exclusive sync modes: enabling one disables the other two. */
enum class SyncMode { OFFLINE_ONLY, WHATSAPP_SYNC, SUPABASE_SYNC }

data class StaffProfile(
    val userId: String,
    val email: String,
    val teamId: String,
    val teamName: String,
    val fullName: String,
    val role: StaffRole,
    val assignedAreaUuid: String?,
    val isActive: Boolean,
)

data class TeamInvite(
    val code: String,
    val teamId: String,
    val inviteRole: StaffRole,
    val assignedAreaUuid: String?,
    val maxUses: Int,
    val usedCount: Int,
    val expiresAt: String,
    val revoked: Boolean,
)

data class SyncSessionState(
    val syncMode: SyncMode = SyncMode.OFFLINE_ONLY,
    val isSignedIn: Boolean = false,
    val profile: StaffProfile? = null,
    val hasTeamKey: Boolean = false,
    val teamKeyFingerprint: String = "",
    val lastSyncedAt: Long = 0L,
    val lastError: String? = null,
    val autoCleanCloudPhotos: Boolean = true,
    val areaAshaMap: Map<String, String> = emptyMap(),
    // WhatsApp zero-server sync settings (isolated from Supabase)
    val waRole: StaffRole = StaffRole.ASHA,
    val waDisplayName: String = "",
    val hasWaPassphrase: Boolean = false,
    val waKeyFingerprint: String = "",
    val waIncludePhotos: Boolean = true,
    val waLastExportAt: Long = 0L,
    val waLastImportAt: Long = 0L,
) {
    val isOfflineOnlyMode: Boolean get() = syncMode == SyncMode.OFFLINE_ONLY
    val isWhatsAppMode: Boolean get() = syncMode == SyncMode.WHATSAPP_SYNC
    val isSupabaseMode: Boolean get() = syncMode == SyncMode.SUPABASE_SYNC
    val isSupabaseActive: Boolean get() = syncMode == SyncMode.SUPABASE_SYNC && isSignedIn && profile != null
}

/**
 * Stores the active SyncMode, Supabase auth tokens/profile/Team E2EE key, and
 * WhatsApp .rchsync E2EE settings in private SharedPreferences (excluded from Auto Backup).
 */
class SyncSessionStore(context: Context, private val crypto: KeystoreCrypto) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val cacheLock = Any()
    private var uploadedPhotosCache: HashSet<String>? = null
    private var clearedPhotosCache: HashSet<String>? = null
    private var waExportCursorsCache: HashMap<String, Long>? = null

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<SyncSessionState> = _state.asStateFlow()

    private fun loadState(): SyncSessionState {
        val userId = prefs.getString(K_USER_ID, null).orEmpty()
        val teamId = prefs.getString(K_TEAM_ID, null).orEmpty()
        val hasTokens = !prefs.getString(K_REFRESH_TOKEN, null).isNullOrBlank()
        val profile = if (userId.isNotEmpty() && teamId.isNotEmpty()) {
            StaffProfile(
                userId = userId,
                email = prefs.getString(K_EMAIL, "").orEmpty(),
                teamId = teamId,
                teamName = prefs.getString(K_TEAM_NAME, "").orEmpty(),
                fullName = prefs.getString(K_FULL_NAME, "").orEmpty(),
                role = runCatching {
                    StaffRole.valueOf(prefs.getString(K_ROLE, StaffRole.ASHA.name) ?: StaffRole.ASHA.name)
                }.getOrDefault(StaffRole.ASHA),
                assignedAreaUuid = prefs.getString(K_AREA_UUID, null)?.takeIf { it.isNotBlank() },
                isActive = prefs.getBoolean(K_IS_ACTIVE, true),
            )
        } else null
        val signedIn = hasTokens && profile != null
        val storedMode = prefs.getString(K_SYNC_MODE, null)
        val syncMode = resolveInitialSyncMode(storedMode, signedIn)
        val waRole = runCatching {
            StaffRole.valueOf(prefs.getString(K_WA_ROLE, StaffRole.ASHA.name) ?: StaffRole.ASHA.name)
        }.getOrDefault(StaffRole.ASHA)

        return SyncSessionState(
            syncMode = syncMode,
            isSignedIn = signedIn,
            profile = profile,
            hasTeamKey = !prefs.getString(K_TEAM_KEY, null).isNullOrBlank(),
            teamKeyFingerprint = prefs.getString(K_TEAM_FP, "").orEmpty(),
            lastSyncedAt = prefs.getLong(K_LAST_SYNCED, 0L),
            lastError = prefs.getString(K_LAST_ERROR, null)?.takeIf { it.isNotBlank() },
            autoCleanCloudPhotos = prefs.getBoolean(K_AUTO_CLEAN_PHOTOS, true),
            areaAshaMap = loadAreaAshaMap(),
            waRole = waRole,
            waDisplayName = prefs.getString(K_WA_NAME, "").orEmpty(),
            hasWaPassphrase = !prefs.getString(K_WA_KEY, null).isNullOrBlank(),
            waKeyFingerprint = prefs.getString(K_WA_FP, "").orEmpty(),
            waIncludePhotos = prefs.getBoolean(K_WA_INCLUDE_PHOTOS, true),
            waLastExportAt = prefs.getLong(K_WA_LAST_EXPORT, 0L),
            waLastImportAt = prefs.getLong(K_WA_LAST_IMPORT, 0L),
        )
    }

    private fun refreshState() {
        _state.value = loadState()
    }

    /** Stable random device identifier for enforcing max 2 logged-in devices per account. */
    fun getOrCreateDeviceId(): String = synchronized(cacheLock) {
        val existing = prefs.getString(K_DEVICE_ID, null)?.trim()
        if (!existing.isNullOrEmpty() && existing.length >= 8) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(K_DEVICE_ID, created).commit()
        created
    }

    fun setSyncMode(mode: SyncMode) {
        prefs.edit().putString(K_SYNC_MODE, mode.name).apply()
        refreshState()
    }

    fun actorDisplayName(): String {
        val st = _state.value
        return when (st.syncMode) {
            SyncMode.OFFLINE_ONLY -> ""
            SyncMode.WHATSAPP_SYNC -> formatRoleAndName(st.waRole, st.waDisplayName)
            SyncMode.SUPABASE_SYNC -> {
                val p = st.profile ?: return ""
                formatRoleAndName(p.role, p.fullName, fallbackRoleOnly = true)
            }
        }
    }

    // ---------- WhatsApp Sync Settings ----------
    fun saveWhatsAppProfile(role: StaffRole, displayName: String) {
        prefs.edit()
            .putString(K_WA_ROLE, role.name)
            .putString(K_WA_NAME, displayName.trim())
            .apply()
        refreshState()
    }

    fun saveWhatsAppPassphrase(passphrase: CharArray): String {
        val derived = WhatsAppSyncCrypto.deriveMasterKey(passphrase)
        return try {
            val fp = WhatsAppSyncCrypto.keyFingerprint(derived)
            val wrapped = Base64.encodeToString(crypto.encrypt(derived), Base64.NO_WRAP)
            prefs.edit()
                .putString(K_WA_KEY, wrapped)
                .putString(K_WA_FP, fp)
                .commit()
            refreshState()
            fp
        } finally {
            derived.fill(0)
        }
    }

    fun getWhatsAppMasterKey(): ByteArray? {
        val wrapped = prefs.getString(K_WA_KEY, null) ?: return null
        return runCatching {
            crypto.decrypt(Base64.decode(wrapped, Base64.NO_WRAP))
        }.getOrNull()?.takeIf { it.size == 32 }
    }

    fun setWhatsAppIncludePhotos(include: Boolean) {
        prefs.edit().putBoolean(K_WA_INCLUDE_PHOTOS, include).apply()
        refreshState()
    }

    private fun waCursorsLocked(): HashMap<String, Long> {
        waExportCursorsCache?.let { return it }
        val raw = prefs.getString(K_WA_EXPORT_CURSORS, null)
        val parsed = HashMap<String, Long>()
        if (!raw.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    parsed[k] = obj.optLong(k, 0L)
                }
            }
        }
        waExportCursorsCache = parsed
        return parsed
    }

    fun getWhatsAppLastExportFor(scopeKey: String): Long = synchronized(cacheLock) {
        waCursorsLocked()[scopeKey] ?: 0L
    }

    fun recordWhatsAppExport(scopeKey: String, now: Long = System.currentTimeMillis()) {
        val encoded = synchronized(cacheLock) {
            val map = waCursorsLocked()
            map[scopeKey] = now
            JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }.toString()
        }
        prefs.edit()
            .putString(K_WA_EXPORT_CURSORS, encoded)
            .putLong(K_WA_LAST_EXPORT, now)
            .apply()
        refreshState()
    }

    fun recordWhatsAppImport(now: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(K_WA_LAST_IMPORT, now).apply()
        refreshState()
    }

    // ---------- Supabase Auth & Team Settings ----------
    fun saveAuthTokens(
        accessToken: String,
        refreshToken: String,
        expiresAtEpochSec: Long,
        email: String,
        userId: String,
    ) {
        prefs.edit()
            .putString(K_ACCESS_TOKEN, crypto.encryptText(accessToken))
            .putString(K_REFRESH_TOKEN, crypto.encryptText(refreshToken))
            .putLong(K_EXPIRES_AT, expiresAtEpochSec)
            .putString(K_EMAIL, email)
            .putString(K_USER_ID, userId)
            .commit()
        refreshState()
    }

    fun saveProfile(profile: StaffProfile) {
        prefs.edit()
            .putString(K_USER_ID, profile.userId)
            .putString(K_EMAIL, profile.email)
            .putString(K_TEAM_ID, profile.teamId)
            .putString(K_TEAM_NAME, profile.teamName)
            .putString(K_FULL_NAME, profile.fullName)
            .putString(K_ROLE, profile.role.name)
            .putString(K_AREA_UUID, profile.assignedAreaUuid.orEmpty())
            .putBoolean(K_IS_ACTIVE, profile.isActive)
            .commit()
        refreshState()
    }

    fun saveTeamPassphrase(passphrase: CharArray, teamId: String): String {
        val derived = TeamE2eeCrypto.deriveTeamKey(passphrase, teamId)
        return try {
            val fp = TeamE2eeCrypto.keyFingerprint(derived)
            val wrapped = Base64.encodeToString(crypto.encrypt(derived), Base64.NO_WRAP)
            prefs.edit()
                .putString(K_TEAM_KEY, wrapped)
                .putString(K_TEAM_FP, fp)
                .commit()
            refreshState()
            fp
        } finally {
            derived.fill(0)
        }
    }

    fun getAccessToken(): String? =
        prefs.getString(K_ACCESS_TOKEN, null)?.let { runCatching { crypto.decryptText(it) }.getOrNull() }

    fun getRefreshToken(): String? =
        prefs.getString(K_REFRESH_TOKEN, null)?.let { runCatching { crypto.decryptText(it) }.getOrNull() }

    fun isAccessTokenExpired(skewSeconds: Long = 60L): Boolean {
        val expiresAt = prefs.getLong(K_EXPIRES_AT, 0L)
        val nowSec = System.currentTimeMillis() / 1000L
        return expiresAt <= nowSec + skewSeconds
    }

    fun getTeamKey(): ByteArray? {
        val wrapped = prefs.getString(K_TEAM_KEY, null) ?: return null
        return runCatching {
            crypto.decrypt(Base64.decode(wrapped, Base64.NO_WRAP))
        }.getOrNull()?.takeIf { it.size == 32 }
    }

    fun recordSyncSuccess(now: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(K_LAST_SYNCED, now)
            .remove(K_LAST_ERROR)
            .apply()
        refreshState()
    }

    fun recordSyncError(message: String) {
        prefs.edit()
            .putString(K_LAST_ERROR, message.take(240))
            .apply()
        refreshState()
    }

    private fun uploadedLocked(): HashSet<String> {
        uploadedPhotosCache?.let { return it }
        return HashSet(prefs.getStringSet(K_UPLOADED_PHOTOS, emptySet()).orEmpty()).also {
            uploadedPhotosCache = it
        }
    }

    private fun clearedLocked(): HashSet<String> {
        clearedPhotosCache?.let { return it }
        return HashSet(prefs.getStringSet(K_CLEARED_PHOTOS, emptySet()).orEmpty()).also {
            clearedPhotosCache = it
        }
    }

    fun isPhotoUploaded(name: String): Boolean = synchronized(cacheLock) {
        name in uploadedLocked()
    }

    fun markPhotoUploaded(name: String) {
        val snapshot = synchronized(cacheLock) {
            val set = uploadedLocked()
            if (set.add(name)) HashSet(set) else null
        }
        if (snapshot != null) {
            prefs.edit().putStringSet(K_UPLOADED_PHOTOS, snapshot).apply()
        }
    }

    fun isPhotoCloudCleared(name: String): Boolean = synchronized(cacheLock) {
        name in clearedLocked()
    }

    fun markPhotoCloudCleared(name: String) {
        val (clearedSnap, uploadedSnap) = synchronized(cacheLock) {
            val cleared = clearedLocked()
            cleared.add(name)
            val uploaded = uploadedLocked()
            uploaded.remove(name)
            HashSet(cleared) to HashSet(uploaded)
        }
        prefs.edit()
            .putStringSet(K_CLEARED_PHOTOS, clearedSnap)
            .putStringSet(K_UPLOADED_PHOTOS, uploadedSnap)
            .apply()
    }

    fun setAutoCleanCloudPhotos(enabled: Boolean) {
        prefs.edit().putBoolean(K_AUTO_CLEAN_PHOTOS, enabled).apply()
        refreshState()
    }

    fun saveAreaAshaMap(map: Map<String, String>) {
        val obj = JSONObject()
        for ((areaUuid, label) in map) {
            if (areaUuid.isNotBlank() && label.isNotBlank()) {
                obj.put(areaUuid, label)
            }
        }
        prefs.edit().putString(K_AREA_ASHA_MAP, obj.toString()).apply()
        refreshState()
    }

    private fun loadAreaAshaMap(): Map<String, String> {
        val raw = prefs.getString(K_AREA_ASHA_MAP, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key, "").trim()
                if (key.isNotBlank() && value.isNotEmpty()) {
                    result[key] = value
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    /** Clears only Supabase session keys; keeps active SyncMode and WhatsApp settings intact. */
    fun signOut() {
        synchronized(cacheLock) {
            uploadedPhotosCache = null
            clearedPhotosCache = null
        }
        prefs.edit()
            .remove(K_ACCESS_TOKEN)
            .remove(K_REFRESH_TOKEN)
            .remove(K_EXPIRES_AT)
            .remove(K_USER_ID)
            .remove(K_EMAIL)
            .remove(K_TEAM_ID)
            .remove(K_TEAM_NAME)
            .remove(K_FULL_NAME)
            .remove(K_ROLE)
            .remove(K_AREA_UUID)
            .remove(K_IS_ACTIVE)
            .remove(K_TEAM_KEY)
            .remove(K_TEAM_FP)
            .remove(K_LAST_SYNCED)
            .remove(K_LAST_ERROR)
            .remove(K_UPLOADED_PHOTOS)
            .remove(K_CLEARED_PHOTOS)
            .remove(K_AREA_ASHA_MAP)
            .commit()
        refreshState()
    }

    companion object {
        const val PREFS_NAME = "sync_session"
        private const val K_SYNC_MODE = "sync_mode"
        private const val K_DEVICE_ID = "device_id"
        private const val K_ACCESS_TOKEN = "access_token"
        private const val K_REFRESH_TOKEN = "refresh_token"
        private const val K_EXPIRES_AT = "expires_at"
        private const val K_USER_ID = "user_id"
        private const val K_EMAIL = "email"
        private const val K_TEAM_ID = "team_id"
        private const val K_TEAM_NAME = "team_name"
        private const val K_FULL_NAME = "full_name"
        private const val K_ROLE = "role"
        private const val K_AREA_UUID = "area_uuid"
        private const val K_IS_ACTIVE = "is_active"
        private const val K_TEAM_KEY = "team_key"
        private const val K_TEAM_FP = "team_fp"
        private const val K_LAST_SYNCED = "last_synced"
        private const val K_LAST_ERROR = "last_error"
        private const val K_UPLOADED_PHOTOS = "uploaded_photos"
        private const val K_CLEARED_PHOTOS = "cleared_photos"
        private const val K_AUTO_CLEAN_PHOTOS = "auto_clean_photos"
        private const val K_AREA_ASHA_MAP = "area_asha_map"
        // WhatsApp sync keys
        private const val K_WA_ROLE = "wa_role"
        private const val K_WA_NAME = "wa_name"
        private const val K_WA_KEY = "wa_key"
        private const val K_WA_FP = "wa_fp"
        private const val K_WA_INCLUDE_PHOTOS = "wa_include_photos"
        private const val K_WA_EXPORT_CURSORS = "wa_export_cursors"
        private const val K_WA_LAST_EXPORT = "wa_last_export"
        private const val K_WA_LAST_IMPORT = "wa_last_import"

        /**
         * Upgrade-safe default: existing signed-in Supabase devices stay in SUPABASE_SYNC;
         * fresh installs and signed-out devices default to OFFLINE_ONLY.
         */
        fun resolveInitialSyncMode(storedRaw: String?, hasSignedInSupabase: Boolean): SyncMode {
            if (!storedRaw.isNullOrBlank()) {
                runCatching { return SyncMode.valueOf(storedRaw) }
            }
            return if (hasSignedInSupabase) SyncMode.SUPABASE_SYNC else SyncMode.OFFLINE_ONLY
        }

        fun formatRoleAndName(role: StaffRole, rawName: String, fallbackRoleOnly: Boolean = false): String {
            val rolePrefix = role.name
            val name = rawName.trim()
            return when {
                name.isEmpty() -> if (fallbackRoleOnly) rolePrefix else ""
                name.startsWith(rolePrefix, ignoreCase = true) -> name
                else -> "$rolePrefix $name"
            }
        }
    }
}
