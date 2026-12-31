package org.rch.register.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.rch.register.R
import org.rch.register.data.backup.AutoBackupManager
import org.rch.register.data.db.AreaEntity
import org.rch.register.data.db.edd
import org.rch.register.data.sync.ImmunizationUrgency
import org.rch.register.data.sync.NotificationFeedStore
import org.rch.register.data.sync.SyncActivityEvent
import org.rch.register.data.sync.SyncMode
import org.rch.register.data.sync.SyncRunState
import org.rch.register.data.sync.SyncSessionState
import org.rch.register.di.AppContainer
import org.rch.register.ui.cupertino.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val HudCardShape = RoundedCornerShape(22.dp)
private val AreaCardShape = RoundedCornerShape(20.dp)
private val ChipShape = RoundedCornerShape(14.dp)
private val RailShape = RoundedCornerShape(99.dp)
private val NotifDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
private val NotifCaptionTnum = PinkType.caption.copy(fontFeatureSettings = "tnum")
private val NotifBadgeBold = PinkType.caption.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")

private enum class DueAlertKind { ANC_MISSED, ANC_DUE, DELIVERY_DUE, PNC, HBNC }

private data class DueAlertItem(
    val id: String,
    val pwId: Long,
    val areaName: String,
    val primaryTitle: String,
    val subtitle: String,
    val badgeText: String,
    val statusText: String,
    val kind: DueAlertKind,
    val isUrgent: Boolean,
    val sortKey: Long,
)

private data class ImmunizationAlertItem(
    val id: String,
    val pwId: Long,
    val areaName: String,
    val babyLabel: String,
    val motherName: String,
    val milestoneLabel: String,
    val vaccines: String,
    val dueDate: LocalDate,
    val urgency: ImmunizationUrgency,
    val daysFromToday: Long,
)

private data class OnDemandAlertsBundle(
    val dueByArea: List<Pair<String, List<DueAlertItem>>> = emptyList(),
    val immunizationByArea: List<Pair<String, List<ImmunizationAlertItem>>> = emptyList(),
    val totalDue: Int = 0,
    val totalImmunization: Int = 0,
)

/**
 * Circular bell icon button with a static (zero-animation, zero-battery-drain) unread dot
 * placed between the Dashboard e-Maatrini header and the Settings button.
 */
