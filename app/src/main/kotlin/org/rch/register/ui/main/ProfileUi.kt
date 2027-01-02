package org.rch.register.ui.main

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.content.ContextCompat
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rch.register.R
import org.rch.register.data.backup.AutoBackupManager
import org.rch.register.data.db.AreaEntity
import org.rch.register.data.db.VisitPhotoPaths
import org.rch.register.data.sync.LoginMethod
import org.rch.register.data.sync.ProfileActivityStore
import org.rch.register.data.sync.StaffActiveDevice
import org.rch.register.data.sync.StaffRole
import org.rch.register.data.sync.SyncMode
import org.rch.register.di.AppContainer
import org.rch.register.domain.InputValidators
import org.rch.register.security.RECOVERY_QUESTION_RES
import org.rch.register.ui.cupertino.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ProfileCardShape = RoundedCornerShape(22.dp)
private val StatTileShape = RoundedCornerShape(16.dp)
private val ProfileDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
private val StatNumStyle = PinkType.title.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")

private data class ProfileDbStats(
    val totalWomen: Int = 0,
    val activeWomen: Int = 0,
    val deliveredOrClosed: Int = 0,
    val womenByActor: Int = 0,
    val totalAnc: Int = 0,
    val ancByActor: Int = 0,
    val totalDeliveries: Int = 0,
    val completedPnc: Int = 0,
    val completedHbnc: Int = 0,
    val reportPages: Int = 0,
    val earliestRegDate: LocalDate? = null,
)

private fun formatDeviceLastSeen(iso: String, nowMs: Long): String {
    if (iso.isBlank()) return ""
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    val elapsedMs = (nowMs - instant.toEpochMilli()).coerceAtLeast(0L)
    return if (elapsedMs < 60_000L) "Just now" else AutoBackupManager.formatTimeAgo(elapsedMs)
}

private fun formatDeviceDate(iso: String): String {
    if (iso.isBlank()) return ""
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    return instant.atZone(ZoneId.systemDefault()).toLocalDate().format(ProfileDateFmt)
}

private fun copySecretToClipboard(context: Context, label: String, text: String, sensitive: Boolean) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText(label, text)
    if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cm.setPrimaryClip(clip)
}

/**
 * Circular ANM / ASHA profile avatar used in both the Dashboard Sidebar and Profile page.
 * Shows the encrypted compact avatar if set, or falls back to a clean accent icon badge.
 */
@Composable
fun StaffAvatar(
    container: AppContainer,
    avatarPath: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    showCameraBadge: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = Pink.colors
    val bitmap by produceState(
        initialValue = avatarPath?.let(container.repository::cachedThumbnail),
        key1 = avatarPath,
    ) {
        if (value == null && avatarPath != null) {
            value = runCatching { container.repository.loadThumbnail(avatarPath) }.getOrNull()
        }
    }
    val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }
    val clickMod = if (onClick != null) {
        Modifier.pressScaleClickable(shape = CircleShape, pressedScale = 0.94f, onClick = onClick)
    } else Modifier

    Box(modifier.size(size)) {
        Box(
            Modifier.fillMaxSize()
                .then(clickMod)
                .clip(CircleShape)
                .background(colors.accentSoft)
                .border(0.75.dp, colors.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                PinkIcon(R.drawable.ic_mother, null, tint = colors.accentDeep, size = size * 0.52f)
            }
        }
        if (showCameraBadge) {
            val badgeSize = (size * 0.36f).coerceIn(20.dp, 26.dp)
            Box(
                Modifier.align(Alignment.BottomEnd)
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .border(1.5.dp, colors.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                PinkIcon(R.drawable.ic_camera, null, tint = colors.onAccent, size = badgeSize * 0.56f)
            }
        }
    }
}

