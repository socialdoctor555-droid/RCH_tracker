package org.rch.register.ui.main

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.rch.register.R
import org.rch.register.data.backup.AutoBackupManager
import org.rch.register.data.db.AreaEntity
import org.rch.register.data.sync.InviteCodeHelper
import org.rch.register.data.sync.AreaAshaFormatter
import org.rch.register.data.sync.DeviceLimitException
import org.rch.register.data.sync.StaffProfile
import org.rch.register.domain.InputValidators
import org.rch.register.data.sync.StaffRole
import org.rch.register.data.sync.SyncRunState
import org.rch.register.data.sync.SyncSessionState
import org.rch.register.di.AppContainer
import org.rch.register.security.RECOVERY_QUESTION_RES
import org.rch.register.ui.cupertino.*

private val SyncBannerShape = RoundedCornerShape(18.dp)
private val SyncCaptionTnum = PinkType.caption.copy(fontFeatureSettings = "tnum")
private val SyncActionTextStyle = PinkType.caption.copy(fontWeight = FontWeight.SemiBold)

@Composable
fun TeamSyncDashboardBar(
    sessionState: SyncSessionState,
    runState: SyncRunState,
    pendingCount: Int,
    syncConfigured: Boolean,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    if (!syncConfigured) return
    val c = Pink.colors
    val syncing = runState is SyncRunState.Syncing
    val errorMsg = (runState as? SyncRunState.Error)?.message ?: sessionState.lastError
    val hasError = sessionState.isSignedIn && !syncing && !errorMsg.isNullOrBlank()

    val tone = when {
        !sessionState.isSignedIn -> Tone(c.accentDeep, c.accentSoft)
        hasError -> c.highRisk
        pendingCount > 0 -> c.ancMissed
        else -> c.hbnc
    }
    val icon = if (hasError) R.drawable.ic_warning else R.drawable.ic_sync

    val nowMs = remember(sessionState.lastSyncedAt, runState, pendingCount) { System.currentTimeMillis() }
    val profile = sessionState.profile
    val roleLabel = when (profile?.role) {
        StaffRole.ANM -> "ANM"
        StaffRole.ASHA -> "ASHA"
        null -> ""
    }
    val whoLabel = remember(profile) {
        if (profile == null) ""
        else listOfNotNull(
            roleLabel.takeIf { it.isNotEmpty() },
            profile.fullName.takeIf { it.isNotBlank() },
            profile.teamName.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }

    val title = when {
        !sessionState.isSignedIn -> stringResource(R.string.sync_banner_setup_title)
        syncing -> stringResource(R.string.sync_banner_syncing)
        hasError -> stringResource(R.string.sync_banner_error_title)
        pendingCount > 0 -> stringResource(R.string.sync_banner_pending_title, pendingCount)
        else -> stringResource(R.string.sync_banner_up_to_date)
    }

    val subtitle = when {
        !sessionState.isSignedIn -> stringResource(R.string.sync_banner_setup_sub)
        hasError -> errorMsg.orEmpty()
        sessionState.lastSyncedAt > 0L -> stringResource(
            R.string.sync_banner_last_sub,
            whoLabel,
            AutoBackupManager.formatTimeAgo((nowMs - sessionState.lastSyncedAt).coerceAtLeast(0L)),
        )
        else -> stringResource(R.string.sync_banner_never_sub, whoLabel)
    }

    Row(
        Modifier.fillMaxWidth()
            .pressScaleClickable(pressedScale = 0.985f, shape = SyncBannerShape, onClick = onOpenSettings)
            .background(c.surface)
            .border(
                width = if (hasError) 1.dp else 0.5.dp,
                color = if (hasError) c.highRisk.ink.copy(alpha = 0.45f)
                else if (c.isDark) c.hairline else tone.ink.copy(alpha = 0.22f),
                shape = SyncBannerShape,
            )
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconBadge(icon, tone, size = 34.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PinkText(title, style = PinkType.subhead, color = if (hasError) c.highRisk.ink else c.textPrimary)
            PinkText(subtitle, style = SyncCaptionTnum, color = c.textSecondary, maxLines = 2)
        }
        val actionLabel = when {
            !sessionState.isSignedIn -> stringResource(R.string.sync_banner_setup_btn)
            syncing -> stringResource(R.string.sync_syncing_btn)
            else -> stringResource(R.string.sync_now_btn)
        }
        val actionTone = if (hasError) c.highRisk else Tone(c.accentDeep, c.accentSoft)
        Row(
            Modifier.heightIn(min = 32.dp)
                .pressScaleClickable(
                    enabled = !syncing,
                    onClickLabel = actionLabel,
                    shape = CircleShape,
                    onClick = if (sessionState.isSignedIn) onSyncNow else onOpenSettings,
                )
                .background(actionTone.fill)
                .then(
                    if (c.isDark) Modifier.border(0.5.dp, actionTone.ink.copy(alpha = 0.35f), CircleShape)
                    else Modifier,
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (syncing) {
                CupertinoSpinner(size = 14.dp)
            } else {
                PinkIcon(R.drawable.ic_sync, null, tint = actionTone.ink, size = 15.dp)
            }
            PinkText(actionLabel, style = SyncActionTextStyle, color = actionTone.ink, maxLines = 1)
        }
    }
}

@Composable
fun TeamSyncSettingsSection(
    container: AppContainer,
    areas: List<AreaEntity>,
    onMessage: (String, Boolean) -> Unit,
) {
    val session by container.syncManager.sessionState.collectAsStateWithLifecycle()
    val runState by container.syncManager.runState.collectAsStateWithLifecycle()
    val pendingCount by container.repository.pendingSyncCount.collectAsStateWithLifecycle(initialValue = 0)
    val scope = rememberCoroutineScope()
    val c = Pink.colors
    val syncing = runState is SyncRunState.Syncing

    var showSignIn by rememberSaveable { mutableStateOf(false) }
    var showPassphrase by rememberSaveable { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }

    val syncOkFmt = stringResource(R.string.sync_result_ok)
    val syncFailFmt = stringResource(R.string.sync_result_failed)
    val passphraseSavedFmt = stringResource(R.string.sync_passphrase_saved)
    val nowMs = remember(session.lastSyncedAt, runState) { System.currentTimeMillis() }
    val profile = session.profile

    InsetGroupedSection(header = stringResource(R.string.sync_settings_header)) {
        if (!container.syncConfig.isConfigured) {
            row(58.dp) {
                GroupedRow(
                    title = stringResource(R.string.sync_not_configured_title),
                    subtitle = stringResource(R.string.sync_not_configured_sub),
                    icon = R.drawable.ic_warning,
                    iconTone = c.ancMissed,
                    showChevron = false,
                )
            }
        } else if (!session.isSignedIn || profile == null) {
            row(58.dp) {
                GroupedRow(
                    title = stringResource(R.string.sync_signed_out_title),
                    subtitle = stringResource(R.string.sync_signed_out_sub_v5),
                    icon = R.drawable.ic_sync,
                    iconTone = c.hbnc,
                    showChevron = false,
                )
            }
            row {
                Box(Modifier.padding(12.dp)) {
                    CupertinoButton(
                        text = stringResource(R.string.sync_sign_in_btn_v5),
                        onClick = { showSignIn = true },
                        modifier = Modifier.fillMaxWidth(),
                        kind = ButtonKind.PRIMARY,
                        icon = R.drawable.ic_sync,
                    )
                }
            }
        } else {
            val lastLabel = if (session.lastSyncedAt > 0L) {
                AutoBackupManager.formatTimeAgo((nowMs - session.lastSyncedAt).coerceAtLeast(0L))
            } else {
                "Not synced yet"
            }
            row(58.dp) {
                GroupedRow(
                    title = profile.teamName.ifBlank { "Sub-Centre" },
                    subtitle = stringResource(
                        R.string.prof_sync_settings_sub,
                        session.teamKeyFingerprint.ifBlank { "—" },
                        lastLabel,
                    ),
                    icon = R.drawable.ic_sync,
                    iconTone = if (session.lastError != null) c.highRisk else c.hbnc,
                    showChevron = false,
                    trailing = {
                        when {
                            syncing -> CupertinoSpinner(size = 18.dp)
                            session.lastError != null -> Pill(stringResource(R.string.sync_error_pill), c.highRisk)
                            pendingCount > 0 -> Pill(stringResource(R.string.sync_pending_pill, pendingCount), c.ancMissed)
                            else -> Pill(stringResource(R.string.sync_synced_pill), c.noRisk)
                        }
                    },
                )
            }
            session.lastError?.let { err ->
                row {
                    PinkText(
                        err,
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        PinkType.footnote,
                        c.highRisk.ink,
                    )
                }
            }
            if (profile.role == StaffRole.ANM) {
                row(58.dp) {
                    GroupedRow(
                        title = stringResource(R.string.sync_autoclean_title),
                        subtitle = stringResource(R.string.sync_autoclean_sub),
                        showChevron = false,
                        trailing = {
                            CupertinoSwitch(
                                checked = session.autoCleanCloudPhotos,
                                enabled = !syncing,
                                onCheckedChange = { container.syncManager.setAutoCleanCloudPhotos(it) },
                            )
                        },
                    )
                }
            }
            row {
                Box(Modifier.padding(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CupertinoButton(
                            text = stringResource(if (syncing) R.string.sync_syncing_btn else R.string.sync_now_btn),
                            onClick = {
                                scope.launch {
                                    val res = container.syncManager.syncNow()
                                    if (res.ok) {
                                        val baseMsg = String.format(syncOkFmt, res.pulled, res.pushed, res.photosUploaded)
                                        val extra = buildList {
                                            if (res.photosBackedUp > 0) add("${res.photosBackedUp} backed up locally")
                                            if (res.photosRequested > 0) add("${res.photosRequested} requested from team")
                                        }
                                        val finalMsg = if (extra.isEmpty()) baseMsg else "$baseMsg · ${extra.joinToString(" · ")}"
                                        onMessage(finalMsg, false)
                                    } else {
                                        onMessage(
                                            String.format(syncFailFmt, res.error ?: "Unknown error"),
                                            true,
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            kind = ButtonKind.PRIMARY,
                            enabled = !syncing,
                            icon = R.drawable.ic_sync,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CupertinoButton(
                                text = stringResource(R.string.sync_change_passphrase_btn),
                                onClick = { showPassphrase = true },
                                modifier = Modifier.weight(1f),
                                kind = ButtonKind.SOFT,
                                enabled = !syncing,
                            )
                            CupertinoButton(
                                text = stringResource(R.string.sync_sign_out_btn),
                                onClick = { showSignOutConfirm = true },
                                modifier = Modifier.weight(1f),
                                kind = ButtonKind.DESTRUCTIVE,
                                enabled = !syncing,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSignIn) {
        TeamSyncSignInSheet(
            container = container,
            onDismiss = { showSignIn = false },
            onSignedIn = { msg, isErr ->
                showSignIn = false
                onMessage(msg, isErr)
            },
        )
    }

    if (showPassphrase) {
        TeamPassphraseSheet(
            container = container,
            onDismiss = { showPassphrase = false },
            onSaved = { fp ->
                showPassphrase = false
                onMessage(String.format(passphraseSavedFmt, fp), false)
            },
        )
    }

    if (showSignOutConfirm) {
        CupertinoSheet(
            visible = true,
            onDismiss = { showSignOutConfirm = false },
            title = stringResource(R.string.sync_signout_title),
        ) {
            PinkText(
                stringResource(R.string.sync_signout_body),
                style = PinkType.footnote,
                color = c.textSecondary,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    { showSignOutConfirm = false },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                )
                CupertinoButton(
                    stringResource(R.string.sync_sign_out_btn),
                    {
                        showSignOutConfirm = false
                        scope.launch { container.syncManager.signOut() }
                    },
                    Modifier.weight(1f),
                    ButtonKind.DESTRUCTIVE,
                )
            }
        }
    }


}

@Composable
private fun TeamSyncSignInSheet(
    container: AppContainer,
    onDismiss: () -> Unit,
    onSignedIn: (String, Boolean) -> Unit,
) {
    val c = Pink.colors
    val scope = rememberCoroutineScope()
    var modeTab by rememberSaveable { mutableStateOf(0) } // 0=Sign in, 1=New ANM, 2=Join code
    var teamName by rememberSaveable { mutableStateOf("") }
    var fullName by rememberSaveable { mutableStateOf("") }
    var inviteCode by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var passphraseAgain by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var infoBanner by remember { mutableStateOf<String?>(null) }
    var showForgotSheet by rememberSaveable { mutableStateOf(false) }
    var deviceLimitDevices by remember { mutableStateOf<List<String>?>(null) }
    var deviceLimitMax by remember { mutableIntStateOf(InputValidators.MAX_DEVICES_PER_ACCOUNT) }
    var recoveryExpanded by rememberSaveable { mutableStateOf(false) }
    var recQIdx by rememberSaveable { mutableIntStateOf(0) }
    var pickingRecQ by remember { mutableStateOf(false) }
    var recAnswer by remember { mutableStateOf("") }
    val allRecQuestions = RECOVERY_QUESTION_RES.map { stringResource(it) }
    val selectedRecQuestion = allRecQuestions.getOrElse(recQIdx) { allRecQuestions.first() }
    val resetSuccessMsg = stringResource(R.string.rec_reset_success)

    val tSignIn = stringResource(R.string.sync_tab_signin)
    val tNewAnm = stringResource(R.string.sync_tab_new_anm)
    val tJoin = stringResource(R.string.sync_tab_join)
    val modeOptions = remember(tSignIn, tNewAnm, tJoin) { listOf(tSignIn, tNewAnm, tJoin) }

    val syncOkFmt = stringResource(R.string.sync_result_ok)
    val syncFailFmt = stringResource(R.string.sync_result_failed)

    val canSubmit = !busy &&
        email.contains("@") &&
        passphrase.length >= 8 &&
        when (modeTab) {
            0 -> password.isNotEmpty()
            1 -> teamName.trim().length >= 2 &&
                fullName.trim().length >= 2 &&
                InputValidators.isValidPasswordLength(password) &&
                passphrase == passphraseAgain
            else -> InviteCodeHelper.isValid(inviteCode) &&
                fullName.trim().length >= 2 &&
                InputValidators.isValidPasswordLength(password)
        }

    CupertinoSheet(
        visible = true,
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.sync_signin_title),
    ) {
        Column(
            Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CupertinoSegmentedControl(
                options = modeOptions,
                selected = modeTab,
                onSelect = { if (!busy) { modeTab = it; error = null } },
            )
            PinkText(
                stringResource(
                    when (modeTab) {
                        1 -> R.string.sync_new_anm_hint
                        2 -> R.string.sync_join_hint
                        else -> R.string.sync_signin_hint
                    },
                ),
                style = PinkType.footnote,
                color = c.textSecondary,
            )
            if (modeTab == 2) {
                CupertinoTextField(
                    value = inviteCode,
                    onValueChange = { inviteCode = it.uppercase(); error = null },
                    label = stringResource(R.string.sync_invite_code_label),
                    placeholder = stringResource(R.string.sync_invite_code_placeholder),
                    enabled = !busy,
                )
            }
            if (modeTab == 1) {
                CupertinoTextField(
                    value = teamName,
                    onValueChange = { teamName = it; error = null },
                    label = stringResource(R.string.sync_team_name_label),
                    placeholder = stringResource(R.string.sync_team_name_placeholder),
                    enabled = !busy,
                )
            }
            if (modeTab == 1 || modeTab == 2) {
                CupertinoTextField(
                    value = fullName,
                    onValueChange = { fullName = InputValidators.filterPersonName(it, 60); error = null },
                    label = stringResource(R.string.sync_full_name_label),
                    placeholder = stringResource(R.string.sync_full_name_placeholder),
                    enabled = !busy,
                )
            }
            CupertinoTextField(
                value = email,
                onValueChange = { email = it; error = null },
                label = stringResource(R.string.sync_email_label),
                placeholder = stringResource(R.string.sync_email_placeholder),
                enabled = !busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            if (modeTab == 1 || modeTab == 2) {
                PinkText(
                    stringResource(R.string.sync_login_id_tip),
                    style = PinkType.caption,
                    color = c.textTertiary,
                )
            }
            CupertinoTextField(
                value = password,
                onValueChange = { v ->
                    if (modeTab == 0 || v.length <= InputValidators.PASSWORD_MAX_LENGTH) {
                        password = v
                        error = null
                    }
                },
                label = stringResource(
                    if (modeTab == 0) R.string.sync_password_label else R.string.sync_password_min_label,
                ),
                enabled = !busy,
                visualTransformation = PasswordVisualTransformation(),
            )
            CupertinoTextField(
                value = passphrase,
                onValueChange = { passphrase = it; error = null },
                label = stringResource(R.string.sync_passphrase_label),
                enabled = !busy,
                visualTransformation = PasswordVisualTransformation(),
            )
            if (modeTab == 1) {
                CupertinoTextField(
                    value = passphraseAgain,
                    onValueChange = { passphraseAgain = it; error = null },
                    label = stringResource(R.string.sync_passphrase_again),
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                )
            }
            PinkText(
                stringResource(R.string.sync_passphrase_tip),
                style = PinkType.caption,
                color = c.textSecondary,
            )
            if (modeTab == 0) {
                CupertinoButton(
                    text = stringResource(R.string.rec_forgot_btn),
                    onClick = { showForgotSheet = true },
                    modifier = Modifier.fillMaxWidth(),
                    kind = ButtonKind.SOFT,
                    enabled = !busy,
                )
            } else {
                CollapsibleGroupedSection(
                    title = stringResource(R.string.rec_signup_optional_title),
                    expanded = recoveryExpanded,
                    onToggle = { recoveryExpanded = !recoveryExpanded },
                    badgeText = stringResource(R.string.rec_signup_optional_badge),
                    badgeTone = c.hbnc,
                ) {
                    row {
                        PinkText(
                            stringResource(R.string.rec_signup_optional_hint),
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                            PinkType.caption,
                            c.textSecondary,
                        )
                    }
                    row {
                        GroupedRow(
                            title = stringResource(R.string.pin_recovery_pick_question),
                            subtitle = selectedRecQuestion,
                            onClick = { if (!busy) pickingRecQ = true },
                        )
                    }
                    row {
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            CupertinoTextField(
                                value = recAnswer,
                                onValueChange = { recAnswer = it; error = null },
                                label = stringResource(R.string.pin_recovery_answer_label),
                                placeholder = stringResource(R.string.pin_recovery_answer_placeholder),
                                enabled = !busy,
                            )
                        }
                    }
                }
            }
            infoBanner?.let { msg ->
                PinkText(msg, style = PinkType.footnote, color = c.noRisk.ink)
            }
            error?.let { msg ->
                PinkText(msg, style = PinkType.footnote, color = c.highRisk.ink)
            }
            if (busy) {
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), Alignment.Center) {
                    CupertinoSpinner(size = 24.dp)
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
                    text = stringResource(
                        when (modeTab) {
                            1 -> R.string.sync_create_subcentre_btn
                            2 -> R.string.sync_join_subcentre_btn
                            else -> R.string.sync_signin_action
                        },
                    ),
                    onClick = {
                        busy = true
                        error = null
                        val passChars = passphrase.toCharArray()
                        val em = email.trim()
                        val pw = password
                        val tName = teamName.trim()
                        val fName = fullName.trim()
                        val invCode = inviteCode.trim()
                        scope.launch {
                            val optQ = if (recAnswer.trim().length >= 2) selectedRecQuestion else null
                            val optA = recAnswer.trim().takeIf { it.length >= 2 }
                            val res = when (modeTab) {
                                1 -> container.syncManager.createSubCentreAndSignIn(tName, fName, em, pw, passChars, optQ, optA)
                                2 -> container.syncManager.joinWithInviteAndSignIn(invCode, fName, em, pw, passChars, optQ, optA)
                                else -> container.syncManager.signIn(em, pw, passChars)
                            }
                            if (res.isSuccess) {
                                password = ""
                                passphrase = ""
                                passphraseAgain = ""
                                val syncRes = container.syncManager.syncNow()
                                busy = false
                                if (syncRes.ok) {
                                    val baseMsg = String.format(syncOkFmt, syncRes.pulled, syncRes.pushed, syncRes.photosUploaded)
                                    val extra = buildList {
                                        if (syncRes.photosBackedUp > 0) add("${syncRes.photosBackedUp} backed up locally")
                                        if (syncRes.photosRequested > 0) add("${syncRes.photosRequested} requested from team")
                                    }
                                    onSignedIn(
                                        if (extra.isEmpty()) baseMsg else "$baseMsg · ${extra.joinToString(" · ")}",
                                        false,
                                    )
                                } else {
                                    onSignedIn(
                                        String.format(syncFailFmt, syncRes.error ?: "Signed in, sync pending"),
                                        true,
                                    )
                                }
                            } else {
                                busy = false
                                val ex = res.exceptionOrNull()
                                if (ex is DeviceLimitException && modeTab == 0) {
                                    deviceLimitMax = ex.maxDevices
                                    deviceLimitDevices = ex.activeDevices
                                } else {
                                    error = ex?.message ?: "Request failed."
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.PRIMARY,
                    enabled = canSubmit,
                )
            }
        }
    }

    deviceLimitDevices?.let { activeDevs ->
        CupertinoSheet(
            visible = true,
            onDismiss = { if (!busy) deviceLimitDevices = null },
            title = stringResource(R.string.v5_device_limit_title),
        ) {
            PinkText(
                stringResource(R.string.v5_device_limit_body, activeDevs.size.coerceAtLeast(deviceLimitMax), deviceLimitMax),
                style = PinkType.footnote,
                color = c.textSecondary,
            )
            if (activeDevs.isNotEmpty()) {
                InsetGroupedSection(header = stringResource(R.string.v5_device_limit_active_header)) {
                    activeDevs.forEach { devName ->
                        row {
                            GroupedRow(
                                title = devName,
                                icon = R.drawable.ic_phone,
                                showChevron = false,
                            )
                        }
                    }
                }
            }
            if (busy) {
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), Alignment.Center) {
                    CupertinoSpinner(size = 24.dp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    { deviceLimitDevices = null },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                    enabled = !busy,
                )
                CupertinoButton(
                    stringResource(R.string.v5_device_limit_confirm),
                    {
                        busy = true
                        error = null
                        val passChars = passphrase.toCharArray()
                        val em = email.trim()
                        val pw = password
                        scope.launch {
                            val res = container.syncManager.signIn(em, pw, passChars, forceLogoutOtherDevices = true)
                            if (res.isSuccess) {
                                deviceLimitDevices = null
                                password = ""
                                passphrase = ""
                                passphraseAgain = ""
                                val syncRes = container.syncManager.syncNow()
                                busy = false
                                if (syncRes.ok) {
                                    val baseMsg = String.format(syncOkFmt, syncRes.pulled, syncRes.pushed, syncRes.photosUploaded)
                                    val extra = buildList {
                                        if (syncRes.photosBackedUp > 0) add("${syncRes.photosBackedUp} backed up locally")
                                        if (syncRes.photosRequested > 0) add("${syncRes.photosRequested} requested from team")
                                    }
                                    onSignedIn(
                                        if (extra.isEmpty()) baseMsg else "$baseMsg · ${extra.joinToString(" · ")}",
                                        false,
                                    )
                                } else {
                                    onSignedIn(
                                        String.format(syncFailFmt, syncRes.error ?: "Signed in, sync pending"),
                                        true,
                                    )
                                }
                            } else {
                                busy = false
                                deviceLimitDevices = null
                                error = res.exceptionOrNull()?.message ?: "Sign in failed."
                            }
                        }
                    },
                    Modifier.weight(1f),
                    ButtonKind.DESTRUCTIVE,
                    enabled = !busy,
                )
            }
        }
    }

    if (showForgotSheet) {
        AccountRecoverySheet(
            container = container,
            initialEmail = email,
            onDismiss = { showForgotSheet = false },
            onPasswordResetSuccess = { resetEmail ->
                showForgotSheet = false
                email = resetEmail
                password = ""
                error = null
                infoBanner = resetSuccessMsg
            },
        )
    }

    if (pickingRecQ) {
        CupertinoSheet(
            visible = true,
            onDismiss = { pickingRecQ = false },
            title = stringResource(R.string.pin_recovery_pick_question),
        ) {
            Column(
                Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InsetGroupedSection {
                    allRecQuestions.forEachIndexed { idx, qText ->
                        row {
                            GroupedRow(
                                title = qText,
                                showChevron = false,
                                trailing = if (idx == recQIdx) {
                                    { PinkIcon(R.drawable.ic_check, null, tint = c.accentDeep, size = 18.dp) }
                                } else null,
                                onClick = { recQIdx = idx; pickingRecQ = false },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TeamPassphraseSheet(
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
        title = stringResource(R.string.sync_passphrase_title),
    ) {
        PinkText(
            stringResource(R.string.sync_passphrase_tip),
            style = PinkType.footnote,
            color = c.textSecondary,
        )
        CupertinoTextField(
            value = pass1,
            onValueChange = { pass1 = it; error = null },
            label = stringResource(R.string.sync_passphrase_label),
            enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
        )
        CupertinoTextField(
            value = pass2,
            onValueChange = { pass2 = it; error = null },
            label = stringResource(R.string.sync_passphrase_again),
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
                text = stringResource(R.string.action_save),
                onClick = {
                    busy = true
                    val chars = pass1.toCharArray()
                    scope.launch {
                        val res = container.syncManager.updateTeamPassphrase(chars)
                        busy = false
                        if (res.isSuccess) {
                            pass1 = ""
                            pass2 = ""
                            onSaved(res.getOrThrow())
                        } else {
                            error = res.exceptionOrNull()?.message ?: "Could not update passphrase."
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                kind = ButtonKind.PRIMARY,
                enabled = !busy && pass1.length >= 8 && pass1 == pass2,
            )
        }
    }
}

@Composable
fun StaffManageSheet(
    container: AppContainer,
    areas: List<AreaEntity>,
    onDismiss: () -> Unit,
) {
    val c = Pink.colors
    val scope = rememberCoroutineScope()
    val myProfile = container.syncManager.sessionState.value.profile
    val myUserId = myProfile?.userId
    val teamName = myProfile?.teamName.orEmpty()
    var tab by rememberSaveable { mutableStateOf(0) } // 0 = Staff, 1 = Invites
    var staff by remember { mutableStateOf<List<StaffProfile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var assigningStaff by remember { mutableStateOf<StaffProfile?>(null) }
    var promotingStaff by remember { mutableStateOf<StaffProfile?>(null) }

    val tMembers = stringResource(R.string.sync_staff_tab_members)
    val tInvites = stringResource(R.string.sync_staff_tab_invites)
    val tabOptions = remember(tMembers, tInvites) { listOf(tMembers, tInvites) }

    val updatedText = stringResource(R.string.sync_staff_updated)
    val allAreasLabel = stringResource(R.string.sync_staff_all_areas)
    val unassignedLabel = stringResource(R.string.sync_staff_unassigned)
    val makeAnmLabel = stringResource(R.string.sync_staff_make_anm)
    val makeAshaLabel = stringResource(R.string.sync_staff_make_asha)

    val areaByUuid = remember(areas) { areas.associateBy { it.recordUuid } }

    fun reload() {
        loading = true
        errorMsg = null
        scope.launch {
            val res = container.syncManager.listTeamStaff()
            loading = false
            if (res.isSuccess) staff = res.getOrThrow()
            else errorMsg = res.exceptionOrNull()?.message ?: "Failed to load staff."
        }
    }

    LaunchedEffect(Unit) { reload() }

    CupertinoSheet(
        visible = true,
        onDismiss = onDismiss,
        title = stringResource(R.string.sync_staff_title),
    ) {
        CupertinoSegmentedControl(
            options = tabOptions,
            selected = tab,
            onSelect = { tab = it; statusMsg = null; errorMsg = null },
        )

        if (tab == 1) {
            InvitesManageContent(container = container, teamName = teamName, areas = areas)
        } else {
            val activeAnmsCount = remember(staff) { AreaAshaFormatter.countActiveAnms(staff) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(
                    stringResource(R.string.v5_team_capacity_pill_anm, activeAnmsCount),
                    if (activeAnmsCount >= InputValidators.MAX_CO_ANMS) c.ancMissed else Tone(c.accentDeep, c.accentSoft),
                )
                Pill(stringResource(R.string.v5_team_capacity_pill_asha), c.hbnc)
            }
            PinkText(
                stringResource(R.string.v5_team_equal_rights_hint),
                style = PinkType.footnote,
                color = c.textSecondary,
            )
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), Alignment.Center) {
                    CupertinoSpinner()
                }
            } else if (errorMsg != null) {
                PinkText(errorMsg.orEmpty(), style = PinkType.footnote, color = c.highRisk.ink)
                CupertinoButton(stringResource(R.string.auto_backup_retry), { reload() }, Modifier.fillMaxWidth(), ButtonKind.SOFT)
            } else if (staff.isEmpty()) {
                PinkText(stringResource(R.string.sync_staff_empty), style = PinkType.footnote, color = c.textSecondary)
            } else {
                Column(
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InsetGroupedSection {
                        staff.forEach { member ->
                            val areaName = when {
                                member.role == StaffRole.ANM -> allAreasLabel
                                member.assignedAreaUuid != null ->
                                    areaByUuid[member.assignedAreaUuid]?.name?.let(::displayName)
                                        ?: member.assignedAreaUuid.take(8)
                                else -> unassignedLabel
                            }
                            row {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            PinkText("${member.fullName} (${member.role.name})", style = PinkType.headline)
                                            PinkText(areaName, style = PinkType.footnote, color = c.textSecondary)
                                        }
                                        Pill(
                                            stringResource(if (member.isActive) R.string.sync_staff_active else R.string.sync_staff_revoked),
                                            if (member.isActive) c.noRisk else c.highRisk,
                                        )
                                    }
                                    if (member.userId != myUserId) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (member.role == StaffRole.ASHA) {
                                                CupertinoButton(
                                                    text = stringResource(R.string.sync_staff_assign_area),
                                                    onClick = { assigningStaff = member },
                                                    modifier = Modifier.weight(1f),
                                                    kind = ButtonKind.SOFT,
                                                )
                                            }
                                            CupertinoButton(
                                                text = if (member.role == StaffRole.ASHA) makeAnmLabel else makeAshaLabel,
                                                onClick = { promotingStaff = member },
                                                modifier = Modifier.weight(1f),
                                                kind = ButtonKind.SOFT,
                                            )
                                        }
                                        CupertinoButton(
                                            text = stringResource(
                                                if (member.isActive) R.string.sync_staff_revoke else R.string.sync_staff_reactivate,
                                            ),
                                            onClick = {
                                                scope.launch {
                                                    val res = container.syncManager.setStaffActive(member.userId, !member.isActive)
                                                    if (res.isSuccess) {
                                                        statusMsg = updatedText
                                                        reload()
                                                    } else {
                                                        errorMsg = res.exceptionOrNull()?.message
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            kind = if (member.isActive) ButtonKind.DESTRUCTIVE else ButtonKind.SOFT,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            statusMsg?.let { PinkText(it, style = PinkType.footnote, color = c.noRisk.ink) }
        }
        CupertinoButton(stringResource(R.string.ob_close), onDismiss, Modifier.fillMaxWidth(), ButtonKind.SOFT)
    }

    promotingStaff?.let { target ->
        val nextRole = if (target.role == StaffRole.ASHA) StaffRole.ANM else StaffRole.ASHA
        CupertinoSheet(
            visible = true,
            onDismiss = { promotingStaff = null },
            title = stringResource(R.string.sync_staff_promote_confirm_title, nextRole.name),
        ) {
            PinkText(
                stringResource(
                    if (nextRole == StaffRole.ANM) R.string.sync_staff_promote_anm_body else R.string.sync_staff_promote_asha_body,
                    target.fullName,
                ),
                style = PinkType.footnote,
                color = c.textSecondary,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    { promotingStaff = null },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                )
                CupertinoButton(
                    text = if (nextRole == StaffRole.ANM) makeAnmLabel else makeAshaLabel,
                    onClick = {
                        promotingStaff = null
                        scope.launch {
                            val res = container.syncManager.promoteStaffRole(target.userId, nextRole)
                            if (res.isSuccess) {
                                statusMsg = updatedText
                                reload()
                            } else {
                                errorMsg = res.exceptionOrNull()?.message
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.PRIMARY,
                )
            }
        }
    }

    assigningStaff?.let { target ->
        CupertinoSheet(
            visible = true,
            onDismiss = { assigningStaff = null },
            title = stringResource(R.string.sync_staff_pick_area_title, target.fullName),
        ) {
            if (areas.isEmpty()) {
                PinkText(
                    stringResource(R.string.sync_staff_sync_areas_first),
                    style = PinkType.footnote,
                    color = c.textSecondary,
                )
            } else {
                Column(
                    Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InsetGroupedSection {
                        row {
                            GroupedRow(
                                title = stringResource(R.string.sync_staff_clear_area),
                                showChevron = false,
                                trailing = if (target.assignedAreaUuid == null) {
                                    { PinkIcon(R.drawable.ic_check, null, tint = c.accentDeep, size = 18.dp) }
                                } else null,
                                onClick = {
                                    assigningStaff = null
                                    scope.launch {
                                        val res = container.syncManager.assignStaffArea(target.userId, null)
                                        if (res.isSuccess) {
                                            statusMsg = updatedText
                                            reload()
                                        } else {
                                            errorMsg = res.exceptionOrNull()?.message
                                        }
                                    }
                                },
                            )
                        }
                        val countsExclTarget = AreaAshaFormatter.countActiveAshasPerArea(staff, excludeUserId = target.userId)
                        areas.forEach { area ->
                            val selected = target.assignedAreaUuid == area.recordUuid
                            val othersInArea = countsExclTarget[area.recordUuid] ?: 0
                            val totalInArea = othersInArea + if (selected && target.isActive) 1 else 0
                            val isFull = !selected && othersInArea >= InputValidators.MAX_ASHAS_PER_AREA
                            row {
                                GroupedRow(
                                    title = displayName(area.name),
                                    subtitle = if (isFull) stringResource(R.string.v5_area_asha_full)
                                    else stringResource(R.string.v5_area_asha_count, totalInArea),
                                    icon = R.drawable.ic_location,
                                    showChevron = false,
                                    trailing = if (selected) {
                                        { PinkIcon(R.drawable.ic_check, null, tint = c.accentDeep, size = 18.dp) }
                                    } else null,
                                    onClick = if (isFull) null else {
                                        {
                                            assigningStaff = null
                                            scope.launch {
                                                val res = container.syncManager.assignStaffArea(target.userId, area.recordUuid)
                                                if (res.isSuccess) {
                                                    statusMsg = updatedText
                                                    reload()
                                                } else {
                                                    errorMsg = res.exceptionOrNull()?.message
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
