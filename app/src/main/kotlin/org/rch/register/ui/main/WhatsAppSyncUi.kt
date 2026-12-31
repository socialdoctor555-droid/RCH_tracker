package org.rch.register.ui.main

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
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
import androidx.compose.ui.platform.LocalContext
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
import org.rch.register.data.sync.StaffRole
import org.rch.register.data.sync.SyncMode
import org.rch.register.data.sync.SyncSessionState
import org.rch.register.data.sync.WhatsAppExportMode
import org.rch.register.data.sync.WhatsAppExportResult
import org.rch.register.data.sync.WhatsAppInspectResult
import org.rch.register.data.sync.WhatsAppSyncManager
import org.rch.register.di.AppContainer
import org.rch.register.ui.cupertino.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WaBannerShape = RoundedCornerShape(18.dp)
private val WaCaptionTnum = PinkType.caption.copy(fontFeatureSettings = "tnum")
private val WaChipTextStyle = PinkType.caption.copy(fontWeight = FontWeight.SemiBold)
private val WaPreviewTimeFmt = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.getDefault())

@Composable
fun syncModeDisplayName(mode: SyncMode): String = when (mode) {
    SyncMode.OFFLINE_ONLY -> stringResource(R.string.sync_mode_offline)
    SyncMode.WHATSAPP_SYNC -> stringResource(R.string.sync_mode_whatsapp)
    SyncMode.SUPABASE_SYNC -> stringResource(R.string.sync_mode_supabase)
}

/**
 * Top Settings card allowing the user to switch between the 3 mutually exclusive modes:
 * Complete Offline | WhatsApp Sync (No Supabase) | Supabase Cloud Sync.
 */
@Composable
fun SyncModeSettingsSection(
    container: AppContainer,
    onMessage: (String, Boolean) -> Unit,
) {
    val session by container.syncSession.state.collectAsStateWithLifecycle()
    val c = Pink.colors
    var pendingMode by remember { mutableStateOf<SyncMode?>(null) }

    val modes = remember { listOf(SyncMode.OFFLINE_ONLY, SyncMode.WHATSAPP_SYNC, SyncMode.SUPABASE_SYNC) }
    val lblOffline = stringResource(R.string.sync_mode_offline)
    val lblWhatsApp = stringResource(R.string.sync_mode_whatsapp)
    val lblSupabase = stringResource(R.string.sync_mode_supabase)
    val modeLabels = remember(lblOffline, lblWhatsApp, lblSupabase) {
        listOf(lblOffline, lblWhatsApp, lblSupabase)
    }
    val switchedFmt = stringResource(R.string.sync_mode_switched_msg)

    val activeTitle = when (session.syncMode) {
        SyncMode.OFFLINE_ONLY -> stringResource(R.string.sync_mode_offline_title)
        SyncMode.WHATSAPP_SYNC -> stringResource(R.string.sync_mode_whatsapp_title)
        SyncMode.SUPABASE_SYNC -> stringResource(R.string.sync_mode_supabase_title)
    }
    val activeDesc = when (session.syncMode) {
        SyncMode.OFFLINE_ONLY -> stringResource(R.string.sync_mode_offline_desc)
        SyncMode.WHATSAPP_SYNC -> stringResource(R.string.sync_mode_whatsapp_desc)
        SyncMode.SUPABASE_SYNC -> stringResource(R.string.sync_mode_supabase_desc)
    }
    val activeIcon = when (session.syncMode) {
        SyncMode.OFFLINE_ONLY -> R.drawable.ic_lock
        SyncMode.WHATSAPP_SYNC -> R.drawable.ic_share
        SyncMode.SUPABASE_SYNC -> R.drawable.ic_sync
    }
    val activeTone = when (session.syncMode) {
        SyncMode.OFFLINE_ONLY -> Tone(c.accentDeep, c.accentSoft)
        SyncMode.WHATSAPP_SYNC -> c.noRisk
        SyncMode.SUPABASE_SYNC -> c.hbnc
    }

    fun applyMode(target: SyncMode) {
        container.switchSyncMode(target)
        if (target != SyncMode.WHATSAPP_SYNC) {
            container.whatsAppSync.cleanupExportCache()
        }
        val label = when (target) {
            SyncMode.OFFLINE_ONLY -> lblOffline
            SyncMode.WHATSAPP_SYNC -> lblWhatsApp
            SyncMode.SUPABASE_SYNC -> lblSupabase
        }
        onMessage(String.format(switchedFmt, label), false)
    }

    InsetGroupedSection(header = stringResource(R.string.sync_mode_header)) {
        row {
            Box(Modifier.padding(12.dp)) {
                CupertinoSegmentedControl(
                    options = modeLabels,
                    selected = modes.indexOf(session.syncMode).coerceAtLeast(0),
                    onSelect = { idx ->
                        val target = modes[idx]
                        if (target == session.syncMode) return@CupertinoSegmentedControl
                        if (session.syncMode == SyncMode.SUPABASE_SYNC && session.isSignedIn) {
                            pendingMode = target
                        } else {
                            applyMode(target)
                        }
                    },
                )
            }
        }
        row(64.dp) {
            GroupedRow(
                title = activeTitle,
                subtitle = activeDesc,
                icon = activeIcon,
                iconTone = activeTone,
                showChevron = false,
            )
        }
    }

    pendingMode?.let { target ->
        val targetLabel = syncModeDisplayName(target)
        CupertinoSheet(
            visible = true,
            onDismiss = { pendingMode = null },
            title = stringResource(R.string.sync_mode_switch_title),
        ) {
            PinkText(
                stringResource(R.string.sync_mode_switch_from_supabase_body, targetLabel),
                style = PinkType.footnote,
                color = c.textSecondary,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    { pendingMode = null },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                )
                CupertinoButton(
                    stringResource(R.string.sync_mode_switch_confirm),
                    {
                        pendingMode = null
                        applyMode(target)
                    },
                    Modifier.weight(1f),
                    ButtonKind.PRIMARY,
                )
            }
        }
    }
}

