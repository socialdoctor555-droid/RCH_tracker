package org.rch.register.data.sync

import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AuthTokenResult(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String,
    val email: String,
    val createdAtIso: String = "",
)

data class MyRecoveryStatus(
    val hasRecovery: Boolean,
    val question: String,
)

data class RecoveryLookupResult(
    val found: Boolean,
    val question: String = "",
    val lockedSeconds: Int = 0,
)

data class PhotoRestoreRequest(
    val id: String,
    val teamId: String,
    val areaUuid: String,
    val pwUuid: String,
    val photoName: String,
    val requesterUserId: String,
    val status: String,
)

data class RecoveryResetResult(
    val ok: Boolean,
    val error: String = "",
)

open class SyncException(message: String, cause: Throwable? = null) : IOException(message, cause)
open class SyncAuthException(message: String) : SyncException(message)
class SyncUserExistsException(message: String) : SyncAuthException(message)
class SyncServerException(val code: Int, message: String) : SyncException(message)

class DeviceLimitException(
    val activeDevices: List<String>,
    val maxDevices: Int,
    message: String,
) : SyncException(message)

data class DeviceRegisterResult(
    val ok: Boolean,
    val deviceLimitReached: Boolean = false,
    val activeDevices: List<String> = emptyList(),
    val maxDevices: Int = 3,
)

data class DeviceVerifyResult(
    val allowed: Boolean,
    val reason: String = "",
)

data class StaffActiveDevice(
    val deviceId: String,
    val deviceName: String,
    val createdAtIso: String = "",
    val lastSeenAtIso: String = "",
)

data class ActiveDevicesResult(
    val devices: List<StaffActiveDevice>,
    val maxDevices: Int = 3,
)

/**
 * Lightweight HTTPS-only Supabase client (Auth, PostgREST, Storage) built directly
 * on OkHttp + org.json to keep APK size, RAM usage, and R8 rules minimal.
 */
