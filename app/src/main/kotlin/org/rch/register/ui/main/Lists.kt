package org.rch.register.ui.main

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rch.register.R
import org.rch.register.data.backup.AutoBackupManager
import org.rch.register.data.backup.AutoBackupState
import org.rch.register.data.db.AreaEntity
import org.rch.register.data.db.displayPhotoPath
import org.rch.register.data.repository.Kpi
import org.rch.register.data.repository.PwSummary
import org.rch.register.data.sync.SyncMode
import org.rch.register.data.sync.SyncRunState
import org.rch.register.data.sync.SyncSessionState
import org.rch.register.di.AppContainer
import org.rch.register.domain.JananiEnrollment
import org.rch.register.domain.PwStatus
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.viewmodel.DashboardViewModel
import org.rch.register.ui.viewmodel.PwListViewModel
import org.rch.register.ui.viewmodel.ViewModels
import java.time.LocalDate
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import org.rch.register.ui.viewmodel.DashboardExtras
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CardShape22 = RoundedCornerShape(22.dp)
private val RowShapeTop = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
private val RowShapeBottom = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
private val BannerShape = RoundedCornerShape(18.dp)
private val FabShape = RoundedCornerShape(26.dp)
private val KpiBadgeBorderShape = RoundedCornerShape(12.dp)
private val ListFootnoteTnum = PinkType.footnote.copy(fontFeatureSettings = "tnum")
private val ListCaptionTnum = PinkType.caption.copy(fontFeatureSettings = "tnum")
private val ListCaptionSemiBold = PinkType.caption.copy(fontWeight = FontWeight.SemiBold)

fun Kpi.label(): Int = when (this) {
    Kpi.ANC_DUE -> R.string.kpi_anc_due
    Kpi.ANC_MISSED -> R.string.kpi_anc_missed
    Kpi.DELIVERY_DUE -> R.string.kpi_delivery_due
    Kpi.HIGH_RISK -> R.string.kpi_high_risk
    Kpi.PNC_DUE -> R.string.kpi_pnc_due
    Kpi.HBNC_DUE -> R.string.kpi_hbnc_due
}

@DrawableRes
private fun Kpi.icon(): Int = when (this) {
    Kpi.ANC_DUE -> R.drawable.ic_calendar
    Kpi.ANC_MISSED -> R.drawable.ic_warning
    Kpi.DELIVERY_DUE -> R.drawable.ic_hospital
    Kpi.HIGH_RISK -> R.drawable.ic_heart_alert
    Kpi.PNC_DUE -> R.drawable.ic_mother
    Kpi.HBNC_DUE -> R.drawable.ic_baby
}

@Composable
private fun Kpi.tone(): Tone = when (this) {
    Kpi.ANC_DUE -> Pink.colors.ancDue
    Kpi.ANC_MISSED -> Pink.colors.ancMissed
    Kpi.DELIVERY_DUE -> Pink.colors.deliveryDue
    Kpi.HIGH_RISK -> Pink.colors.highRisk
    Kpi.PNC_DUE -> Pink.colors.pnc
    Kpi.HBNC_DUE -> Pink.colors.hbnc
}

/** For display only: the stored name is never changed. */
fun displayName(name: String): String =
    name.split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }

