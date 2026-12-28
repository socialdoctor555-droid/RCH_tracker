package org.rch.register.data.sync

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.rch.register.security.KeystoreCrypto

enum class StaffRole { ANM, ASHA }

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
    val isSignedIn: Boolean = false,
    val profile: StaffProfile? = null,
    val hasTeamKey: Boolean = false,
    val teamKeyFingerprint: String = "",
    val lastSyncedAt: Long = 0L,
    val lastError: String? = null,
    val autoCleanCloudPhotos: Boolean = true,
    val areaAshaMap: Map<String, String> = emptyMap(),
)

/**
 * Stores Supabase auth tokens, active staff profile, and Keystore-wrapped Team E2EE key
 * in private SharedPreferences (excluded from Android Auto Backup).
 */
class SyncSessionStore(context: Context, private val crypto: KeystoreCrypto) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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
        return SyncSessionState(
            isSignedIn = hasTokens && profile != null,
            profile = profile,
            hasTeamKey = !prefs.getString(K_TEAM_KEY, null).isNullOrBlank(),
            teamKeyFingerprint = prefs.getString(K_TEAM_FP, "").orEmpty(),
            lastSyncedAt = prefs.getLong(K_LAST_SYNCED, 0L),
            lastError = prefs.getString(K_LAST_ERROR, null)?.takeIf { it.isNotBlank() },
            autoCleanCloudPhotos = prefs.getBoolean(K_AUTO_CLEAN_PHOTOS, true),
            areaAshaMap = loadAreaAshaMap(),
        )
    }

    private fun refreshState() {
        _state.value = loadState()
    }

    fun actorDisplayName(): String {
        val p = _state.value.profile ?: return ""
        val rolePrefix = p.role.name
        val name = p.fullName.trim()
        return when {
            name.isEmpty() -> rolePrefix
            name.startsWith(rolePrefix, ignoreCase = true) -> name
            else -> "$rolePrefix $name"
        }
    }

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

    fun isPhotoUploaded(name: String): Boolean =
        name in prefs.getStringSet(K_UPLOADED_PHOTOS, emptySet()).orEmpty()

    fun markPhotoUploaded(name: String) {
        val updated = HashSet(prefs.getStringSet(K_UPLOADED_PHOTOS, emptySet()).orEmpty())
        if (updated.add(name)) {
            prefs.edit().putStringSet(K_UPLOADED_PHOTOS, updated).apply()
        }
    }

    fun isPhotoCloudCleared(name: String): Boolean =
        name in prefs.getStringSet(K_CLEARED_PHOTOS, emptySet()).orEmpty()

    fun markPhotoCloudCleared(name: String) {
        val cleared = HashSet(prefs.getStringSet(K_CLEARED_PHOTOS, emptySet()).orEmpty())
        cleared.add(name)
        val uploaded = HashSet(prefs.getStringSet(K_UPLOADED_PHOTOS, emptySet()).orEmpty())
        uploaded.remove(name)
        prefs.edit()
            .putStringSet(K_CLEARED_PHOTOS, cleared)
            .putStringSet(K_UPLOADED_PHOTOS, uploaded)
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

    fun signOut() {
        prefs.edit().clear().commit()
        refreshState()
    }

    companion object {
        const val PREFS_NAME = "sync_session"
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
    }
}