/**
 * Compact Dashboard bar shown ONLY when SyncMode.WHATSAPP_SYNC is enabled.
 */
@Composable
fun WhatsAppSyncDashboardBar(
    sessionState: SyncSessionState,
    onSend: () -> Unit,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    if (!sessionState.isWhatsAppMode) return
    val c = Pink.colors
    val tone = c.noRisk
    val nowMs = remember(sessionState.waLastExportAt, sessionState.hasWaPassphrase) { System.currentTimeMillis() }

    val subtitle = when {
        !sessionState.hasWaPassphrase -> stringResource(R.string.wa_banner_setup_sub)
        sessionState.waLastExportAt > 0L -> stringResource(
            R.string.wa_banner_last_sub,
            sessionState.waKeyFingerprint.ifBlank { "—" },
            AutoBackupManager.formatTimeAgo((nowMs - sessionState.waLastExportAt).coerceAtLeast(0L)),
        )
        else -> stringResource(R.string.wa_banner_ready_sub, sessionState.waKeyFingerprint.ifBlank { "—" })
    }

    Row(
        Modifier.fillMaxWidth()
            .pressScaleClickable(pressedScale = 0.985f, shape = WaBannerShape, onClick = onOpenSettings)
            .background(c.surface)
            .border(
                width = 0.5.dp,
                color = if (c.isDark) c.hairline else tone.ink.copy(alpha = 0.25f),
                shape = WaBannerShape,
            )
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconBadge(R.drawable.ic_share, tone, size = 34.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PinkText(stringResource(R.string.wa_banner_title), style = PinkType.subhead, color = c.textPrimary)
            PinkText(subtitle, style = WaCaptionTnum, color = c.textSecondary, maxLines = 2)
        }
        if (!sessionState.hasWaPassphrase) {
            WaPillChip(
                label = stringResource(R.string.sync_banner_setup_btn),
                tone = Tone(c.accentDeep, c.accentSoft),
                onClick = onOpenSettings,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WaPillChip(
                    label = stringResource(R.string.wa_banner_send_btn),
                    tone = tone,
                    onClick = onSend,
                )
                WaPillChip(
                    label = stringResource(R.string.wa_banner_import_btn),
                    tone = Tone(c.accentDeep, c.accentSoft),
                    onClick = onImport,
                )
            }
        }
    }
}