@Composable
fun NotificationBellButton(
    hasDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Pink.colors
    val cd = stringResource(R.string.notif_cd_open)
    Box(modifier.size(40.dp)) {
        CircleIconButton(R.drawable.ic_bell, cd, onClick)
        if (hasDot) {
            Box(
                Modifier.align(Alignment.TopEnd)
                    .padding(top = 3.dp, end = 3.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(c.highRisk.ink)
                    .border(1.5.dp, c.surface, CircleShape),
            )
        }
    }
}

/**
 * Dedicated futuristic Notification Center organized into:
 * 1. Live Sync Control HUD (Supabase / WhatsApp / Offline),
 * 2. Area-wise ASHA & Team Sync Activity (new PW registrations with count + ANC/Delivery/PNC/HBNC visits),
 * 3. Area-wise Due Visits (ANC, Delivery, Mother PNC, Newborn HBNC) with mother/baby names,
 * 4. Area-wise Newborn Immunization (UIP) milestones computed automatically from delivery date.
 *
 * Battery-first: loads detailed PNC/HBNC/Immunization projections ONLY on-demand when opened,
 * uses zero background polling, and renders zero continuous animations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationsScreen(
    container: AppContainer,
    areas: List<AreaEntity>,
    syncSession: SyncSessionState,
    syncRunState: SyncRunState,
    pendingSyncCount: Int,
    onSyncNow: () -> Unit,
    onSendWhatsApp: () -> Unit,
    onImportWhatsApp: () -> Unit,
    onOpenSettings: () -> Unit,
    onWoman: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Pink.colors
    val today by container.repository.today.collectAsStateWithLifecycle()
    val summaries by container.repository.summaries.collectAsStateWithLifecycle()
    val feedState by container.notificationFeed.state.collectAsStateWithLifecycle()

    var filterTab by rememberSaveable { mutableIntStateOf(0) } // 0=All, 1=Sync, 2=Due, 3=Vaccine
    var loadingOnDemand by remember { mutableStateOf(true) }
    var bundle by remember { mutableStateOf(OnDemandAlertsBundle()) }

    val areaNameById = remember(areas) { areas.associate { it.id to displayName(it.name) } }
    val areaNameByUuid = remember(areas) { areas.associate { it.recordUuid to displayName(it.name) } }
    val unknownArea = stringResource(R.string.notif_area_unknown)
    val missedAncLabel = stringResource(R.string.notif_due_missed_anc)
    val ancDueLabel = stringResource(R.string.notif_due_anc)
    val deliveryDueLabel = stringResource(R.string.notif_due_delivery)
    val pncFmt = stringResource(R.string.notif_due_pnc)
    val hbncFmt = stringResource(R.string.notif_due_hbnc)
    val hbncJointFmt = stringResource(R.string.notif_due_hbnc_joint)
    val overdueFmt = stringResource(R.string.notif_status_overdue)
    val todayFmt = stringResource(R.string.notif_status_today)
    val upcomingFmt = stringResource(R.string.notif_status_upcoming)
    val ancSubFmt = stringResource(R.string.notif_anc_sub)
    val babyOfFmt = stringResource(R.string.notif_baby_of)

    // Snapshot lastSeenFeedAtMs on screen entry so "New" pills remain visible during this visit,
    // then mark today's due alerts & sync feed read on entry.
    val initialSeenFeedMs = remember { feedState.lastSeenFeedAtMs }
    LaunchedEffect(today) {
        container.notificationFeed.markAllRead(today.toString())
    }

    // On-demand IO query for PNC, HBNC, and Newborn Immunization (never runs on Dashboard).
    LaunchedEffect(today, summaries, areaNameById) {
        loadingOnDemand = true
        val computed = withContext(Dispatchers.IO) {
            val dao = container.database.syncDao()
            val untilDate = today.plusDays(7)
            val pncRows = dao.duePncAlerts(untilDate)
            val hbncRows = dao.dueHbncAlerts(untilDate)
            val newbornRows = dao.recentNewbornAlerts(today.minusDays(300))

            val dueItems = ArrayList<DueAlertItem>()

            // 1. ANC Missed / ANC Due / Delivery Due from already-hot RAM summaries
            for (item in summaries) {
                val w = item.woman
                val areaLabel = areaNameById[w.areaId] ?: unknownArea
                val edd = w.edd(container.rules)
                val eddStr = edd.format(NotifDateFmt)
                if (item.ancMissed) {
                    dueItems.add(
                        DueAlertItem(
                            id = "anc_m_${w.id}",
                            pwId = w.id,
                            areaName = areaLabel,
                            primaryTitle = w.name,
                            subtitle = String.format(ancSubFmt, item.weeks, eddStr),
                            badgeText = missedAncLabel,
                            statusText = String.format(overdueFmt, eddStr),
                            kind = DueAlertKind.ANC_MISSED,
                            isUrgent = true,
                            sortKey = -200L,
                        ),
                    )
                } else if (item.ancDue) {
                    dueItems.add(
                        DueAlertItem(
                            id = "anc_d_${w.id}",
                            pwId = w.id,
                            areaName = areaLabel,
                            primaryTitle = w.name,
                            subtitle = String.format(ancSubFmt, item.weeks, eddStr),
                            badgeText = ancDueLabel,
                            statusText = String.format(todayFmt, today.format(NotifDateFmt)),
                            kind = DueAlertKind.ANC_DUE,
                            isUrgent = false,
                            sortKey = 0L,
                        ),
                    )
                }
                if (item.deliveryDue) {
                    val diff = ChronoUnit.DAYS.between(today, edd)
                    val statusTxt = when {
                        diff < 0L -> String.format(overdueFmt, eddStr)
                        diff == 0L -> String.format(todayFmt, eddStr)
                        else -> String.format(upcomingFmt, diff, eddStr)
                    }
                    dueItems.add(
                        DueAlertItem(
                            id = "del_${w.id}",
                            pwId = w.id,
                            areaName = areaLabel,
                            primaryTitle = w.name,
                            subtitle = String.format(ancSubFmt, item.weeks, eddStr),
                            badgeText = deliveryDueLabel,
                            statusText = statusTxt,
                            kind = DueAlertKind.DELIVERY_DUE,
                            isUrgent = diff <= 0L,
                            sortKey = diff - 50L,
                        ),
                    )
                }
            }

            // 2. Mother PNC visits due / upcoming
            for (row in pncRows) {
                val areaLabel = areaNameById[row.areaId] ?: unknownArea
                val diff = ChronoUnit.DAYS.between(today, row.scheduledDate)
                val dateStr = row.scheduledDate.format(NotifDateFmt)
                val statusTxt = when {
                    diff < 0L -> String.format(overdueFmt, dateStr)
                    diff == 0L -> String.format(todayFmt, dateStr)
                    else -> String.format(upcomingFmt, diff, dateStr)
                }
                dueItems.add(
                    DueAlertItem(
                        id = "pnc_${row.pwId}_${row.dayNumber}",
                        pwId = row.pwId,
                        areaName = areaLabel,
                        primaryTitle = row.motherName,
                        subtitle = String.format(pncFmt, row.dayNumber),
                        badgeText = String.format(pncFmt, row.dayNumber),
                        statusText = statusTxt,
                        kind = DueAlertKind.PNC,
                        isUrgent = diff < 0L,
                        sortKey = diff,
                    ),
                )
            }

            // 3. Newborn HBNC visits due / upcoming
            for (row in hbncRows) {
                val areaLabel = areaNameById[row.areaId] ?: unknownArea
                val diff = ChronoUnit.DAYS.between(today, row.scheduledDate)
                val dateStr = row.scheduledDate.format(NotifDateFmt)
                val statusTxt = when {
                    diff < 0L -> String.format(overdueFmt, dateStr)
                    diff == 0L -> String.format(todayFmt, dateStr)
                    else -> String.format(upcomingFmt, diff, dateStr)
                }
                val label = if (row.jointAnmCho) String.format(hbncJointFmt, row.dayNumber)
                else String.format(hbncFmt, row.dayNumber)
                dueItems.add(
                    DueAlertItem(
                        id = "hbnc_${row.pwId}_${row.babyLabel}_${row.dayNumber}",
                        pwId = row.pwId,
                        areaName = areaLabel,
                        primaryTitle = String.format(babyOfFmt, row.babyLabel, row.motherName),
                        subtitle = label,
                        badgeText = String.format(hbncFmt, row.dayNumber),
                        statusText = statusTxt,
                        kind = DueAlertKind.HBNC,
                        isUrgent = diff < 0L,
                        sortKey = diff,
                    ),
                )
            }

            // 4. Newborn Immunization (UIP) milestones for live births
            val immItems = ArrayList<ImmunizationAlertItem>()
            for (nb in newbornRows) {
                if (!nb.outcomeType.contains("LIVE", ignoreCase = true)) continue
                val milestone = NotificationFeedStore.computeNewbornImmunizationDue(nb.deliveryDate, today) ?: continue
                val areaLabel = areaNameById[nb.areaId] ?: unknownArea
                immItems.add(
                    ImmunizationAlertItem(
                        id = "imm_${nb.pwId}_${nb.babyLabel}_${milestone.milestoneLabel}",
                        pwId = nb.pwId,
                        areaName = areaLabel,
                        babyLabel = nb.babyLabel,
                        motherName = nb.motherName,
                        milestoneLabel = milestone.milestoneLabel,
                        vaccines = milestone.vaccines,
                        dueDate = milestone.dueDate,
                        urgency = milestone.urgency,
                        daysFromToday = milestone.daysFromToday,
                    ),
                )
            }

            val dueGrouped = dueItems
                .groupBy { it.areaName }
                .entries
                .sortedBy { it.key.lowercase() }
                .map { (area, list) -> area to list.sortedWith(compareBy<DueAlertItem> { it.sortKey }.thenBy { it.primaryTitle }) }

            val immGrouped = immItems
                .groupBy { it.areaName }
                .entries
                .sortedBy { it.key.lowercase() }
                .map { (area, list) -> area to list.sortedWith(compareBy<ImmunizationAlertItem> { it.daysFromToday }.thenBy { it.motherName }) }

            OnDemandAlertsBundle(
                dueByArea = dueGrouped,
                immunizationByArea = immGrouped,
                totalDue = dueItems.size,
                totalImmunization = immItems.size,
            )
        }
        bundle = computed
        loadingOnDemand = false
    }

    // Group ASHA & Team sync feed events area-wise (preserving newest area first)
    val syncFeedByArea = remember(feedState.events, areaNameByUuid, unknownArea) {
        val grouped = LinkedHashMap<String, MutableList<SyncActivityEvent>>()
        for (ev in feedState.events) {
            val resolvedArea = areaNameByUuid[ev.areaUuid]
                ?: ev.areaName.takeIf { it.isNotBlank() }?.let(::displayName)
                ?: unknownArea
            grouped.getOrPut(resolvedArea) { ArrayList() }.add(ev)
        }
        grouped.entries.map { it.key to it.value.toList() }
    }

    val tAll = stringResource(R.string.notif_tab_all)
    val tSync = stringResource(R.string.notif_tab_sync)
    val tDue = stringResource(R.string.notif_tab_due)
    val tVac = stringResource(R.string.notif_tab_vaccine)
    val totalSyncEvents = feedState.events.size
    val totalAll = totalSyncEvents + bundle.totalDue + bundle.totalImmunization
    val filterTabs = remember(tAll, tSync, tDue, tVac, totalAll, totalSyncEvents, bundle.totalDue, bundle.totalImmunization) {
        listOf(
            if (totalAll > 0) "$tAll ($totalAll)" else tAll,
            if (totalSyncEvents > 0) "$tSync ($totalSyncEvents)" else tSync,
            if (bundle.totalDue > 0) "$tDue (${bundle.totalDue})" else tDue,
            if (bundle.totalImmunization > 0) "$tVac (${bundle.totalImmunization})" else tVac,
        )
    }

    val nowMs = remember(feedState.events, syncSession.lastSyncedAt, syncRunState) { System.currentTimeMillis() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val side = if (maxWidth > 872.dp) (maxWidth - 840.dp) / 2 else 16.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = side,
                end = side,
                top = 8.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Futuristic Filter HUD
            item(key = "filter-hud", contentType = "filter") {
                CupertinoSegmentedControl(
                    options = filterTabs,
                    selected = filterTab,
                    onSelect = { filterTab = it },
                )
            }

            // 2. Live Sync Control Card (visible on All & Sync tabs)
            if (filterTab == 0 || filterTab == 1) {
                item(key = "sync-hub-header", contentType = "sec_header") {
                    NotifSectionHeader(
                        title = stringResource(R.string.notif_sec_sync_hub),
                        accentTone = c.hbnc,
                    )
                }
                item(key = "sync-hub-card", contentType = "sync_hub") {
                    when (syncSession.syncMode) {
                        SyncMode.SUPABASE_SYNC -> if (container.syncConfig.isConfigured) {
                            TeamSyncDashboardBar(
                                sessionState = syncSession,
                                runState = syncRunState,
                                pendingCount = pendingSyncCount,
                                syncConfigured = container.syncConfig.isConfigured,
                                onSyncNow = onSyncNow,
                                onOpenSettings = onOpenSettings,
                            )
                        } else {
                            OfflineSyncStatusCard(onOpenSettings = onOpenSettings)
                        }
                        SyncMode.WHATSAPP_SYNC -> WhatsAppSyncDashboardBar(
                            sessionState = syncSession,
                            onSend = onSendWhatsApp,
                            onImport = onImportWhatsApp,
                            onOpenSettings = onOpenSettings,
                        )
                        SyncMode.OFFLINE_ONLY -> OfflineSyncStatusCard(onOpenSettings = onOpenSettings)
                    }
                }
            }

            // 3. Area-Wise ASHA & Team Sync Activity Feed (All & Sync tabs)
            if (filterTab == 0 || filterTab == 1) {
                item(key = "asha-feed-header", contentType = "sec_header") {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        NotifSectionHeader(
                            title = stringResource(R.string.notif_sec_asha_feed),
                            accentTone = Tone(c.accentDeep, c.accentSoft),
                        )
                        if (feedState.events.isNotEmpty()) {
                            Box(
                                Modifier.pressScaleClickable(role = Role.Button, shape = CircleShape) {
                                    container.notificationFeed.clearSyncEvents()
                                }
                                    .background(c.muted)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                PinkText(
                                    stringResource(R.string.notif_clear_feed),
                                    style = PinkType.caption,
                                    color = c.textSecondary,
                                )
                            }
                        }
                    }
                }
                if (syncFeedByArea.isEmpty()) {
                    item(key = "asha-feed-empty", contentType = "empty") {
                        NotifEmptyCard(stringResource(R.string.notif_sec_asha_feed_empty))
                    }
                } else {
                    items(
                        items = syncFeedByArea,
                        key = { (area, _) -> "sync_area_$area" },
                        contentType = { "sync_area_card" },
                    ) { (areaName, events) ->
                        AreaNotificationCard(
                            areaName = areaName,
                            count = events.size,
                            areaTone = c.hbnc,
                        ) {
                            events.forEachIndexed { idx, ev ->
                                if (idx > 0) Hairline(startInset = 16.dp)
                                SyncActivityEventRow(
                                    event = ev,
                                    isNew = ev.timestampMs > initialSeenFeedMs,
                                    nowMs = nowMs,
                                )
                            }
                        }
                    }
                }
            }

            // 4. Area-Wise Due Visits: ANC, Delivery, Mother PNC, Newborn HBNC (All & Due tabs)
            if (filterTab == 0 || filterTab == 2) {
                item(key = "due-header", contentType = "sec_header") {
                    NotifSectionHeader(
                        title = stringResource(R.string.notif_sec_due),
                        accentTone = c.ancDue,
                    )
                }
                if (loadingOnDemand) {
                    item(key = "due-loading", contentType = "loading") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.Center) {
                            CupertinoSpinner(size = 24.dp)
                        }
                    }
                } else if (bundle.dueByArea.isEmpty()) {
                    item(key = "due-empty", contentType = "empty") {
                        NotifEmptyCard(stringResource(R.string.notif_sec_due_empty))
                    }
                } else {
                    items(
                        items = bundle.dueByArea,
                        key = { (area, _) -> "due_area_$area" },
                        contentType = { "due_area_card" },
                    ) { (areaName, itemsList) ->
                        AreaNotificationCard(
                            areaName = areaName,
                            count = itemsList.size,
                            areaTone = c.ancDue,
                        ) {
                            itemsList.forEachIndexed { idx, alert ->
                                if (idx > 0) Hairline(startInset = 22.dp)
                                DueAlertRow(alert = alert, onClick = { onWoman(alert.pwId) })
                            }
                        }
                    }
                }
            }

            // 5. Area-Wise Newborn Immunization (All & Vaccine tabs)
            if (filterTab == 0 || filterTab == 3) {
                item(key = "vac-header", contentType = "sec_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        NotifSectionHeader(
                            title = stringResource(R.string.notif_sec_vaccine),
                            accentTone = c.pnc,
                        )
                        PinkText(
                            stringResource(R.string.notif_sec_vaccine_note),
                            Modifier.padding(start = 6.dp),
                            PinkType.caption,
                            c.textTertiary,
                        )
                    }
                }
                if (loadingOnDemand) {
                    item(key = "vac-loading", contentType = "loading") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.Center) {
                            CupertinoSpinner(size = 24.dp)
                        }
                    }
                } else if (bundle.immunizationByArea.isEmpty()) {
                    item(key = "vac-empty", contentType = "empty") {
                        NotifEmptyCard(stringResource(R.string.notif_sec_vaccine_empty))
                    }
                } else {
                    items(
                        items = bundle.immunizationByArea,
                        key = { (area, _) -> "vac_area_$area" },
                        contentType = { "vac_area_card" },
                    ) { (areaName, itemsList) ->
                        AreaNotificationCard(
                            areaName = areaName,
                            count = itemsList.size,
                            areaTone = c.pnc,
                        ) {
                            itemsList.forEachIndexed { idx, item ->
                                if (idx > 0) Hairline(startInset = 22.dp)
                                ImmunizationAlertRow(
                                    item = item,
                                    babyOfFmt = babyOfFmt,
                                    overdueFmt = overdueFmt,
                                    todayFmt = todayFmt,
                                    upcomingFmt = upcomingFmt,
                                    onClick = { onWoman(item.pwId) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotifSectionHeader(title: String, accentTone: Tone) {
    val c = Pink.colors
    Row(
        Modifier.padding(start = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(width = 4.dp, height = 14.dp)
                .clip(RailShape)
                .background(accentTone.ink),
        )
        PinkText(
            title.uppercase(),
            style = NotifBadgeBold,
            color = c.textSecondary,
        )
    }
}

/** Visually separated village Area card with tinted top header bar and distinct spacing. */
@Composable
private fun AreaNotificationCard(
    areaName: String,
    count: Int,
    areaTone: Tone,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Pink.colors
    Column(
        Modifier.fillMaxWidth()
            .clip(AreaCardShape)
            .background(c.surface)
            .border(
                width = if (c.isDark) 0.75.dp else 0.5.dp,
                color = if (c.isDark) c.hairline else areaTone.ink.copy(alpha = 0.22f),
                shape = AreaCardShape,
            ),
    ) {
        // Futuristic tinted area header strip
        Row(
            Modifier.fillMaxWidth()
                .background(if (c.isDark) areaTone.fill.copy(alpha = 0.55f) else areaTone.fill.copy(alpha = 0.65f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PinkIcon(R.drawable.ic_location, null, tint = areaTone.ink, size = 16.dp)
            PinkText(
                areaName,
                Modifier.weight(1f),
                style = PinkType.headline,
                color = c.textPrimary,
                maxLines = 1,
            )
            Box(
                Modifier.clip(CircleShape)
                    .background(c.surface.copy(alpha = 0.88f))
                    .border(0.5.dp, areaTone.ink.copy(alpha = 0.35f), CircleShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                PinkText(
                    stringResource(R.string.notif_area_count, count),
                    style = NotifBadgeBold,
                    color = areaTone.ink,
                )
            }
        }
        Hairline()
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncActivityEventRow(
    event: SyncActivityEvent,
    isNew: Boolean,
    nowMs: Long,
) {
    val c = Pink.colors
    val ago = AutoBackupManager.formatTimeAgo((nowMs - event.timestampMs).coerceAtLeast(0L))
    val isWa = event.source == NotificationFeedStore.SOURCE_WHATSAPP

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 3.dp)
                .size(width = 3.5.dp, height = 38.dp)
                .clip(RailShape)
                .background(if (isNew) c.accent else c.hbnc.ink.copy(alpha = 0.55f)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PinkText(
                    text = if (event.actorName.isNotBlank()) {
                        stringResource(R.string.notif_synced_by, event.actorName, ago)
                    } else {
                        stringResource(R.string.notif_synced_time_only, ago)
                    },
                    modifier = Modifier.weight(1f),
                    style = NotifCaptionTnum,
                    color = c.textSecondary,
                    maxLines = 1,
                )
                Pill(
                    stringResource(if (isWa) R.string.notif_source_whatsapp else R.string.notif_source_cloud),
                    if (isWa) c.noRisk else c.hbnc,
                )
                if (isNew) {
                    Pill(stringResource(R.string.notif_unread_badge), Tone(c.accentDeep, c.accentSoft))
                }
            }

            if (event.newWomenCount > 0) {
                val namesPreview = event.newWomenNames.joinToString(", ")
                val pwText = if (namesPreview.isNotBlank()) {
                    stringResource(R.string.notif_new_pw_detail, event.newWomenCount, namesPreview)
                } else {
                    stringResource(R.string.notif_new_pw_detail_plain, event.newWomenCount)
                }
                PinkText(pwText, style = PinkType.subhead, color = c.textPrimary)
            } else if (event.updatedWomenCount > 0 && event.totalVisits == 0) {
                PinkText(
                    stringResource(R.string.notif_updated_pw_detail, event.updatedWomenCount),
                    style = PinkType.subhead,
                    color = c.textPrimary,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (event.newWomenCount > 0) {
                    Pill(stringResource(R.string.notif_new_pw_badge, event.newWomenCount), c.noRisk)
                }
                if (event.ancCount > 0) {
                    Pill(stringResource(R.string.notif_visits_anc, event.ancCount), c.ancDue)
                }
                if (event.deliveryCount > 0) {
                    Pill(stringResource(R.string.notif_visits_delivery, event.deliveryCount), c.deliveryDue)
                }
                if (event.pncCount > 0) {
                    Pill(stringResource(R.string.notif_visits_pnc, event.pncCount), c.pnc)
                }
                if (event.hbncCount > 0) {
                    Pill(stringResource(R.string.notif_visits_hbnc, event.hbncCount), c.hbnc)
                }
            }
        }
    }
}

@Composable
private fun DueAlertRow(
    alert: DueAlertItem,
    onClick: () -> Unit,
) {
    val c = Pink.colors
    val tone = when (alert.kind) {
        DueAlertKind.ANC_MISSED -> c.highRisk
        DueAlertKind.ANC_DUE -> c.ancDue
        DueAlertKind.DELIVERY_DUE -> c.deliveryDue
        DueAlertKind.PNC -> c.pnc
        DueAlertKind.HBNC -> c.hbnc
    }
    Row(
        Modifier.fillMaxWidth()
            .pressScaleClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(width = 3.5.dp, height = 36.dp)
                .clip(RailShape)
                .background(if (alert.isUrgent) c.highRisk.ink else tone.ink),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PinkText(
                    alert.primaryTitle,
                    Modifier.weight(1f, fill = false),
                    style = PinkType.headline,
                    maxLines = 1,
                )
                Pill(alert.badgeText, tone)
            }
            PinkText(alert.subtitle, style = PinkType.footnote, color = c.textSecondary, maxLines = 1)
            PinkText(
                alert.statusText,
                style = NotifCaptionTnum,
                color = if (alert.isUrgent) c.highRisk.ink else tone.ink,
                maxLines = 1,
            )
        }
        PinkIcon(R.drawable.ic_chevron_right, null, tint = c.textTertiary, size = 15.dp)
    }
}

@Composable
private fun ImmunizationAlertRow(
    item: ImmunizationAlertItem,
    babyOfFmt: String,
    overdueFmt: String,
    todayFmt: String,
    upcomingFmt: String,
    onClick: () -> Unit,
) {
    val c = Pink.colors
    val dateStr = item.dueDate.format(NotifDateFmt)
    val statusText = when (item.urgency) {
        ImmunizationUrgency.OVERDUE -> String.format(overdueFmt, dateStr)
        ImmunizationUrgency.DUE_TODAY -> String.format(todayFmt, dateStr)
        ImmunizationUrgency.UPCOMING -> String.format(upcomingFmt, item.daysFromToday, dateStr)
    }
    val statusTone = when (item.urgency) {
        ImmunizationUrgency.OVERDUE -> c.highRisk
        ImmunizationUrgency.DUE_TODAY -> c.pnc
        ImmunizationUrgency.UPCOMING -> c.deliveryDue
    }
    Row(
        Modifier.fillMaxWidth()
            .pressScaleClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(width = 3.5.dp, height = 42.dp)
                .clip(RailShape)
                .background(statusTone.ink),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PinkText(
                    String.format(babyOfFmt, item.babyLabel, item.motherName),
                    Modifier.weight(1f, fill = false),
                    style = PinkType.headline,
                    maxLines = 1,
                )
                Pill(item.milestoneLabel, c.pnc)
            }
            PinkText(item.vaccines, style = PinkType.footnote, color = c.textSecondary, maxLines = 2)
            PinkText(statusText, style = NotifCaptionTnum, color = statusTone.ink, maxLines = 1)
        }
        PinkIcon(R.drawable.ic_chevron_right, null, tint = c.textTertiary, size = 15.dp)
    }
}

@Composable
private fun OfflineSyncStatusCard(onOpenSettings: () -> Unit) {
    val c = Pink.colors
    Row(
        Modifier.fillMaxWidth()
            .clip(HudCardShape)
            .background(c.surface)
            .border(0.5.dp, c.hairline, HudCardShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconBadge(R.drawable.ic_lock, Tone(c.accentDeep, c.accentSoft), size = 34.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PinkText(stringResource(R.string.notif_offline_title), style = PinkType.subhead)
            PinkText(stringResource(R.string.notif_offline_sub), style = PinkType.caption, color = c.textSecondary)
        }
        Box(
            Modifier.pressScaleClickable(role = Role.Button, shape = ChipShape, onClick = onOpenSettings)
                .background(c.accentSoft)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            PinkText(stringResource(R.string.notif_open_settings), style = NotifBadgeBold, color = c.accentDeep)
        }
    }
}

@Composable
private fun NotifEmptyCard(text: String) {
    val c = Pink.colors
    Box(
        Modifier.fillMaxWidth()
            .clip(AreaCardShape)
            .background(c.surface)
            .border(0.5.dp, c.hairline, AreaCardShape)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        PinkText(text, style = PinkType.footnote, color = c.textSecondary)
    }
}
