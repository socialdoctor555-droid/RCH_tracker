package org.rch.register.data.sync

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
)

open class SyncException(message: String, cause: Throwable? = null) : IOException(message, cause)
class SyncAuthException(message: String) : SyncException(message)
class SyncServerException(val code: Int, message: String) : SyncException(message)

/**
 * Lightweight HTTPS-only Supabase client (Auth, PostgREST, Storage) built directly
 * on OkHttp + org.json to keep APK size, RAM usage, and R8 rules minimal.
 */
class SupabaseClient(
    private val config: SyncConfig,
    private val http: OkHttpClient = defaultHttpClient(),
) {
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

    fun pullRows(accessToken: String, table: String, sinceIso: String?, limit: Int = 200): JSONArray {
        ensureConfigured()
        val urlBuilder = "${config.restBaseUrl}/$table".toHttpUrl().newBuilder()
            .addQueryParameter("select", "*")
            .addQueryParameter("order", "server_updated_at.asc")
            .addQueryParameter("limit", limit.toString())
        if (!sinceIso.isNullOrBlank()) {
            urlBuilder.addQueryParameter("server_updated_at", "gte.$sinceIso")
        }
        val req = authedBuilder(urlBuilder.build(), accessToken).get().build()
        return executeJsonArray(req)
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
        if (userId.isEmpty()) throw SyncAuthException("Invalid authentication response.")
        return AuthTokenResult(access, refresh, expiresAt, userId, email)
    }

    private fun parseStaffProfile(obj: JSONObject, fallbackEmail: String): StaffProfile {
        val teamObj = obj.optJSONObject("teams")
        val roleStr = obj.optString("role", StaffRole.ASHA.name).uppercase()
        val role = runCatching { StaffRole.valueOf(roleStr) }.getOrDefault(StaffRole.ASHA)
        val area = if (obj.isNull("assigned_area_uuid")) null
        else obj.optString("assigned_area_uuid").takeIf { it.isNotBlank() }
        return StaffProfile(
            userId = obj.getString("user_id"),
            email = fallbackEmail,
            teamId = obj.getString("team_id"),
            teamName = teamObj?.optString("name").orEmpty(),
            fullName = obj.optString("full_name", ""),
            role = role,
            assignedAreaUuid = area,
            isActive = obj.optBoolean("is_active", true),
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
            .retryOnConnectionFailure(true)
            .build()
    }
}