@Composable
private fun WaPillChip(
    label: String,
    tone: Tone,
    onClick: () -> Unit,
) {
    val c = Pink.colors
    Box(
        Modifier.heightIn(min = 32.dp)
            .pressScaleClickable(onClickLabel = label, shape = CircleShape, onClick = onClick)
            .background(tone.fill)
            .then(
                if (c.isDark) Modifier.border(0.5.dp, tone.ink.copy(alpha = 0.35f), CircleShape)
                else Modifier,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        PinkText(label, style = WaChipTextStyle, color = tone.ink, maxLines = 1)
    }
}

/**
 * Settings section shown ONLY when SyncMode.WHATSAPP_SYNC is enabled.
 */
@Composable
fun WhatsAppSyncSettingsSection(
    container: AppContainer,
    areas: List<AreaEntity>,
    onOpenProfile: () -> Unit = {},
    onMessage: (String, Boolean) -> Unit,
) {
    val session by container.syncSession.state.collectAsStateWithLifecycle()
    if (!session.isWhatsAppMode) return
    val c = Pink.colors

    var showProfileSheet by rememberSaveable { mutableStateOf(false) }
    var showPassphraseSheet by rememberSaveable { mutableStateOf(false) }
    var showSendSheet by rememberSaveable { mutableStateOf(false) }
    var importUriStr by rememberSaveable { mutableStateOf<String?>(null) }
    var inlineMsg by remember { mutableStateOf<String?>(null) }
    var inlineErr by remember { mutableStateOf(false) }

    val pickFile = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            importUriStr = uri.toString()
        }
    }

    val profileNotSet = stringResource(R.string.wa_profile_not_set)
    val passphraseNotSet = stringResource(R.string.wa_passphrase_not_set)
    val passphraseSetFmt = stringResource(R.string.wa_passphrase_set_sub)
    val profileSavedText = stringResource(R.string.wa_profile_saved)
    val passphraseSavedFmt = stringResource(R.string.wa_passphrase_saved)

    val staffLabel = remember(session.waRole, session.waDisplayName) {
        if (session.waDisplayName.isBlank()) ""
        else "${session.waRole.name} · ${session.waDisplayName}"
    }
    val passphraseSub = remember(session.hasWaPassphrase, session.waKeyFingerprint, passphraseNotSet, passphraseSetFmt) {
        if (session.hasWaPassphrase) String.format(passphraseSetFmt, session.waKeyFingerprint.ifBlank { "—" })
        else passphraseNotSet
    }

    fun report(msg: String, isErr: Boolean) {
        inlineMsg = msg
        inlineErr = isErr
        onMessage(msg, isErr)
    }

    InsetGroupedSection(header = stringResource(R.string.wa_settings_header)) {
        row(58.dp) {
            GroupedRow(
                title = stringResource(R.string.wa_profile_title),
                subtitle = (if (staffLabel.isNotBlank()) staffLabel else profileNotSet) +
                    " · " + stringResource(R.string.prof_tap_open_sub),
                icon = R.drawable.ic_mother,
                iconTone = c.deliveryDue,
                onClick = onOpenProfile,
            )
        }
        row(58.dp) {
            GroupedRow(
                title = stringResource(R.string.wa_passphrase_title),
                subtitle = passphraseSub,
                icon = R.drawable.ic_lock,
                iconTone = if (session.hasWaPassphrase) c.noRisk else c.ancMissed,
                onClick = { showPassphraseSheet = true },
            )
        }
        row(58.dp) {
            GroupedRow(
                title = stringResource(R.string.wa_include_photos_title),
                subtitle = stringResource(R.string.wa_include_photos_sub),
                showChevron = false,
                trailing = {
                    CupertinoSwitch(
                        checked = session.waIncludePhotos,
                        onCheckedChange = { container.syncSession.setWhatsAppIncludePhotos(it) },
                    )
                },
            )
        }
        row {
            Box(Modifier.padding(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CupertinoButton(
                            text = stringResource(R.string.wa_send_btn),
                            onClick = {
                                if (!session.hasWaPassphrase) showPassphraseSheet = true
                                else showSendSheet = true
                            },
                            modifier = Modifier.weight(1f),
                            kind = ButtonKind.PRIMARY,
                            icon = R.drawable.ic_share,
                        )
                        CupertinoButton(
                            text = stringResource(R.string.wa_import_btn),
                            onClick = { pickFile.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f),
                            kind = ButtonKind.SOFT,
                        )
                    }
                    inlineMsg?.let { msg ->
                        PinkText(
                            msg,
                            style = PinkType.footnote,
                            color = if (inlineErr) c.highRisk.ink else c.noRisk.ink,
                        )
                    }
                }
            }
        }
    }

    if (showProfileSheet) {
        WhatsAppProfileSheet(
            initialRole = session.waRole,
            initialName = session.waDisplayName,
            onDismiss = { showProfileSheet = false },
            onSave = { role, name ->
                container.syncSession.saveWhatsAppProfile(role, name)
                showProfileSheet = false
                report(profileSavedText, false)
            },
        )
    }

    if (showPassphraseSheet) {
        WhatsAppPassphraseSheet(
            container = container,
            onDismiss = { showPassphraseSheet = false },
            onSaved = { fp ->
                showPassphraseSheet = false
                report(String.format(passphraseSavedFmt, fp), false)
            },
        )
    }

    if (showSendSheet) {
        WhatsAppSendSheet(
            container = container,
            areas = areas,
            preselectedAreaId = null,
            onDismiss = { showSendSheet = false },
            onResult = { msg, isErr -> report(msg, isErr) },
        )
    }

    importUriStr?.let { uriText ->
        WhatsAppImportSheet(
            container = container,
            uri = Uri.parse(uriText),
            onDismiss = { importUriStr = null },
            onResult = { msg, isErr ->
                importUriStr = null
                report(msg, isErr)
            },
        )
    }
}