/** Dedicated ANM / ASHA / Offline Profile page showing registration date, login method, active days, lifetime stats & recovery controls. */
@Composable
fun ProfileScreen(
    container: AppContainer,
    areas: List<AreaEntity>,
    modifier: Modifier,
) {
    val c = Pink.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val syncSession by container.syncSession.state.collectAsStateWithLifecycle()
    val pinState by container.pin.state.collectAsStateWithLifecycle()
    val summaries by container.repository.summaries.collectAsStateWithLifecycle()
    val activityState by container.profileActivity.state.collectAsStateWithLifecycle()

    val signedProfile = if (syncSession.isSupabaseActive) syncSession.profile else null
    val isSupabase = signedProfile != null
    val isWhatsApp = syncSession.isWhatsAppMode
    val profileKey = remember(syncSession.syncMode, signedProfile?.userId) {
        container.profileActivity.profileKeyFor(syncSession)
    }
    val actorName = remember(syncSession.syncMode, signedProfile?.fullName, signedProfile?.role, syncSession.waDisplayName, syncSession.waRole) {
        container.syncSession.actorDisplayName()
    }

    var stats by remember { mutableStateOf(ProfileDbStats()) }
    var loadingStats by remember { mutableStateOf(true) }
    var activeDevices by remember { mutableStateOf<List<StaffActiveDevice>>(emptyList()) }
    var maxDevicesAllowed by remember { mutableIntStateOf(InputValidators.MAX_DEVICES_PER_ACCOUNT) }
    var loadingDevices by remember { mutableStateOf(false) }
    var devicesError by remember { mutableStateOf<String?>(null) }
    val currentDeviceId = remember(container) { container.syncSession.getOrCreateDeviceId() }
    var revealedPassphrase by remember { mutableStateOf<String?>(null) }
    var showPinGate by remember { mutableStateOf(false) }
    var showChangePassphrase by rememberSaveable { mutableStateOf(false) }
    var showRecoverySheet by rememberSaveable { mutableStateOf(false) }
    var showChangePassword by rememberSaveable { mutableStateOf(false) }
    var showEditIdentity by rememberSaveable { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var statusErr by remember { mutableStateOf(false) }
    var showAvatarOptions by remember { mutableStateOf(false) }
    var showAvatarCamera by remember { mutableStateOf(false) }
    var showAvatarViewer by remember { mutableStateOf(false) }
    var avatarBusy by remember { mutableStateOf(false) }

    val avatarSavedMsg = stringResource(R.string.prof_avatar_saved)
    val avatarRemovedMsg = stringResource(R.string.prof_avatar_removed)
    val avatarFailedMsg = stringResource(R.string.prof_avatar_failed)

    val askCameraPermission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) showAvatarCamera = true
        else {
            statusErr = true
            statusMsg = avatarFailedMsg
        }
    }

    val pickAvatarGallery = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            avatarBusy = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        container.profileActivity.importCompactAvatar(context, container.photos, uri, profileKey)
                    }
                }
                avatarBusy = false
                if (res.isSuccess) {
                    statusErr = false
                    statusMsg = avatarSavedMsg
                } else {
                    statusErr = true
                    statusMsg = avatarFailedMsg
                }
            }
        }
    }

    fun launchAvatarCamera() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) showAvatarCamera = true else askCameraPermission.launch(Manifest.permission.CAMERA)
    }

    fun launchAvatarGallery() {
        pickAvatarGallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }

    // Always clear any revealed passphrase when leaving the Profile screen.
    DisposableEffect(Unit) {
        onDispose { revealedPassphrase = null }
    }

    // Select active profile key, record today as active, refresh Supabase metadata, and load lifetime DB stats.
    LaunchedEffect(profileKey, actorName) {
        loadingStats = true
        val loaded = withContext(Dispatchers.IO) {
            val defaultMethod = when (syncSession.syncMode) {
                SyncMode.SUPABASE_SYNC -> LoginMethod.EMAIL_PASSWORD
                SyncMode.WHATSAPP_SYNC -> LoginMethod.WHATSAPP_SYNC
                SyncMode.OFFLINE_ONLY -> LoginMethod.OFFLINE_ONLY
            }
            container.profileActivity.selectProfile(profileKey)
            container.profileActivity.recordActiveToday(profileKey, defaultMethod)
            val dao = container.database.syncDao()
            val ancReports = dao.ancReportPhotoStrings().sumOf { VisitPhotoPaths.count(it) }
            val pncReports = dao.pncReportPhotoStrings().sumOf { VisitPhotoPaths.count(it) }
            val hbncReports = dao.hbncReportPhotoStrings().sumOf { VisitPhotoPaths.count(it) }
            ProfileDbStats(
                totalWomen = dao.countAllWomen(),
                activeWomen = dao.countActiveWomen(),
                deliveredOrClosed = dao.countDeliveredOrClosedWomen(),
                womenByActor = if (actorName.isNotBlank()) dao.countWomenByActor(actorName) else 0,
                totalAnc = dao.countAllAncVisits(),
                ancByActor = if (actorName.isNotBlank()) dao.countAncByActor(actorName) else 0,
                totalDeliveries = dao.countAllDeliveries(),
                completedPnc = dao.countCompletedPnc(),
                completedHbnc = dao.countCompletedHbnc(),
                reportPages = ancReports + pncReports + hbncReports,
                earliestRegDate = dao.earliestRegistrationDate(),
            )
        }
        stats = loaded
        loadingStats = false
        if (isSupabase) {
            container.syncManager.refreshProfileMetadata()
            loadingDevices = true
            devicesError = null
            val devRes = container.syncManager.listMyActiveDevices()
            loadingDevices = false
            devRes.onSuccess { res ->
                activeDevices = res.devices
                maxDevicesAllowed = res.maxDevices
            }.onFailure { err ->
                devicesError = err.message
            }
        } else {
            activeDevices = emptyList()
            devicesError = null
        }
    }

    val highRiskCount = remember(summaries) { summaries.count { it.highRisk } }
    val areaByUuid = remember(areas) { areas.associateBy { it.recordUuid } }

    val displayNameText = when {
        signedProfile != null -> signedProfile.fullName.ifBlank { signedProfile.email }
        syncSession.waDisplayName.isNotBlank() -> syncSession.waDisplayName
        else -> stringResource(R.string.app_short_name)
    }
    val rolePillText = when {
        signedProfile != null -> signedProfile.role.name
        isWhatsApp || syncSession.waDisplayName.isNotBlank() -> syncSession.waRole.name
        else -> stringResource(R.string.prof_role_offline)
    }
    val statusPillText = when {
        isSupabase -> stringResource(R.string.prof_status_active)
        isWhatsApp -> stringResource(R.string.prof_status_whatsapp)
        else -> stringResource(R.string.prof_status_offline)
    }
    val statusPillTone = when {
        isSupabase -> c.noRisk
        isWhatsApp -> c.hbnc
        else -> Tone(c.accentDeep, c.accentSoft)
    }
    val subCentreLine = when {
        signedProfile != null -> {
            val areaPart = if (signedProfile.role == StaffRole.ANM) {
                stringResource(R.string.prof_all_areas_count, areas.size)
            } else {
                signedProfile.assignedAreaUuid?.let { uuid ->
                    areaByUuid[uuid]?.name?.let(::displayName) ?: uuid.take(8)
                } ?: stringResource(R.string.prof_area_unassigned)
            }
            "${signedProfile.teamName.ifBlank { "Sub-Centre" }} · $areaPart"
        }
        else -> stringResource(R.string.prof_all_areas_count, areas.size)
    }

    // Resolve earliest registration timestamp (Supabase created_at or local setup or earliest mother registered)
    val effectiveRegMs = remember(activityState.registeredAtMs, stats.earliestRegDate, isSupabase) {
        val stored = activityState.registeredAtMs
        val earliestDbMs = if (!isSupabase) {
            stats.earliestRegDate?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L
        } else 0L
        when {
            stored > 0L && earliestDbMs > 0L -> minOf(stored, earliestDbMs)
            stored > 0L -> stored
            earliestDbMs > 0L -> earliestDbMs
            else -> System.currentTimeMillis()
        }
    }
    val registeredDateStr = remember(effectiveRegMs) {
        Instant.ofEpochMilli(effectiveRegMs).atZone(ZoneId.systemDefault()).toLocalDate().format(ProfileDateFmt)
    }
    val daysSinceReg = remember(effectiveRegMs) {
        ProfileActivityStore.inclusiveDaysSince(effectiveRegMs)
    }
    val loginMethodLabel = stringResource(
        when {
            isSupabase -> when (activityState.loginMethod) {
                LoginMethod.NEW_ANM_SUBCENTRE -> R.string.prof_method_new_anm
                LoginMethod.INVITE_CODE -> R.string.prof_method_invite
                else -> R.string.prof_method_email
            }
            isWhatsApp -> R.string.prof_method_whatsapp
            else -> R.string.prof_method_offline
        },
    )
    val lastActiveSub = remember(activityState.lastActiveDay) {
        val today = LocalDate.now().toString()
        if (activityState.lastActiveDay.isBlank() || activityState.lastActiveDay == today) null
        else runCatching { LocalDate.parse(activityState.lastActiveDay).format(ProfileDateFmt) }.getOrNull()
    }
    val nowMs = remember(syncSession.lastSyncedAt, syncSession.waLastExportAt, syncSession.waLastImportAt) {
        System.currentTimeMillis()
    }

    val keyIdText = when {
        isSupabase -> syncSession.teamKeyFingerprint.ifBlank { "—" }
        isWhatsApp -> syncSession.waKeyFingerprint.ifBlank { "—" }
        else -> ""
    }
    val hasCachedPassphrase = when {
        isSupabase -> activityState.hasSavedTeamPassphrase
        isWhatsApp -> activityState.hasSavedWaPassphrase
        else -> false
    }

    val passphraseCopiedMsg = stringResource(R.string.prof_passphrase_copied)
    val passphraseSavedFmt = stringResource(R.string.sync_passphrase_saved)
    val waPassSavedFmt = stringResource(R.string.wa_passphrase_saved)
    val profileSavedMsg = stringResource(R.string.wa_profile_saved)
    val recoverySavedMsg = stringResource(R.string.prof_recovery_saved)
    val passwordUpdatedMsg = stringResource(R.string.prof_change_pw_saved)

    fun doRevealPassphrase() {
        scope.launch {
            val plain = withContext(Dispatchers.IO) {
                when {
                    signedProfile != null -> container.profileActivity.revealTeamPassphrase(signedProfile.userId)
                    isWhatsApp -> container.profileActivity.revealWhatsAppPassphrase()
                    else -> null
                }
            }
            revealedPassphrase = plain
        }
    }

    FormColumn(modifier) {
        // 1. Hero Identity Card
        Column(
            Modifier.fillMaxWidth()
                .clip(ProfileCardShape)
                .background(c.surface)
                .then(if (c.isDark) Modifier.border(0.5.dp, c.hairline, ProfileCardShape) else Modifier)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val avatarPath = activityState.avatarPhotoPath
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                StaffAvatar(
                    container = container,
                    avatarPath = avatarPath,
                    size = 66.dp,
                    showCameraBadge = true,
                    onClick = {
                        if (!avatarBusy) {
                            if (avatarPath != null) showAvatarViewer = true
                            else showAvatarOptions = true
                        }
                    },
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PinkText(displayNameText, style = PinkType.title)
                    PinkText(subCentreLine, style = PinkType.footnote, color = c.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(rolePillText, Tone(c.accentDeep, c.accentSoft))
                        Pill(statusPillText, statusPillTone)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CupertinoButton(
                    text = stringResource(R.string.prof_avatar_camera_btn),
                    onClick = { launchAvatarCamera() },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.SOFT,
                    enabled = !avatarBusy,
                    icon = R.drawable.ic_camera,
                )
                CupertinoButton(
                    text = stringResource(R.string.prof_avatar_gallery_btn),
                    onClick = { launchAvatarGallery() },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.SOFT,
                    enabled = !avatarBusy,
                )
            }
            if (avatarBusy) {
                Box(Modifier.fillMaxWidth(), Alignment.Center) { CupertinoSpinner(size = 20.dp) }
            }
            if (!isSupabase) {
                CupertinoButton(
                    text = stringResource(R.string.prof_edit_identity_btn),
                    onClick = { showEditIdentity = true },
                    modifier = Modifier.fillMaxWidth(),
                    kind = ButtonKind.SOFT,
                )
            }
        }

        statusMsg?.let { msg ->
            Box(
                Modifier.fillMaxWidth()
                    .clip(StatTileShape)
                    .background(if (statusErr) c.highRisk.fill else c.noRisk.fill)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                PinkText(
                    msg,
                    style = PinkType.footnote,
                    color = if (statusErr) c.highRisk.ink else c.noRisk.ink,
                )
            }
        }

        // 2. Account & Usage Timeline
        InsetGroupedSection(header = stringResource(R.string.prof_sec_account)) {
            row {
                GroupedRow(
                    title = stringResource(R.string.prof_registered_on),
                    value = registeredDateStr,
                    icon = R.drawable.ic_calendar,
                    iconTone = c.deliveryDue,
                    showChevron = false,
                )
            }
            row {
                GroupedRow(
                    title = stringResource(R.string.prof_login_method),
                    subtitle = loginMethodLabel,
                    icon = R.drawable.ic_sync,
                    iconTone = c.hbnc,
                    showChevron = false,
                )
            }
            if (signedProfile != null) {
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_login_id),
                        subtitle = signedProfile.email,
                        showChevron = false,
                    )
                }
            }
            row {
                GroupedRow(
                    title = stringResource(R.string.prof_days_since),
                    value = stringResource(R.string.prof_days_value, daysSinceReg),
                    showChevron = false,
                )
            }
            row {
                GroupedRow(
                    title = stringResource(R.string.prof_active_days),
                    subtitle = if (lastActiveSub == null) stringResource(R.string.prof_last_active_today)
                    else stringResource(R.string.prof_last_active_on, lastActiveSub),
                    value = stringResource(R.string.prof_active_days_val, activityState.activeDaysCount.coerceAtLeast(1)),
                    showChevron = false,
                )
            }
            if (keyIdText.isNotEmpty()) {
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_key_id),
                        value = keyIdText,
                        icon = R.drawable.ic_lock,
                        iconTone = c.pnc,
                        showChevron = false,
                    )
                }
            }
            if (isSupabase) {
                val lastSyncStr = if (syncSession.lastSyncedAt > 0L) {
                    AutoBackupManager.formatTimeAgo((nowMs - syncSession.lastSyncedAt).coerceAtLeast(0L))
                } else null
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_last_synced),
                        value = lastSyncStr ?: stringResource(R.string.prof_never),
                        showChevron = false,
                    )
                }
            } else if (isWhatsApp) {
                val lastWaMs = maxOf(syncSession.waLastExportAt, syncSession.waLastImportAt)
                val lastWaStr = if (lastWaMs > 0L) {
                    AutoBackupManager.formatTimeAgo((nowMs - lastWaMs).coerceAtLeast(0L))
                } else null
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_last_wa_sync),
                        value = lastWaStr ?: stringResource(R.string.prof_never),
                        showChevron = false,
                    )
                }
            }
        }

        // 2b. Active Signed-In Devices (up to 3 simultaneous devices per account)
        if (isSupabase) {
            val devNowMs = remember(activeDevices, loadingDevices) { System.currentTimeMillis() }
            val devCount = activeDevices.size
            val countPillTone = when {
                devCount >= maxDevicesAllowed -> c.ancMissed
                devCount >= 2 -> c.deliveryDue
                else -> c.noRisk
            }
            InsetGroupedSection(header = stringResource(R.string.prof_sec_devices)) {
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_devices_summary_title),
                        subtitle = stringResource(R.string.prof_devices_summary_sub, maxDevicesAllowed),
                        icon = R.drawable.ic_phone,
                        iconTone = countPillTone,
                        showChevron = false,
                        trailing = {
                            if (loadingDevices) {
                                CupertinoSpinner(size = 18.dp)
                            } else {
                                Pill(
                                    stringResource(R.string.prof_devices_count_pill, devCount, maxDevicesAllowed),
                                    countPillTone,
                                )
                            }
                        },
                    )
                }
                if (activeDevices.isNotEmpty()) {
                    activeDevices.forEach { dev ->
                        val isThisDevice = dev.deviceId == currentDeviceId
                        val lastSeen = formatDeviceLastSeen(dev.lastSeenAtIso, devNowMs)
                        val signedInDate = formatDeviceDate(dev.createdAtIso)
                        row(58.dp) {
                            val subText = buildList {
                                if (lastSeen.isNotBlank()) add(stringResource(R.string.prof_device_last_active, lastSeen))
                                if (signedInDate.isNotBlank()) add(stringResource(R.string.prof_device_signed_in, signedInDate))
                            }.joinToString(" · ").ifBlank { stringResource(R.string.prof_device_active_fallback) }
                            GroupedRow(
                                title = dev.deviceName,
                                subtitle = subText,
                                icon = R.drawable.ic_phone,
                                iconTone = if (isThisDevice) c.noRisk else c.deliveryDue,
                                showChevron = false,
                                trailing = {
                                    Pill(
                                        stringResource(
                                            if (isThisDevice) R.string.prof_device_this_pill else R.string.prof_device_other_pill,
                                        ),
                                        if (isThisDevice) c.noRisk else c.deliveryDue,
                                    )
                                },
                            )
                        }
                    }
                } else if (!loadingDevices) {
                    row {
                        PinkText(
                            devicesError ?: stringResource(R.string.prof_devices_empty_hint),
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            PinkType.footnote,
                            if (devicesError != null) c.highRisk.ink else c.textSecondary,
                        )
                    }
                }
                row {
                    Box(Modifier.padding(12.dp)) {
                        CupertinoButton(
                            text = stringResource(
                                if (loadingDevices) R.string.prof_devices_refreshing else R.string.prof_devices_refresh,
                            ),
                            onClick = {
                                scope.launch {
                                    loadingDevices = true
                                    devicesError = null
                                    val devRes = container.syncManager.listMyActiveDevices()
                                    loadingDevices = false
                                    devRes.onSuccess { res ->
                                        activeDevices = res.devices
                                        maxDevicesAllowed = res.maxDevices
                                    }.onFailure { err ->
                                        devicesError = err.message
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            kind = ButtonKind.SOFT,
                            enabled = !loadingDevices,
                            icon = R.drawable.ic_sync,
                        )
                    }
                }
            }
        }

        // 3. Register Statistics (Since Beginning)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PinkText(
                stringResource(R.string.prof_sec_stats).uppercase(),
                Modifier.padding(start = 16.dp),
                PinkType.caption,
                c.textSecondary,
            )
            if (loadingStats) {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
                    CupertinoSpinner(size = 24.dp)
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProfileStatTile(
                        label = stringResource(R.string.prof_kpi_total_mothers),
                        count = stats.totalWomen,
                        tone = Tone(c.accentDeep, c.accentSoft),
                        modifier = Modifier.weight(1f),
                    )
                    ProfileStatTile(
                        label = stringResource(R.string.prof_kpi_active_anc),
                        count = stats.activeWomen,
                        tone = c.ancDue,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProfileStatTile(
                        label = stringResource(R.string.prof_kpi_delivered),
                        count = stats.deliveredOrClosed,
                        tone = c.pnc,
                        modifier = Modifier.weight(1f),
                    )
                    ProfileStatTile(
                        label = stringResource(R.string.prof_kpi_high_risk),
                        count = highRiskCount,
                        tone = c.highRisk,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            InsetGroupedSection {
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_stat_mothers_total),
                        subtitle = if (actorName.isNotBlank() && stats.womenByActor > 0) {
                            stringResource(R.string.prof_stat_mothers_by_you, stats.womenByActor)
                        } else null,
                        value = "${stats.totalWomen}",
                        showChevron = false,
                    )
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_stat_anc),
                        subtitle = if (actorName.isNotBlank() && stats.ancByActor > 0) {
                            stringResource(R.string.prof_stat_anc_sub, stats.ancByActor)
                        } else null,
                        value = "${stats.totalAnc}",
                        showChevron = false,
                    )
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_stat_deliveries),
                        value = "${stats.totalDeliveries}",
                        showChevron = false,
                    )
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_stat_followups),
                        subtitle = stringResource(R.string.prof_stat_followups_sub, stats.completedPnc, stats.completedHbnc),
                        value = "${stats.completedPnc + stats.completedHbnc}",
                        showChevron = false,
                    )
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_stat_reports),
                        value = "${stats.reportPages}",
                        showChevron = false,
                    )
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.prof_stat_areas),
                        value = "${areas.size}",
                        showChevron = false,
                    )
                }
            }
        }

        // 4. Passwords, Passphrase & Recovery
        if (isSupabase || isWhatsApp) {
            InsetGroupedSection(header = stringResource(R.string.prof_sec_security)) {
                row {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            IconBadge(R.drawable.ic_lock, c.pnc, size = 32.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                PinkText(stringResource(R.string.prof_passphrase_title), style = PinkType.headline)
                                PinkText(
                                    text = when {
                                        revealedPassphrase != null -> revealedPassphrase.orEmpty()
                                        hasCachedPassphrase -> stringResource(R.string.prof_passphrase_hidden, keyIdText)
                                        else -> stringResource(R.string.prof_passphrase_not_cached)
                                    },
                                    style = if (revealedPassphrase != null) PinkType.body else PinkType.footnote,
                                    color = if (revealedPassphrase != null) c.accentDeep else c.textSecondary,
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (hasCachedPassphrase) {
                                CupertinoButton(
                                    text = stringResource(
                                        if (revealedPassphrase != null) R.string.prof_passphrase_hide else R.string.prof_passphrase_reveal,
                                    ),
                                    onClick = {
                                        if (revealedPassphrase != null) {
                                            revealedPassphrase = null
                                        } else if (pinState.enabled) {
                                            showPinGate = true
                                        } else {
                                            doRevealPassphrase()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    kind = ButtonKind.SOFT,
                                    icon = if (revealedPassphrase != null) R.drawable.ic_eye_off else R.drawable.ic_eye,
                                )
                                if (revealedPassphrase != null) {
                                    CupertinoButton(
                                        text = stringResource(R.string.prof_passphrase_copy),
                                        onClick = {
                                            revealedPassphrase?.let { secret ->
                                                copySecretToClipboard(context, "Maatrini Sync Passphrase", secret, sensitive = true)
                                                statusErr = false
                                                statusMsg = passphraseCopiedMsg
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        kind = ButtonKind.PRIMARY,
                                    )
                                }
                            }
                            CupertinoButton(
                                text = stringResource(R.string.prof_passphrase_update),
                                onClick = { showChangePassphrase = true },
                                modifier = Modifier.weight(1f),
                                kind = ButtonKind.SOFT,
                            )
                        }
                    }
                }
                if (isSupabase) {
                    row(58.dp) {
                        GroupedRow(
                            title = stringResource(R.string.prof_recovery_title),
                            subtitle = if (activityState.hasRecoveryQuestion && activityState.recoveryQuestion.isNotBlank()) {
                                activityState.recoveryQuestion
                            } else {
                                stringResource(R.string.prof_recovery_not_set)
                            },
                            icon = R.drawable.ic_guide,
                            iconTone = if (activityState.hasRecoveryQuestion) c.noRisk else c.ancMissed,
                            trailing = {
                                Pill(
                                    stringResource(
                                        if (activityState.hasRecoveryQuestion) R.string.prof_recovery_set_pill
                                        else R.string.prof_recovery_unset_pill,
                                    ),
                                    if (activityState.hasRecoveryQuestion) c.noRisk else c.ancMissed,
                                )
                            },
                            onClick = { showRecoverySheet = true },
                        )
                    }
                    row(58.dp) {
                        GroupedRow(
                            title = stringResource(R.string.prof_change_pw_title),
                            subtitle = stringResource(R.string.prof_change_pw_sub),
                            icon = R.drawable.ic_lock,
                            iconTone = c.deliveryDue,
                            onClick = { showChangePassword = true },
                        )
                    }
                }
            }
        }
    }

    if (showPinGate) {
        VerifyAppPinSheet(
            container = container,
            onDismiss = { showPinGate = false },
            onVerified = {
                showPinGate = false
                doRevealPassphrase()
            },
        )
    }

    if (showChangePassphrase) {
        if (isSupabase) {
            TeamPassphraseSheet(
                container = container,
                onDismiss = { showChangePassphrase = false },
                onSaved = { fp ->
                    showChangePassphrase = false
                    revealedPassphrase = null
                    statusErr = false
                    statusMsg = String.format(passphraseSavedFmt, fp)
                },
            )
        } else if (isWhatsApp) {
            WhatsAppPassphraseSheet(
                container = container,
                onDismiss = { showChangePassphrase = false },
                onSaved = { fp ->
                    showChangePassphrase = false
                    revealedPassphrase = null
                    statusErr = false
                    statusMsg = String.format(waPassSavedFmt, fp)
                },
            )
        }
    }

    if (showRecoverySheet && isSupabase) {
        SetAccountRecoverySheet(
            container = container,
            currentQuestion = activityState.recoveryQuestion,
            onDismiss = { showRecoverySheet = false },
            onSaved = {
                showRecoverySheet = false
                statusErr = false
                statusMsg = recoverySavedMsg
            },
        )
    }

    if (showChangePassword && isSupabase) {
        ChangeLoginPasswordSheet(
            container = container,
            onDismiss = { showChangePassword = false },
            onSaved = {
                showChangePassword = false
                statusErr = false
                statusMsg = passwordUpdatedMsg
            },
        )
    }

    if (showEditIdentity && !isSupabase) {
        WhatsAppProfileSheet(
            initialRole = syncSession.waRole,
            initialName = syncSession.waDisplayName,
            onDismiss = { showEditIdentity = false },
            onSave = { role, name ->
                container.syncSession.saveWhatsAppProfile(role, name)
                showEditIdentity = false
                statusErr = false
                statusMsg = profileSavedMsg
            },
        )
    }

    if (showAvatarOptions) {
        CupertinoSheet(
            visible = true,
            onDismiss = { showAvatarOptions = false },
            title = stringResource(R.string.prof_avatar_sheet_title),
        ) {
            PinkText(
                stringResource(R.string.prof_avatar_sheet_hint),
                style = PinkType.footnote,
                color = c.textSecondary,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    text = stringResource(R.string.prof_avatar_camera_btn),
                    onClick = {
                        showAvatarOptions = false
                        launchAvatarCamera()
                    },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.PRIMARY,
                    icon = R.drawable.ic_camera,
                )
                CupertinoButton(
                    text = stringResource(R.string.prof_avatar_gallery_btn),
                    onClick = {
                        showAvatarOptions = false
                        launchAvatarGallery()
                    },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.SOFT,
                )
            }
        }
    }

    if (showAvatarCamera) {
        CameraCapture(
            container = container,
            onClose = { showAvatarCamera = false },
            onPhoto = { tempFile ->
                showAvatarCamera = false
                avatarBusy = true
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        runCatching {
                            container.profileActivity.importCompactAvatar(container.photos, tempFile, profileKey)
                        }
                    }
                    avatarBusy = false
                    if (res.isSuccess) {
                        statusErr = false
                        statusMsg = avatarSavedMsg
                    } else {
                        statusErr = true
                        statusMsg = avatarFailedMsg
                    }
                }
            },
            onError = {
                showAvatarCamera = false
                statusErr = true
                statusMsg = avatarFailedMsg
            },
            showCameraFlip = true,
        )
    }

    val viewerAvatar = activityState.avatarPhotoPath
    if (showAvatarViewer && viewerAvatar != null) {
        PhotoViewer(
            container = container,
            name = viewerAvatar,
            onClose = { showAvatarViewer = false },
            onCamera = {
                showAvatarViewer = false
                launchAvatarCamera()
            },
            onPick = {
                showAvatarViewer = false
                launchAvatarGallery()
            },
            onDelete = {
                showAvatarViewer = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        container.profileActivity.removeAvatar(container.photos, profileKey)
                    }
                    statusErr = false
                    statusMsg = avatarRemovedMsg
                }
            },
        )
    }
}