class SupabaseClient(
    private val config: SyncConfig,
    private val http: OkHttpClient = defaultHttpClient(),
) {
    fun signUpWithPassword(email: String, password: String, fullName: String): AuthTokenResult {
        ensureConfigured()
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("data", JSONObject().put("full_name", fullName.trim()))
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.authBaseUrl}/signup".toHttpUrl()
        val req = Request.Builder()
            .url(url)
            .header("apikey", config.normalizedKey)
            .post(body)
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body.string()
            val code = resp.code
            if (code !in 200..299) {
                val msg = extractError(text, code)
                if (code == 422 || msg.contains("already registered", ignoreCase = true) ||
                    msg.contains("already exists", ignoreCase = true)
                ) {
                    throw SyncUserExistsException(msg)
                }
                if (code == 401 || code == 403 || code == 400) {
                    throw SyncAuthException(msg)
                }
                throw SyncServerException(code, msg)
            }
            val obj = JSONObject(text)
            if (!obj.has("access_token") || obj.isNull("access_token")) {
                throw SyncAuthException(
                    "Account created, but email confirmation is turned ON in Supabase. Turn off 'Confirm email' under Authentication → User Signups.",
                )
            }
            return parseAuthResponse(obj, email.trim())
        }
    }

    fun signInWithPassword(email: String, password: String): AuthTokenResult {
        ensureConfigured()
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.authBaseUrl}/token".toHttpUrl().newBuilder()
            .addQueryParameter("grant_type", "password")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("apikey", config.normalizedKey)
            .post(body)
            .build()
        return parseAuthResponse(executeJsonObject(req, isAuth = true), email.trim())
    }

    fun refreshSession(refreshToken: String): AuthTokenResult {
        ensureConfigured()
        val body = JSONObject()
            .put("refresh_token", refreshToken)
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.authBaseUrl}/token".toHttpUrl().newBuilder()
            .addQueryParameter("grant_type", "refresh_token")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("apikey", config.normalizedKey)
            .post(body)
            .build()
        return parseAuthResponse(executeJsonObject(req, isAuth = true), "")
    }

    fun fetchCurrentUserCreatedAt(accessToken: String): String {
        ensureConfigured()
        val url = "${config.authBaseUrl}/user".toHttpUrl()
        val req = authedBuilder(url, accessToken).get().build()
        return executeJsonObject(req, isAuth = true).optString("created_at", "")
    }

    fun updatePassword(accessToken: String, newPassword: String) {
        ensureConfigured()
        val body = JSONObject()
            .put("password", newPassword)
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.authBaseUrl}/user".toHttpUrl()
        val req = authedBuilder(url, accessToken).put(body).build()
        executeJsonObject(req, isAuth = true)
    }

    fun sendPasswordResetEmail(email: String) {
        ensureConfigured()
        val body = JSONObject()
            .put("email", email.trim())
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.authBaseUrl}/recover".toHttpUrl()
        val req = Request.Builder()
            .url(url)
            .header("apikey", config.normalizedKey)
            .post(body)
            .build()
        executeEmpty(req)
    }

    fun setAccountRecovery(accessToken: String, question: String, answer: String) {
        ensureConfigured()
        val body = JSONObject()
            .put("p_question", question.trim())
            .put("p_answer", answer.trim())
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/set_account_recovery".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        executeJsonObject(req)
    }

    fun getMyAccountRecovery(accessToken: String): MyRecoveryStatus {
        ensureConfigured()
        val body = "{}".toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/get_my_account_recovery".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        val obj = executeJsonObject(req)
        return MyRecoveryStatus(
            hasRecovery = obj.optBoolean("has_recovery", false),
            question = obj.optString("question", ""),
        )
    }

    fun getAccountRecoveryQuestion(email: String): RecoveryLookupResult {
        ensureConfigured()
        val body = JSONObject()
            .put("p_email", email.trim())
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/get_account_recovery_question".toHttpUrl()
        val req = Request.Builder()
            .url(url)
            .header("apikey", config.normalizedKey)
            .post(body)
            .build()
        val obj = executeJsonObject(req)
        return RecoveryLookupResult(
            found = obj.optBoolean("found", false),
            question = obj.optString("question", ""),
            lockedSeconds = obj.optInt("locked_seconds", 0),
        )
    }

    fun resetPasswordWithRecovery(
        email: String,
        answer: String,
        newPassword: String,
    ): RecoveryResetResult {
        ensureConfigured()
        val body = JSONObject()
            .put("p_email", email.trim())
            .put("p_answer", answer.trim())
            .put("p_new_password", newPassword)
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/reset_password_with_recovery".toHttpUrl()
        val req = Request.Builder()
            .url(url)
            .header("apikey", config.normalizedKey)
            .post(body)
            .build()
        val obj = executeJsonObject(req)
        return RecoveryResetResult(
            ok = obj.optBoolean("ok", false),
            error = obj.optString("error", ""),
        )
    }

    fun fetchStaffProfile(accessToken: String, userId: String, fallbackEmail: String = ""): StaffProfile {
        ensureConfigured()
        val url = "${config.restBaseUrl}/staff_profiles".toHttpUrl().newBuilder()
            .addQueryParameter("user_id", "eq.$userId")
            .addQueryParameter("select", "user_id,team_id,full_name,role,assigned_area_uuid,is_active,teams(name)")
            .addQueryParameter("limit", "1")
            .build()
        val req = authedBuilder(url, accessToken).get().build()
        val arr = executeJsonArray(req)
        if (arr.length() == 0) {
            throw SyncAuthException("Account is not assigned to a Sub-Centre team yet.")
        }
        return parseStaffProfile(arr.getJSONObject(0), fallbackEmail)
    }

    fun fetchTeamStaff(accessToken: String, teamId: String): List<StaffProfile> {
        ensureConfigured()
        val url = "${config.restBaseUrl}/staff_profiles".toHttpUrl().newBuilder()
            .addQueryParameter("team_id", "eq.$teamId")
            .addQueryParameter("select", "user_id,team_id,full_name,role,assigned_area_uuid,is_active,teams(name)")
            .addQueryParameter("order", "role.asc,full_name.asc")
            .build()
        val req = authedBuilder(url, accessToken).get().build()
        val arr = executeJsonArray(req)
        return List(arr.length()) { idx -> parseStaffProfile(arr.getJSONObject(idx), "") }
    }

    fun createSubCentreAsAnm(
        accessToken: String,
        teamName: String,
        fullName: String,
        fallbackEmail: String,
    ): StaffProfile {
        ensureConfigured()
        val body = JSONObject()
            .put("p_team_name", teamName.trim())
            .put("p_full_name", fullName.trim())
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/create_subcentre_as_anm".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        return parseStaffProfile(executeJsonObject(req), fallbackEmail)
    }

    fun redeemTeamInvite(
        accessToken: String,
        code: String,
        fullName: String,
        fallbackEmail: String,
    ): StaffProfile {
        ensureConfigured()
        val body = JSONObject()
            .put("p_code", InviteCodeHelper.normalize(code))
            .put("p_full_name", fullName.trim())
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/redeem_team_invite".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        return parseStaffProfile(executeJsonObject(req), fallbackEmail)
    }

    fun createTeamInvite(
        accessToken: String,
        role: StaffRole,
        areaUuid: String?,
        expiresDays: Int = 7,
        maxUses: Int = 1,
    ): TeamInvite {
        ensureConfigured()
        val bodyObj = JSONObject()
            .put("p_role", role.name)
            .put("p_expires_days", expiresDays)
            .put("p_max_uses", maxUses)
        if (role == StaffRole.ASHA && !areaUuid.isNullOrBlank()) {
            bodyObj.put("p_area_uuid", areaUuid)
        } else {
            bodyObj.put("p_area_uuid", JSONObject.NULL)
        }
        val url = "${config.restBaseUrl}/rpc/create_team_invite".toHttpUrl()
        val req = authedBuilder(url, accessToken)
            .post(bodyObj.toString().toRequestBody(JSON_MEDIA))
            .build()
        return parseTeamInvite(executeJsonObject(req))
    }

    fun fetchTeamInvites(accessToken: String, teamId: String): List<TeamInvite> {
        ensureConfigured()
        val url = "${config.restBaseUrl}/team_invites".toHttpUrl().newBuilder()
            .addQueryParameter("team_id", "eq.$teamId")
            .addQueryParameter("select", "code,team_id,invite_role,assigned_area_uuid,max_uses,used_count,expires_at,revoked")
            .addQueryParameter("order", "created_at.desc")
            .addQueryParameter("limit", "50")
            .build()
        val req = authedBuilder(url, accessToken).get().build()
        val arr = executeJsonArray(req)
        return List(arr.length()) { idx -> parseTeamInvite(arr.getJSONObject(idx)) }
    }

    fun revokeTeamInvite(accessToken: String, code: String) {
        ensureConfigured()
        val body = JSONObject()
            .put("p_code", InviteCodeHelper.normalize(code))
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/revoke_team_invite".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        executeEmpty(req)
    }

    fun promoteStaffRole(accessToken: String, targetUserId: String, newRole: StaffRole) {
        ensureConfigured()
        val body = JSONObject()
            .put("p_target_user_id", targetUserId)
            .put("p_new_role", newRole.name)
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/promote_staff_role".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        executeEmpty(req)
    }

    fun updateStaffMember(
        accessToken: String,
        targetUserId: String,
        isActive: Boolean? = null,
        assignedAreaUuid: String? = null,
        updateArea: Boolean = false,
    ) {
        ensureConfigured()
        val patch = JSONObject()
        if (isActive != null) patch.put("is_active", isActive)
        if (updateArea) {
            if (assignedAreaUuid.isNullOrBlank()) patch.put("assigned_area_uuid", JSONObject.NULL)
            else patch.put("assigned_area_uuid", assignedAreaUuid)
        }
        val url = "${config.restBaseUrl}/staff_profiles".toHttpUrl().newBuilder()
            .addQueryParameter("user_id", "eq.$targetUserId")
            .build()
        val req = authedBuilder(url, accessToken)
            .header("Prefer", "return=minimal")
            .patch(patch.toString().toRequestBody(JSON_MEDIA))
            .build()
        executeEmpty(req)
    }

    fun upsertRows(accessToken: String, table: String, rows: JSONArray) {
        ensureConfigured()
        if (rows.length() == 0) return
        val url = "${config.restBaseUrl}/$table".toHttpUrl().newBuilder()
            .addQueryParameter("on_conflict", "uuid")
            .build()
        val req = authedBuilder(url, accessToken)
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(rows.toString().toRequestBody(JSON_MEDIA))
            .build()
        executeEmpty(req)
    }

    fun pullRows(
        accessToken: String,
        table: String,
        sinceIso: String?,
        limit: Int = 200,
        exclusive: Boolean = true,
    ): JSONArray {
        ensureConfigured()
        val urlBuilder = "${config.restBaseUrl}/$table".toHttpUrl().newBuilder()
            .addQueryParameter("select", "*")
            .addQueryParameter("order", "server_updated_at.asc")
            .addQueryParameter("limit", limit.toString())
        if (!sinceIso.isNullOrBlank()) {
            val op = if (exclusive) "gt." else "gte."
            urlBuilder.addQueryParameter("server_updated_at", "$op$sinceIso")
        }
        val req = authedBuilder(urlBuilder.build(), accessToken).get().build()
        return executeJsonArray(req)
    }

    /** Releases idle TLS sockets when the app moves to background or low memory. */
    fun evictIdleConnections() {
        runCatching { http.connectionPool.evictAll() }
    }

    fun uploadEncryptedPhoto(accessToken: String, objectPath: String, encryptedBytes: ByteArray) {
        ensureConfigured()
        val url = storageObjectUrl(objectPath)
        val req = authedBuilder(url, accessToken)
            .header("x-upsert", "true")
            .post(encryptedBytes.toRequestBody(OCTET_MEDIA))
            .build()
        executeEmpty(req)
    }

    /** Returns null cleanly when the photo does not exist (or was cleared) in cloud storage. */
    fun downloadEncryptedPhoto(accessToken: String, objectPath: String): ByteArray? {
        ensureConfigured()
        val url = storageObjectUrl(objectPath)
        val req = authedBuilder(url, accessToken).get().build()
        http.newCall(req).execute().use { resp ->
            val code = resp.code
            if (code == 404) return null
            if (code == 400) {
                val errText = resp.body.string()
                if (errText.contains("not_found", ignoreCase = true) ||
                    errText.contains("Object not found", ignoreCase = true)
                ) return null
                throw SyncServerException(code, extractError(errText, code))
            }
            if (code == 401 || code == 403) {
                throw SyncAuthException(extractError(resp.body.string(), code))
            }
            if (!resp.isSuccessful) {
                throw SyncServerException(code, extractError(resp.body.string(), code))
            }
            return resp.body.bytes()
        }
    }

    fun deleteCloudPhoto(accessToken: String, objectPath: String): Boolean {
        ensureConfigured()
        val url = storageObjectUrl(objectPath)
        val req = authedBuilder(url, accessToken).delete().build()
        http.newCall(req).execute().use { resp ->
            val code = resp.code
            if (code == 404) return true
            if (code == 400) {
                val errText = resp.body.string()
                if (errText.contains("not_found", ignoreCase = true) ||
                    errText.contains("Object not found", ignoreCase = true)
                ) return true
                throw SyncServerException(code, extractError(errText, code))
            }
            if (code == 401 || code == 403) {
                throw SyncAuthException(extractError(resp.body.string(), code))
            }
            if (!resp.isSuccessful) {
                throw SyncServerException(code, extractError(resp.body.string(), code))
            }
            return true
        }
    }

    // ---------- Per-Account Max-3-Device Enforcement & Inspection RPCs ----------
    fun registerStaffDevice(
        accessToken: String,
        deviceId: String,
        deviceName: String,
        forceLogoutOthers: Boolean = false,
    ): DeviceRegisterResult {
        ensureConfigured()
        val body = JSONObject()
            .put("p_device_id", deviceId)
            .put("p_device_name", deviceName.take(80))
            .put("p_force_logout_others", forceLogoutOthers)
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/register_staff_device".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        return try {
            val obj = executeJsonObject(req)
            val ok = obj.optBoolean("ok", true)
            val code = obj.optString("code", "")
            val maxDev = obj.optInt("max_devices", 3)
            val devsArr = obj.optJSONArray("active_devices")
            val devices = if (devsArr != null) {
                List(devsArr.length()) { idx ->
                    val d = devsArr.optJSONObject(idx)
                    d?.optString("device_name", "")?.takeIf { it.isNotBlank() } ?: "Registered device"
                }
            } else emptyList()
            DeviceRegisterResult(
                ok = ok,
                deviceLimitReached = !ok && code.equals("DEVICE_LIMIT", ignoreCase = true),
                activeDevices = devices,
                maxDevices = maxDev,
            )
        } catch (err: SyncException) {
            val msg = err.message.orEmpty()
            if (msg.contains("register_staff_device", ignoreCase = true) || msg.contains("PGRST202", ignoreCase = true)) {
                DeviceRegisterResult(ok = true)
            } else {
                throw err
            }
        }
    }

    fun verifyStaffDevice(
        accessToken: String,
        deviceId: String,
        deviceName: String,
    ): DeviceVerifyResult {
        ensureConfigured()
        val body = JSONObject()
            .put("p_device_id", deviceId)
            .put("p_device_name", deviceName.take(80))
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/verify_staff_device".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        return try {
            val obj = executeJsonObject(req)
            DeviceVerifyResult(
                allowed = obj.optBoolean("allowed", true),
                reason = obj.optString("reason", ""),
            )
        } catch (err: SyncException) {
            val msg = err.message.orEmpty()
            if (msg.contains("verify_staff_device", ignoreCase = true) || msg.contains("PGRST202", ignoreCase = true)) {
                DeviceVerifyResult(allowed = true)
            } else {
                throw err
            }
        }
    }

    fun unregisterStaffDevice(accessToken: String, deviceId: String) {
        ensureConfigured()
        val body = JSONObject()
            .put("p_device_id", deviceId)
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/unregister_staff_device".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        runCatching { executeEmpty(req) }
    }

    fun listMyStaffDevices(accessToken: String): ActiveDevicesResult {
        ensureConfigured()
        val body = "{}".toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/rpc/list_my_staff_devices".toHttpUrl()
        val req = authedBuilder(url, accessToken).post(body).build()
        return try {
            val obj = executeJsonObject(req)
            val maxDev = obj.optInt("max_devices", 3).coerceAtLeast(1)
            val arr = obj.optJSONArray("devices")
            val list = if (arr != null) {
                List(arr.length()) { idx ->
                    val d = arr.optJSONObject(idx)
                    StaffActiveDevice(
                        deviceId = d?.optString("device_id", "").orEmpty(),
                        deviceName = d?.optString("device_name", "")?.takeIf { it.isNotBlank() } ?: "Registered device",
                        createdAtIso = d?.optString("created_at", "").orEmpty(),
                        lastSeenAtIso = d?.optString("last_seen_at", "").orEmpty(),
                    )
                }
            } else emptyList()
            ActiveDevicesResult(devices = list, maxDevices = maxDev)
        } catch (err: SyncException) {
            val msg = err.message.orEmpty()
            if (msg.contains("list_my_staff_devices", ignoreCase = true) || msg.contains("PGRST202", ignoreCase = true)) {
                ActiveDevicesResult(devices = emptyList(), maxDevices = 3)
            } else {
                throw err
            }
        }
    }

    // ---------- Ephemeral Peer Photo Restore Queue ----------
    fun fetchPendingPeerPhotoRequests(
        accessToken: String,
        teamId: String,
        excludeUserId: String,
        limit: Int = 30,
    ): List<PhotoRestoreRequest> {
        ensureConfigured()
        val url = "${config.restBaseUrl}/photo_restore_requests".toHttpUrl().newBuilder()
            .addQueryParameter("team_id", "eq.$teamId")
            .addQueryParameter("status", "eq.PENDING")
            .addQueryParameter("requester_user_id", "neq.$excludeUserId")
            .addQueryParameter("select", "id,team_id,area_uuid,pw_uuid,photo_name,requester_user_id,status")
            .addQueryParameter("order", "created_at.asc")
            .addQueryParameter("limit", limit.toString())
            .build()
        val req = authedBuilder(url, accessToken).get().build()
        val arr = executeJsonArray(req)
        return List(arr.length()) { idx -> parsePhotoRestoreRequest(arr.getJSONObject(idx)) }
    }

    fun fetchMyPhotoRequests(
        accessToken: String,
        teamId: String,
        myUserId: String,
        limit: Int = 200,
    ): List<PhotoRestoreRequest> {
        ensureConfigured()
        val url = "${config.restBaseUrl}/photo_restore_requests".toHttpUrl().newBuilder()
            .addQueryParameter("team_id", "eq.$teamId")
            .addQueryParameter("requester_user_id", "eq.$myUserId")
            .addQueryParameter("select", "id,team_id,area_uuid,pw_uuid,photo_name,requester_user_id,status")
            .addQueryParameter("order", "created_at.asc")
            .addQueryParameter("limit", limit.toString())
            .build()
        val req = authedBuilder(url, accessToken).get().build()
        val arr = executeJsonArray(req)
        return List(arr.length()) { idx -> parsePhotoRestoreRequest(arr.getJSONObject(idx)) }
    }

    fun upsertPhotoRestoreRequests(accessToken: String, rows: JSONArray) {
        ensureConfigured()
        if (rows.length() == 0) return
        val url = "${config.restBaseUrl}/photo_restore_requests".toHttpUrl().newBuilder()
            .addQueryParameter("on_conflict", "team_id,photo_name,requester_user_id")
            .build()
        val req = authedBuilder(url, accessToken)
            .header("Prefer", "resolution=ignore-duplicates,return=minimal")
            .post(rows.toString().toRequestBody(JSON_MEDIA))
            .build()
        executeEmpty(req)
    }

    fun markPhotoRequestUploaded(accessToken: String, requestId: String, fulfilledByUserId: String) {
        ensureConfigured()
        val body = JSONObject()
            .put("status", "UPLOADED")
            .put("fulfilled_by", fulfilledByUserId)
            .toString()
            .toRequestBody(JSON_MEDIA)
        val url = "${config.restBaseUrl}/photo_restore_requests".toHttpUrl().newBuilder()
            .addQueryParameter("id", "eq.$requestId")
            .build()
        val req = authedBuilder(url, accessToken)
            .header("Prefer", "return=minimal")
            .patch(body)
            .build()
        executeEmpty(req)
    }

    fun deletePhotoRestoreRequest(accessToken: String, requestId: String) {
        ensureConfigured()
        val url = "${config.restBaseUrl}/photo_restore_requests".toHttpUrl().newBuilder()
            .addQueryParameter("id", "eq.$requestId")
            .build()
        val req = authedBuilder(url, accessToken)
            .header("Prefer", "return=minimal")
            .delete()
            .build()
        executeEmpty(req)
    }

    fun deletePhotoRestoreRequestByKey(
        accessToken: String,
        teamId: String,
        photoName: String,
        requesterUserId: String,
    ) {
        ensureConfigured()
        val url = "${config.restBaseUrl}/photo_restore_requests".toHttpUrl().newBuilder()
            .addQueryParameter("team_id", "eq.$teamId")
            .addQueryParameter("photo_name", "eq.$photoName")
            .addQueryParameter("requester_user_id", "eq.$requesterUserId")
            .build()
        val req = authedBuilder(url, accessToken)
            .header("Prefer", "return=minimal")
            .delete()
            .build()
        executeEmpty(req)
    }

    private fun parsePhotoRestoreRequest(obj: JSONObject): PhotoRestoreRequest = PhotoRestoreRequest(
        id = obj.getString("id"),
        teamId = obj.getString("team_id"),
        areaUuid = obj.getString("area_uuid"),
        pwUuid = obj.getString("pw_uuid"),
        photoName = obj.getString("photo_name"),
        requesterUserId = obj.getString("requester_user_id"),
        status = obj.optString("status", "PENDING"),
    )

    private fun storageObjectUrl(objectPath: String) =
        "${config.storageBaseUrl}/object/${SyncConfig.PHOTO_BUCKET}".toHttpUrl().newBuilder().apply {
            objectPath.split('/').filter { it.isNotEmpty() }.forEach { addPathSegment(it) }
        }.build()

    private fun authedBuilder(url: okhttp3.HttpUrl, accessToken: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("apikey", config.normalizedKey)
            .header("Authorization", "Bearer $accessToken")

    private fun executeJsonObject(request: Request, isAuth: Boolean = false): JSONObject {
        http.newCall(request).execute().use { resp ->
            val text = resp.body.string()
            checkStatus(resp.code, text, isAuth)
            return JSONObject(text)
        }
    }

    private fun executeJsonArray(request: Request): JSONArray {
        http.newCall(request).execute().use { resp ->
            val text = resp.body.string()
            checkStatus(resp.code, text, isAuth = false)
            return JSONArray(text)
        }
    }

    private fun executeEmpty(request: Request) {
        http.newCall(request).execute().use { resp ->
            val text = resp.body.string()
            checkStatus(resp.code, text, isAuth = false)
        }
    }

    private fun checkStatus(code: Int, body: String, isAuth: Boolean) {
        if (code in 200..299) return
        val msg = extractError(body, code)
        if (code == 401 || code == 403 || (isAuth && code == 400)) {
            throw SyncAuthException(msg)
        }
        throw SyncServerException(code, msg)
    }

    private fun extractError(body: String, code: Int): String {
        val parsed = runCatching {
            val obj = JSONObject(body)
            obj.optString("error_description").takeIf { it.isNotBlank() }
                ?: obj.optString("msg").takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
                ?: obj.optString("error").takeIf { it.isNotBlank() }
        }.getOrNull()
        return parsed ?: "Server error ($code)"
    }

    private fun parseAuthResponse(obj: JSONObject, fallbackEmail: String): AuthTokenResult {
        val access = obj.getString("access_token")
        val refresh = obj.getString("refresh_token")
        val expiresIn = obj.optLong("expires_in", 3600L)
        val expiresAt = obj.optLong("expires_at", (System.currentTimeMillis() / 1000L) + expiresIn)
        val user = obj.optJSONObject("user")
        val userId = user?.optString("id").orEmpty()
        val email = user?.optString("email")?.takeIf { it.isNotBlank() } ?: fallbackEmail
        val createdAt = user?.optString("created_at").orEmpty()
        if (userId.isEmpty()) throw SyncAuthException("Invalid authentication response.")
        return AuthTokenResult(access, refresh, expiresAt, userId, email, createdAt)
    }

    private fun parseStaffProfile(obj: JSONObject, fallbackEmail: String): StaffProfile {
        val teamObj = obj.optJSONObject("teams")
        val teamName = teamObj?.optString("name")?.takeIf { it.isNotBlank() }
            ?: obj.optString("team_name", "")
        val roleStr = obj.optString("role", StaffRole.ASHA.name).uppercase()
        val role = runCatching { StaffRole.valueOf(roleStr) }.getOrDefault(StaffRole.ASHA)
        val area = if (obj.isNull("assigned_area_uuid")) null
        else obj.optString("assigned_area_uuid").takeIf { it.isNotBlank() }
        return StaffProfile(
            userId = obj.getString("user_id"),
            email = fallbackEmail,
            teamId = obj.getString("team_id"),
            teamName = teamName,
            fullName = obj.optString("full_name", ""),
            role = role,
            assignedAreaUuid = area,
            isActive = obj.optBoolean("is_active", true),
        )
    }

    private fun parseTeamInvite(obj: JSONObject): TeamInvite {
        val roleStr = obj.optString("invite_role", StaffRole.ASHA.name).uppercase()
        val role = runCatching { StaffRole.valueOf(roleStr) }.getOrDefault(StaffRole.ASHA)
        val area = if (obj.isNull("assigned_area_uuid")) null
        else obj.optString("assigned_area_uuid").takeIf { it.isNotBlank() }
        return TeamInvite(
            code = obj.getString("code"),
            teamId = obj.getString("team_id"),
            inviteRole = role,
            assignedAreaUuid = area,
            maxUses = obj.optInt("max_uses", 1),
            usedCount = obj.optInt("used_count", 0),
            expiresAt = obj.optString("expires_at", ""),
            revoked = obj.optBoolean("revoked", false),
        )
    }

    private fun ensureConfigured() {
        if (!config.isConfigured) {
            throw SyncException("Cloud sync is not configured in this build.")
        }
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val OCTET_MEDIA = "application/octet-stream".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(3, 2, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .build()
    }
}