@Composable
fun WhatsAppProfileSheet(
    initialRole: StaffRole,
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (StaffRole, String) -> Unit,
) {
    val c = Pink.colors
    var roleIdx by rememberSaveable { mutableIntStateOf(if (initialRole == StaffRole.ANM) 0 else 1) }
    var name by rememberSaveable { mutableStateOf(initialName) }
    val anmLabel = stringResource(R.string.wa_role_anm)
    val ashaLabel = stringResource(R.string.wa_role_asha)
    val roleOptions = remember(anmLabel, ashaLabel) { listOf(anmLabel, ashaLabel) }

    CupertinoSheet(
        visible = true,
        onDismiss = onDismiss,
        title = stringResource(R.string.wa_profile_sheet_title),
    ) {
        PinkText(
            stringResource(R.string.wa_profile_sheet_hint),
            style = PinkType.footnote,
            color = c.textSecondary,
        )
        CupertinoSegmentedControl(
            options = roleOptions,
            selected = roleIdx,
            onSelect = { roleIdx = it },
        )
        InsetGroupedSection {
            row {
                CupertinoTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.wa_name_label),
                    placeholder = stringResource(R.string.wa_name_placeholder),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(
                stringResource(R.string.action_cancel),
                onDismiss,
                Modifier.weight(1f),
                ButtonKind.SOFT,
            )
            CupertinoButton(
                stringResource(R.string.action_save),
                { onSave(if (roleIdx == 0) StaffRole.ANM else StaffRole.ASHA, name.trim()) },
                Modifier.weight(1f),
                ButtonKind.PRIMARY,
            )
        }
    }
}