@Composable
fun Dashboard(
    container: AppContainer,
    areas: List<AreaEntity>,
    showMenu: Boolean,
    onMenu: () -> Unit,
    onNotifications: () -> Unit = {},
    hasUnreadNotifications: Boolean = false,
    onSettings: () -> Unit,
    onRegister: () -> Unit,
    onKpi: (Kpi) -> Unit,
    onImmunizationDue: () -> Unit = {},
    onImmunizationOverdue: () -> Unit = {},
    immunizationDueCount: Int = 0,
    immunizationOverdueCount: Int = 0,
    onJananiPending: () -> Unit = {},
    jananiPendingCount: Int = 0,
    onExtra: (String) -> Unit,
    onWoman: (Long) -> Unit,
    modifier: Modifier = Modifier,
    autoBackupState: AutoBackupState = AutoBackupState(),
    showBackupBanner: Boolean = false,
    backingUpNow: Boolean = false,
    onBackupNow: () -> Unit = {},
    onDismissBackupBanner: () -> Unit = {},
    syncSession: SyncSessionState = SyncSessionState(),
    syncRunState: SyncRunState = SyncRunState.Idle,
    pendingSyncCount: Int = 0,
    onSyncNow: () -> Unit = {},
    onSendWhatsApp: () -> Unit = {},
    onImportWhatsApp: () -> Unit = {},
) {
    val model: DashboardViewModel = viewModel(factory = ViewModels.dashboard(container))
    val today by model.today.collectAsStateWithLifecycle()
    val query by model.query.collectAsStateWithLifecycle()
    val results by model.results.collectAsStateWithLifecycle()
    val counts by model.counts.collectAsStateWithLifecycle()
    val extras by model.extras.collectAsStateWithLifecycle()
    val attention by model.attention.collectAsStateWithLifecycle()
    var extrasSheet by rememberSaveable { mutableStateOf<String?>(null) }
    val areaNames = remember(areas) { areas.associate { it.id to displayName(it.name) } }
    val state = rememberLazyListState()
    val collapsed by remember {
        derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 90 }
    }
    val date = remember(today) { today.format(DateTimeFormatter.ofPattern("EEE, d MMM")) }

    val menuButton: @Composable () -> Unit = {
        if (showMenu) CircleIconButton(R.drawable.ic_menu, stringResource(R.string.menu), onMenu)
    }
    val bellButton: @Composable () -> Unit = {
        NotificationBellButton(hasDot = hasUnreadNotifications, onClick = onNotifications)
    }
    val settingsButton: @Composable () -> Unit = {
        AnimatedSettingsIconButton(stringResource(R.string.settings), onSettings)
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = if (maxWidth < 600.dp) 2 else 3
        val side = if (maxWidth > 1072.dp) (maxWidth - 1040.dp) / 2 else 16.dp
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(
                start = side, end = side,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp,
            ),
        ) {
            item(key = "header", contentType = "header") {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    menuButton()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        PinkText(stringResource(R.string.app_short_name), style = PinkType.largeTitle, maxLines = 1)
                        PinkText(
                            stringResource(R.string.app_full_name),
                            style = PinkType.subhead,
                            color = Pink.colors.accentDeep,
                            maxLines = 2,
                        )
                        Row(
                            Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val headerPillRes = when (syncSession.syncMode) {
                                SyncMode.OFFLINE_ONLY -> R.string.offline_encrypted
                                SyncMode.WHATSAPP_SYNC -> R.string.wa_pill_mode
                                SyncMode.SUPABASE_SYNC ->
                                    if (syncSession.isSignedIn) R.string.sync_pill_online else R.string.offline_encrypted
                            }
                            Pill(
                                stringResource(headerPillRes),
                                Tone(Pink.colors.accentDeep, Pink.colors.accentSoft),
                            )
                            PinkText(date, style = PinkType.footnote, color = Pink.colors.textSecondary, maxLines = 1)
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        bellButton()
                        settingsButton()
                    }
                }
            }
            item(key = "search", contentType = "search") {
                CupertinoSearchBar(
                    query, { model.query.value = it }, stringResource(R.string.search_hint),
                    Modifier.widthIn(max = 680.dp).padding(bottom = 12.dp),
                )
            }
            if (query.isNotBlank()) {
                if (results.isEmpty()) item(key = "no-results", contentType = "empty") {
                    EmptyNote(stringResource(R.string.search_no_match))
                } else {
                    womanRows(container, results, areaNames, onWoman)
                }
            } else {
                if (showBackupBanner) {
                    item(key = "auto-backup-banner", contentType = "banner") {
                        Box(Modifier.padding(bottom = 12.dp)) {
                            AutoBackupBanner(
                                state = autoBackupState,
                                backingUp = backingUpNow,
                                onBackupNow = onBackupNow,
                                onOpenSettings = onSettings,
                                onDismiss = onDismissBackupBanner,
                            )
                        }
                    }
                }
                item(key = "kpis", contentType = "kpis") {
                    val allTiles = remember(columns) {
                        (Kpi.entries.map { it as Any } + listOf("IMM_DUE", "IMM_OVERDUE", "JANANI_PENDING")).chunked(columns)
                    }
                    Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        allTiles.forEachIndexed { rowIdx, group ->
                            Row(
                                Modifier.height(IntrinsicSize.Min).iosScrollMotion("kpi_row_$rowIdx"),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                group.forEach { entry ->
                                    when (entry) {
                                        is Kpi -> KpiCard(entry, counts[entry] ?: 0, Modifier.weight(1f).fillMaxHeight()) { onKpi(entry) }
                                        "IMM_DUE" -> DashboardMetricCard(
                                            icon = R.drawable.ic_vaccine,
                                            tone = Pink.colors.deliveryDue,
                                            count = immunizationDueCount,
                                            label = stringResource(R.string.kpi_imm_due),
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = onImmunizationDue,
                                        )
                                        "IMM_OVERDUE" -> DashboardMetricCard(
                                            icon = R.drawable.ic_vaccine,
                                            tone = Pink.colors.highRisk,
                                            count = immunizationOverdueCount,
                                            label = stringResource(R.string.kpi_imm_overdue),
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = onImmunizationOverdue,
                                        )
                                        "JANANI_PENDING" -> DashboardMetricCard(
                                            icon = R.drawable.ic_janani_pending,
                                            tone = Pink.colors.ancMissed,
                                            count = jananiPendingCount,
                                            label = stringResource(R.string.kpi_janani_pending),
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = onJananiPending,
                                        )
                                    }
                                }
                                if (group.size > 1) {
                                    repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
                item(key = "extras", contentType = "extras") {
                    Box(Modifier.padding(bottom = 12.dp).iosScrollMotion("dashboard_extras")) {
                        ExtrasSection(
                            extras = extras,
                            onOpenRegistered = { extrasSheet = "reg" },
                            onOpenDelivered = { extrasSheet = "del" },
                        )
                    }
                }
                if (attention.isNotEmpty()) item(key = "attention", contentType = "attention") {
                    val header = stringResource(R.string.needs_attention)
                    InsetGroupedSection(Modifier.padding(top = 8.dp), header) {
                        attention.forEach { entry ->
                            row(68.dp) {
                                WomanRow(container, entry.summary, displayName(entry.areaName), showCall = false) {
                                    onWoman(entry.summary.woman.id)
                                }
                            }
                        }
                    }
                }
            }
        }

        val motionLevel = LocalMotionLevel.current
        if (motionLevel == AnimationLevel.NONE) {
            if (collapsed) {
                CupertinoTopBar(
                    stringResource(R.string.app_short_name), collapsed = true,
                    leading = menuButton,
                    trailing = {
                        bellButton()
                        settingsButton()
                    },
                )
            }
        } else {
            AnimatedVisibility(
                collapsed,
                enter = fadeIn(IosMotion.MinimalFloat),
                exit = fadeOut(IosMotion.MinimalFloat),
            ) {
                CupertinoTopBar(
                    stringResource(R.string.app_short_name), collapsed = true,
                    leading = menuButton,
                    trailing = {
                        bellButton()
                        settingsButton()
                    },
                )
            }
        }

        val accent = Pink.colors.accent
        val blurOn = LocalBlurEnabled.current
        Row(
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().imePadding().padding(20.dp)
                .shadow(if (blurOn) 12.dp else 6.dp, FabShape, ambientColor = accent, spotColor = accent)
                .pressScaleClickable(shape = FabShape, onClick = onRegister)
                .background(if (blurOn) accent.copy(alpha = 0.93f) else accent)
                .then(
                    if (blurOn) Modifier.border(0.75.dp, Pink.colors.onAccent.copy(alpha = 0.28f), FabShape)
                    else Modifier,
                )
                .heightIn(min = 52.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PinkIcon(R.drawable.ic_plus, null, tint = Pink.colors.onAccent, size = 20.dp)
            PinkText(stringResource(R.string.register_pw), style = PinkType.headline, color = Pink.colors.onAccent)
        }
    }

    extrasSheet?.let { kind ->
        ExtrasBreakdownSheet(
            kind = kind,
            extras = extras,
            onDismiss = { extrasSheet = null },
            onSelectFilter = { filter ->
                extrasSheet = null
                onExtra(filter)
            },
        )
    }
}

@Composable
private fun AutoBackupBanner(
    state: AutoBackupState,
    backingUp: Boolean,
    onBackupNow: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Pink.colors
    val nowMs = remember(state.lastBackupAt, state.lastError) { System.currentTimeMillis() }
    val tone = if (state.lastError) c.highRisk else c.noRisk
    val icon = if (state.lastError) R.drawable.ic_warning else R.drawable.ic_check
    val title = when {
        state.lastError -> stringResource(R.string.auto_backup_banner_error_title)
        state.lastBackupAt > 0L -> stringResource(
            R.string.auto_backup_banner_title,
            AutoBackupManager.formatTimeAgo(state.elapsedMs(nowMs)),
        )
        else -> stringResource(R.string.auto_backup_banner_ready_title)
    }
    val subtitle = when {
        state.lastError -> stringResource(R.string.auto_backup_banner_error_sub)
        state.lastBackupAt > 0L -> stringResource(
            R.string.auto_backup_banner_sub,
            AutoBackupManager.formatTimeRemaining(state.remainingMs(nowMs)),
            state.keptCopies.coerceAtLeast(1),
            state.folderLabel,
        )
        else -> stringResource(R.string.auto_backup_banner_ready_sub, state.folderLabel)
    }

    Row(
        Modifier.fillMaxWidth()
            .pressScaleClickable(pressedScale = 0.985f, shape = BannerShape, onClick = onOpenSettings)
            .background(c.surface)
            .border(
                width = if (state.lastError) 1.dp else 0.5.dp,
                color = if (state.lastError) c.highRisk.ink.copy(alpha = 0.45f)
                else if (c.isDark) c.hairline else tone.ink.copy(alpha = 0.22f),
                shape = BannerShape,
            )
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconBadge(icon, tone, size = 34.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PinkText(title, style = PinkType.subhead, color = if (state.lastError) c.highRisk.ink else c.textPrimary)
            PinkText(
                subtitle,
                style = ListCaptionTnum,
                color = c.textSecondary,
                maxLines = 2,
            )
        }
        val backupNowLabel = stringResource(
            if (backingUp) R.string.auto_backup_banner_saving else R.string.auto_backup_banner_now,
        )
        val actionTone = if (state.lastError) c.highRisk else Tone(c.accentDeep, c.accentSoft)
        Row(
            Modifier.heightIn(min = 32.dp)
                .pressScaleClickable(
                    enabled = !backingUp,
                    onClickLabel = backupNowLabel,
                    shape = CircleShape,
                    onClick = onBackupNow,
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
            if (backingUp) {
                CupertinoSpinner(size = 14.dp)
            } else {
                PinkIcon(R.drawable.ic_backup_now, null, tint = actionTone.ink, size = 15.dp)
            }
            PinkText(
                text = backupNowLabel,
                style = ListCaptionSemiBold,
                color = actionTone.ink,
                maxLines = 1,
            )
        }
        val dismissLabel = stringResource(R.string.auto_backup_banner_dismiss)
        Box(
            Modifier.size(34.dp).pressScaleClickable(onClickLabel = dismissLabel, shape = CircleShape, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            PinkIcon(R.drawable.ic_clear, dismissLabel, tint = c.textTertiary, size = 18.dp)
        }
    }
}

@Composable
private fun ExtrasSection(
    extras: DashboardExtras,
    onOpenRegistered: () -> Unit,
    onOpenDelivered: () -> Unit,
) {
    val c = Pink.colors
    InsetGroupedSection(Modifier.padding(top = 6.dp), stringResource(R.string.extras_header)) {
        row(58.dp) {
            GroupedRow(
                title = stringResource(R.string.extras_total_registered),
                subtitle = stringResource(
                    R.string.extras_month_year_summary,
                    extras.registeredThisMonth,
                    extras.registeredThisYear,
                ),
                icon = R.drawable.ic_mother,
                iconTone = c.deliveryDue,
                trailing = { Pill("${extras.totalRegistered}", c.deliveryDue) },
                onClick = onOpenRegistered,
            )
        }
        row(58.dp) {
            GroupedRow(
                title = stringResource(R.string.extras_total_delivered),
                subtitle = stringResource(
                    R.string.extras_month_year_summary,
                    extras.deliveredThisMonth,
                    extras.deliveredThisYear,
                ),
                icon = R.drawable.ic_hospital,
                iconTone = c.noRisk,
                trailing = { Pill("${extras.totalDelivered}", c.noRisk) },
                onClick = onOpenDelivered,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtrasBreakdownSheet(
    kind: String,
    extras: DashboardExtras,
    onDismiss: () -> Unit,
    onSelectFilter: (String) -> Unit,
) {
    val isReg = kind == "reg"
    val c = Pink.colors
    val tone = if (isReg) c.deliveryDue else c.noRisk
    var periodTab by rememberSaveable(kind) { mutableStateOf(0) }
    val monthFmt = remember { DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()) }
    val now = remember { LocalDate.now() }
    val currentMonthLabel = remember(now) { YearMonth.from(now).format(monthFmt) }

    val total = if (isReg) extras.totalRegistered else extras.totalDelivered
    val thisMonthCount = if (isReg) extras.registeredThisMonth else extras.deliveredThisMonth
    val thisYearCount = if (isReg) extras.registeredThisYear else extras.deliveredThisYear
    val monthly = if (isReg) extras.registeredByMonth else extras.deliveredByMonth
    val yearly = if (isReg) extras.registeredByYear else extras.deliveredByYear

    CupertinoSheet(
        visible = true,
        onDismiss = onDismiss,
        title = stringResource(if (isReg) R.string.extras_total_registered else R.string.extras_total_delivered),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Pill(stringResource(R.string.extras_pill_total, total), tone)
            Pill(stringResource(R.string.extras_pill_period, currentMonthLabel, thisMonthCount), c.ancDue)
            Pill(stringResource(R.string.extras_pill_period, "${now.year}", thisYearCount), c.pnc)
        }

        val monthlyLabel = stringResource(R.string.extras_monthly)
        val yearlyLabel = stringResource(R.string.extras_yearly)
        val periodOptions = remember(monthlyLabel, yearlyLabel) { listOf(monthlyLabel, yearlyLabel) }
        CupertinoSegmentedControl(
            options = periodOptions,
            selected = periodTab,
            onSelect = { periodTab = it },
        )

        Column(
            Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (periodTab == 0) {
                if (monthly.isEmpty()) {
                    EmptyNote(stringResource(R.string.empty_list))
                } else {
                    InsetGroupedSection {
                        monthly.forEach { entry ->
                            row {
                                GroupedRow(
                                    title = entry.month.format(monthFmt),
                                    trailing = { Pill("${entry.count}", tone) },
                                    onClick = { onSelectFilter("$kind:month:${entry.month}") },
                                )
                            }
                        }
                    }
                }
            } else {
                if (yearly.isEmpty()) {
                    EmptyNote(stringResource(R.string.empty_list))
                } else {
                    InsetGroupedSection {
                        yearly.forEach { entry ->
                            row {
                                GroupedRow(
                                    title = "${entry.year}",
                                    trailing = { Pill("${entry.count}", tone) },
                                    onClick = { onSelectFilter("$kind:year:${entry.year}") },
                                )
                            }
                        }
                    }
                }
            }
        }

        CupertinoButton(
            text = stringResource(if (isReg) R.string.extras_view_all_registered else R.string.extras_view_all_delivered),
            onClick = { onSelectFilter("$kind:all") },
            modifier = Modifier.fillMaxWidth(),
            kind = ButtonKind.SOFT,
            enabled = total > 0,
        )
    }
}

@Composable
private fun KpiCard(kpi: Kpi, count: Int, modifier: Modifier, onClick: () -> Unit) {
    DashboardMetricCard(
        icon = kpi.icon(),
        tone = kpi.tone(),
        count = count,
        label = stringResource(kpi.label()),
        modifier = modifier,
        onClick = onClick,
    )
}

@Composable
private fun DashboardMetricCard(
    @DrawableRes icon: Int,
    tone: Tone,
    count: Int,
    label: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = Pink.colors
    val active = count > 0
    Column(
        modifier.pressScaleClickable(shape = CardShape22, onClick = onClick).background(colors.surface)
            .border(if (active) 1.dp else 0.5.dp, if (active) tone.ink.copy(alpha = 0.4f) else if (colors.isDark) colors.hairline else colors.surface, CardShape22)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon,
                tone,
                modifier = if (colors.isDark) Modifier.border(0.75.dp, tone.ink.copy(alpha = 0.3f), KpiBadgeBorderShape) else Modifier,
                size = 38.dp,
            )
            Spacer(Modifier.weight(1f))
            PinkIcon(R.drawable.ic_chevron_right, null, tint = colors.textTertiary, size = 16.dp)
        }
        PinkText("$count", Modifier.padding(top = 6.dp), PinkType.count)
        BasicText(
            label,
            style = PinkType.subhead.copy(color = colors.textPrimary),
            minLines = 2,
        )
        PinkText(
            stringResource(if (active) R.string.kpi_tap else R.string.kpi_all_clear),
            style = PinkType.caption,
            color = if (active) tone.ink else colors.textSecondary,
        )
    }
}

@Composable
private fun EmptyNote(text: String) {
    Box(
        Modifier.fillMaxWidth().clip(CardShape22).background(Pink.colors.surface).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) { PinkText(text, color = Pink.colors.textSecondary) }
}

private fun groupedRowShape(index: Int, lastIndex: Int) = when {
    index == 0 && index == lastIndex -> CardShape22
    index == 0 -> RowShapeTop
    index == lastIndex -> RowShapeBottom
    else -> RectangleShape
}

/** Lazily virtualized rows styled identically to a single inset grouped section. */
private fun androidx.compose.foundation.lazy.LazyListScope.womanRows(
    container: AppContainer,
    women: List<PwSummary>,
    areaNames: Map<Long, String>,
    onWoman: (Long) -> Unit,
) {
    val lastIndex = women.lastIndex
    itemsIndexed(
        items = women,
        key = { _, item -> item.woman.id },
        contentType = { _, _ -> "woman_row" },
    ) { index, item ->
        val rowShape = groupedRowShape(index, lastIndex)
        Column(
            Modifier.fillMaxWidth().iosScrollMotion("w_${item.woman.id}").clip(rowShape).background(Pink.colors.surface),
        ) {
            if (index > 0) Hairline(startInset = 68.dp)
            WomanRow(container, item, areaNames[item.woman.areaId].orEmpty()) { onWoman(item.woman.id) }
        }
    }
}

@Composable
fun FilteredList(
    container: AppContainer,
    areas: List<AreaEntity>,
    areaId: Long?,
    kpi: Kpi?,
    title: String,
    onBack: () -> Unit,
    onWoman: (Long) -> Unit,
    modifier: Modifier = Modifier,
    extraFilter: String? = null,
) {
    val model: PwListViewModel = viewModel(
        key = "list-$areaId-$kpi-$extraFilter",
        factory = ViewModels.list(container, areaId, kpi, extraFilter),
    )
    val women by model.women.collectAsStateWithLifecycle()
    var query by rememberSaveable(areaId, kpi) { mutableStateOf("") }
    var filter by rememberSaveable(areaId, kpi) { mutableStateOf(0) }
    val areaNames = remember(areas) { areas.associate { it.id to displayName(it.name) } }
    val shown = remember(women, query, filter) {
        val q = query.trim()
        women.filter { item ->
            val w = item.woman
            val matches = q.isEmpty() || w.name.contains(q, true) || w.husbandOrGuardianName.contains(q, true) ||
                w.mobileNumber.contains(q) || w.rchMcpId.orEmpty().contains(q, true)
            matches && when (filter) {
                1 -> item.highRisk
                2 -> item.ancDue || item.deliveryDue || item.pncDue || item.hbncDueBabies > 0
                3 -> item.ancMissed
                else -> true
            }
        }
    }
    val state = rememberLazyListState()
    val collapsed by remember { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    val fAll = stringResource(R.string.filter_all)
    val fRisk = stringResource(R.string.filter_risk)
    val fDue = stringResource(R.string.filter_due)
    val fMissed = stringResource(R.string.filter_missed)
    val filters = remember(fAll, fRisk, fDue, fMissed) { listOf(fAll, fRisk, fDue, fMissed) }

    Column(modifier.fillMaxSize()) {
        CupertinoTopBar(
            title, collapsed,
            leading = { CircleIconButton(R.drawable.ic_back, stringResource(R.string.back), onBack) },
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = if (maxWidth > 872.dp) (maxWidth - 840.dp) / 2 else 16.dp
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(
                    start = side, end = side,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp,
                ),
            ) {
                item(key = "title") { CupertinoLargeTitle(title, Modifier.padding(bottom = 12.dp)) }
                item(key = "search") {
                    CupertinoSearchBar(query, { query = it }, stringResource(R.string.search_hint))
                }
                item(key = "filters") {
                    CupertinoSegmentedControl(filters, filter, { filter = it }, Modifier.padding(vertical = 12.dp))
                }
                if (shown.isEmpty()) {
                    item(key = "empty") { EmptyNote(stringResource(R.string.empty_list)) }
                } else if (areaId == null) {
                    val unassignedArea = "Unassigned Area"
                    val byArea = shown
                        .groupBy { areaNames[it.woman.areaId]?.takeIf { n -> n.isNotBlank() } ?: unassignedArea }
                        .entries
                        .sortedBy { it.key.lowercase() }
                    byArea.forEach { (areaTitle, areaWomen) ->
                        item(key = "area_hdr_$areaTitle", contentType = "area_header") {
                            val c = Pink.colors
                            Row(
                                Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PinkIcon(R.drawable.ic_location, null, tint = c.accentDeep, size = 15.dp)
                                PinkText(areaTitle, Modifier.weight(1f), style = PinkType.headline, color = c.textPrimary, maxLines = 1)
                                Pill("${areaWomen.size}", Tone(c.accentDeep, c.accentSoft))
                            }
                        }
                        val lastIndex = areaWomen.lastIndex
                        itemsIndexed(
                            items = areaWomen,
                            key = { _, item -> "fl_${areaTitle}_${item.woman.id}" },
                            contentType = { _, _ -> "woman_row" },
                        ) { index, item ->
                            val rowShape = groupedRowShape(index, lastIndex)
                            Column(
                                Modifier.fillMaxWidth().iosScrollMotion("fl_${item.woman.id}").clip(rowShape)
                                    .background(Pink.colors.surface),
                            ) {
                                if (index > 0) Hairline(startInset = 68.dp)
                                WomanRow(container, item, areaName = "") { onWoman(item.woman.id) }
                            }
                        }
                    }
                } else {
                    val lastIndex = shown.lastIndex
                    itemsIndexed(
                        items = shown,
                        key = { _, item -> item.woman.id },
                        contentType = { _, _ -> "woman_row" },
                    ) { index, item ->
                        val rowShape = groupedRowShape(index, lastIndex)
                        Column(
                            Modifier.fillMaxWidth().iosScrollMotion("fl_${item.woman.id}").clip(rowShape)
                                .background(Pink.colors.surface),
                        ) {
                            if (index > 0) Hairline(startInset = 68.dp)
                            WomanRow(container, item, areaName = "") { onWoman(item.woman.id) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WomanRow(container: AppContainer, item: PwSummary, areaName: String, showCall: Boolean = true, onClick: () -> Unit) {
    val colors = Pink.colors
    val context = LocalContext.current
    val woman = item.woman
    val progress = when (woman.status) {
        PwStatus.ACTIVE_ANC -> null
        PwStatus.DELIVERED_PNC_HBNC -> stringResource(R.string.status_delivered)
        PwStatus.ABORTION -> stringResource(R.string.status_abortion)
        PwStatus.MIGRATED_OUT -> stringResource(R.string.status_migrated)
        PwStatus.CLOSED -> stringResource(R.string.status_closed)
    }
    val info = if (progress == null) {
        stringResource(R.string.row_info, woman.husbandOrGuardianName, item.weeks)
    } else {
        "${woman.husbandOrGuardianName} · $progress"
    }
    val subtitle = if (areaName.isNotBlank()) "$info · $areaName" else info

    Row(
        Modifier.fillMaxWidth().pressScaleClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PatientAvatar(
            container = container,
            photoPath = woman.displayPhotoPath(),
            size = 44.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            PinkText(woman.name, style = PinkType.headline)
            PinkText(
                subtitle, style = ListFootnoteTnum,
                color = colors.textSecondary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (item.highRisk) Pill(stringResource(R.string.badge_red), colors.highRisk)
                else Pill(stringResource(R.string.badge_green), colors.noRisk)
                if (item.ancMissed) Pill(stringResource(R.string.badge_missed), colors.ancMissed)
                if (item.ancDue) Pill(stringResource(R.string.badge_due), colors.ancDue)
                if (item.deliveryDue) Pill(stringResource(R.string.badge_delivery), colors.deliveryDue)
                if (item.pncDue) Pill(stringResource(R.string.badge_pnc), colors.pnc)
                if (item.hbncDueBabies > 0) Pill(stringResource(R.string.badge_hbnc), colors.hbnc)
            }
            if (item.highRisk && item.riskReasons.isNotEmpty()) {
                val reasonsText = remember(item.riskReasons) { item.riskReasons.joinToString(" · ") }
                PinkText(
                    reasonsText,
                    style = ListCaptionTnum,
                    color = colors.highRisk.ink,
                    maxLines = 2,
                )
            }
            if (woman.updatedByName.isNotBlank()) {
                PinkText(
                    stringResource(R.string.sync_updated_by, woman.updatedByName),
                    style = ListCaptionTnum,
                    color = colors.textTertiary,
                    maxLines = 1,
                )
            }
        }
        if (showCall && woman.mobileNumber.isNotBlank()) {
            val call = stringResource(R.string.call)
            Box(
                Modifier.size(42.dp).pressScaleClickable(onClickLabel = call, shape = CircleShape) {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", woman.mobileNumber, null)))
                    } catch (e: ActivityNotFoundException) {
                        // Tablets without a dialler have nothing to open.
                    }
                }.background(colors.accentSoft),
                contentAlignment = Alignment.Center,
            ) { PinkIcon(R.drawable.ic_phone, call, tint = colors.accentDeep, size = 20.dp) }
        }
        PinkIcon(R.drawable.ic_chevron_right, null, tint = colors.textTertiary, size = 16.dp)
    }
}

@Composable
fun JananiPendingListScreen(
    container: AppContainer,
    areas: List<AreaEntity>,
    summaries: List<PwSummary>,
    onBack: () -> Unit,
    onWoman: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val areaNames = remember(areas) { areas.associate { it.id to displayName(it.name) } }
    val pendingAll = remember(summaries) {
        summaries.filter { JananiEnrollment.isPendingForDashboard(it.woman.status, it.woman.previousComplicationsNotes) }
    }
    val shown = remember(pendingAll, query, areaNames) {
        val q = query.trim()
        if (q.isEmpty()) pendingAll
        else pendingAll.filter { item ->
            val w = item.woman
            val aName = areaNames[w.areaId].orEmpty()
            w.name.contains(q, true) ||
                w.husbandOrGuardianName.contains(q, true) ||
                w.mobileNumber.contains(q) ||
                w.rchMcpId.orEmpty().contains(q, true) ||
                aName.contains(q, true)
        }
    }
    val state = rememberLazyListState()
    val collapsed by remember { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    val title = stringResource(R.string.kpi_janani_pending)
    val unassignedArea = stringResource(R.string.v5_area_unassigned)

    Column(modifier.fillMaxSize()) {
        CupertinoTopBar(
            title,
            collapsed,
            leading = { CircleIconButton(R.drawable.ic_back, stringResource(R.string.back), onBack) },
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = if (maxWidth > 872.dp) (maxWidth - 840.dp) / 2 else 16.dp
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(
                    start = side,
                    end = side,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp,
                ),
            ) {
                item(key = "title") { CupertinoLargeTitle(title, Modifier.padding(bottom = 12.dp)) }
                item(key = "search") {
                    CupertinoSearchBar(
                        query,
                        { query = it },
                        stringResource(R.string.search_hint),
                        Modifier.padding(bottom = 8.dp),
                    )
                }
                if (shown.isEmpty()) {
                    item(key = "empty") { EmptyNote(stringResource(R.string.janani_pending_empty)) }
                } else {
                    val byArea = shown
                        .groupBy { areaNames[it.woman.areaId]?.takeIf { n -> n.isNotBlank() } ?: unassignedArea }
                        .entries
                        .sortedBy { it.key.lowercase() }
                    byArea.forEach { (areaTitle, areaWomen) ->
                        item(key = "jp_hdr_$areaTitle", contentType = "area_header") {
                            val c = Pink.colors
                            Row(
                                Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PinkIcon(R.drawable.ic_location, null, tint = c.ancMissed.ink, size = 15.dp)
                                PinkText(
                                    areaTitle,
                                    Modifier.weight(1f),
                                    style = PinkType.headline,
                                    color = c.textPrimary,
                                    maxLines = 1,
                                )
                                Pill("${areaWomen.size}", c.ancMissed)
                            }
                        }
                        val lastIndex = areaWomen.lastIndex
                        itemsIndexed(
                            items = areaWomen,
                            key = { _, item -> "jp_${areaTitle}_${item.woman.id}" },
                            contentType = { _, _ -> "woman_row" },
                        ) { index, item ->
                            val rowShape = groupedRowShape(index, lastIndex)
                            Column(
                                Modifier.fillMaxWidth()
                                    .iosScrollMotion("jp_${item.woman.id}")
                                    .clip(rowShape)
                                    .background(Pink.colors.surface),
                            ) {
                                if (index > 0) Hairline(startInset = 68.dp)
                                WomanRow(container, item, areaName = "") { onWoman(item.woman.id) }
                            }
                        }
                    }
                }
            }
        }
    }
}
