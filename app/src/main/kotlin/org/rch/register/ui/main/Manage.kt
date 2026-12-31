package org.rch.register.ui.main

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rch.register.R
import org.rch.register.data.backup.AutoBackupManager
import org.rch.register.data.db.AreaEntity
import org.rch.register.data.sync.SyncMode
import org.rch.register.di.AppContainer
import org.rch.register.security.RECOVERY_QUESTION_RES
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.lock.LockScreen
import org.rch.register.ui.viewmodel.AreaViewModel
import org.rch.register.ui.viewmodel.BackupViewModel
import org.rch.register.ui.viewmodel.ViewModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val PaletteItemShape = RoundedCornerShape(12.dp)
private val PaletteActiveCaption = PinkType.caption.copy(fontWeight = FontWeight.SemiBold)
private val PaletteNormalCaption = PinkType.caption.copy(fontWeight = FontWeight.Normal)

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

@Composable
fun AreasScreen(
    model: AreaViewModel,
    areas: List<AreaEntity>,
    modifier: Modifier,
    canManage: Boolean = true,
    areaAshaMap: Map<String, String> = emptyMap(),
    showUnassignedHint: Boolean = false,
    onShareArea: ((AreaEntity) -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf(0L) }
    val failed by model.failed.collectAsStateWithLifecycle()
    val colors = Pink.colors

    FormColumn(modifier) {
        if (!canManage) {
            InsetGroupedSection(header = stringResource(R.string.areas_header)) {
                row {
                    PinkText(
                        stringResource(R.string.sync_asha_areas_readonly),
                        Modifier.fillMaxWidth().padding(16.dp),
                        PinkType.subhead,
                        colors.textSecondary,
                    )
                }
            }
        } else {
        InsetGroupedSection(header = stringResource(R.string.area_editor_header)) {
            row {
                CupertinoTextField(
                    value = name,
                    onValueChange = { name = it; model.clearError() },
                    label = stringResource(R.string.area_name),
                    inline = true,
                    error = if (failed) stringResource(R.string.area_error) else null,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (editingId != 0L) {
                CupertinoButton(
                    stringResource(R.string.action_cancel), { editingId = 0; name = ""; model.clearError() },
                    Modifier.weight(1f), ButtonKind.SOFT,
                )
            }
            CupertinoButton(
                text = stringResource(if (editingId == 0L) R.string.area_add else R.string.action_save),
                onClick = {
                    val old = areas.firstOrNull { it.id == editingId }
                    model.save(old?.copy(name = name) ?: AreaEntity(name = name, createdAt = 0)) {
                        name = ""
                        editingId = 0
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = name.isNotBlank(),
            )
        }
        }

        if (areas.isNotEmpty()) {
            val noAshaLabel = stringResource(R.string.sync_area_no_asha)
            InsetGroupedSection(header = stringResource(R.string.area_list_header)) {
                areas.forEach { area ->
                    val ashaSubtitle = areaAshaMap[area.recordUuid] ?: if (showUnassignedHint) noAshaLabel else null
                    row(58.dp) {
                        GroupedRow(
                            title = displayName(area.name),
                            subtitle = ashaSubtitle,
                            icon = R.drawable.ic_location,
                            showChevron = false,
                            trailing = if (canManage || onShareArea != null) {
                                {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (onShareArea != null) {
                                            Box(
                                                Modifier.pressScaleClickable(shape = CircleShape) { onShareArea(area) }
                                                    .background(colors.noRisk.fill).padding(horizontal = 10.dp, vertical = 6.dp),
                                            ) { PinkText(stringResource(R.string.wa_area_share_chip), style = PinkType.caption, color = colors.noRisk.ink) }
                                        }
                                        if (canManage) {
                                            Box(
                                                Modifier.pressScaleClickable(shape = CircleShape) {
                                                    editingId = area.id; name = area.name; model.clearError()
                                                }.background(colors.accentSoft).padding(horizontal = 10.dp, vertical = 6.dp),
                                            ) { PinkText(stringResource(R.string.area_rename), style = PinkType.caption, color = colors.accentDeep) }
                                            Box(
                                                Modifier.pressScaleClickable(shape = CircleShape) { model.delete(area) }
                                                    .background(colors.highRisk.fill).padding(horizontal = 10.dp, vertical = 6.dp),
                                            ) { PinkText(stringResource(R.string.action_delete), style = PinkType.caption, color = colors.highRisk.ink) }
                                        }
                                    }
                                }
                            } else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(container: AppContainer, areas: List<AreaEntity>, modifier: Modifier) {
    val model: BackupViewModel = viewModel(factory = ViewModels.backup(container))
    val busy by model.busy.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val pinState by container.pin.state.collectAsStateWithLifecycle()
    val autoState by container.autoBackup.state.collectAsStateWithLifecycle()
    val syncSession by container.syncSession.state.collectAsStateWithLifecycle()
    val themeStore = LocalThemeStore.current
    val colors = Pink.colors
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }

    // Only the chosen file is saved across a re-lock, never the password.
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var restoring by rememberSaveable { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var autoStatusMsg by remember { mutableStateOf<String?>(null) }
    var autoStatusError by remember { mutableStateOf(false) }
    var showPinSetup by rememberSaveable { mutableStateOf(false) }
    var infoModal by rememberSaveable { mutableStateOf<String?>(null) }
    var showRecoveryEdit by rememberSaveable { mutableStateOf(false) }
    var showRemovePinConfirm by remember { mutableStateOf(false) }
    val settingsScope = rememberCoroutineScope()
    var showAutoSetup by rememberSaveable { mutableStateOf(false) }
    var showChangePassword by rememberSaveable { mutableStateOf(false) }
    var pendingFolderUri by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingForSetup by rememberSaveable { mutableStateOf(false) }
    var notifAllowed by remember { mutableStateOf(container.autoBackup.hasNotificationPermission()) }

    val updatedText = stringResource(R.string.auto_backup_done_msg)
    val folderUpdatedText = stringResource(R.string.auto_backup_folder_updated)
    val passwordUpdatedText = stringResource(R.string.auto_backup_password_updated)
    val failedText = stringResource(R.string.auto_backup_failed_short)
    val pinSavedText = stringResource(R.string.pin_saved_msg)
    val pinRemovedText = stringResource(R.string.pin_removed_msg)
    val pinRecoveryUpdatedText = stringResource(R.string.pin_recovery_updated_msg)

    fun reset() {
        done = false
        autoStatusMsg = null
        autoStatusError = false
        model.clearError()
    }

    val requestNotifPermission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        notifAllowed = granted || container.autoBackup.hasNotificationPermission()
        if (notifAllowed && autoState.enabled && autoState.notificationsEnabled) {
            container.autoBackup.postStatusNotification()
        }
    }

    fun ensureNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !container.autoBackup.hasNotificationPermission()) {
            requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            notifAllowed = true
        }
    }

    val pickFolder = rememberLauncherForActivityResult(OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            if (pickingForSetup) {
                pendingFolderUri = uri.toString()
            } else {
                settingsScope.launch {
                    withContext(Dispatchers.IO) { container.autoBackup.updateFolder(uri) }
                    autoStatusError = false
                    autoStatusMsg = folderUpdatedText
                }
            }
        }
        pickingForSetup = false
    }

    val create = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) {
        if (it != null) { restoring = false; target = it.toString() }
    }
    val open = rememberLauncherForActivityResult(OpenDocument()) {
        if (it != null) { restoring = true; target = it.toString() }
    }
    val csv = rememberLauncherForActivityResult(CreateDocument("text/csv")) {
        if (it != null) model.exportCsv(it) { done = true }
    }

    FormColumn(modifier) {
        SyncModeSettingsSection(
            container = container,
            onMessage = { msg, isErr ->
                autoStatusMsg = msg
                autoStatusError = isErr
            },
        )

        when (syncSession.syncMode) {
            SyncMode.OFFLINE_ONLY -> Unit
            SyncMode.WHATSAPP_SYNC -> WhatsAppSyncSettingsSection(
                container = container,
                areas = areas,
                onMessage = { msg, isErr ->
                    autoStatusMsg = msg
                    autoStatusError = isErr
                },
            )
            SyncMode.SUPABASE_SYNC -> TeamSyncSettingsSection(
                container = container,
                areas = areas,
                onMessage = { msg, isErr ->
                    autoStatusMsg = msg
                    autoStatusError = isErr
                },
            )
        }

        InsetGroupedSection(header = stringResource(R.string.theme_header)) {
            row {
                Box(Modifier.padding(12.dp)) {
                    val modes = ThemeMode.entries
                    val tLight = stringResource(R.string.theme_light)
                    val tGrey = stringResource(R.string.theme_grey_black)
                    val tDark = stringResource(R.string.theme_dark)
                    val tSys = stringResource(R.string.theme_system)
                    val themeOptions = remember(tLight, tGrey, tDark, tSys) { listOf(tLight, tGrey, tDark, tSys) }
                    CupertinoSegmentedControl(
                        options = themeOptions,
                        selected = modes.indexOf(themeStore.mode),
                        onSelect = { themeStore.mode = modes[it] },
                    )
                }
            }
            row {
                PalettePickerRow(
                    selected = themeStore.palette,
                    onSelect = { themeStore.palette = it },
                )
            }
        }

        InsetGroupedSection(header = stringResource(R.string.anim_settings_header)) {
            row {
                Box(Modifier.padding(12.dp)) {
                    val levels = AnimationLevel.entries
                    val aNone = stringResource(R.string.anim_level_none)
                    val aMin = stringResource(R.string.anim_level_minimal)
                    val aFull = stringResource(R.string.anim_level_complete)
                    val animOptions = remember(aNone, aMin, aFull) { listOf(aNone, aMin, aFull) }
                    CupertinoSegmentedControl(
                        options = animOptions,
                        selected = levels.indexOf(container.motionStore.level).coerceAtLeast(0),
                        onSelect = { container.motionStore.level = levels[it] },
                    )
                }
            }
            row {
                PinkText(
                    text = stringResource(
                        when (container.motionStore.level) {
                            AnimationLevel.NONE -> R.string.anim_desc_none
                            AnimationLevel.MINIMAL -> R.string.anim_desc_minimal
                            AnimationLevel.COMPLETE -> R.string.anim_desc_complete
                        },
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    style = PinkType.footnote,
                    color = colors.textSecondary,
                )
            }
            row {
                val blurOn = container.motionStore.blurEnabled
                GroupedRow(
                    title = stringResource(R.string.blur_toggle_title),
                    subtitle = stringResource(
                        if (blurOn) R.string.blur_toggle_on_sub else R.string.blur_toggle_off_sub,
                    ),
                    showChevron = false,
                    trailing = {
                        CupertinoSwitch(
                            checked = blurOn,
                            onCheckedChange = { container.motionStore.blurEnabled = it },
                        )
                    },
                )
            }
        }

        InsetGroupedSection(header = stringResource(R.string.pin_settings_header)) {
            row(58.dp) {
                GroupedRow(
                    title = stringResource(R.string.pin_lock_toggle_title),
                    subtitle = stringResource(
                        if (pinState.enabled) R.string.pin_lock_toggle_on_sub
                        else R.string.pin_lock_toggle_off_sub,
                    ),
                    icon = R.drawable.ic_lock,
                    showChevron = false,
                    trailing = {
                        CupertinoSwitch(
                            checked = pinState.enabled,
                            enabled = !busy,
                            onCheckedChange = { wantOn ->
                                reset()
                                if (wantOn) {
                                    if (pinState.isSet) {
                                        container.pin.setEnabled(true)
                                    } else {
                                        showPinSetup = true
                                    }
                                } else {
                                    container.pin.setEnabled(false)
                                }
                            },
                        )
                    },
                )
            }
            if (pinState.enabled) {
                row {
                    GroupedRow(
                        title = stringResource(R.string.biometric_enable),
                        showChevron = false,
                        trailing = {
                            CupertinoSwitch(
                                checked = pinState.biometricEnabled,
                                enabled = !busy,
                                onCheckedChange = { container.pin.setBiometricEnabled(it) },
                            )
                        },
                    )
                }
            }
            if (pinState.isSet) {
                row {
                    val recQuestion = RECOVERY_QUESTION_RES.getOrNull(pinState.recoveryQuestionIndex)
                    GroupedRow(
                        title = stringResource(R.string.pin_recovery_row_title),
                        subtitle = if (pinState.hasRecovery && recQuestion != null) {
                            stringResource(recQuestion)
                        } else {
                            stringResource(R.string.pin_recovery_row_off)
                        },
                        trailing = {
                            Pill(
                                stringResource(
                                    if (pinState.hasRecovery) R.string.pin_recovery_pill_on
                                    else R.string.pin_recovery_pill_off,
                                ),
                                if (pinState.hasRecovery) colors.noRisk else Tone(colors.textSecondary, colors.muted),
                            )
                        },
                        onClick = {
                            reset()
                            showRecoveryEdit = true
                        },
                    )
                }
                row {
                    Box(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CupertinoButton(
                                text = stringResource(R.string.pin_change_btn),
                                onClick = {
                                    reset()
                                    showPinSetup = true
                                },
                                modifier = Modifier.weight(1f),
                                kind = ButtonKind.SOFT,
                                enabled = !busy,
                            )
                            CupertinoButton(
                                text = stringResource(R.string.pin_remove_btn),
                                onClick = {
                                    reset()
                                    showRemovePinConfirm = true
                                },
                                modifier = Modifier.weight(1f),
                                kind = ButtonKind.DESTRUCTIVE,
                                enabled = !busy,
                            )
                        }
                    }
                }
            }
        }

        InsetGroupedSection(header = stringResource(R.string.auto_backup_header)) {
            row(58.dp) {
                GroupedRow(
                    title = stringResource(R.string.auto_backup_toggle_title),
                    subtitle = stringResource(R.string.auto_backup_toggle_sub),
                    icon = R.drawable.ic_lock,
                    showChevron = false,
                    trailing = {
                        CupertinoSwitch(
                            checked = autoState.enabled && autoState.isConfigured,
                            enabled = !busy,
                            onCheckedChange = { wantOn ->
                                reset()
                                if (wantOn) {
                                    if (autoState.isConfigured) {
                                        container.autoBackup.setEnabled(true)
                                        ensureNotifPermission()
                                    } else {
                                        pendingFolderUri = autoState.folderUri
                                        showAutoSetup = true
                                    }
                                } else {
                                    container.autoBackup.setEnabled(false)
                                }
                            },
                        )
                    },
                )
            }
            if (autoState.isConfigured) {
                row {
                    val nowMs = remember(autoState.lastBackupAt, autoState.lastError) { System.currentTimeMillis() }
                    val lastLine = if (autoState.lastBackupAt > 0L) {
                        stringResource(
                            R.string.auto_backup_status_last,
                            AutoBackupManager.formatTimestamp(autoState.lastBackupAt),
                            AutoBackupManager.formatTimeRemaining(autoState.remainingMs(nowMs)),
                        )
                    } else {
                        stringResource(R.string.auto_backup_status_never)
                    }
                    val detailLines = buildList {
                        add(stringResource(R.string.auto_backup_status_folder, autoState.folderLabel))
                        add(lastLine)
                        if (autoState.lastBackupFile.isNotBlank()) {
                            add(stringResource(R.string.auto_backup_status_file, autoState.lastBackupFile))
                        }
                    }.joinToString("\n")
                    GroupedRow(
                        title = stringResource(
                            if (autoState.lastError) R.string.auto_backup_status_error_title
                            else R.string.auto_backup_status_ok_title,
                        ),
                        subtitle = detailLines,
                        showChevron = false,
                        trailing = {
                            if (autoState.lastError) {
                                Pill(stringResource(R.string.auto_backup_pill_error), colors.highRisk)
                            } else {
                                Pill(
                                    stringResource(
                                        R.string.auto_backup_pill_copies,
                                        autoState.keptCopies.coerceAtLeast(if (autoState.lastBackupAt > 0L) 1 else 0),
                                    ),
                                    colors.noRisk,
                                )
                            }
                        },
                    )
                }
                row {
                    val notifSub = if (autoState.notificationsEnabled && !notifAllowed) {
                        stringResource(R.string.auto_backup_notif_perm_needed)
                    } else {
                        stringResource(R.string.auto_backup_notif_toggle_sub)
                    }
                    GroupedRow(
                        title = stringResource(R.string.auto_backup_notif_toggle_title),
                        subtitle = notifSub,
                        showChevron = false,
                        onClick = if (autoState.notificationsEnabled && !notifAllowed) {
                            { ensureNotifPermission() }
                        } else null,
                        trailing = {
                            CupertinoSwitch(
                                checked = autoState.notificationsEnabled,
                                enabled = !busy,
                                onCheckedChange = { on ->
                                    container.autoBackup.setNotificationsEnabled(on)
                                    if (on) ensureNotifPermission()
                                },
                            )
                        },
                    )
                }
                row {
                    Box(Modifier.padding(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CupertinoButton(
                                text = stringResource(R.string.auto_backup_now),
                                onClick = {
                                    reset()
                                    model.runAutoBackup { ok ->
                                        autoStatusError = !ok
                                        autoStatusMsg = if (ok) updatedText else failedText
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                kind = ButtonKind.PRIMARY,
                                enabled = !busy,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CupertinoButton(
                                    text = stringResource(R.string.auto_backup_change_folder),
                                    onClick = {
                                        reset()
                                        pickingForSetup = false
                                        pickFolder.launch(null)
                                    },
                                    modifier = Modifier.weight(1f),
                                    kind = ButtonKind.SOFT,
                                    enabled = !busy,
                                )
                                CupertinoButton(
                                    text = stringResource(R.string.auto_backup_change_password),
                                    onClick = {
                                        reset()
                                        showChangePassword = true
                                    },
                                    modifier = Modifier.weight(1f),
                                    kind = ButtonKind.SOFT,
                                    enabled = !busy,
                                )
                            }
                        }
                    }
                }
            }
        }

        InsetGroupedSection(header = stringResource(R.string.backup_header)) {
            row {
                Box(Modifier.padding(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CupertinoButton(
                            stringResource(R.string.backup_create),
                            { reset(); create.launch("janani-${LocalDate.now()}.rchbak") },
                            Modifier.fillMaxWidth(), ButtonKind.PRIMARY, enabled = !busy,
                        )
                        CupertinoButton(
                            stringResource(R.string.backup_restore),
                            { reset(); open.launch(arrayOf("*/*")) },
                            Modifier.fillMaxWidth(), ButtonKind.SOFT, enabled = !busy,
                        )
                    }
                }
            }
        }

        InsetGroupedSection(header = stringResource(R.string.export_header)) {
            row {
                Box(Modifier.padding(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CupertinoButton(
                            stringResource(R.string.csv_export),
                            { reset(); csv.launch("e-maatrini-register-${LocalDate.now()}.csv") },
                            Modifier.fillMaxWidth(), ButtonKind.SOFT, enabled = !busy,
                        )
                        PinkText(stringResource(R.string.csv_warning), style = PinkType.footnote, color = colors.textSecondary)
                    }
                }
            }
        }

        InsetGroupedSection(header = stringResource(R.string.settings_help_header)) {
            row(58.dp) {
                GroupedRow(
                    title = stringResource(R.string.settings_open_guide),
                    subtitle = stringResource(R.string.settings_open_guide_sub),
                    icon = R.drawable.ic_guide,
                    iconTone = colors.hbnc,
                    onClick = { infoModal = "guide" },
                )
            }
            row(58.dp) {
                GroupedRow(
                    title = stringResource(R.string.settings_open_disclaimer),
                    subtitle = stringResource(R.string.settings_open_disclaimer_sub),
                    icon = R.drawable.ic_warning,
                    iconTone = colors.highRisk,
                    onClick = { infoModal = "disclaimer" },
                )
            }
            row(58.dp) {
                GroupedRow(
                    title = stringResource(R.string.settings_open_credits),
                    subtitle = stringResource(R.string.settings_open_credits_sub),
                    icon = R.drawable.ic_emblem,
                    iconTone = colors.pnc,
                    onClick = { infoModal = "credits" },
                )
            }
        }

        if (busy) Box(Modifier.fillMaxWidth(), Alignment.Center) { CupertinoSpinner() }
        if (done) PinkText(stringResource(R.string.done), style = PinkType.headline, color = colors.noRisk.ink)
        autoStatusMsg?.let { msg ->
            PinkText(
                msg,
                style = if (autoStatusError) PinkType.footnote else PinkType.headline,
                color = if (autoStatusError) colors.highRisk.ink else colors.noRisk.ink,
            )
        }
        if (failed) PinkText(stringResource(R.string.failed), style = PinkType.footnote, color = colors.highRisk.ink)
    }

    // Guide, Disclaimer, or Credits modal opened from Settings
    infoModal?.let { mode ->
        InfoModalDialog(mode = mode, onDismiss = { infoModal = null })
    }

    // Full-screen PIN setup / change dialog
    if (showPinSetup) {
        val blurOn = LocalBlurEnabled.current
        Dialog(
            onDismissRequest = { showPinSetup = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            DialogBackdropBlurEffect(radiusDp = 24.dp)
            Box(
                Modifier.fillMaxSize()
                    .background(if (blurOn) colors.canvas.copy(alpha = 0.88f) else colors.canvas)
                    .safeDrawingPadding()
                    .imePadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                LockScreen(
                    activity = activity,
                    manager = container.pin,
                    forceSetup = true,
                    onCancel = { showPinSetup = false },
                    onUnlocked = {
                        showPinSetup = false
                        autoStatusError = false
                        autoStatusMsg = pinSavedText
                    },
                )
            }
        }
    }

    // Add or edit PIN recovery option sheet
    if (showRecoveryEdit && pinState.isSet) {
        var tab by remember { mutableStateOf(0) }
        var qIdx by remember {
            mutableStateOf(pinState.recoveryQuestionIndex.takeIf { it in RECOVERY_QUESTION_RES.indices } ?: 0)
        }
        var pickingQ by remember { mutableStateOf(false) }
        var ans by remember { mutableStateOf("") }
        var ack by remember { mutableStateOf(false) }
        var savingRec by remember { mutableStateOf(false) }
        val qRes = RECOVERY_QUESTION_RES.getOrElse(qIdx) { RECOVERY_QUESTION_RES.first() }
        val canSave = !savingRec && if (tab == 0) ans.trim().length >= 2 else ack

        CupertinoSheet(
            visible = true,
            onDismiss = { if (!savingRec) showRecoveryEdit = false },
            title = stringResource(R.string.pin_recovery_setup_title),
        ) {
            val recTabQ = stringResource(R.string.pin_recovery_tab_question)
            val recTabNone = stringResource(R.string.pin_recovery_tab_none)
            val recTabOptions = remember(recTabQ, recTabNone) { listOf(recTabQ, recTabNone) }
            CupertinoSegmentedControl(
                options = recTabOptions,
                selected = tab,
                onSelect = { tab = it },
            )
            if (tab == 0) {
                InsetGroupedSection {
                    row {
                        GroupedRow(
                            title = stringResource(R.string.pin_recovery_pick_question),
                            subtitle = stringResource(qRes),
                            onClick = { pickingQ = true },
                        )
                    }
                }
                CupertinoTextField(
                    value = ans,
                    onValueChange = { ans = it },
                    label = stringResource(R.string.pin_recovery_answer_label),
                    placeholder = stringResource(R.string.pin_recovery_answer_placeholder),
                )
            } else {
                PinkText(
                    stringResource(R.string.pin_recovery_disclaimer_body),
                    style = PinkType.footnote,
                    color = colors.highRisk.ink,
                )
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PinkText(stringResource(R.string.pin_recovery_ack_label), Modifier.weight(1f), PinkType.subhead)
                    CupertinoSwitch(ack, { ack = it })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    { showRecoveryEdit = false },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                    enabled = !savingRec,
                )
                CupertinoButton(
                    stringResource(R.string.action_save),
                    {
                        savingRec = true
                        settingsScope.launch {
                            withContext(Dispatchers.Default) {
                                if (tab == 0) container.pin.updateRecovery(qIdx, ans)
                                else container.pin.updateRecovery(null, null)
                            }
                            savingRec = false
                            showRecoveryEdit = false
                            autoStatusError = false
                            autoStatusMsg = pinRecoveryUpdatedText
                        }
                    },
                    Modifier.weight(1f),
                    ButtonKind.PRIMARY,
                    enabled = canSave,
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
                        RECOVERY_QUESTION_RES.forEachIndexed { idx, resId ->
                            row {
                                GroupedRow(
                                    title = stringResource(resId),
                                    showChevron = false,
                                    trailing = if (idx == qIdx) {
                                        { PinkIcon(R.drawable.ic_check, null, tint = colors.accentDeep, size = 18.dp) }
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

    // Confirm remove PIN sheet
    CupertinoSheet(
        visible = showRemovePinConfirm,
        onDismiss = { showRemovePinConfirm = false },
        title = stringResource(R.string.pin_remove_title),
    ) {
        PinkText(
            stringResource(R.string.pin_remove_body),
            style = PinkType.footnote,
            color = colors.textSecondary,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(
                stringResource(R.string.action_cancel),
                { showRemovePinConfirm = false },
                Modifier.weight(1f),
                ButtonKind.SOFT,
            )
            CupertinoButton(
                stringResource(R.string.pin_remove_btn),
                {
                    showRemovePinConfirm = false
                    settingsScope.launch {
                        withContext(Dispatchers.IO) { container.pin.clearPin() }
                        autoStatusError = false
                        autoStatusMsg = pinRemovedText
                    }
                },
                Modifier.weight(1f),
                ButtonKind.DESTRUCTIVE,
            )
        }
    }

    // Auto-backup first-time setup sheet
    if (showAutoSetup) {
        var setupPass by remember { mutableStateOf("") }
        var setupAgain by remember { mutableStateOf("") }
        fun closeSetup() {
            showAutoSetup = false
            setupPass = ""
            setupAgain = ""
        }
        val chosenUri = pendingFolderUri?.toUri()
        val folderDisplay = remember(chosenUri) {
            chosenUri?.let { container.autoBackup.extractFolderLabel(it) }
        }
        CupertinoSheet(
            visible = true,
            onDismiss = ::closeSetup,
            title = stringResource(R.string.auto_backup_setup_title),
        ) {
            PinkText(
                stringResource(R.string.auto_backup_setup_hint),
                style = PinkType.footnote,
                color = colors.textSecondary,
            )
            CupertinoButton(
                text = folderDisplay?.let { stringResource(R.string.auto_backup_folder_picked, it) }
                    ?: stringResource(R.string.auto_backup_pick_folder),
                onClick = {
                    pickingForSetup = true
                    pickFolder.launch(null)
                },
                modifier = Modifier.fillMaxWidth(),
                kind = ButtonKind.SOFT,
            )
            CupertinoTextField(
                value = setupPass,
                onValueChange = { setupPass = it },
                label = stringResource(R.string.password),
                visualTransformation = PasswordVisualTransformation(),
            )
            CupertinoTextField(
                value = setupAgain,
                onValueChange = { setupAgain = it },
                label = stringResource(R.string.password_again),
                visualTransformation = PasswordVisualTransformation(),
            )
            PinkText(
                stringResource(R.string.auto_backup_password_tip),
                style = PinkType.caption,
                color = colors.textSecondary,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(stringResource(R.string.action_cancel), ::closeSetup, Modifier.weight(1f), ButtonKind.SOFT)
                CupertinoButton(
                    text = stringResource(R.string.auto_backup_enable_btn),
                    onClick = {
                        val uri = chosenUri ?: return@CupertinoButton
                        val chars = setupPass.toCharArray()
                        closeSetup()
                        ensureNotifPermission()
                        settingsScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    container.autoBackup.configure(uri, chars, notificationsEnabled = true)
                                }
                            } finally {
                                chars.fill('\u0000')
                            }
                            model.runAutoBackup { ok ->
                                autoStatusError = !ok
                                autoStatusMsg = if (ok) updatedText else failedText
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.PRIMARY,
                    enabled = chosenUri != null && setupPass.length >= 8 && setupPass == setupAgain,
                )
            }
        }
    }

    // Change auto-backup password sheet
    if (showChangePassword) {
        var newPass by remember { mutableStateOf("") }
        var newAgain by remember { mutableStateOf("") }
        fun closePass() {
            showChangePassword = false
            newPass = ""
            newAgain = ""
        }
        CupertinoSheet(
            visible = true,
            onDismiss = ::closePass,
            title = stringResource(R.string.auto_backup_change_password),
        ) {
            PinkText(
                stringResource(R.string.auto_backup_password_tip),
                style = PinkType.footnote,
                color = colors.textSecondary,
            )
            CupertinoTextField(
                value = newPass,
                onValueChange = { newPass = it },
                label = stringResource(R.string.password),
                visualTransformation = PasswordVisualTransformation(),
            )
            CupertinoTextField(
                value = newAgain,
                onValueChange = { newAgain = it },
                label = stringResource(R.string.password_again),
                visualTransformation = PasswordVisualTransformation(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(stringResource(R.string.action_cancel), ::closePass, Modifier.weight(1f), ButtonKind.SOFT)
                CupertinoButton(
                    text = stringResource(R.string.action_save),
                    onClick = {
                        val chars = newPass.toCharArray()
                        closePass()
                        settingsScope.launch {
                            try {
                                withContext(Dispatchers.IO) { container.autoBackup.updatePassword(chars) }
                            } finally {
                                chars.fill('\u0000')
                            }
                            autoStatusError = false
                            autoStatusMsg = passwordUpdatedText
                        }
                    },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.PRIMARY,
                    enabled = newPass.length >= 8 && newPass == newAgain,
                )
            }
        }
    }

    val file = target ?: return
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    fun close() { target = null; password = ""; again = "" }

    CupertinoSheet(
        visible = true,
        onDismiss = ::close,
        title = stringResource(if (restoring) R.string.backup_restore else R.string.backup_create),
    ) {
        PinkText(
            stringResource(if (restoring) R.string.restore_warning else R.string.password_lost),
            style = PinkType.footnote,
            color = if (restoring) colors.highRisk.ink else colors.textSecondary,
        )
        CupertinoTextField(
            value = password, onValueChange = { password = it },
            label = stringResource(R.string.password),
            visualTransformation = PasswordVisualTransformation(),
        )
        if (!restoring) {
            CupertinoTextField(
                value = again, onValueChange = { again = it },
                label = stringResource(R.string.password_again),
                visualTransformation = PasswordVisualTransformation(),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(stringResource(R.string.action_cancel), ::close, Modifier.weight(1f), ButtonKind.SOFT)
            CupertinoButton(
                text = stringResource(if (restoring) R.string.backup_restore else R.string.backup_create),
                onClick = {
                    val chars = password.toCharArray()
                    if (restoring) model.restore(file.toUri(), chars) { done = true }
                    else model.backup(file.toUri(), chars) { done = true }
                    close()
                },
                modifier = Modifier.weight(1f),
                kind = if (restoring) ButtonKind.DESTRUCTIVE else ButtonKind.PRIMARY,
                enabled = password.length >= 8 && (restoring || password == again),
            )
        }
    }
}

@Composable
private fun PalettePickerRow(selected: AppPalette, onSelect: (AppPalette) -> Unit) {
    val colors = Pink.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PinkText(
            stringResource(R.string.palette_label),
            style = PinkType.footnote,
            color = colors.textSecondary,
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AppPalette.entries.forEach { palette ->
                val active = palette == selected
                val label = stringResource(palette.labelRes())
                Column(
                    Modifier.weight(1f)
                        .pressScaleClickable(shape = PaletteItemShape, onClickLabel = label) {
                            onSelect(palette)
                        }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier.size(38.dp)
                            .clip(CircleShape)
                            .background(if (colors.isDark) colors.muted else palette.swatchSoft)
                            .then(
                                if (active) Modifier.border(2.dp, palette.swatch, CircleShape)
                                else Modifier.border(0.5.dp, colors.hairline, CircleShape),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(24.dp).clip(CircleShape).background(palette.swatch),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (active) {
                                PinkIcon(R.drawable.ic_check, null, tint = androidx.compose.ui.graphics.Color.White, size = 14.dp)
                            }
                        }
                    }
                    PinkText(
                        label,
                        style = if (active) PaletteActiveCaption else PaletteNormalCaption,
                        color = if (active) colors.accentDeep else colors.textSecondary,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

private fun AppPalette.labelRes(): Int = when (this) {
    AppPalette.PINK -> R.string.palette_pink
    AppPalette.BLUE -> R.string.palette_blue
    AppPalette.TEAL -> R.string.palette_teal
    AppPalette.GREEN -> R.string.palette_green
    AppPalette.LAVENDER -> R.string.palette_lavender
    AppPalette.PEACH -> R.string.palette_peach
}
