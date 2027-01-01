package org.rch.register.ui.main

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.rch.register.R
import org.rch.register.data.db.AreaEntity
import org.rch.register.data.sync.StaffRole
import org.rch.register.data.sync.TeamInvite
import org.rch.register.di.AppContainer
import org.rch.register.ui.cupertino.*

private val InviteCodeBoxShape = RoundedCornerShape(14.dp)
private val InviteCodeStyle = PinkType.title.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold)

internal fun copyInviteToClipboard(context: Context, code: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Invite code", code))
}

internal fun shareInviteText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
        context.startActivity(Intent.createChooser(send, null))
    } catch (_: ActivityNotFoundException) {
        // No share target available on device.
    }
}

@Composable
internal fun InvitesManageContent(
    container: AppContainer,
    teamName: String,
    areas: List<AreaEntity>,
) {
    val c = Pink.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val areaByUuid = remember(areas) { areas.associateBy { it.recordUuid } }

    var invites by remember { mutableStateOf<List<TeamInvite>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var latestCreated by remember { mutableStateOf<TeamInvite?>(null) }

    var roleTab by remember { mutableStateOf(0) } // 0 = ASHA, 1 = ANM handover
    var expiryTab by remember { mutableStateOf(1) } // 0 = 1d, 1 = 7d, 2 = 14d
    var selectedAreaUuid by remember { mutableStateOf<String?>(null) }
    var pickingArea by remember { mutableStateOf(false) }

    val tRoleAsha = stringResource(R.string.sync_invite_role_asha)
    val tRoleAnm = stringResource(R.string.sync_invite_role_anm)
    val roleOptions = remember(tRoleAsha, tRoleAnm) { listOf(tRoleAsha, tRoleAnm) }

    val t1d = stringResource(R.string.sync_invite_expiry_1d)
    val t7d = stringResource(R.string.sync_invite_expiry_7d)
    val t14d = stringResource(R.string.sync_invite_expiry_14d)
    val expiryOptions = remember(t1d, t7d, t14d) { listOf(t1d, t7d, t14d) }
    val expiryDays = when (expiryTab) { 0 -> 1; 2 -> 14; else -> 7 }

    val areaNoneLabel = stringResource(R.string.sync_invite_area_none)
    val areaOptionalLabel = stringResource(R.string.sync_invite_area_optional)
    val createdFmt = stringResource(R.string.sync_invite_generated_msg)
    val copiedMsg = stringResource(R.string.sync_invite_copied)
    val revokedMsg = stringResource(R.string.sync_invite_revoked_msg)
    val shareFmt = stringResource(R.string.sync_invite_share_text)
    val statusActive = stringResource(R.string.sync_invite_status_active)
    val statusUsed = stringResource(R.string.sync_invite_status_used)
    val statusRevoked = stringResource(R.string.sync_invite_status_revoked)
    val allAreasLabel = stringResource(R.string.sync_staff_all_areas)
    val metaFmt = stringResource(R.string.sync_invite_meta)
    val copyLabel = stringResource(R.string.sync_invite_copy)
    val shareLabel = stringResource(R.string.sync_invite_share)
    val revokeLabel = stringResource(R.string.sync_invite_revoke_btn)
    val selectedAreaLabel = selectedAreaUuid?.let { areaByUuid[it]?.name?.let(::displayName) } ?: areaNoneLabel
    val safeTeamName = teamName.ifBlank { "Sub-Centre" }

    fun reload() {
        loading = true
        errorMsg = null
        scope.launch {
            val res = container.syncManager.listTeamInvites()
            loading = false
            if (res.isSuccess) invites = res.getOrThrow()
            else errorMsg = res.exceptionOrNull()?.message ?: "Failed to load invite codes."
        }
    }

    LaunchedEffect(Unit) { reload() }

    Column(
        Modifier.heightIn(max = 410.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InsetGroupedSection(header = stringResource(R.string.sync_invite_create_header)) {
            row {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    CupertinoSegmentedControl(
                        options = roleOptions,
                        selected = roleTab,
                        onSelect = { roleTab = it },
                    )
                }
            }
            if (roleTab == 1) {
                row {
                    PinkText(
                        stringResource(R.string.v5_invite_anm_limit_tip),
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        PinkType.footnote,
                        c.textSecondary,
                    )
                }
            } else {
                row {
                    GroupedRow(
                        title = areaOptionalLabel,
                        value = selectedAreaLabel,
                        icon = R.drawable.ic_location,
                        onClick = { pickingArea = true },
                    )
                }
                row {
                    PinkText(
                        stringResource(R.string.v5_invite_asha_limit_tip),
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        PinkType.caption,
                        c.textSecondary,
                    )
                }
            }
            row {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PinkText(stringResource(R.string.sync_invite_expiry_label), style = PinkType.caption, color = c.textSecondary)
                    CupertinoSegmentedControl(
                        options = expiryOptions,
                        selected = expiryTab,
                        onSelect = { expiryTab = it },
                    )
                }
            }
            row {
                Box(Modifier.padding(12.dp)) {
                    CupertinoButton(
                        text = stringResource(R.string.sync_invite_generate_btn),
                        onClick = {
                            busy = true
                            errorMsg = null
                            statusMsg = null
                            val role = if (roleTab == 1) StaffRole.ANM else StaffRole.ASHA
                            val area = if (role == StaffRole.ASHA) selectedAreaUuid else null
                            scope.launch {
                                val res = container.syncManager.createTeamInvite(
                                    role = role,
                                    areaUuid = area,
                                    expiresDays = expiryDays,
                                    maxUses = 1,
                                )
                                busy = false
                                if (res.isSuccess) {
                                    val created = res.getOrThrow()
                                    latestCreated = created
                                    statusMsg = String.format(createdFmt, created.code)
                                    reload()
                                } else {
                                    errorMsg = res.exceptionOrNull()?.message ?: "Could not generate invite code."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        kind = ButtonKind.PRIMARY,
                        enabled = !busy,
                    )
                }
            }
        }

        latestCreated?.let { inv ->
            val roleDesc = if (inv.inviteRole == StaffRole.ANM) tRoleAnm else tRoleAsha
            Column(
                Modifier.fillMaxWidth()
                    .clip(InviteCodeBoxShape)
                    .background(c.accentSoft)
                    .border(1.dp, c.accent.copy(alpha = 0.45f), InviteCodeBoxShape)
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PinkText(inv.code, style = InviteCodeStyle, color = c.accentDeep, textAlign = TextAlign.Center)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CupertinoButton(
                        text = copyLabel,
                        onClick = {
                            copyInviteToClipboard(context, inv.code)
                            statusMsg = copiedMsg
                        },
                        modifier = Modifier.weight(1f),
                        kind = ButtonKind.SOFT,
                    )
                    CupertinoButton(
                        text = shareLabel,
                        onClick = {
                            val text = String.format(shareFmt, safeTeamName, roleDesc, inv.code)
                            shareInviteText(context, text)
                        },
                        modifier = Modifier.weight(1f),
                        kind = ButtonKind.PRIMARY,
                    )
                }
            }
        }

        statusMsg?.let { PinkText(it, style = PinkType.footnote, color = c.noRisk.ink) }
        errorMsg?.let { PinkText(it, style = PinkType.footnote, color = c.highRisk.ink) }

        if (loading) {
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
                CupertinoSpinner(size = 24.dp)
            }
        } else if (invites.isEmpty()) {
            PinkText(stringResource(R.string.sync_invite_empty), style = PinkType.footnote, color = c.textSecondary)
        } else {
            InsetGroupedSection(header = stringResource(R.string.sync_invite_list_header)) {
                invites.forEach { inv ->
                    val isUsedUp = inv.usedCount >= inv.maxUses
                    val statusText = when {
                        inv.revoked -> statusRevoked
                        isUsedUp -> statusUsed
                        else -> statusActive
                    }
                    val statusTone = when {
                        inv.revoked -> c.highRisk
                        isUsedUp -> Tone(c.textSecondary, c.muted)
                        else -> c.noRisk
                    }
                    val areaDesc = when {
                        inv.inviteRole == StaffRole.ANM -> allAreasLabel
                        inv.assignedAreaUuid != null ->
                            areaByUuid[inv.assignedAreaUuid]?.name?.let(::displayName) ?: inv.assignedAreaUuid.take(8)
                        else -> areaNoneLabel
                    }
                    val roleDesc = if (inv.inviteRole == StaffRole.ANM) tRoleAnm else tRoleAsha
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
                                    PinkText(inv.code, style = PinkType.headline.copy(fontFeatureSettings = "tnum"))
                                    PinkText(
                                        String.format(metaFmt, "$roleDesc · $areaDesc", inv.usedCount, inv.maxUses),
                                        style = PinkType.caption,
                                        color = c.textSecondary,
                                    )
                                }
                                Pill(statusText, statusTone)
                            }
                            if (!inv.revoked && !isUsedUp) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CupertinoButton(
                                        text = copyLabel,
                                        onClick = {
                                            copyInviteToClipboard(context, inv.code)
                                            statusMsg = copiedMsg
                                        },
                                        modifier = Modifier.weight(1f),
                                        kind = ButtonKind.SOFT,
                                    )
                                    CupertinoButton(
                                        text = shareLabel,
                                        onClick = {
                                            val text = String.format(shareFmt, safeTeamName, roleDesc, inv.code)
                                            shareInviteText(context, text)
                                        },
                                        modifier = Modifier.weight(1f),
                                        kind = ButtonKind.SOFT,
                                    )
                                    CupertinoButton(
                                        text = revokeLabel,
                                        onClick = {
                                            scope.launch {
                                                val res = container.syncManager.revokeTeamInvite(inv.code)
                                                if (res.isSuccess) {
                                                    statusMsg = revokedMsg
                                                    reload()
                                                } else {
                                                    errorMsg = res.exceptionOrNull()?.message
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        kind = ButtonKind.DESTRUCTIVE,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pickingArea) {
        CupertinoSheet(
            visible = true,
            onDismiss = { pickingArea = false },
            title = areaOptionalLabel,
        ) {
            Column(
                Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InsetGroupedSection {
                    row {
                        GroupedRow(
                            title = areaNoneLabel,
                            showChevron = false,
                            trailing = if (selectedAreaUuid == null) {
                                { PinkIcon(R.drawable.ic_check, null, tint = c.accentDeep, size = 18.dp) }
                            } else null,
                            onClick = { selectedAreaUuid = null; pickingArea = false },
                        )
                    }
                    areas.forEach { area ->
                        val selected = selectedAreaUuid == area.recordUuid
                        row {
                            GroupedRow(
                                title = displayName(area.name),
                                icon = R.drawable.ic_location,
                                showChevron = false,
                                trailing = if (selected) {
                                    { PinkIcon(R.drawable.ic_check, null, tint = c.accentDeep, size = 18.dp) }
                                } else null,
                                onClick = { selectedAreaUuid = area.recordUuid; pickingArea = false },
                            )
                        }
                    }
                }
            }
        }
    }
}
