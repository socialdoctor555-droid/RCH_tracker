package org.rch.register.data.sync

import android.content.Context
import android.os.Build
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.rch.register.data.db.*
import org.rch.register.data.photo.PhotoStore
import org.rch.register.domain.InputValidators
import org.rch.register.domain.SyncState
import org.rch.register.security.KeystoreCrypto
import java.util.concurrent.TimeUnit

sealed interface SyncRunState {
    data object Idle : SyncRunState
    data object Syncing : SyncRunState
    data class Error(val message: String) : SyncRunState
}

data class SyncResult(
    val ok: Boolean,
    val pulled: Int = 0,
    val pushed: Int = 0,
    val photosUploaded: Int = 0,
    val photosBackedUp: Int = 0,
    val photosRequested: Int = 0,
    val error: String? = null,
    val isAuthError: Boolean = false,
)

/**
 * Coordinates offline-first delta sync (Pull -> Push), client-side E2EE for Aadhaar numbers
 * and card photos, on-demand photo downloads, cloud photo cleanup, and WorkManager scheduling.
 */
class SyncManager(
    context: Context,
    val config: SyncConfig,
    val session: SyncSessionStore,
    private val client: SupabaseClient,
    private val dbProvider: () -> AppDatabase,
    private val crypto: KeystoreCrypto,
    private val photos: PhotoStore,
    private val profileActivity: ProfileActivityStore? = null,
    private val notificationFeed: NotificationFeedStore? = null,
) {
    private val app = context.applicationContext
    private val syncMutex = Mutex()
    @Volatile private var lastProfileVerifiedAtMs = 0L
    @Volatile private var lastStaffCacheRefreshAtMs = 0L
    @Volatile private var pendingPhotoRelayFollowUp = false
    private val photoDownloadLock = Any()
    private val inFlightPhotoDownloads = HashMap<String, CompletableDeferred<Boolean>>()
    private val missingPhotoBackoff = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 128
    }
    private val _runState = MutableStateFlow<SyncRunState>(SyncRunState.Idle)
    val runState: StateFlow<SyncRunState> = _runState.asStateFlow()

    val sessionState: StateFlow<SyncSessionState> = session.state

    private fun currentDeviceName(): String {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return if (model.startsWith(mfg, ignoreCase = true)) model
        else listOf(mfg.replaceFirstChar { it.uppercase() }, model).filter { it.isNotBlank() }.joinToString(" ")
            .ifBlank { "Android device" }
    }

    suspend fun signIn(
        email: String,
        password: String,
        teamPassphrase: CharArray,
        forceLogoutOtherDevices: Boolean = false,
    ): Result<StaffProfile> = withContext(Dispatchers.IO) {
        try {
            require(email.isNotBlank() && password.isNotEmpty()) { "Email and password are required" }
            require(teamPassphrase.size >= 8) { "Sub-Centre sync passphrase must be at least 8 characters" }
            val auth = client.signInWithPassword(email.trim(), password)
            val profile = client.fetchStaffProfile(auth.accessToken, auth.userId, auth.email)
            if (!profile.isActive) {
                throw SyncAuthException("This staff account has been deactivated by the ANM.")
            }
            val deviceReg = client.registerStaffDevice(
                accessToken = auth.accessToken,
                deviceId = session.getOrCreateDeviceId(),
                deviceName = currentDeviceName(),
                forceLogoutOthers = forceLogoutOtherDevices,
            )
            if (deviceReg.deviceLimitReached) {
                throw DeviceLimitException(
                    activeDevices = deviceReg.activeDevices,
                    maxDevices = deviceReg.maxDevices,
                    message = "Already signed in on ${deviceReg.maxDevices} devices.",
                )
            }
            val prevTeamId = session.state.value.profile?.teamId
            val prevUserId = session.state.value.profile?.userId
            if (prevTeamId != null && (prevTeamId != profile.teamId || prevUserId != profile.userId)) {
                dbProvider().syncDao().clearCursors()
            }
            session.saveAuthTokens(auth.accessToken, auth.refreshToken, auth.expiresAtEpochSec, auth.email, auth.userId)
            session.saveProfile(profile)
            session.saveTeamPassphrase(teamPassphrase, profile.teamId)
            profileActivity?.recordSupabaseLogin(profile.userId, LoginMethod.EMAIL_PASSWORD, auth.createdAtIso)
            profileActivity?.saveTeamPassphrasePlain(profile.userId, teamPassphrase)
            session.setSyncMode(SyncMode.SUPABASE_SYNC)
            refreshAreaAshaCache(auth.accessToken, profile, force = true)
            runCatching { client.getMyAccountRecovery(auth.accessToken) }
                .onSuccess { rec -> profileActivity?.saveRecoveryStatus(profile.userId, rec.hasRecovery, rec.question) }
            Result.success(profile)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            teamPassphrase.fill('\u0000')
        }
    }

    /**
     * Self-service ANM onboarding: signs up a new Auth user (or signs in if retrying),
     * calls create_subcentre_as_anm RPC, stores encrypted tokens + E2EE Team Key.
     */
    suspend fun createSubCentreAndSignIn(
        teamName: String,
        fullName: String,
        email: String,
        password: String,
        teamPassphrase: CharArray,
        recoveryQuestion: String? = null,
        recoveryAnswer: String? = null,
    ): Result<StaffProfile> = withContext(Dispatchers.IO) {
        try {
            require(teamName.trim().length >= 2) { "Sub-Centre name must be at least 2 characters" }
            require(fullName.trim().length >= 2) { "Your name must be at least 2 characters" }
            require(email.contains("@")) { "Enter a valid login ID / email (e.g. anm@maatrini.local)" }
            require(InputValidators.isValidPasswordLength(password)) { "Password must be 6 to 12 characters" }
            require(teamPassphrase.size >= 8) { "Sub-Centre sync passphrase must be at least 8 characters" }

            val auth = signUpOrSignIn(email.trim(), password, fullName.trim())
            val profile = client.createSubCentreAsAnm(auth.accessToken, teamName.trim(), fullName.trim(), auth.email)
            persistFreshSession(auth, profile, teamPassphrase, LoginMethod.NEW_ANM_SUBCENTRE, recoveryQuestion, recoveryAnswer)
            Result.success(profile)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            teamPassphrase.fill('\u0000')
        }
    }

    /**
     * Self-service ASHA or temporary Co-ANM onboarding via an ANM-issued invite code.
     */
    suspend fun joinWithInviteAndSignIn(
        inviteCode: String,
        fullName: String,
        email: String,
        password: String,
        teamPassphrase: CharArray,
        recoveryQuestion: String? = null,
        recoveryAnswer: String? = null,
    ): Result<StaffProfile> = withContext(Dispatchers.IO) {
        try {
            val normalizedCode = InviteCodeHelper.normalize(inviteCode)
            require(InviteCodeHelper.isValid(normalizedCode)) { "Invite code must be 8 characters (e.g. A1B2-C3D4)" }
            require(fullName.trim().length >= 2) { "Your name must be at least 2 characters" }
            require(email.contains("@")) { "Enter a valid login ID / email (e.g. asha1@maatrini.local)" }
            require(InputValidators.isValidPasswordLength(password)) { "Password must be 6 to 12 characters" }
            require(teamPassphrase.size >= 8) { "Sub-Centre sync passphrase must be at least 8 characters" }

            val auth = signUpOrSignIn(email.trim(), password, fullName.trim())
            val profile = client.redeemTeamInvite(auth.accessToken, normalizedCode, fullName.trim(), auth.email)
            persistFreshSession(auth, profile, teamPassphrase, LoginMethod.INVITE_CODE, recoveryQuestion, recoveryAnswer)
            Result.success(profile)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            teamPassphrase.fill('\u0000')
        }
    }

    private fun signUpOrSignIn(email: String, password: String, fullName: String): AuthTokenResult =
        try {
            client.signUpWithPassword(email, password, fullName)
        } catch (_: SyncUserExistsException) {
            // Allows smooth retry if account was created before an invite-code typo or network drop.
            client.signInWithPassword(email, password)
        }

    private suspend fun persistFreshSession(
        auth: AuthTokenResult,
        profile: StaffProfile,
        teamPassphrase: CharArray,
        loginMethod: LoginMethod,
        recoveryQuestion: String?,
        recoveryAnswer: String?,
    ) {
        val prevTeamId = session.state.value.profile?.teamId
        val prevUserId = session.state.value.profile?.userId
        if (prevTeamId != null && (prevTeamId != profile.teamId || prevUserId != profile.userId)) {
            dbProvider().syncDao().clearCursors()
        }
        runCatching {
            client.registerStaffDevice(
                accessToken = auth.accessToken,
                deviceId = session.getOrCreateDeviceId(),
                deviceName = currentDeviceName(),
                forceLogoutOthers = false,
            )
        }
        session.saveAuthTokens(auth.accessToken, auth.refreshToken, auth.expiresAtEpochSec, auth.email, auth.userId)
        session.saveProfile(profile)
        session.saveTeamPassphrase(teamPassphrase, profile.teamId)
        profileActivity?.recordSupabaseLogin(profile.userId, loginMethod, auth.createdAtIso)
        profileActivity?.saveTeamPassphrasePlain(profile.userId, teamPassphrase)
        session.setSyncMode(SyncMode.SUPABASE_SYNC)
        refreshAreaAshaCache(auth.accessToken, profile, force = true)
        if (!recoveryQuestion.isNullOrBlank() && !recoveryAnswer.isNullOrBlank() && recoveryAnswer.trim().length >= 2) {
            runCatching { client.setAccountRecovery(auth.accessToken, recoveryQuestion, recoveryAnswer) }
                .onSuccess { profileActivity?.saveRecoveryStatus(profile.userId, true, recoveryQuestion.trim()) }
        }
    }

    suspend fun updateTeamPassphrase(passphrase: CharArray): Result<String> = withContext(Dispatchers.IO) {
        try {
            val profile = session.state.value.profile
                ?: throw SyncAuthException("Sign in before setting the Sub-Centre passphrase.")
            val fp = session.saveTeamPassphrase(passphrase, profile.teamId)
            profileActivity?.saveTeamPassphrasePlain(profile.userId, passphrase)
            Result.success(fp)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            passphrase.fill('\u0000')
        }
    }

    suspend fun refreshProfileMetadata() = withContext(Dispatchers.IO) {
        runCatching {
            val (token, profile) = ensureValidSession(forceProfileCheck = false)
            val key = "sb_${profile.userId}"
            val current = profileActivity?.snapshotFor(key)
            if (current == null || current.registeredAtMs <= 0L) {
                runCatching { client.fetchCurrentUserCreatedAt(token) }
                    .onSuccess { iso -> profileActivity?.recordRegisteredAtIfKnown(profile.userId, iso) }
            }
            runCatching { client.getMyAccountRecovery(token) }
                .onSuccess { rec -> profileActivity?.saveRecoveryStatus(profile.userId, rec.hasRecovery, rec.question) }
        }
    }

    fun currentDeviceId(): String = session.getOrCreateDeviceId()

    suspend fun listMyActiveDevices(): Result<ActiveDevicesResult> = withContext(Dispatchers.IO) {
        runCatching {
            val (token, _) = ensureValidSession(forceProfileCheck = false)
            // Touch current device heartbeat before listing so "This device" always shows up-to-date.
            runCatching {
                client.verifyStaffDevice(token, session.getOrCreateDeviceId(), currentDeviceName())
            }
            val result = client.listMyStaffDevices(token)
            val thisId = session.getOrCreateDeviceId()
            val sorted = result.devices.sortedWith(
                compareByDescending<StaffActiveDevice> { it.deviceId == thisId }
                    .thenByDescending { it.lastSeenAtIso },
            )
            result.copy(devices = sorted)
        }
    }

    suspend fun changeLoginPassword(newPassword: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(InputValidators.isValidPasswordLength(newPassword)) { "New password must be 6 to 12 characters." }
            val (token, _) = ensureValidSession(forceProfileCheck = false)
            client.updatePassword(token, newPassword)
        }
    }

    suspend fun saveAccountRecovery(question: String, answer: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val q = question.trim()
            val a = answer.trim()
            require(q.length >= 5) { "Select a recovery question." }
            require(a.length >= 2) { "Recovery answer must be at least 2 characters." }
            val (token, profile) = ensureValidSession(forceProfileCheck = false)
            client.setAccountRecovery(token, q, a)
            profileActivity?.saveRecoveryStatus(profile.userId, true, q)
            q
        }
    }

    suspend fun lookupRecoveryQuestion(email: String): Result<RecoveryLookupResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(email.contains("@")) { "Enter your Staff Login ID / email." }
            client.getAccountRecoveryQuestion(email.trim())
        }
    }

    suspend fun resetPasswordWithRecovery(
        email: String,
        answer: String,
        newPassword: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(email.contains("@")) { "Enter your Staff Login ID / email." }
            require(answer.trim().length >= 2) { "Enter your recovery answer." }
            require(InputValidators.isValidPasswordLength(newPassword)) { "New password must be 6 to 12 characters." }
            val res = client.resetPasswordWithRecovery(email.trim(), answer.trim(), newPassword)
            if (!res.ok) {
                throw SyncException(res.error.ifBlank { "Could not reset password." })
            }
        }
    }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(email.contains("@")) { "Enter a valid email address." }
            client.sendPasswordResetEmail(email.trim())
        }
    }

    private fun clearTransientCaches() {
        lastProfileVerifiedAtMs = 0L
        lastStaffCacheRefreshAtMs = 0L
        synchronized(photoDownloadLock) {
            missingPhotoBackoff.clear()
        }
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        cancelScheduledSync()
        runCatching {
            val token = session.getAccessToken()
            if (!token.isNullOrBlank()) {
                client.unregisterStaffDevice(token, session.getOrCreateDeviceId())
            }
        }
        clearTransientCaches()
        runCatching { dbProvider().syncDao().clearCursors() }
        profileActivity?.clearTeamPassphrase(session.state.value.profile?.userId)
        session.signOut()
        _runState.value = SyncRunState.Idle
    }

    suspend fun listTeamStaff(): Result<List<StaffProfile>> = withContext(Dispatchers.IO) {
        runCatching {
            val (token, profile) = ensureValidSession()
            require(profile.role == StaffRole.ANM) { "Only ANM can manage team staff." }
            val list = client.fetchTeamStaff(token, profile.teamId)
            session.saveAreaAshaMap(AreaAshaFormatter.buildAreaAshaMap(list))
            lastStaffCacheRefreshAtMs = System.currentTimeMillis()
            list
        }
    }

    suspend fun setStaffActive(targetUserId: String, active: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val (token, profile) = ensureValidSession()
            require(profile.role == StaffRole.ANM) { "Only ANM can change staff access." }
            if (active) {
                val staff = client.fetchTeamStaff(token, profile.teamId)
                val target = staff.firstOrNull { it.userId == targetUserId }
                if (target?.role == StaffRole.ANM &&
                    AreaAshaFormatter.countActiveAnms(staff, excludeUserId = targetUserId) >= InputValidators.MAX_CO_ANMS
                ) {
                    throw SyncException("Maximum 3 active ANMs are allowed per Sub-Centre.")
                }
                val areaUuid = target?.assignedAreaUuid
                if (target?.role == StaffRole.ASHA && !areaUuid.isNullOrBlank()) {
                    val count = AreaAshaFormatter.countActiveAshasPerArea(staff, excludeUserId = targetUserId)[areaUuid] ?: 0
                    if (count >= InputValidators.MAX_ASHAS_PER_AREA) {
                        throw SyncException("Maximum 5 active ASHAs can be allotted to a single Area.")
                    }
                }
            }
            client.updateStaffMember(token, targetUserId, isActive = active)
            refreshAreaAshaCache(token, profile, force = true)
        }
    }

    suspend fun assignStaffArea(targetUserId: String, areaUuid: String?): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val (token, profile) = ensureValidSession()
            require(profile.role == StaffRole.ANM) { "Only ANM can assign areas." }
            if (!areaUuid.isNullOrBlank()) {
                val staff = client.fetchTeamStaff(token, profile.teamId)
                val count = AreaAshaFormatter.countActiveAshasPerArea(staff, excludeUserId = targetUserId)[areaUuid] ?: 0
                if (count >= InputValidators.MAX_ASHAS_PER_AREA) {
                    throw SyncException("Maximum 5 active ASHAs can be allotted to a single Area.")
                }
            }
            client.updateStaffMember(token, targetUserId, assignedAreaUuid = areaUuid, updateArea = true)
            refreshAreaAshaCache(token, profile, force = true)
        }
    }

    suspend fun promoteStaffRole(targetUserId: String, newRole: StaffRole): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val (token, profile) = ensureValidSession()
            require(profile.role == StaffRole.ANM) { "Only ANM can change staff roles." }
            if (newRole == StaffRole.ANM) {
                val staff = client.fetchTeamStaff(token, profile.teamId)
                if (AreaAshaFormatter.countActiveAnms(staff, excludeUserId = targetUserId) >= InputValidators.MAX_CO_ANMS) {
                    throw SyncException("Maximum 3 active ANMs are allowed per Sub-Centre.")
                }
            }
            client.promoteStaffRole(token, targetUserId, newRole)
            refreshAreaAshaCache(token, profile, force = true)
        }
    }

    suspend fun createTeamInvite(
        role: StaffRole,
        areaUuid: String?,
        expiresDays: Int = 7,
        maxUses: Int = 1,
    ): Result<TeamInvite> = withContext(Dispatchers.IO) {
        runCatching {
            val (token, profile) = ensureValidSession()
            require(profile.role == StaffRole.ANM) { "Only ANM can generate invite codes." }
            val staff = client.fetchTeamStaff(token, profile.teamId)
            if (role == StaffRole.ANM && AreaAshaFormatter.countActiveAnms(staff) >= InputValidators.MAX_CO_ANMS) {
                throw SyncException("Maximum 3 active ANMs are allowed per Sub-Centre.")
            }
            if (role == StaffRole.ASHA && !areaUuid.isNullOrBlank()) {
                val count = AreaAshaFormatter.countActiveAshasPerArea(staff)[areaUuid] ?: 0
                if (count >= InputValidators.MAX_ASHAS_PER_AREA) {
                    throw SyncException("Maximum 5 active ASHAs can be allotted to a single Area.")
                }
            }
            client.createTeamInvite(token, role, areaUuid, expiresDays, maxUses)
        }
    }

    suspend fun listTeamInvites(): Result<List<TeamInvite>> = withContext(Dispatchers.IO) {
        runCatching {
            val (token, profile) = ensureValidSession()
            require(profile.role == StaffRole.ANM) { "Only ANM can view invite codes." }
            client.fetchTeamInvites(token, profile.teamId)
        }
    }

    suspend fun revokeTeamInvite(code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val (token, profile) = ensureValidSession()
            require(profile.role == StaffRole.ANM) { "Only ANM can revoke invite codes." }
            client.revokeTeamInvite(token, code)
        }
    }

    fun setAutoCleanCloudPhotos(enabled: Boolean) {
        session.setAutoCleanCloudPhotos(enabled)
    }

    /** Switches between the 3 mutually exclusive modes; disables Supabase background work when leaving it. */
    fun switchSyncMode(newMode: SyncMode) {
        if (newMode != SyncMode.SUPABASE_SYNC) {
            cancelScheduledSync()
            clearTransientCaches()
            _runState.value = SyncRunState.Idle
        }
        session.setSyncMode(newMode)
    }

    /** Called after local DB mutations; schedules a single network-constrained WorkManager run. */
    fun onLocalDataChanged() {
        if (!config.isConfigured || !session.state.value.isSupabaseActive) return
        scheduleBackgroundSync()
    }

    fun scheduleBackgroundSync() {
        if (!config.isConfigured || !session.state.value.isSupabaseActive) return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        // 5s one-shot debounce flushes edits swiftly while the user is still active, leaving zero lingering work.
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInitialDelay(5, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(
            SyncWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancelScheduledSync() {
        runCatching { WorkManager.getInstance(app).cancelUniqueWork(SyncWorker.UNIQUE_WORK_NAME) }
    }

    private fun hasValidatedNetwork(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Battery-friendly unlock sync: skips radio wakeup when offline, or when already synced
     * within the last 4 minutes with zero local pending updates.
     */
    suspend fun syncOnUnlockIfNeeded(): SyncResult? = withContext(Dispatchers.IO) {
        val st = session.state.value
        if (!config.isConfigured || !st.isSupabaseActive) return@withContext null
        if (!hasValidatedNetwork()) return@withContext null
        val elapsed = System.currentTimeMillis() - st.lastSyncedAt
        if (st.lastSyncedAt > 0L && elapsed in 0L until UNLOCK_SYNC_COOLDOWN_MS) {
            val pending = runCatching { dbProvider().syncDao().pendingTotalCount() }.getOrDefault(1)
            if (pending == 0) return@withContext null
        }
        syncNow()
    }

    /**
     * Background-only entry point for [SyncWorker]: exits immediately with zero network activity
     * if local pending changes have already been flushed, keeping the app inactive until next open.
     */
    suspend fun syncInBackgroundIfPending(): SyncResult? = withContext(Dispatchers.IO) {
        val st = session.state.value
        if (!config.isConfigured || !st.isSupabaseActive) return@withContext null
        val pending = runCatching { dbProvider().syncDao().pendingTotalCount() }.getOrDefault(0)
        if (pending == 0 && !pendingPhotoRelayFollowUp) {
            cancelScheduledSync()
            return@withContext null
        }
        syncNow()
    }

    /** Runs a full mutex-guarded delta sync (Pull remote -> Push local pending). */
    suspend fun syncNow(): SyncResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured || !session.state.value.isSupabaseActive) {
            return@withContext SyncResult(ok = false, error = "Supabase sync is disabled or not signed in.")
        }
        syncMutex.withLock {
            _runState.value = SyncRunState.Syncing
            val teamKey = session.getTeamKey()
            try {
                synchronized(photoDownloadLock) { missingPhotoBackoff.clear() }
                val (token, profile) = ensureValidSession(forceProfileCheck = true)
                val db = dbProvider()
                val pulled = pullAll(db, token, profile, teamKey)
                val (pushed, pushedPhotos) = pushAll(db, token, profile, teamKey)
                val (relayedUp, moreToFulfill) = if (teamKey != null) {
                    fulfillPeerPhotoRequests(token, profile, teamKey)
                } else 0 to false
                val (backedUp, requested, moreMissing) = if (teamKey != null) {
                    syncAndBackupMissingPhotos(db, token, profile, teamKey)
                } else Triple(0, 0, false)
                refreshAreaAshaCache(token, profile, force = false)
                session.recordSyncSuccess()
                _runState.value = SyncRunState.Idle
                pendingPhotoRelayFollowUp = moreToFulfill || moreMissing
                if (pendingPhotoRelayFollowUp) {
                    scheduleBackgroundSync()
                } else {
                    // Sync complete: cancel any queued worker & drop idle sockets so the app stays inactive.
                    cancelScheduledSync()
                    client.evictIdleConnections()
                }
                SyncResult(
                    ok = true,
                    pulled = pulled,
                    pushed = pushed,
                    photosUploaded = pushedPhotos + relayedUp,
                    photosBackedUp = backedUp,
                    photosRequested = requested,
                )
            } catch (authErr: SyncAuthException) {
                val msg = authErr.message ?: "Session expired. Please sign in again."
                session.recordSyncError(msg)
                _runState.value = SyncRunState.Error(msg)
                SyncResult(ok = false, error = msg, isAuthError = true)
            } catch (t: Throwable) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "Sync failed. Will retry when online."
                session.recordSyncError(msg)
                _runState.value = SyncRunState.Error(msg)
                SyncResult(ok = false, error = msg)
            } finally {
                teamKey?.fill(0)
            }
        }
    }

    /**
     * On-demand E2EE photo download: if [photoName] is not yet cached on this phone,
     * resolves its owner (areaUuid + pwUuid), downloads the encrypted blob from Supabase Storage,
     * decrypts with the Sub-Centre Team Key, and stores it locally under Android Keystore.
     */
    suspend fun ensurePhotoLocal(photoName: String): Boolean = withContext(Dispatchers.IO) {
        if (photos.exists(photoName)) return@withContext true
        if (!config.isConfigured || !session.state.value.isSupabaseActive) return@withContext false

        var waiter: CompletableDeferred<Boolean>? = null
        var mine: CompletableDeferred<Boolean>? = null
        val nowMs = System.currentTimeMillis()
        synchronized(photoDownloadLock) {
            val backoffAt = missingPhotoBackoff[photoName]
            if (backoffAt != null && nowMs - backoffAt < MISSING_PHOTO_BACKOFF_MS) {
                return@withContext false
            }
            val existing = inFlightPhotoDownloads[photoName]
            if (existing != null) {
                waiter = existing
            } else {
                mine = CompletableDeferred<Boolean>().also { inFlightPhotoDownloads[photoName] = it }
            }
        }
        waiter?.let { return@withContext it.await() }

        val leader = mine ?: return@withContext false
        val teamKey = session.getTeamKey()
        if (teamKey == null) {
            synchronized(photoDownloadLock) { inFlightPhotoDownloads.remove(photoName) }
            leader.complete(false)
            return@withContext false
        }
        var succeeded = false
        try {
            val (token, profile) = ensureValidSession(forceProfileCheck = false)
            val db = dbProvider()
            val syncDao = db.syncDao()
            val owner = syncDao.findWomanByPhotoName(photoName)
                ?: syncDao.findAncByPhotoName(photoName)?.let { syncDao.findWomanById(it.pwId) }
                ?: syncDao.findPncByPhotoName(photoName)?.let { syncDao.findWomanById(it.pwId) }
                ?: syncDao.findHbncByPhotoName(photoName)?.let { hbnc ->
                    syncDao.findNewbornById(hbnc.newbornId)?.let { nb ->
                        syncDao.findDeliveryById(nb.deliveryId)?.let { del ->
                            syncDao.findWomanById(del.pwId)
                        }
                    }
                }
                ?: return@withContext false
            val areaUuid = syncDao.findAreaById(owner.areaId)?.recordUuid ?: return@withContext false
            val objectPath = "${profile.teamId}/$areaUuid/${owner.recordUuid}/$photoName"
            val encryptedBlob = client.downloadEncryptedPhoto(token, objectPath)
            if (encryptedBlob == null) {
                synchronized(photoDownloadLock) {
                    missingPhotoBackoff[photoName] = System.currentTimeMillis()
                }
                // Best-effort peer restore request (Scenario 2: formatted / new phone).
                runCatching {
                    val reqRow = JSONArray().put(
                        buildPhotoRequestJson(profile.teamId, areaUuid, owner.recordUuid, photoName, profile.userId),
                    )
                    client.upsertPhotoRestoreRequests(token, reqRow)
                }
                return@withContext false
            }
            val plain = TeamE2eeCrypto.decryptBytes(
                encryptedBlob,
                teamKey,
                aad = photoAad(profile.teamId, owner.recordUuid, photoName),
            )
            try {
                photos.write(photoName, plain)
            } finally {
                plain.fill(0)
            }
            // Ephemeral cloud storage: once the receiving peer (ANM or allotted ASHA) verifies
            // the encrypted photo is saved locally, delete the temporary server copy immediately.
            if (shouldDeleteCloudAfterLocalBackup(
                    autoCleanEnabled = session.state.value.autoCleanCloudPhotos,
                    uploadedByThisDevice = session.isPhotoUploaded(photoName),
                    savedLocally = photos.exists(photoName),
                )
            ) {
                runCatching {
                    if (client.deleteCloudPhoto(token, objectPath)) {
                        session.markPhotoCloudCleared(photoName)
                    }
                }
            }
            runCatching {
                client.deletePhotoRestoreRequestByKey(token, profile.teamId, photoName, profile.userId)
            }
            synchronized(photoDownloadLock) { missingPhotoBackoff.remove(photoName) }
            succeeded = true
            true
        } catch (_: Throwable) {
            false
        } finally {
            teamKey.fill(0)
            synchronized(photoDownloadLock) { inFlightPhotoDownloads.remove(photoName) }
            leader.complete(succeeded)
        }
    }

    /**
     * ANM storage cleanup: removes encrypted ID/profile photo copies from Supabase Storage
     * after details are entered in official portals, while keeping local encrypted files intact.
     */
    suspend fun deleteCloudPhotosForWoman(pwId: Long): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(session.state.value.isSupabaseActive) { "Supabase sync is disabled in the current mode." }
            val (token, profile) = ensureValidSession()
            require(profile.role == StaffRole.ANM) { "Only ANM can clear cloud photo copies." }
            val syncDao = dbProvider().syncDao()
            val woman = syncDao.findWomanById(pwId) ?: return@runCatching 0
            val areaUuid = syncDao.findAreaById(woman.areaId)?.recordUuid ?: return@runCatching 0
            val ancPhotos = syncDao.ancByPwIds(listOf(pwId)).flatMap {
                listOfNotNull(it.usgEncryptedPhotoPath) + it.reportPhotoList()
            }
            val pncPhotos = syncDao.pncByPwIds(listOf(pwId)).flatMap { it.reportPhotoList() }
            val deliveryIds = syncDao.deliveriesByPwIds(listOf(pwId)).map { it.id }
            val newbornIds = if (deliveryIds.isEmpty()) emptyList() else syncDao.newbornsByDeliveryIds(deliveryIds).map { it.id }
            val hbncPhotos = if (newbornIds.isEmpty()) emptyList() else syncDao.hbncByNewbornIds(newbornIds).flatMap { it.reportPhotoList() }
            val photoNames = (
                listOfNotNull(
                    woman.aadhaarFrontPhotoPath,
                    woman.aadhaarBackPhotoPath,
                    woman.profilePhotoPath,
                ) + ancPhotos + pncPhotos + hbncPhotos
            ).distinct()
            var removed = 0
            for (name in photoNames) {
                val path = "${profile.teamId}/$areaUuid/${woman.recordUuid}/$name"
                if (client.deleteCloudPhoto(token, path)) {
                    session.markPhotoCloudCleared(name)
                    removed++
                }
            }
            removed
        }
    }

    private fun refreshAreaAshaCache(token: String, profile: StaffProfile, force: Boolean = false) {
        val nowMs = System.currentTimeMillis()
        if (!force && lastStaffCacheRefreshAtMs > 0L && nowMs - lastStaffCacheRefreshAtMs < STAFF_CACHE_TTL_MS) {
            return
        }
        val fetched = runCatching { client.fetchTeamStaff(token, profile.teamId) }.getOrNull()
        if (!fetched.isNullOrEmpty()) {
            session.saveAreaAshaMap(AreaAshaFormatter.buildAreaAshaMap(fetched))
            lastStaffCacheRefreshAtMs = nowMs
        } else if (profile.role == StaffRole.ASHA) {
            session.saveAreaAshaMap(AreaAshaFormatter.buildAreaAshaMap(listOf(profile)))
            lastStaffCacheRefreshAtMs = nowMs
        }
    }

    // ---------- Internal Session Refresh ----------
    private fun ensureValidSession(forceProfileCheck: Boolean = true): Pair<String, StaffProfile> {
        val st = session.state.value
        val currentProfile = st.profile ?: throw SyncAuthException("Not signed in.")
        var token = session.getAccessToken()
        var refreshedToken = false
        if (token.isNullOrBlank() || session.isAccessTokenExpired()) {
            val refresh = session.getRefreshToken() ?: throw SyncAuthException("Session expired. Sign in again.")
            val refreshed = client.refreshSession(refresh)
            session.saveAuthTokens(
                refreshed.accessToken,
                refreshed.refreshToken,
                refreshed.expiresAtEpochSec,
                refreshed.email.ifBlank { currentProfile.email },
                refreshed.userId,
            )
            if (refreshed.createdAtIso.isNotBlank()) {
                profileActivity?.recordRegisteredAtIfKnown(currentProfile.userId, refreshed.createdAtIso)
            }
            token = refreshed.accessToken
            refreshedToken = true
        }
        val nowMs = System.currentTimeMillis()
        if (!forceProfileCheck && !refreshedToken && lastProfileVerifiedAtMs > 0L &&
            nowMs - lastProfileVerifiedAtMs < PROFILE_VERIFY_TTL_MS
        ) {
            return token to currentProfile
        }
        val latestProfile = client.fetchStaffProfile(token, currentProfile.userId, currentProfile.email)
        if (!latestProfile.isActive) {
            clearTransientCaches()
            session.signOut()
            cancelScheduledSync()
            throw SyncAuthException("Access revoked by ANM.")
        }
        val devCheck = client.verifyStaffDevice(token, session.getOrCreateDeviceId(), currentDeviceName())
        if (!devCheck.allowed) {
            clearTransientCaches()
            profileActivity?.clearTeamPassphrase(currentProfile.userId)
            session.signOut()
            cancelScheduledSync()
            throw SyncAuthException(
                devCheck.reason.ifBlank {
                    "Signed out because this account logged in on another device (max 2 devices)."
                },
            )
        }
        lastProfileVerifiedAtMs = nowMs
        if (latestProfile != currentProfile) {
            session.saveProfile(latestProfile)
        }
        return token to latestProfile
    }

    private class PullIdCache(private val dao: SyncDao) {
        private val areaIds = HashMap<String, Long?>()
        private val womanIds = HashMap<String, Long?>()
        private val deliveryIds = HashMap<String, Long?>()
        private val newbornIds = HashMap<String, Long?>()

        fun rememberArea(uuid: String, id: Long) { areaIds[uuid] = id }
        fun rememberWoman(uuid: String, id: Long) { womanIds[uuid] = id }
        fun rememberDelivery(uuid: String, id: Long) { deliveryIds[uuid] = id }
        fun rememberNewborn(uuid: String, id: Long) { newbornIds[uuid] = id }

        suspend fun areaId(uuid: String): Long? =
            if (areaIds.containsKey(uuid)) areaIds[uuid]
            else dao.findAreaByUuid(uuid)?.id.also { areaIds[uuid] = it }

        suspend fun womanId(uuid: String): Long? =
            if (womanIds.containsKey(uuid)) womanIds[uuid]
            else dao.findWomanByUuid(uuid)?.id.also { womanIds[uuid] = it }

        suspend fun deliveryId(uuid: String): Long? =
            if (deliveryIds.containsKey(uuid)) deliveryIds[uuid]
            else dao.findDeliveryByUuid(uuid)?.id.also { deliveryIds[uuid] = it }

        suspend fun newbornId(uuid: String): Long? =
            if (newbornIds.containsKey(uuid)) newbornIds[uuid]
            else dao.findNewbornByUuid(uuid)?.id.also { newbornIds[uuid] = it }
    }

    private class PullActivityBucket(val areaUuid: String) {
        var newWomen: Int = 0
        val newNames = ArrayList<String>(4)
        var updatedWomen: Int = 0
        var anc: Int = 0
        var deliveries: Int = 0
        var pnc: Int = 0
        var hbnc: Int = 0
        var lastActor: String = ""

        fun noteActor(actor: String) {
            if (actor.isNotBlank()) lastActor = actor
        }
    }

    private class PullActivityTracker {
        private val buckets = LinkedHashMap<String, PullActivityBucket>()
        fun bucket(areaUuid: String): PullActivityBucket =
            buckets.getOrPut(areaUuid) { PullActivityBucket(areaUuid) }
        fun entries(): Collection<PullActivityBucket> = buckets.values
    }

    // ---------- Internal Pull ----------
    private suspend fun pullAll(
        db: AppDatabase,
        token: String,
        profile: StaffProfile,
        teamKey: ByteArray?,
    ): Int {
        val dao = db.syncDao()
        val idCache = PullIdCache(dao)
        val tracker = PullActivityTracker()
        val myActor = session.actorDisplayName()
        val tables = ALL_SYNC_TABLES
        val initialCursors = tables.associateWith { dao.getCursor(it)?.lastServerUpdatedAt }

        // Prefetch page 1 of all 7 tables concurrently (bounded to 3 to match OkHttp's pool)
        // to cut cellular radio active time from 7 sequential RTTs to ~2-3 RTTs.
        val firstPages: Map<String, JSONArray> = coroutineScope {
            val gate = Semaphore(3)
            tables.map { table ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        table to client.pullRows(token, table, initialCursors[table], PAGE_SIZE, exclusive = true)
                    }
                }
            }.awaitAll().toMap()
        }

        var total = 0
        total += pullTable(db, token, T_AREAS, initialCursors[T_AREAS], firstPages[T_AREAS]) { rows ->
            applyPulledAreas(dao, rows, idCache)
        }
        total += pullTable(db, token, T_WOMEN, initialCursors[T_WOMEN], firstPages[T_WOMEN]) { rows ->
            applyPulledWomen(dao, rows, profile.teamId, teamKey, idCache, tracker, myActor)
        }
        total += pullTable(db, token, T_ANC, initialCursors[T_ANC], firstPages[T_ANC]) { rows ->
            applyPulledAnc(dao, rows, idCache, tracker, myActor)
        }
        total += pullTable(db, token, T_DELIVERIES, initialCursors[T_DELIVERIES], firstPages[T_DELIVERIES]) { rows ->
            applyPulledDeliveries(dao, rows, idCache, tracker, myActor)
        }
        total += pullTable(db, token, T_NEWBORNS, initialCursors[T_NEWBORNS], firstPages[T_NEWBORNS]) { rows ->
            applyPulledNewborns(dao, rows, idCache)
        }
        total += pullTable(db, token, T_PNC, initialCursors[T_PNC], firstPages[T_PNC]) { rows ->
            applyPulledPnc(dao, rows, idCache, tracker, myActor)
        }
        total += pullTable(db, token, T_HBNC, initialCursors[T_HBNC], firstPages[T_HBNC]) { rows ->
            applyPulledHbnc(dao, rows, idCache, tracker, myActor)
        }
        if (notificationFeed != null && tracker.entries().isNotEmpty()) {
            val nowMs = System.currentTimeMillis()
            val events = tracker.entries().mapIndexedNotNull { idx, b ->
                val areaName = dao.findAreaByUuid(b.areaUuid)?.name.orEmpty()
                SyncActivityEvent(
                    id = "sb_${nowMs}_$idx",
                    timestampMs = nowMs,
                    source = NotificationFeedStore.SOURCE_SUPABASE,
                    areaUuid = b.areaUuid,
                    areaName = areaName,
                    actorName = b.lastActor,
                    newWomenCount = b.newWomen,
                    newWomenNames = b.newNames.toList(),
                    updatedWomenCount = b.updatedWomen,
                    ancCount = b.anc,
                    deliveryCount = b.deliveries,
                    pncCount = b.pnc,
                    hbncCount = b.hbnc,
                ).takeIf { it.hasChanges }
            }
            notificationFeed.recordSyncEvents(events)
        }
        return total
    }

    private suspend fun pullTable(
        db: AppDatabase,
        token: String,
        table: String,
        initialCursor: String?,
        prefetchedFirstPage: JSONArray?,
        applyPage: suspend (JSONArray) -> Int,
    ): Int {
        val syncDao = db.syncDao()
        var cursor = initialCursor
        var pendingPage = prefetchedFirstPage
        var pulled = 0
        while (true) {
            // Use exclusive gt. on incremental first page (zero redundant rows when idle);
            // use inclusive gte. across full 200-row page splits so same-millisecond rows aren't skipped.
            val page = pendingPage ?: client.pullRows(token, table, cursor, PAGE_SIZE, exclusive = false)
            pendingPage = null
            if (page.length() == 0) break
            var newestServerTs = cursor
            for (i in 0 until page.length()) {
                val ts = page.getJSONObject(i).optString("server_updated_at")
                if (ts.isNotBlank() && (newestServerTs == null || ts > newestServerTs)) {
                    newestServerTs = ts
                }
            }
            val nextCursor = newestServerTs?.takeIf { it.isNotBlank() && it != cursor }
            val cursorAdvanced = nextCursor != null
            val applied = db.withTransaction {
                val count = applyPage(page)
                if (nextCursor != null) {
                    syncDao.upsertCursor(SyncCursorEntity(table, nextCursor, System.currentTimeMillis()))
                }
                count
            }
            pulled += applied
            if (page.length() < PAGE_SIZE || !cursorAdvanced) break
            cursor = newestServerTs
        }
        return pulled
    }

    private suspend fun applyPulledAreas(dao: SyncDao, rows: JSONArray, idCache: PullIdCache): Int {
        var applied = 0
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val uuid = row.getString("uuid")
            val remoteTs = row.optLong("client_updated_at", 0L)
            val remoteDeleted = row.optBoolean("is_deleted", false)
            val existing = dao.findAreaByUuid(uuid)
            if (existing == null) {
                val newId = dao.insertArea(SyncPayloadMapper.areaFromRemote(row, 0L))
                idCache.rememberArea(uuid, newId)
                applied++
            } else {
                idCache.rememberArea(uuid, existing.id)
                if (shouldApplyRemote(existing.syncState, existing.updatedAt, existing.isDeleted, remoteTs, remoteDeleted)) {
                    dao.updateArea(SyncPayloadMapper.areaFromRemote(row, existing.id))
                    applied++
                }
            }
        }
        return applied
    }

    private suspend fun applyPulledWomen(
        dao: SyncDao,
        rows: JSONArray,
        teamId: String,
        teamKey: ByteArray?,
        idCache: PullIdCache,
        tracker: PullActivityTracker,
        myActor: String,
    ): Int {
        var applied = 0
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val uuid = row.getString("uuid")
            val areaUuid = row.optString("area_uuid")
            val areaId = idCache.areaId(areaUuid) ?: continue
            val remoteTs = row.optLong("client_updated_at", 0L)
            val remoteDeleted = row.optBoolean("is_deleted", false)
            val existing = dao.findWomanByUuid(uuid)
            if (existing != null) {
                idCache.rememberWoman(uuid, existing.id)
                if (!shouldApplyRemote(existing.syncState, existing.updatedAt, existing.isDeleted, remoteTs, remoteDeleted)) {
                    continue
                }
            }

            val payload = row.optJSONObject("payload") ?: JSONObject()
            val aadhaarE2ee = if (payload.isNull("aadhaarE2ee")) null else payload.optString("aadhaarE2ee").takeIf { it.isNotBlank() }
            val localAadhaar = when {
                aadhaarE2ee == null -> null
                teamKey != null && TeamE2eeCrypto.isEncryptedString(aadhaarE2ee) -> {
                    runCatching {
                        val plain = TeamE2eeCrypto.decryptString(aadhaarE2ee, teamKey, aad = aadhaarAad(teamId, uuid))
                        crypto.encryptText(plain)
                    }.getOrElse { existing?.aadhaarEncrypted }
                }
                else -> existing?.aadhaarEncrypted
            }
            val entity = SyncPayloadMapper.womanFromRemote(row, existing?.id ?: 0L, areaId, localAadhaar)
            val actor = row.optString("updated_by_name", "").trim()
            if (existing == null) {
                idCache.rememberWoman(uuid, dao.insertWoman(entity))
                if (!remoteDeleted && (actor.isBlank() || !actor.equals(myActor, ignoreCase = true))) {
                    val b = tracker.bucket(areaUuid)
                    b.newWomen++
                    if (b.newNames.size < 4 && entity.name.isNotBlank()) b.newNames.add(entity.name)
                    b.noteActor(actor)
                }
            } else {
                dao.updateWoman(entity)
                if (!remoteDeleted && (actor.isBlank() || !actor.equals(myActor, ignoreCase = true))) {
                    val b = tracker.bucket(areaUuid)
                    b.updatedWomen++
                    b.noteActor(actor)
                }
            }
            applied++
        }
        return applied
    }

    private suspend fun applyPulledAnc(
        dao: SyncDao,
        rows: JSONArray,
        idCache: PullIdCache,
        tracker: PullActivityTracker,
        myActor: String,
    ): Int {
        var applied = 0
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val uuid = row.getString("uuid")
            val pwId = idCache.womanId(row.optString("pw_uuid")) ?: continue
            val remoteTs = row.optLong("client_updated_at", 0L)
            val remoteDeleted = row.optBoolean("is_deleted", false)
            val areaUuid = row.optString("area_uuid")
            val actor = row.optString("updated_by_name", "").trim()
            val existing = dao.findAncByUuid(uuid)
            var didApply = false
            if (existing != null) {
                if (shouldApplyRemote(existing.syncState, existing.updatedAt, existing.isDeleted, remoteTs, remoteDeleted)) {
                    dao.updateAnc(SyncPayloadMapper.ancFromRemote(row, existing.id, pwId))
                    applied++
                    didApply = true
                }
            } else {
                val payload = row.optJSONObject("payload") ?: JSONObject()
                var visitNum = payload.optInt("visitNumber", 1)
                if (dao.findAncByNaturalKey(pwId, visitNum) != null) {
                    // Offline concurrent visit number collision: bump cleanly so both visits survive.
                    var candidate = visitNum + 1
                    while (dao.findAncByNaturalKey(pwId, candidate) != null) candidate++
                    visitNum = candidate
                }
                dao.insertAnc(SyncPayloadMapper.ancFromRemote(row, 0L, pwId, visitNumberOverride = visitNum))
                applied++
                didApply = true
            }
            if (didApply && !remoteDeleted && areaUuid.isNotBlank() && (actor.isBlank() || !actor.equals(myActor, ignoreCase = true))) {
                val b = tracker.bucket(areaUuid)
                b.anc++
                b.noteActor(actor)
            }
        }
        return applied
    }

    private suspend fun applyPulledDeliveries(
        dao: SyncDao,
        rows: JSONArray,
        idCache: PullIdCache,
        tracker: PullActivityTracker,
        myActor: String,
    ): Int {
        var applied = 0
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val uuid = row.getString("uuid")
            val pwId = idCache.womanId(row.optString("pw_uuid")) ?: continue
            val remoteTs = row.optLong("client_updated_at", 0L)
            val remoteDeleted = row.optBoolean("is_deleted", false)
            val areaUuid = row.optString("area_uuid")
            val actor = row.optString("updated_by_name", "").trim()
            val existing = dao.findDeliveryByUuid(uuid) ?: dao.findDeliveryByPwId(pwId)
            var didApply = false
            if (existing == null) {
                idCache.rememberDelivery(uuid, dao.insertDelivery(SyncPayloadMapper.deliveryFromRemote(row, 0L, pwId)))
                applied++
                didApply = true
            } else {
                idCache.rememberDelivery(uuid, existing.id)
                if (shouldApplyRemote(existing.syncState, existing.updatedAt, existing.isDeleted, remoteTs, remoteDeleted)) {
                    dao.updateDelivery(SyncPayloadMapper.deliveryFromRemote(row, existing.id, pwId))
                    applied++
                    didApply = true
                }
            }
            if (didApply && !remoteDeleted && areaUuid.isNotBlank() && (actor.isBlank() || !actor.equals(myActor, ignoreCase = true))) {
                val b = tracker.bucket(areaUuid)
                b.deliveries++
                b.noteActor(actor)
            }
        }
        return applied
    }

    private suspend fun applyPulledNewborns(dao: SyncDao, rows: JSONArray, idCache: PullIdCache): Int {
        var applied = 0
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val uuid = row.getString("uuid")
            val payload = row.optJSONObject("payload") ?: JSONObject()
            val deliveryUuid = payload.optString("deliveryUuid")
            val deliveryId = idCache.deliveryId(deliveryUuid)
                ?: idCache.womanId(row.optString("pw_uuid"))?.let { dao.findDeliveryByPwId(it)?.id }
                ?: continue
            val babyIndex = payload.optInt("babyIndex", 1)
            val remoteTs = row.optLong("client_updated_at", 0L)
            val remoteDeleted = row.optBoolean("is_deleted", false)
            val existing = dao.findNewbornByUuid(uuid) ?: dao.findNewbornByNaturalKey(deliveryId, babyIndex)
            if (existing == null) {
                idCache.rememberNewborn(uuid, dao.insertNewborn(SyncPayloadMapper.newbornFromRemote(row, 0L, deliveryId)))
                applied++
            } else {
                idCache.rememberNewborn(uuid, existing.id)
                if (shouldApplyRemote(existing.syncState, existing.updatedAt, existing.isDeleted, remoteTs, remoteDeleted)) {
                    dao.updateNewborn(SyncPayloadMapper.newbornFromRemote(row, existing.id, deliveryId))
                    applied++
                }
            }
        }
        return applied
    }

    private suspend fun applyPulledPnc(
        dao: SyncDao,
        rows: JSONArray,
        idCache: PullIdCache,
        tracker: PullActivityTracker,
        myActor: String,
    ): Int {
        var applied = 0
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val uuid = row.getString("uuid")
            val pwId = idCache.womanId(row.optString("pw_uuid")) ?: continue
            val payload = row.optJSONObject("payload") ?: JSONObject()
            val dayNum = payload.optInt("dayNumber", 1)
            val remoteTs = row.optLong("client_updated_at", 0L)
            val remoteDeleted = row.optBoolean("is_deleted", false)
            val areaUuid = row.optString("area_uuid")
            val actor = row.optString("updated_by_name", "").trim()
            val completed = payload.optString("status", "").let { it.equals("DONE", ignoreCase = true) || it.equals("COMPLETED", ignoreCase = true) }
            val existing = dao.findPncByUuid(uuid) ?: dao.findPncByNaturalKey(pwId, dayNum)
            var didApply = false
            if (existing == null) {
                dao.insertPnc(SyncPayloadMapper.pncFromRemote(row, 0L, pwId))
                applied++
                didApply = true
            } else if (shouldApplyRemote(existing.syncState, existing.updatedAt, existing.isDeleted, remoteTs, remoteDeleted)) {
                dao.updatePnc(SyncPayloadMapper.pncFromRemote(row, existing.id, pwId))
                applied++
                didApply = true
            }
            if (didApply && !remoteDeleted && completed && areaUuid.isNotBlank() && (actor.isBlank() || !actor.equals(myActor, ignoreCase = true))) {
                val b = tracker.bucket(areaUuid)
                b.pnc++
                b.noteActor(actor)
            }
        }
        return applied
    }

    private suspend fun applyPulledHbnc(
        dao: SyncDao,
        rows: JSONArray,
        idCache: PullIdCache,
        tracker: PullActivityTracker,
        myActor: String,
    ): Int {
        var applied = 0
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val uuid = row.getString("uuid")
            val payload = row.optJSONObject("payload") ?: JSONObject()
            val newbornId = idCache.newbornId(payload.optString("newbornUuid")) ?: continue
            val dayNum = payload.optInt("dayNumber", 1)
            val remoteTs = row.optLong("client_updated_at", 0L)
            val remoteDeleted = row.optBoolean("is_deleted", false)
            val areaUuid = row.optString("area_uuid")
            val actor = row.optString("updated_by_name", "").trim()
            val completed = payload.optString("status", "").let { it.equals("DONE", ignoreCase = true) || it.equals("COMPLETED", ignoreCase = true) }
            val existing = dao.findHbncByUuid(uuid) ?: dao.findHbncByNaturalKey(newbornId, dayNum)
            var didApply = false
            if (existing == null) {
                dao.insertHbnc(SyncPayloadMapper.hbncFromRemote(row, 0L, newbornId))
                applied++
                didApply = true
            } else if (shouldApplyRemote(existing.syncState, existing.updatedAt, existing.isDeleted, remoteTs, remoteDeleted)) {
                dao.updateHbnc(SyncPayloadMapper.hbncFromRemote(row, existing.id, newbornId))
                applied++
                didApply = true
            }
            if (didApply && !remoteDeleted && completed && areaUuid.isNotBlank() && (actor.isBlank() || !actor.equals(myActor, ignoreCase = true))) {
                val b = tracker.bucket(areaUuid)
                b.hbnc++
                b.noteActor(actor)
            }
        }
        return applied
    }

    // ---------- Internal Push (Parents Before Children) ----------
    private suspend fun pushAll(
        db: AppDatabase,
        token: String,
        profile: StaffProfile,
        teamKey: ByteArray?,
    ): Pair<Int, Int> {
        val dao = db.syncDao()
        var pushed = 0
        var photosUploaded = 0

        fun canPushArea(areaUuid: String): Boolean =
            profile.role == StaffRole.ANM || areaUuid == profile.assignedAreaUuid

        // Per-sync parent caches eliminate N+1 SQLCipher lookups across child tables.
        val areaCache = HashMap<Long, AreaEntity?>()
        val womanCache = HashMap<Long, PregnantWomanEntity?>()
        val deliveryCache = HashMap<Long, DeliveryOutcomeEntity?>()
        val newbornCache = HashMap<Long, NewbornEntity?>()

        suspend fun cachedArea(id: Long): AreaEntity? =
            if (areaCache.containsKey(id)) areaCache[id] else dao.findAreaById(id).also { areaCache[id] = it }
        suspend fun cachedWoman(id: Long): PregnantWomanEntity? =
            if (womanCache.containsKey(id)) womanCache[id] else dao.findWomanById(id).also { womanCache[id] = it }
        suspend fun cachedDelivery(id: Long): DeliveryOutcomeEntity? =
            if (deliveryCache.containsKey(id)) deliveryCache[id] else dao.findDeliveryById(id).also { deliveryCache[id] = it }
        suspend fun cachedNewborn(id: Long): NewbornEntity? =
            if (newbornCache.containsKey(id)) newbornCache[id] else dao.findNewbornById(id).also { newbornCache[id] = it }

        // 1. Areas (ANM only; ASHAs read their assigned area from Supabase)
        if (profile.role == StaffRole.ANM) {
            val pendingAreas = dao.pendingAreas()
            if (pendingAreas.isNotEmpty()) {
                val arr = JSONArray()
                pendingAreas.forEach {
                    areaCache[it.id] = it
                    arr.put(SyncPayloadMapper.areaToRemote(it, profile.teamId, profile.userId))
                }
                client.upsertRows(token, T_AREAS, arr)
                db.withTransaction { pendingAreas.forEach { dao.markAreaSynced(it.id, it.updatedAt) } }
                pushed += pendingAreas.size
            }
        }

        // 2. Pregnant Women (+ E2EE photo upload & Aadhaar E2EE)
        val pendingWomen = dao.pendingWomen()
        if (pendingWomen.isNotEmpty()) {
            val arr = JSONArray()
            val sent = mutableListOf<PregnantWomanEntity>()
            for (w in pendingWomen) {
                womanCache[w.id] = w
                if (w.isDeleted && profile.role != StaffRole.ANM) continue
                val area = cachedArea(w.areaId) ?: continue
                if (!canPushArea(area.recordUuid)) continue

                // Upload any new encrypted card/profile photos first (skip for deleted tombstones)
                if (!w.isDeleted && teamKey != null) {
                    val photoNames = listOfNotNull(w.profilePhotoPath, w.aadhaarFrontPhotoPath, w.aadhaarBackPhotoPath).distinct()
                    for (photoName in photoNames) {
                        if (uploadPhotoIfNeeded(token, profile.teamId, area.recordUuid, w.recordUuid, photoName, teamKey)) {
                            photosUploaded++
                        }
                    }
                }

                val aadhaarE2ee = if (!w.isDeleted && w.aadhaarEncrypted != null && teamKey != null) {
                    runCatching {
                        val plain = crypto.decryptText(w.aadhaarEncrypted)
                        TeamE2eeCrypto.encryptString(plain, teamKey, aad = aadhaarAad(profile.teamId, w.recordUuid))
                    }.getOrNull()
                } else null

                arr.put(SyncPayloadMapper.womanToRemote(w, area.recordUuid, profile.teamId, profile.userId, aadhaarE2ee))
                sent.add(w)
            }
            if (sent.isNotEmpty()) {
                client.upsertRows(token, T_WOMEN, arr)
                db.withTransaction { sent.forEach { dao.markWomanSynced(it.id, it.updatedAt) } }
                pushed += sent.size
            }
        }

        // 3. ANC Visits
        val pendingAnc = dao.pendingAncVisits()
        if (pendingAnc.isNotEmpty()) {
            val arr = JSONArray()
            val sent = mutableListOf<AncVisitEntity>()
            for (v in pendingAnc) {
                if (v.isDeleted && profile.role != StaffRole.ANM) continue
                val w = cachedWoman(v.pwId) ?: continue
                val area = cachedArea(w.areaId) ?: continue
                if (!canPushArea(area.recordUuid)) continue
                if (!v.isDeleted && teamKey != null) {
                    val visitPhotos = (listOfNotNull(v.usgEncryptedPhotoPath) + v.reportPhotoList()).distinct()
                    for (photoName in visitPhotos) {
                        if (uploadPhotoIfNeeded(token, profile.teamId, area.recordUuid, w.recordUuid, photoName, teamKey)) {
                            photosUploaded++
                        }
                    }
                }
                arr.put(SyncPayloadMapper.ancToRemote(v, area.recordUuid, w.recordUuid, profile.teamId, profile.userId))
                sent.add(v)
            }
            if (sent.isNotEmpty()) {
                client.upsertRows(token, T_ANC, arr)
                db.withTransaction { sent.forEach { dao.markAncSynced(it.id, it.updatedAt) } }
                pushed += sent.size
            }
        }

        // 4. Delivery Outcomes
        val pendingDeliveries = dao.pendingDeliveries()
        if (pendingDeliveries.isNotEmpty()) {
            val arr = JSONArray()
            val sent = mutableListOf<DeliveryOutcomeEntity>()
            for (d in pendingDeliveries) {
                deliveryCache[d.id] = d
                if (d.isDeleted && profile.role != StaffRole.ANM) continue
                val w = cachedWoman(d.pwId) ?: continue
                val area = cachedArea(w.areaId) ?: continue
                if (!canPushArea(area.recordUuid)) continue
                arr.put(SyncPayloadMapper.deliveryToRemote(d, area.recordUuid, w.recordUuid, profile.teamId, profile.userId))
                sent.add(d)
            }
            if (sent.isNotEmpty()) {
                client.upsertRows(token, T_DELIVERIES, arr)
                db.withTransaction { sent.forEach { dao.markDeliverySynced(it.id, it.updatedAt) } }
                pushed += sent.size
            }
        }

        // 5. Newborns
        val pendingNewborns = dao.pendingNewborns()
        if (pendingNewborns.isNotEmpty()) {
            val arr = JSONArray()
            val sent = mutableListOf<NewbornEntity>()
            for (n in pendingNewborns) {
                newbornCache[n.id] = n
                if (n.isDeleted && profile.role != StaffRole.ANM) continue
                val d = cachedDelivery(n.deliveryId) ?: continue
                val w = cachedWoman(d.pwId) ?: continue
                val area = cachedArea(w.areaId) ?: continue
                if (!canPushArea(area.recordUuid)) continue
                arr.put(SyncPayloadMapper.newbornToRemote(n, d.recordUuid, area.recordUuid, w.recordUuid, profile.teamId, profile.userId))
                sent.add(n)
            }
            if (sent.isNotEmpty()) {
                client.upsertRows(token, T_NEWBORNS, arr)
                db.withTransaction { sent.forEach { dao.markNewbornSynced(it.id, it.updatedAt) } }
                pushed += sent.size
            }
        }

        // 6. PNC Visits
        val pendingPnc = dao.pendingPncVisits()
        if (pendingPnc.isNotEmpty()) {
            val arr = JSONArray()
            val sent = mutableListOf<PncVisitEntity>()
            for (v in pendingPnc) {
                if (v.isDeleted && profile.role != StaffRole.ANM) continue
                val w = cachedWoman(v.pwId) ?: continue
                val area = cachedArea(w.areaId) ?: continue
                if (!canPushArea(area.recordUuid)) continue
                if (!v.isDeleted && teamKey != null) {
                    for (photoName in v.reportPhotoList()) {
                        if (uploadPhotoIfNeeded(token, profile.teamId, area.recordUuid, w.recordUuid, photoName, teamKey)) {
                            photosUploaded++
                        }
                    }
                }
                arr.put(SyncPayloadMapper.pncToRemote(v, area.recordUuid, w.recordUuid, profile.teamId, profile.userId))
                sent.add(v)
            }
            if (sent.isNotEmpty()) {
                client.upsertRows(token, T_PNC, arr)
                db.withTransaction { sent.forEach { dao.markPncSynced(it.id, it.updatedAt) } }
                pushed += sent.size
            }
        }

        // 7. HBNC Visits
        val pendingHbnc = dao.pendingHbncVisits()
        if (pendingHbnc.isNotEmpty()) {
            val arr = JSONArray()
            val sent = mutableListOf<HbncVisitEntity>()
            for (v in pendingHbnc) {
                if (v.isDeleted && profile.role != StaffRole.ANM) continue
                val n = cachedNewborn(v.newbornId) ?: continue
                val d = cachedDelivery(n.deliveryId) ?: continue
                val w = cachedWoman(d.pwId) ?: continue
                val area = cachedArea(w.areaId) ?: continue
                if (!canPushArea(area.recordUuid)) continue
                if (!v.isDeleted && teamKey != null) {
                    for (photoName in v.reportPhotoList()) {
                        if (uploadPhotoIfNeeded(token, profile.teamId, area.recordUuid, w.recordUuid, photoName, teamKey)) {
                            photosUploaded++
                        }
                    }
                }
                arr.put(SyncPayloadMapper.hbncToRemote(v, n.recordUuid, area.recordUuid, w.recordUuid, profile.teamId, profile.userId))
                sent.add(v)
            }
            if (sent.isNotEmpty()) {
                client.upsertRows(token, T_HBNC, arr)
                db.withTransaction { sent.forEach { dao.markHbncSynced(it.id, it.updatedAt) } }
                pushed += sent.size
            }
        }

        return pushed to photosUploaded
    }

    private fun uploadPhotoIfNeeded(
        token: String,
        teamId: String,
        areaUuid: String,
        pwUuid: String,
        photoName: String,
        teamKey: ByteArray,
        forceUpload: Boolean = false,
    ): Boolean {
        if (!forceUpload && (session.isPhotoUploaded(photoName) || session.isPhotoCloudCleared(photoName))) return false
        if (!photos.exists(photoName)) return false
        val plain = photos.read(photoName)
        val encrypted = try {
            TeamE2eeCrypto.encryptBytes(plain, teamKey, aad = photoAad(teamId, pwUuid, photoName))
        } finally {
            plain.fill(0)
        }
        client.uploadEncryptedPhoto(token, "$teamId/$areaUuid/$pwUuid/$photoName", encrypted)
        session.markPhotoUploaded(photoName)
        return true
    }

    private data class PhotoRef(
        val areaUuid: String,
        val pwUuid: String,
        val photoName: String,
    )

    private fun buildPhotoRequestJson(
        teamId: String,
        areaUuid: String,
        pwUuid: String,
        photoName: String,
        requesterUserId: String,
    ): JSONObject = JSONObject()
        .put("team_id", teamId)
        .put("area_uuid", areaUuid)
        .put("pw_uuid", pwUuid)
        .put("photo_name", photoName)
        .put("requester_user_id", requesterUserId)
        .put("status", "PENDING")

    /**
     * Scenario 2 peer fulfillment: checks if a teammate (e.g., an ASHA or ANM on a newly
     * formatted/replaced mobile) requested photos that this device holds locally, re-uploads
     * them temporarily E2EE-encrypted to Supabase Storage, and marks each request UPLOADED.
     */
    private fun fulfillPeerPhotoRequests(
        token: String,
        profile: StaffProfile,
        teamKey: ByteArray,
    ): Pair<Int, Boolean> {
        val pending = runCatching {
            client.fetchPendingPeerPhotoRequests(token, profile.teamId, profile.userId, MAX_RELAY_BATCH + 1)
        }.getOrElse { return 0 to false }
        if (pending.isEmpty()) return 0 to false

        var uploaded = 0
        val batch = pending.take(MAX_RELAY_BATCH)
        for (req in batch) {
            if (!photos.isValidName(req.photoName) || !photos.exists(req.photoName)) continue
            val ok = runCatching {
                uploadPhotoIfNeeded(
                    token = token,
                    teamId = profile.teamId,
                    areaUuid = req.areaUuid,
                    pwUuid = req.pwUuid,
                    photoName = req.photoName,
                    teamKey = teamKey,
                    forceUpload = true,
                )
            }.getOrDefault(false)
            if (ok) {
                runCatching { client.markPhotoRequestUploaded(token, req.id, profile.userId) }
                uploaded++
            }
        }
        return uploaded to (pending.size > MAX_RELAY_BATCH)
    }

    /**
     * Scenario 1 + Scenario 2 receiver backup:
     * 1. Downloads any peer-uploaded photos (newly synced PWs/visits OR peer-fulfilled restore
     *    requests) directly into this device's encrypted internal PhotoStore.
     * 2. Immediately deletes each temporary cloud copy from Supabase Storage once verified local
     *    (keeping server storage near 0 MB while both ANM & allotted ASHA retain local copies).
     * 3. For any photo missing locally AND absent on server (404), inserts a single PENDING
     *    request into photo_restore_requests so the peer phone relays it on its next sync.
     */
    private suspend fun syncAndBackupMissingPhotos(
        db: AppDatabase,
        token: String,
        profile: StaffProfile,
        teamKey: ByteArray,
    ): Triple<Int, Int, Boolean> {
        val dao = db.syncDao()
        val missingRefs = collectMissingLocalPhotoRefs(dao, profile)
        val myRequests = runCatching {
            client.fetchMyPhotoRequests(token, profile.teamId, profile.userId)
        }.getOrDefault(emptyList())

        // Clean up any request whose photo is already present locally.
        val activeRequestsByPhoto = HashMap<String, PhotoRestoreRequest>()
        for (req in myRequests) {
            if (photos.exists(req.photoName)) {
                if (req.status.equals("UPLOADED", ignoreCase = true) && session.state.value.autoCleanCloudPhotos) {
                    runCatching {
                        client.deleteCloudPhoto(token, "${profile.teamId}/${req.areaUuid}/${req.pwUuid}/${req.photoName}")
                    }
                }
                runCatching { client.deletePhotoRestoreRequest(token, req.id) }
            } else {
                activeRequestsByPhoto[req.photoName] = req
            }
        }

        if (missingRefs.isEmpty() && activeRequestsByPhoto.values.none { it.status.equals("UPLOADED", ignoreCase = true) }) {
            return Triple(0, 0, false)
        }

        val autoClean = session.state.value.autoCleanCloudPhotos
        var backedUp = 0
        var processed = 0
        val toRequest = JSONArray()
        val handledNames = HashSet<String>()

        fun downloadSaveAndClean(areaUuid: String, pwUuid: String, photoName: String, requestId: String?): Boolean {
            val objectPath = "${profile.teamId}/$areaUuid/$pwUuid/$photoName"
            val blob = runCatching { client.downloadEncryptedPhoto(token, objectPath) }.getOrNull() ?: return false
            val saved = runCatching {
                val plain = TeamE2eeCrypto.decryptBytes(blob, teamKey, aad = photoAad(profile.teamId, pwUuid, photoName))
                try {
                    photos.write(photoName, plain)
                } finally {
                    plain.fill(0)
                }
                photos.exists(photoName)
            }.getOrDefault(false)
            if (!saved) return false

            if (autoClean) {
                runCatching {
                    if (client.deleteCloudPhoto(token, objectPath)) {
                        session.markPhotoCloudCleared(photoName)
                    }
                }
            }
            if (requestId != null) {
                runCatching { client.deletePhotoRestoreRequest(token, requestId) }
            }
            return true
        }

        // Priority 1: Pull photos already fulfilled (status = UPLOADED) by our peer for this phone.
        for (req in activeRequestsByPhoto.values) {
            if (!req.status.equals("UPLOADED", ignoreCase = true)) continue
            if (processed >= MAX_RELAY_BATCH) break
            processed++
            handledNames.add(req.photoName)
            if (downloadSaveAndClean(req.areaUuid, req.pwUuid, req.photoName, req.id)) {
                backedUp++
            }
        }

        // Priority 2: Auto-backup newly synced photos (Scenario 1) or request missing ones from peer (Scenario 2).
        var remainingUnprocessed = 0
        for (ref in missingRefs) {
            if (ref.photoName in handledNames) continue
            val existingReq = activeRequestsByPhoto[ref.photoName]
            // Already waiting on peer to upload — skip redundant 404 network call to save battery!
            if (existingReq != null && existingReq.status.equals("PENDING", ignoreCase = true)) continue
            if (processed >= MAX_RELAY_BATCH) {
                remainingUnprocessed++
                continue
            }
            processed++
            handledNames.add(ref.photoName)
            if (downloadSaveAndClean(ref.areaUuid, ref.pwUuid, ref.photoName, existingReq?.id)) {
                backedUp++
            } else if (existingReq == null) {
                toRequest.put(
                    buildPhotoRequestJson(profile.teamId, ref.areaUuid, ref.pwUuid, ref.photoName, profile.userId),
                )
            }
        }

        val requested = toRequest.length()
        if (requested > 0) {
            runCatching { client.upsertPhotoRestoreRequests(token, toRequest) }
        }
        return Triple(backedUp, requested, remainingUnprocessed > 0)
    }

    private suspend fun collectMissingLocalPhotoRefs(
        dao: SyncDao,
        profile: StaffProfile,
    ): List<PhotoRef> {
        val areas = dao.allAreas().filter { !it.isDeleted }
        val allowedAreaById = HashMap<Long, String>()
        for (a in areas) {
            if (profile.role == StaffRole.ANM || a.recordUuid == profile.assignedAreaUuid) {
                allowedAreaById[a.id] = a.recordUuid
            }
        }
        if (allowedAreaById.isEmpty()) return emptyList()

        val women = dao.allWomen().filter { !it.isDeleted && it.areaId in allowedAreaById }
        if (women.isEmpty()) return emptyList()

        val womanById = women.associateBy { it.id }
        val pwIds = women.map { it.id }
        val ancList = pwIds.chunked(400).flatMap { dao.ancByPwIds(it) }.filter { !it.isDeleted }
        val pncList = pwIds.chunked(400).flatMap { dao.pncByPwIds(it) }.filter { !it.isDeleted }
        val deliveries = pwIds.chunked(400).flatMap { dao.deliveriesByPwIds(it) }.filter { !it.isDeleted }
        val deliveryById = deliveries.associateBy { it.id }
        val newborns = if (deliveries.isEmpty()) emptyList()
        else deliveries.map { it.id }.chunked(400).flatMap { dao.newbornsByDeliveryIds(it) }.filter { !it.isDeleted }
        val newbornById = newborns.associateBy { it.id }
        val hbncList = if (newborns.isEmpty()) emptyList()
        else newborns.map { it.id }.chunked(400).flatMap { dao.hbncByNewbornIds(it) }.filter { !it.isDeleted }

        val out = ArrayList<PhotoRef>()
        val seen = HashSet<String>()
        fun addIfMissing(woman: PregnantWomanEntity, photoName: String?) {
            if (photoName.isNullOrBlank() || !photos.isValidName(photoName)) return
            if (photoName in seen || photos.exists(photoName)) return
            val areaUuid = allowedAreaById[woman.areaId] ?: return
            seen.add(photoName)
            out.add(PhotoRef(areaUuid = areaUuid, pwUuid = woman.recordUuid, photoName = photoName))
        }

        for (w in women) {
            addIfMissing(w, w.profilePhotoPath)
            addIfMissing(w, w.aadhaarFrontPhotoPath)
            addIfMissing(w, w.aadhaarBackPhotoPath)
        }
        for (v in ancList) {
            val w = womanById[v.pwId] ?: continue
            addIfMissing(w, v.usgEncryptedPhotoPath)
            v.reportPhotoList().forEach { addIfMissing(w, it) }
        }
        for (v in pncList) {
            val w = womanById[v.pwId] ?: continue
            v.reportPhotoList().forEach { addIfMissing(w, it) }
        }
        for (v in hbncList) {
            val nb = newbornById[v.newbornId] ?: continue
            val del = deliveryById[nb.deliveryId] ?: continue
            val w = womanById[del.pwId] ?: continue
            v.reportPhotoList().forEach { addIfMissing(w, it) }
        }
        return out
    }

    companion object {
        private const val PAGE_SIZE = 200
        private const val MAX_RELAY_BATCH = 25

        /**
         * Deletes the temporary cloud photo copy ONLY when auto-clean is on, this phone was
         * NOT the original uploader (so the receiver gets it first), and the encrypted local
         * backup is verified present on internal storage.
         */
        fun shouldDeleteCloudAfterLocalBackup(
            autoCleanEnabled: Boolean,
            uploadedByThisDevice: Boolean,
            savedLocally: Boolean,
        ): Boolean = autoCleanEnabled && !uploadedByThisDevice && savedLocally
        private const val PROFILE_VERIFY_TTL_MS = 120_000L
        private const val MISSING_PHOTO_BACKOFF_MS = 30_000L
        private const val UNLOCK_SYNC_COOLDOWN_MS = 4 * 60_000L
        private const val STAFF_CACHE_TTL_MS = 30 * 60_000L
        private const val T_AREAS = "sync_areas"
        private const val T_WOMEN = "sync_pregnant_women"
        private const val T_ANC = "sync_anc_visits"
        private const val T_DELIVERIES = "sync_delivery_outcomes"
        private const val T_NEWBORNS = "sync_newborns"
        private const val T_PNC = "sync_pnc_visits"
        private const val T_HBNC = "sync_hbnc_visits"
        private val ALL_SYNC_TABLES = listOf(T_AREAS, T_WOMEN, T_ANC, T_DELIVERIES, T_NEWBORNS, T_PNC, T_HBNC)

        /**
         * Skips both older remote updates that lose to local pending edits and identical
         * already-synced rows (preventing redundant SQLCipher writes & Dashboard recomputations).
         */
        /**
         * Strict permission rule:
         * - ASHA can NEVER delete a registered pregnant mother (in Supabase, WhatsApp, or named Offline profiles).
         * - Only an ANM (or an unnamed solo Offline device) is permitted to delete a mother record.
         */
        fun canDeleteMother(session: SyncSessionState): Boolean = when (session.syncMode) {
            SyncMode.SUPABASE_SYNC -> session.isSupabaseActive && session.profile?.role == StaffRole.ANM
            SyncMode.WHATSAPP_SYNC -> session.waRole == StaffRole.ANM
            SyncMode.OFFLINE_ONLY -> !(session.waDisplayName.isNotBlank() && session.waRole == StaffRole.ASHA)
        }

        fun shouldApplyRemote(
            localSyncState: SyncState,
            localUpdatedAt: Long,
            localDeleted: Boolean,
            remoteUpdatedAt: Long,
            remoteDeleted: Boolean,
        ): Boolean {
            if (localSyncState == SyncState.PENDING_PUSH && localUpdatedAt > remoteUpdatedAt) return false
            if (localSyncState == SyncState.SYNCED && localUpdatedAt == remoteUpdatedAt && localDeleted == remoteDeleted) return false
            return true
        }

        private fun aadhaarAad(teamId: String, pwUuid: String): String = "$teamId:$pwUuid:aadhaar"
        private fun photoAad(teamId: String, pwUuid: String, photoName: String): String = "$teamId:$pwUuid:$photoName"
    }
}