@Composable
private fun ProfileStatTile(
    label: String,
    count: Int,
    tone: Tone,
    modifier: Modifier = Modifier,
) {
    val c = Pink.colors
    Column(
        modifier
            .clip(StatTileShape)
            .background(c.surface)
            .then(if (c.isDark) Modifier.border(0.5.dp, c.hairline, StatTileShape) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PinkText("$count", style = StatNumStyle, color = tone.ink)
        PinkText(label, style = PinkType.caption, color = c.textSecondary, maxLines = 1)
    }
}

@Composable
private fun VerifyAppPinSheet(
    container: AppContainer,
    onDismiss: () -> Unit,
    onVerified: () -> Unit,
) {
    val c = Pink.colors
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val wrongPinMsg = stringResource(R.string.prof_verify_pin_wrong)

    CupertinoSheet(
        visible = true,
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.prof_verify_pin_title),
    ) {
        PinkText(
            stringResource(R.string.prof_verify_pin_body),
            style = PinkType.footnote,
            color = c.textSecondary,
        )
        CupertinoTextField(
            value = pin,
            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { pin = it; err = null } },
            label = stringResource(R.string.prof_verify_pin_label),
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
            error = err,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(
                stringResource(R.string.action_cancel),
                onDismiss,
                Modifier.weight(1f),
                ButtonKind.SOFT,
                enabled = !busy,
            )
            CupertinoButton(
                stringResource(R.string.prof_verify_btn),
                {
                    busy = true
                    err = null
                    val entered = pin
                    scope.launch {
                        val ok = withContext(Dispatchers.Default) { container.pin.verify(entered) }
                        busy = false
                        if (ok) {
                            pin = ""
                            onVerified()
                        } else {
                            pin = ""
                            err = wrongPinMsg
                        }
                    }
                },
                Modifier.weight(1f),
                ButtonKind.PRIMARY,
                enabled = !busy && pin.length >= 4,
            )
        }
    }
}