@Composable
fun WhatsAppPassphraseSheet(
    container: AppContainer,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val c = Pink.colors
    val scope = rememberCoroutineScope()
    var pass1 by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    CupertinoSheet(
        visible = true,
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.wa_passphrase_sheet_title),
    ) {
        PinkText(
            stringResource(R.string.wa_passphrase_sheet_hint),
            style = PinkType.footnote,
            color = c.textSecondary,
        )
        InsetGroupedSection {
            row {
                CupertinoTextField(
                    value = pass1,
                    onValueChange = { pass1 = it; error = null },
                    label = stringResource(R.string.wa_passphrase_label),
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
            row {
                CupertinoTextField(
                    value = pass2,
                    onValueChange = { pass2 = it; error = null },
                    label = stringResource(R.string.wa_passphrase_again),
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
        }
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
                    if (pass1.length < 8) {
                        error = "Passphrase must be at least 8 characters."
                        return@CupertinoButton
                    }
                    if (pass1 != pass2) {
                        error = "Passphrases do not match."
                        return@CupertinoButton
                    }
                    busy = true
                    scope.launch {
                        val chars = pass1.toCharArray()
                        val res = runCatching {
                            withContext(Dispatchers.IO) {
                                val fp = container.syncSession.saveWhatsAppPassphrase(chars)
                                container.profileActivity.saveWhatsAppPassphrasePlain(chars)
                                fp
                            }
                        }
                        chars.fill('\u0000')
                        busy = false
                        res.onSuccess { fp ->
                            pass1 = ""
                            pass2 = ""
                            onSaved(fp)
                        }.onFailure { err ->
                            error = err.message ?: "Could not save passphrase."
                        }
                    }
                },
                Modifier.weight(1f),
                ButtonKind.PRIMARY,
                enabled = !busy && pass1.length >= 8 && pass1 == pass2,
            )
        }
    }
}

/**
 * Sheet to pick Area (or All areas), Delta vs Full snapshot, Include photos, encrypt .rchsync,
 * and open Android's share sheet (WhatsApp / Nearby Share).
 */
