package org.rch.register.ui.main

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rch.register.BuildConfig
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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
    var showFestiveDialog by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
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
                            { reset(); csv.launch("maatrini-register-${LocalDate.now()}.csv") },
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
            row(58.dp) {
                GroupedRow(
                    title = stringResource(R.string.settings_open_about),
                    subtitle = stringResource(
                        R.string.settings_open_about_sub,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.BUILD_DATE,
                    ),
                    icon = R.drawable.ic_info,
                    iconTone = colors.deliveryDue,
                    showChevron = true,
                    onClick = null,
                    modifier = Modifier.pointerInput(Unit) {
                        coroutineScope {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startedAt = SystemClock.uptimeMillis()
                                val downPos = down.position
                                val maxDriftPx = 28.dp.toPx()
                                var triggered = false
                                var movedTooFar = false
                                var cancelled = false
                                val holdJob = launch {
                                    delay(6_000L)
                                    triggered = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showFestiveDialog = true
                                }
                                try {
                                    while (!triggered) {
                                        val event = awaitPointerEvent(PointerEventPass.Final)
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null || !change.pressed) {
                                            break
                                        }
                                        if ((change.position - downPos).getDistance() > maxDriftPx) {
                                            movedTooFar = true
                                            break
                                        }
                                        if (change.isConsumed) {
                                            cancelled = true
                                            break
                                        }
                                    }
                                } finally {
                                    holdJob.cancel()
                                }
                                val heldMs = SystemClock.uptimeMillis() - startedAt
                                if (!triggered && !movedTooFar && !cancelled && heldMs < 750L) {
                                    infoModal = "about"
                                }
                            }
                        }
                    },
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

    // Guide, Disclaimer, Credits, or About modal opened from Settings
    infoModal?.let { mode ->
        InfoModalDialog(mode = mode, onDismiss = { infoModal = null }, syncMode = syncSession.syncMode)
    }

    if (showFestiveDialog) {
        FestiveCelebrationDialog(onDismiss = { showFestiveDialog = false })
    }

    // Full-screen PIN setup / change dialog
    if (showPinSetup) {
        Dialog(
            onDismissRequest = { showPinSetup = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            Box(
                Modifier.fillMaxSize()
                    .background(colors.canvas)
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

private data class FestiveShotSpec(
    val xFrac: Float,
    val yFrac: Float,
    val periodSec: Float,
    val phaseSec: Float,
    val primary: Color,
    val secondary: Color,
    val rays: Int,
    val maxRadiusFrac: Float,
)

private val FestiveShots = listOf(
    FestiveShotSpec(0.20f, 0.24f, 2.55f, 0.00f, Color(0xFFFFD700), Color(0xFFFF6D00), 22, 0.23f),
    FestiveShotSpec(0.80f, 0.22f, 2.75f, 0.65f, Color(0xFFFF2E93), Color(0xFFFF80AB), 20, 0.22f),
    FestiveShotSpec(0.50f, 0.16f, 2.95f, 1.25f, Color(0xFF00E5FF), Color(0xFFFFF176), 24, 0.25f),
    FestiveShotSpec(0.16f, 0.48f, 2.65f, 1.80f, Color(0xFF00E676), Color(0xFFEEFF41), 18, 0.19f),
    FestiveShotSpec(0.84f, 0.46f, 2.85f, 2.15f, Color(0xFFE040FB), Color(0xFFFFD54F), 20, 0.20f),
    FestiveShotSpec(0.34f, 0.30f, 3.10f, 0.95f, Color(0xFFFF9100), Color(0xFFFFF59D), 18, 0.19f),
    FestiveShotSpec(0.68f, 0.32f, 2.90f, 1.55f, Color(0xFFFF5252), Color(0xFF18FFFF), 20, 0.21f),
)

private val FestiveCardShape = RoundedCornerShape(28.dp)
private val FestiveNamePlateShape = RoundedCornerShape(22.dp)
private val FestiveBorderBrush = Brush.linearGradient(
    listOf(Color(0xFFFFD54F), Color(0xFFFF4081), Color(0xFF00E5FF), Color(0xFFFFAB00)),
)
private val FestiveSkyBrush = Brush.verticalGradient(
    listOf(Color(0xFF07051A), Color(0xFF140B33), Color(0xFF260F46), Color(0xFF120829)),
)
private val FestiveDividerBrush = Brush.horizontalGradient(
    listOf(Color.Transparent, Color(0xFFFFD54F), Color(0xFFFF4081), Color(0xFF00E5FF), Color.Transparent),
)

@Composable
private fun FestiveCelebrationDialog(onDismiss: () -> Unit) {
    val openedAtMs = remember { SystemClock.uptimeMillis() }
    val timeSec = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var startNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                timeSec.floatValue = (frameNanos - startNanos) / 1_000_000_000f
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBackdropBlurEffect(radiusDp = 24.dp)
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val up = waitForUpOrCancellation()
                        if (up != null && SystemClock.uptimeMillis() - openedAtMs > 350L) onDismiss()
                    }
                }
                .safeDrawingPadding()
                .padding(horizontal = 22.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .height(430.dp)
                    .clip(FestiveCardShape)
                    .background(FestiveSkyBrush)
                    .border(1.5.dp, FestiveBorderBrush, FestiveCardShape)
                    .pointerInput(Unit) {
                        // Consume taps inside the card so only outside taps or Close dismiss it.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            waitForUpOrCancellation()?.consume()
                        }
                    },
            ) {
                // Full-card 120 Hz Canvas Diwali shots & twinkling night sky
                Canvas(Modifier.fillMaxSize()) {
                    val t = timeSec.floatValue
                    val w = size.width
                    val h = size.height
                    val minDim = w.coerceAtMost(h)

                    // Subtle twinkling background stars
                    for (s in 0 until 26) {
                        val sx = ((s * 73 + 19) % 94 + 3) / 100f * w
                        val sy = ((s * 41 + 11) % 86 + 5) / 100f * h
                        val twinkle = 0.25f + 0.75f * ((sin(t * (2.2f + (s % 5) * 0.55f) + s * 1.3f) + 1f) * 0.5f)
                        val starColor = when (s % 4) {
                            0 -> Color(0xFFFFF59D)
                            1 -> Color(0xFFFF80AB)
                            2 -> Color(0xFF84FFFF)
                            else -> Color.White
                        }
                        drawCircle(
                            color = starColor.copy(alpha = 0.55f * twinkle),
                            radius = (1.1f + (s % 3) * 0.75f).dp.toPx(),
                            center = Offset(sx, sy),
                        )
                    }

                    // Staggered Diwali aerial shots: launch trail -> flash -> colorful starbursts
                    for (shot in FestiveShots) {
                        val cycle = ((t + shot.phaseSec) % shot.periodSec) / shot.periodSec
                        val cx = shot.xFrac * w
                        val cy = shot.yFrac * h

                        if (cycle < 0.26f) {
                            // Phase 1: Rising shot from bottom
                            val p = cycle / 0.26f
                            val ease = 1f - (1f - p) * (1f - p)
                            val startY = h * 0.96f
                            val curY = startY + (cy - startY) * ease
                            val tailY = (curY + h * 0.11f * (1f - p * 0.45f)).coerceAtMost(h)
                            val wobble = sin(p * 8f) * 3.dp.toPx()
                            drawLine(
                                brush = Brush.verticalGradient(
                                    listOf(shot.primary, Color(0xFFFF9100).copy(alpha = 0.45f), Color.Transparent),
                                    startY = curY,
                                    endY = tailY,
                                ),
                                start = Offset(cx + wobble, curY),
                                end = Offset(cx, tailY),
                                strokeWidth = 2.6.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            drawCircle(
                                color = shot.primary.copy(alpha = 0.45f),
                                radius = 7.dp.toPx(),
                                center = Offset(cx + wobble, curY),
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 2.6.dp.toPx(),
                                center = Offset(cx + wobble, curY),
                            )
                        } else {
                            // Phase 2 & 3: Burst flash + expanding colorful rays with gravity droop
                            val p = ((cycle - 0.26f) / 0.74f).coerceIn(0f, 1f)
                            val inv = 1f - p
                            val spread = 1f - inv * inv * inv
                            val maxR = minDim * shot.maxRadiusFrac
                            val rOuter = maxR * spread
                            val rTail = maxR * (spread - 0.22f).coerceAtLeast(0f)
                            val droop = p * p * 34.dp.toPx()
                            val fade = (1f - p * p).coerceIn(0f, 1f)

                            if (p < 0.22f) {
                                val flashAlpha = ((0.22f - p) / 0.22f).coerceIn(0f, 1f)
                                drawCircle(
                                    color = shot.primary.copy(alpha = 0.36f * flashAlpha),
                                    radius = maxR * 0.48f * (0.5f + p * 2f),
                                    center = Offset(cx, cy),
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.75f * flashAlpha),
                                    radius = 10.dp.toPx() * flashAlpha,
                                    center = Offset(cx, cy),
                                )
                            }

                            val stepRad = (2.0 * PI) / shot.rays
                            for (i in 0 until shot.rays) {
                                val angle = i * stepRad + (if (i % 2 == 0) 0.0 else 0.08)
                                val cosA = cos(angle).toFloat()
                                val sinA = sin(angle).toFloat()
                                val lenScale = if (i % 2 == 0) 1f else 0.76f
                                val headX = cx + cosA * rOuter * lenScale
                                val headY = cy + sinA * rOuter * lenScale + droop * lenScale
                                val tailX = cx + cosA * rTail * lenScale
                                val tailY = cy + sinA * rTail * lenScale + droop * 0.65f * lenScale
                                val sparkCol = if (i % 2 == 0) shot.primary else shot.secondary
                                val shimmer = 0.65f + 0.35f * sin(t * 18f + i * 1.9f)
                                val a = (fade * shimmer).coerceIn(0f, 1f)

                                drawLine(
                                    color = sparkCol.copy(alpha = a * 0.78f),
                                    start = Offset(tailX, tailY),
                                    end = Offset(headX, headY),
                                    strokeWidth = (2.2f * inv + 0.8f).dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                drawCircle(
                                    color = sparkCol.copy(alpha = a * 0.36f),
                                    radius = (4.6f * inv + 1.4f).dp.toPx(),
                                    center = Offset(headX, headY),
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = a * 0.92f),
                                    radius = (1.8f * inv + 0.6f).dp.toPx(),
                                    center = Offset(headX, headY),
                                )
                            }

                            // Inner complementary sparkle ring
                            val innerCount = (shot.rays / 2).coerceAtLeast(8)
                            val innerStep = (2.0 * PI) / innerCount
                            val rInner = maxR * 0.46f * spread
                            for (j in 0 until innerCount) {
                                val angle = j * innerStep + 0.25
                                val ix = cx + cos(angle).toFloat() * rInner
                                val iy = cy + sin(angle).toFloat() * rInner + droop * 0.55f
                                val a = (fade * 0.88f).coerceIn(0f, 1f)
                                drawCircle(
                                    color = shot.secondary.copy(alpha = a),
                                    radius = (2.2f * inv + 0.7f).dp.toPx(),
                                    center = Offset(ix, iy),
                                )
                            }
                        }
                    }
                }

                // Foreground festive nameplate & diya emblem
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Spacer(Modifier.height(10.dp))

                    Column(
                        Modifier.fillMaxWidth()
                            .clip(FestiveNamePlateShape)
                            .background(Color(0xFF0E0826).copy(alpha = 0.68f))
                            .border(1.dp, FestiveBorderBrush, FestiveNamePlateShape)
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Glowing Diya emblem
                        Canvas(Modifier.size(56.dp)) {
                            val t = timeSec.floatValue
                            val flicker = sin(t * 9f) * 1.4.dp.toPx()
                            val cx = size.width / 2f
                            // Warm radial aura behind flame
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color(0xFFFFD54F).copy(alpha = 0.52f), Color(0xFFFF6D00).copy(alpha = 0.16f), Color.Transparent),
                                    center = Offset(cx, size.height * 0.36f),
                                    radius = size.width * 0.48f,
                                ),
                                radius = size.width * 0.48f,
                                center = Offset(cx, size.height * 0.36f),
                            )
                            // Outer saffron flame
                            val outerFlame = Path().apply {
                                moveTo(cx, size.height * 0.54f)
                                cubicTo(
                                    cx - size.width * 0.17f, size.height * 0.42f,
                                    cx - size.width * 0.10f, size.height * 0.22f,
                                    cx + flicker * 0.4f, size.height * 0.10f,
                                )
                                cubicTo(
                                    cx + size.width * 0.11f, size.height * 0.22f,
                                    cx + size.width * 0.17f, size.height * 0.42f,
                                    cx, size.height * 0.54f,
                                )
                                close()
                            }
                            drawPath(
                                path = outerFlame,
                                brush = Brush.verticalGradient(listOf(Color(0xFFFFF59D), Color(0xFFFFB300), Color(0xFFFF5722))),
                            )
                            // Inner bright core
                            drawCircle(
                                color = Color.White.copy(alpha = 0.90f),
                                radius = 4.2.dp.toPx(),
                                center = Offset(cx, size.height * 0.40f),
                            )
                            // Golden terracotta diya bowl
                            val bowl = Path().apply {
                                moveTo(cx - size.width * 0.34f, size.height * 0.58f)
                                quadraticTo(cx, size.height * 0.68f, cx + size.width * 0.34f, size.height * 0.58f)
                                cubicTo(
                                    cx + size.width * 0.26f, size.height * 0.86f,
                                    cx - size.width * 0.26f, size.height * 0.86f,
                                    cx - size.width * 0.34f, size.height * 0.58f,
                                )
                                close()
                            }
                            drawPath(
                                path = bowl,
                                brush = Brush.horizontalGradient(
                                    listOf(Color(0xFFD84315), Color(0xFFFF9800), Color(0xFFFFD54F), Color(0xFFFF9800), Color(0xFFD84315)),
                                ),
                            )
                        }

                        PinkText(
                            text = "Subarna Madakami",
                            style = PinkType.title.copy(
                                fontSize = 26.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                            ),
                            color = Color(0xFFFFE082),
                            textAlign = TextAlign.Center,
                        )

                        Box(
                            Modifier.fillMaxWidth(0.72f)
                                .height(2.dp)
                                .background(FestiveDividerBrush),
                        )
                    }

                    Box(
                        Modifier.clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color(0xFFFFD54F).copy(alpha = 0.55f), CircleShape)
                            .pressScaleClickable(shape = CircleShape, onClick = onDismiss)
                            .padding(horizontal = 26.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        PinkText(
                            text = stringResource(R.string.ob_close),
                            style = PinkType.headline,
                            color = Color(0xFFFFF8E1),
                        )
                    }
                }
            }
        }
    }
}