@Composable
private fun SetAccountRecoverySheet(
    container: AppContainer,
    currentQuestion: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val c = Pink.colors
    val scope = rememberCoroutineScope()
    val allQuestions = RECOVERY_QUESTION_RES.map { stringResource(it) }
    var qIdx by remember(currentQuestion) {
        mutableIntStateOf(allQuestions.indexOfFirst { it == currentQuestion }.takeIf { it >= 0 } ?: 0)
    }
    var pickingQ by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val selectedQuestion = allQuestions.getOrElse(qIdx) { allQuestions.first() }

    CupertinoSheet(
        visible = true,
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.prof_recovery_sheet_title),
    ) {
        PinkText(
            stringResource(R.string.prof_recovery_sheet_hint),
            style = PinkType.footnote,
            color = c.textSecondary,
        )
        InsetGroupedSection {
            row {
                GroupedRow(
                    title = stringResource(R.string.pin_recovery_pick_question),
                    subtitle = selectedQuestion,
                    onClick = { if (!busy) pickingQ = true },
                )
            }
        }
        CupertinoTextField(
            value = answer,
            onValueChange = { answer = it; error = null },
            label = stringResource(R.string.pin_recovery_answer_label),
            placeholder = stringResource(R.string.pin_recovery_answer_placeholder),
            enabled = !busy,
        )
        error?.let { PinkText(it, style = PinkType.footnote, color = c.highRisk.ink) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(
                stringResource(R.string.action_cancel),
                onDismiss,
                Modifier.weight(1f),
                ButtonKind.SOFT,
                enabled = !busy,
            )
            CupertinoButton(
                stringResource(R.string.action_save),
                {
                    busy = true
                    error = null
                    scope.launch {
                        val res = container.syncManager.saveAccountRecovery(selectedQuestion, answer.trim())
                        busy = false
                        if (res.isSuccess) {
                            answer = ""
                            onSaved()
                        } else {
                            error = res.exceptionOrNull()?.message ?: "Could not save recovery question."
                        }
                    }
                },
                Modifier.weight(1f),
                ButtonKind.PRIMARY,
                enabled = !busy && answer.trim().length >= 2,
            )
        }
    }

    if (pickingQ) {
        CupertinoSheet(
            visible = true,
            onDismiss = { pickingQ = false },
            title = stringResource(R.string.pin_recovery_pick_question),
        ) {
            Column(
                Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InsetGroupedSection {
                    allQuestions.forEachIndexed { idx, qText ->
                        row {
                            GroupedRow(
                                title = qText,
                                showChevron = false,
                                trailing = if (idx == qIdx) {
                                    { PinkIcon(R.drawable.ic_check, null, tint = c.accentDeep, size = 18.dp) }
                                } else null,
                                onClick = { qIdx = idx; pickingQ = false },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangeLoginPasswordSheet(
    container: AppContainer,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val c = Pink.colors
    val scope = rememberCoroutineScope()
    var pw1 by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val mismatchMsg = stringResource(R.string.prof_change_pw_mismatch)
    val lengthErrMsg = stringResource(R.string.prof_change_pw_length_err)

    CupertinoSheet(
        visible = true,
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.prof_change_pw_title),
    ) {
        CupertinoTextField(
            value = pw1,
            onValueChange = { if (it.length <= InputValidators.PASSWORD_MAX_LENGTH) { pw1 = it; error = null } },
            label = stringResource(R.string.prof_change_pw_new),
            enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
        )
        CupertinoTextField(
            value = pw2,
            onValueChange = { if (it.length <= InputValidators.PASSWORD_MAX_LENGTH) { pw2 = it; error = null } },
            label = stringResource(R.string.prof_change_pw_confirm),
            enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
        )
        error?.let { PinkText(it, style = PinkType.footnote, color = c.highRisk.ink) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(
                stringResource(R.string.action_cancel),
                onDismiss,
                Modifier.weight(1f),
                ButtonKind.SOFT,
                enabled = !busy,
            )
            CupertinoButton(
                stringResource(R.string.action_save),
                {
                    if (!InputValidators.isValidPasswordLength(pw1)) {
                        error = lengthErrMsg
                        return@CupertinoButton
                    }
                    if (pw1 != pw2) {
                        error = mismatchMsg
                        return@CupertinoButton
                    }
                    busy = true
                    error = null
                    scope.launch {
                        val res = container.syncManager.changeLoginPassword(pw1)
                        busy = false
                        if (res.isSuccess) {
                            pw1 = ""
                            pw2 = ""
                            onSaved()
                        } else {
                            error = res.exceptionOrNull()?.message ?: "Could not update password."
                        }
                    }
                },
                Modifier.weight(1f),
                ButtonKind.PRIMARY,
                enabled = !busy && InputValidators.isValidPasswordLength(pw1) && pw2.isNotEmpty(),
            )
        }
    }
}

/**
 * Recovery sheet launched from the Sign-In dialog ("Forgot password or passphrase?").
 * Supports self-service password reset via Recovery Question (Option B SQL) or reset email,
 * plus clear retrieval steps for forgotten client-side E2EE sync passphrases.
 */
@Composable
fun AccountRecoverySheet(
    container: AppContainer,
    initialEmail: String,
    onDismiss: () -> Unit,
    onPasswordResetSuccess: (String) -> Unit,
) {
    val c = Pink.colors
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 = Password, 1 = Passphrase
    var email by rememberSaveable { mutableStateOf(initialEmail.trim()) }
    var checked by remember { mutableStateOf(false) }
    var questionFound by remember { mutableStateOf(false) }
    var questionText by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var newPwAgain by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    val tPw = stringResource(R.string.rec_tab_password)
    val tPass = stringResource(R.string.rec_tab_passphrase)
    val tabs = remember(tPw, tPass) { listOf(tPw, tPass) }
    val mismatchMsg = stringResource(R.string.prof_change_pw_mismatch)
    val emailSentMsg = stringResource(R.string.rec_email_sent)

    CupertinoSheet(
        visible = true,
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.rec_sheet_title),
    ) {
        Column(
            Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CupertinoSegmentedControl(
                options = tabs,
                selected = tab,
                onSelect = { if (!busy) { tab = it; error = null; infoMsg = null } },
            )
            if (tab == 0) {
                PinkText(
                    stringResource(R.string.rec_pw_hint),
                    style = PinkType.footnote,
                    color = c.textSecondary,
                )
                CupertinoTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        checked = false
                        questionFound = false
                        error = null
                        infoMsg = null
                    },
                    label = stringResource(R.string.sync_email_label),
                    placeholder = stringResource(R.string.sync_email_placeholder),
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                if (!checked || !questionFound) {
                    CupertinoButton(
                        text = stringResource(R.string.rec_check_btn),
                        onClick = {
                            busy = true
                            error = null
                            infoMsg = null
                            val em = email.trim()
                            scope.launch {
                                val res = container.syncManager.lookupRecoveryQuestion(em)
                                busy = false
                                if (res.isSuccess) {
                                    val lookup = res.getOrThrow()
                                    checked = true
                                    questionFound = lookup.found
                                    questionText = lookup.question
                                    if (lookup.found && lookup.lockedSeconds > 0) {
                                        val mins = ((lookup.lockedSeconds + 59) / 60).coerceAtLeast(1)
                                        error = "Too many wrong answers. Try again in $mins minute(s)."
                                    }
                                } else {
                                    error = res.exceptionOrNull()?.message ?: "Could not check recovery question."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        kind = ButtonKind.PRIMARY,
                        enabled = !busy && email.contains("@"),
                    )
                }
                if (checked && questionFound) {
                    InsetGroupedSection {
                        row {
                            GroupedRow(
                                title = stringResource(R.string.rec_question_label),
                                subtitle = questionText,
                                showChevron = false,
                            )
                        }
                    }
                    CupertinoTextField(
                        value = answer,
                        onValueChange = { answer = it; error = null },
                        label = stringResource(R.string.rec_answer_label),
                        placeholder = stringResource(R.string.pin_recovery_answer_placeholder),
                        enabled = !busy,
                    )
                    CupertinoTextField(
                        value = newPw,
                        onValueChange = { if (it.length <= InputValidators.PASSWORD_MAX_LENGTH) { newPw = it; error = null } },
                        label = stringResource(R.string.prof_change_pw_new),
                        enabled = !busy,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    CupertinoTextField(
                        value = newPwAgain,
                        onValueChange = { if (it.length <= InputValidators.PASSWORD_MAX_LENGTH) { newPwAgain = it; error = null } },
                        label = stringResource(R.string.prof_change_pw_confirm),
                        enabled = !busy,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    val recLenErr = stringResource(R.string.prof_change_pw_length_err)
                    CupertinoButton(
                        text = stringResource(R.string.rec_reset_btn),
                        onClick = {
                            if (!InputValidators.isValidPasswordLength(newPw)) {
                                error = recLenErr
                                return@CupertinoButton
                            }
                            if (newPw != newPwAgain) {
                                error = mismatchMsg
                                return@CupertinoButton
                            }
                            busy = true
                            error = null
                            val em = email.trim()
                            scope.launch {
                                val res = container.syncManager.resetPasswordWithRecovery(em, answer.trim(), newPw)
                                busy = false
                                if (res.isSuccess) {
                                    answer = ""
                                    newPw = ""
                                    newPwAgain = ""
                                    onPasswordResetSuccess(em)
                                } else {
                                    error = res.exceptionOrNull()?.message ?: "Could not reset password."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        kind = ButtonKind.PRIMARY,
                        enabled = !busy && answer.trim().length >= 2 && InputValidators.isValidPasswordLength(newPw) && newPwAgain.isNotEmpty(),
                    )
                } else if (checked && !questionFound) {
                    val isLocal = ProfileActivityStore.isLocalOnlyLoginId(email)
                    PinkText(
                        stringResource(if (isLocal) R.string.rec_not_found_local else R.string.rec_not_found_email),
                        style = PinkType.footnote,
                        color = c.textSecondary,
                    )
                    if (!isLocal) {
                        CupertinoButton(
                            text = stringResource(R.string.rec_send_email_btn),
                            onClick = {
                                busy = true
                                error = null
                                infoMsg = null
                                scope.launch {
                                    val res = container.syncManager.sendPasswordResetEmail(email.trim())
                                    busy = false
                                    if (res.isSuccess) infoMsg = emailSentMsg
                                    else error = res.exceptionOrNull()?.message ?: "Could not send reset email."
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            kind = ButtonKind.SOFT,
                            enabled = !busy,
                        )
                    }
                }
            } else {
                PinkText(
                    stringResource(R.string.rec_passphrase_title),
                    style = PinkType.headline,
                )
                PinkText(
                    stringResource(R.string.rec_passphrase_body),
                    style = PinkType.footnote,
                    color = c.textSecondary,
                )
            }

            if (busy) {
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), Alignment.Center) {
                    CupertinoSpinner(size = 24.dp)
                }
            }
            error?.let { PinkText(it, style = PinkType.footnote, color = c.highRisk.ink) }
            infoMsg?.let { PinkText(it, style = PinkType.footnote, color = c.noRisk.ink) }
            CupertinoButton(
                stringResource(R.string.ob_close),
                onDismiss,
                Modifier.fillMaxWidth(),
                ButtonKind.SOFT,
                enabled = !busy,
            )
        }
    }
}