@Composable
fun WhatsAppSendSheet(
    container: AppContainer,
    areas: List<AreaEntity>,
    preselectedAreaId: Long?,
    onDismiss: () -> Unit,
    onResult: (String, Boolean) -> Unit,
) {
    val c = Pink.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by container.syncSession.state.collectAsStateWithLifecycle()

    var selectedAreaId by rememberSaveable(preselectedAreaId, areas.size) {
        mutableStateOf(
            when {
                preselectedAreaId != null && areas.any { it.id == preselectedAreaId } -> preselectedAreaId
                areas.size == 1 -> areas.first().id
                else -> -1L
            },
        )
    }
    var exportModeIdx by rememberSaveable { mutableIntStateOf(0) }
    var includePhotos by rememberSaveable { mutableStateOf(session.waIncludePhotos) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val deltaLabel = stringResource(R.string.wa_send_mode_delta)
    val fullLabel = stringResource(R.string.wa_send_mode_full)
    val modeOptions = remember(deltaLabel, fullLabel) { listOf(deltaLabel, fullLabel) }
    val allAreasLabel = stringResource(R.string.wa_send_all_areas, areas.size)
    val chooserTitle = stringResource(R.string.wa_send_chooser_title)
    val captionFmt = stringResource(R.string.wa_send_caption)
    val emptyDeltaMsg = stringResource(R.string.wa_send_empty)
    val doneFmt = stringResource(R.string.wa_send_done)
    val failFmt = stringResource(R.string.wa_send_failed)

    CupertinoSheet(
        visible = true,
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.wa_send_sheet_title),
    ) {
        if (areas.isEmpty()) {
            PinkText(stringResource(R.string.wa_send_no_areas), style = PinkType.footnote, color = c.textSecondary)
            CupertinoButton(stringResource(R.string.action_cancel), onDismiss, Modifier.fillMaxWidth(), ButtonKind.SOFT)
        } else {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CupertinoSegmentedControl(
                    options = modeOptions,
                    selected = exportModeIdx,
                    onSelect = { if (!busy) { exportModeIdx = it; error = null } },
                )
                PinkText(
                    stringResource(if (exportModeIdx == 0) R.string.wa_send_delta_hint else R.string.wa_send_full_hint),
                    style = PinkType.caption,
                    color = c.textSecondary,
                )

                InsetGroupedSection(header = stringResource(R.string.wa_send_scope_label)) {
                    if (areas.size > 1) {
                        row(48.dp) {
                            GroupedRow(
                                title = allAreasLabel,
                                showChevron = false,
                                trailing = {
                                    if (selectedAreaId == -1L) {
                                        PinkIcon(R.drawable.ic_check, null, tint = c.accentDeep, size = 18.dp)
                                    }
                                },
                                onClick = { if (!busy) { selectedAreaId = -1L; error = null } },
                            )
                        }
                    }
                    areas.forEach { area ->
                        row(48.dp) {
                            GroupedRow(
                                title = displayName(area.name),
                                icon = R.drawable.ic_location,
                                showChevron = false,
                                trailing = {
                                    if (selectedAreaId == area.id) {
                                        PinkIcon(R.drawable.ic_check, null, tint = c.accentDeep, size = 18.dp)
                                    }
                                },
                                onClick = { if (!busy) { selectedAreaId = area.id; error = null } },
                            )
                        }
                    }
                }

                InsetGroupedSection {
                    row(54.dp) {
                        GroupedRow(
                            title = stringResource(R.string.wa_include_photos_title),
                            subtitle = stringResource(R.string.wa_include_photos_sub),
                            showChevron = false,
                            trailing = {
                                CupertinoSwitch(
                                    checked = includePhotos,
                                    enabled = !busy,
                                    onCheckedChange = {
                                        includePhotos = it
                                        container.syncSession.setWhatsAppIncludePhotos(it)
                                    },
                                )
                            },
                        )
                    }
                }

                error?.let { PinkText(it, style = PinkType.footnote, color = c.highRisk.ink) }
            }

            if (busy) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CupertinoSpinner(size = 20.dp)
                    PinkText(stringResource(R.string.wa_send_working), style = PinkType.subhead, color = c.textSecondary)
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    onDismiss,
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                    enabled = !busy,
                )
                CupertinoButton(
                    stringResource(R.string.wa_send_generate_btn),
                    {
                        busy = true
                        error = null
                        val chosenArea = areas.firstOrNull { it.id == selectedAreaId }
                        val exportMode = if (exportModeIdx == 0) WhatsAppExportMode.DELTA else WhatsAppExportMode.FULL
                        scope.launch {
                            val res = container.whatsAppSync.exportToCache(chosenArea, exportMode, includePhotos)
                            busy = false
                            res.onSuccess { exp ->
                                launchWhatsAppShareChooser(context, exp, chooserTitle, captionFmt)
                                val sizeStr = WhatsAppSyncManager.formatFileSize(exp.fileSizeBytes)
                                onDismiss()
                                onResult(
                                    String.format(doneFmt, exp.womanCount, exp.visitCount, exp.photoCount, sizeStr),
                                    false,
                                )
                            }.onFailure { err ->
                                if (err is WhatsAppSyncManager.EmptyDeltaException) {
                                    error = emptyDeltaMsg
                                } else {
                                    error = String.format(failFmt, err.message ?: "Unknown error")
                                }
                            }
                        }
                    },
                    Modifier.weight(1.4f),
                    ButtonKind.PRIMARY,
                    enabled = !busy,
                    icon = R.drawable.ic_share,
                )
            }
        }
    }
}

private fun launchWhatsAppShareChooser(
    context: Context,
    exp: WhatsAppExportResult,
    chooserTitle: String,
    captionFmt: String,
) {
    val caption = String.format(captionFmt, exp.areaName, exp.womanCount, exp.visitCount, exp.photoCount)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/octet-stream"
        putExtra(Intent.EXTRA_STREAM, exp.contentUri)
        putExtra(Intent.EXTRA_TEXT, caption)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(chooser) }
}

/**
 * Verifies a selected or tapped .rchsync file, shows preview counts, and merges atomically.
 */
@Composable
fun WhatsAppImportSheet(
    container: AppContainer,
    uri: Uri,
    onDismiss: () -> Unit,
    onResult: (String, Boolean) -> Unit,
) {
    val c = Pink.colors
    val scope = rememberCoroutineScope()
    var inspectState by remember(uri) { mutableStateOf<WhatsAppInspectResult?>(null) }
    var overridePass by remember(uri) { mutableStateOf("") }
    var activeOverridePass by remember(uri) { mutableStateOf<String?>(null) }
    var busy by remember(uri) { mutableStateOf(true) }
    var merging by remember(uri) { mutableStateOf(false) }
    var errorMsg by remember(uri) { mutableStateOf<String?>(null) }

    val doneFmt = stringResource(R.string.wa_import_done)
    val chatTip = stringResource(R.string.wa_import_chat_tip)
    val failFmt = stringResource(R.string.wa_import_failed)
    val deltaLabel = stringResource(R.string.wa_send_mode_delta)
    val fullLabel = stringResource(R.string.wa_send_mode_full)

    LaunchedEffect(uri) {
        busy = true
        errorMsg = null
        inspectState = container.whatsAppSync.inspectSyncFile(uri)
        busy = false
    }

    CupertinoSheet(
        visible = true,
        onDismiss = { if (!busy && !merging) onDismiss() },
        title = stringResource(R.string.wa_import_sheet_title),
    ) {
        if (busy || merging) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CupertinoSpinner(size = 24.dp)
                PinkText(
                    stringResource(if (merging) R.string.wa_import_merging else R.string.wa_import_reading),
                    style = PinkType.subhead,
                    color = c.textSecondary,
                )
            }
        } else {
            when (val st = inspectState) {
                is WhatsAppInspectResult.Ready -> {
                    val p = st.preview
                    val timeStr = remember(p.createdAtEpochMs) {
                        WaPreviewTimeFmt.format(Instant.ofEpochMilli(p.createdAtEpochMs).atZone(ZoneId.systemDefault()))
                    }
                    val modeStr = if (p.mode == WhatsAppExportMode.DELTA) deltaLabel else fullLabel
                    val countsStr = stringResource(R.string.wa_import_counts_val, p.womanCount, p.visitCount, p.photoCount)

                    InsetGroupedSection {
                        row {
                            GroupedRow(
                                title = stringResource(R.string.wa_import_area_label),
                                value = displayName(p.areaName),
                                showChevron = false,
                            )
                        }
                        if (p.senderName.isNotBlank()) {
                            row {
                                GroupedRow(
                                    title = stringResource(R.string.wa_import_sender_label),
                                    value = p.senderName,
                                    showChevron = false,
                                )
                            }
                        }
                        row {
                            GroupedRow(
                                title = stringResource(R.string.wa_import_mode_label),
                                value = "$modeStr · $timeStr",
                                showChevron = false,
                            )
                        }
                        row {
                            GroupedRow(
                                title = stringResource(R.string.wa_import_counts_label),
                                value = countsStr,
                                showChevron = false,
                            )
                        }
                        row {
                            GroupedRow(
                                title = stringResource(R.string.wa_import_key_label),
                                value = p.keyId,
                                showChevron = false,
                            )
                        }
                    }

                    errorMsg?.let { PinkText(it, style = PinkType.footnote, color = c.highRisk.ink) }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CupertinoButton(
                            stringResource(R.string.action_cancel),
                            onDismiss,
                            Modifier.weight(1f),
                            ButtonKind.SOFT,
                        )
                        CupertinoButton(
                            stringResource(R.string.wa_import_merge_btn),
                            {
                                merging = true
                                errorMsg = null
                                scope.launch {
                                    val chars = activeOverridePass?.toCharArray()
                                    val res = container.whatsAppSync.importSyncFile(uri, chars)
                                    chars?.fill('\u0000')
                                    merging = false
                                    res.onSuccess { imp ->
                                        val summary = String.format(doneFmt, imp.added, imp.updated, imp.skipped, imp.photosSaved)
                                        onResult("$summary\n$chatTip", false)
                                    }.onFailure { err ->
                                        errorMsg = String.format(failFmt, err.message ?: "Unknown error")
                                    }
                                }
                            },
                            Modifier.weight(1f),
                            ButtonKind.PRIMARY,
                        )
                    }
                }

                is WhatsAppInspectResult.PassphraseRequired -> {
                    val prompt = if (st.localKeyId.isNotBlank()) {
                        stringResource(R.string.wa_import_key_mismatch, st.fileKeyId, st.localKeyId)
                    } else {
                        stringResource(R.string.wa_import_enter_passphrase, st.fileKeyId)
                    }
                    PinkText(prompt, style = PinkType.footnote, color = c.textSecondary)
                    InsetGroupedSection {
                        row {
                            CupertinoTextField(
                                value = overridePass,
                                onValueChange = { overridePass = it; errorMsg = null },
                                label = stringResource(R.string.wa_passphrase_label),
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            )
                        }
                    }
                    errorMsg?.let { PinkText(it, style = PinkType.footnote, color = c.highRisk.ink) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CupertinoButton(
                            stringResource(R.string.action_cancel),
                            onDismiss,
                            Modifier.weight(1f),
                            ButtonKind.SOFT,
                        )
                        CupertinoButton(
                            stringResource(R.string.wa_import_unlock_btn),
                            {
                                val candidate = overridePass
                                if (candidate.length < 8) {
                                    errorMsg = "Enter at least 8 characters."
                                    return@CupertinoButton
                                }
                                busy = true
                                errorMsg = null
                                scope.launch {
                                    val chars = candidate.toCharArray()
                                    val next = container.whatsAppSync.inspectSyncFile(uri, chars)
                                    chars.fill('\u0000')
                                    busy = false
                                    if (next is WhatsAppInspectResult.Ready) {
                                        activeOverridePass = candidate
                                        inspectState = next
                                    } else if (next is WhatsAppInspectResult.PassphraseRequired) {
                                        errorMsg = "Still does not match Key ID ${st.fileKeyId}."
                                    } else if (next is WhatsAppInspectResult.Invalid) {
                                        errorMsg = next.message
                                    }
                                }
                            },
                            Modifier.weight(1f),
                            ButtonKind.PRIMARY,
                            enabled = overridePass.length >= 8,
                        )
                    }
                }

                is WhatsAppInspectResult.Invalid -> {
                    PinkText(st.message, style = PinkType.footnote, color = c.highRisk.ink)
                    CupertinoButton(
                        stringResource(R.string.action_cancel),
                        onDismiss,
                        Modifier.fillMaxWidth(),
                        ButtonKind.SOFT,
                    )
                }

                null -> Unit
            }
        }
    }
}

/**
 * Shown if a user taps a .rchsync file while WhatsApp Sync mode is disabled.
 */
@Composable
fun WhatsAppDisabledIncomingSheet(
    currentMode: SyncMode,
    onDismiss: () -> Unit,
    onSwitchToWhatsApp: () -> Unit,
) {
    val c = Pink.colors
    val modeName = syncModeDisplayName(currentMode)
    CupertinoSheet(
        visible = true,
        onDismiss = onDismiss,
        title = stringResource(R.string.wa_disabled_incoming_title),
    ) {
        PinkText(
            stringResource(R.string.wa_disabled_incoming_body, modeName),
            style = PinkType.footnote,
            color = c.textSecondary,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(
                stringResource(R.string.action_cancel),
                onDismiss,
                Modifier.weight(1f),
                ButtonKind.SOFT,
            )
            CupertinoButton(
                stringResource(R.string.wa_disabled_switch_btn),
                onSwitchToWhatsApp,
                Modifier.weight(1.3f),
                ButtonKind.PRIMARY,
            )
        }
    }
}
