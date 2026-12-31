package org.rch.register.ui.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import org.rch.register.R
import org.rch.register.data.backup.AutoBackupManager
import org.rch.register.data.db.AreaEntity
import org.rch.register.data.db.edd
import org.rch.register.data.sync.ChildHealth
import org.rch.register.data.sync.DoseStatus
import org.rch.register.data.sync.NotificationFeedStore
import org.rch.register.data.sync.SyncActivityEvent
import org.rch.register.data.sync.SyncMode
import org.rch.register.data.sync.SyncRunState
import org.rch.register.data.sync.SyncSessionState
import org.rch.register.di.AppContainer
import org.rch.register.domain.DueState
import org.rch.register.domain.PwStatus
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
    val motherName: String,
    val babyLabel: String? = null,
    val subtitle: String,
    val badgeText: String,
    val statusText: String,
    val kind: DueAlertKind,
    val isOverdue: Boolean,
    val sortKey: Long,
    val targetTab: Int,
)

private data class GroupedMotherDueAlert(
    val pwId: Long,
    val areaName: String,
    val motherName: String,
    val babyNames: List<String>,
    val items: List<DueAlertItem>,
    val missedAncNumbers: List<Int>,
    val primaryItem: DueAlertItem,
    val overdueCount: Int,
    val upcomingCount: Int,
)

private data class VaccineAlertEntry(
    val id: String,
    val babyName: String,
    val shortName: String,
    val vaccinesDetail: String,
    val dueDate: LocalDate,
    val status: DoseStatus,
    val daysFromToday: Long,
)

private data class GroupedMotherVaccineAlert(
    val pwId: Long,
    val areaName: String,
    val motherName: String,
    val entries: List<VaccineAlertEntry>,
    val primaryEntry: VaccineAlertEntry,
    val overdueCount: Int,
    val dueSoonCount: Int,
)

private data class OnDemandAlertsBundle(
    val dueByArea: List<Pair<String, List<GroupedMotherDueAlert>>> = emptyList(),
    val immunizationByArea: List<Pair<String, List<GroupedMotherVaccineAlert>>> = emptyList(),
    val totalDueMothers: Int = 0,
    val totalImmunizationMothers: Int = 0,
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
 * Area-wise Notification Center:
 * - Strictly ONE collapsed row per mother/patient (no repeated cards filling the screen).
 * - Upcoming window: strictly coming 3 days (today through today + 3 days).
 * - Overdue items: ALWAYS shown regardless of how many days have passed.
 * - Multiple missed ANC windows (e.g. ANC 1, 2, 3): shows latest missed (ANC 3 Overdue),
 *   while inside the mother's profile all missed windows remain fully visible.
 * - Click flow: tapping a mother's row opens a compact breakdown sheet -> jump straight into
 *   her matching profile tab (ANC Visits / Delivery & PNC / Child & Vaccine).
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
    onOpenWomanTab: (Long, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Pink.colors
    val today by container.repository.today.collectAsStateWithLifecycle()
    val summaries by container.repository.summaries.collectAsStateWithLifecycle()
    val feedState by container.notificationFeed.state.collectAsStateWithLifecycle()

    var filterTab by rememberSaveable { mutableIntStateOf(0) } // 0=All, 1=Sync, 2=Due, 3=Vaccine
    var loadingOnDemand by remember { mutableStateOf(true) }
    var bundle by remember { mutableStateOf(OnDemandAlertsBundle()) }
    var selectedDueMother by remember { mutableStateOf<GroupedMotherDueAlert?>(null) }
    var selectedVaccineMother by remember { mutableStateOf<GroupedMotherVaccineAlert?>(null) }
    var lastClearedUndo by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val clearedToastLabel = stringResource(R.string.notif_cleared_toast)
    val todayIso = today.toString()
    val dismissedToday = remember(feedState.dismissedAlertDate, feedState.dismissedAlertIds, todayIso) {
        feedState.activeDismissedIds(todayIso)
    }

    LaunchedEffect(lastClearedUndo) {
        if (lastClearedUndo != null) {
            delay(4_500L)
            lastClearedUndo = null
        }
    }

    val areaNameById = remember(areas) { areas.associate { it.id to displayName(it.name) } }
    val areaNameByUuid = remember(areas) { areas.associate { it.recordUuid to displayName(it.name) } }
    val unknownArea = stringResource(R.string.notif_area_unknown)
    val ancMissedNFmt = stringResource(R.string.notif_due_anc_missed_n)
    val ancDueNFmt = stringResource(R.string.notif_due_anc_n)
    val ancSoonNFmt = stringResource(R.string.notif_due_anc_soon)
    val deliveryDueLabel = stringResource(R.string.notif_due_delivery)
    val pncFmt = stringResource(R.string.notif_due_pnc)
    val hbncFmt = stringResource(R.string.notif_due_hbnc)
    val hbncJointFmt = stringResource(R.string.notif_due_hbnc_joint)
    val overdueFmt = stringResource(R.string.notif_status_overdue)
    val todayFmt = stringResource(R.string.notif_status_today)
    val upcomingFmt = stringResource(R.string.notif_status_upcoming)
    val ancSubFmt = stringResource(R.string.notif_anc_sub)

    val initialSeenFeedMs = remember { feedState.lastSeenFeedAtMs }
    LaunchedEffect(today) {
        container.notificationFeed.markAllRead(today.toString())
    }

    // On-demand IO projection (strictly 3-day upcoming window + unbounded overdue, grouped per mother)
    LaunchedEffect(today, summaries, areaNameById) {
        loadingOnDemand = true
        val computed = withContext(Dispatchers.IO) {
            val dao = container.database.syncDao()
            val untilDate = today.plusDays(ChildHealth.UPCOMING_NOTIFY_DAYS) // STRICTLY next 3 days!
            val pncRows = dao.duePncAlerts(untilDate)
            val hbncRows = dao.dueHbncAlerts(untilDate)
            val newbornRows = dao.allActiveNewbornAlerts()

            val activePwIds = summaries.filter { it.woman.status == PwStatus.ACTIVE_ANC }.map { it.woman.id }
            val ancByPw = if (activePwIds.isEmpty()) emptyMap()
            else activePwIds.chunked(400).flatMap { dao.ancByPwIds(it) }
                .filter { !it.isDeleted }
                .groupBy { it.pwId }

            val rawDueByMother = LinkedHashMap<Long, MutableList<DueAlertItem>>()
            val missedAncByMother = HashMap<Long, List<Int>>()
            val motherMeta = HashMap<Long, Pair<String, String>>() // pwId -> (areaName, motherName)

            fun addDue(pwId: Long, areaName: String, motherName: String, item: DueAlertItem) {
                motherMeta[pwId] = areaName to motherName
                rawDueByMother.getOrPut(pwId) { ArrayList() }.add(item)
            }

            // 1. ANC (latest missed ONLY, due now, or upcoming <= 3 days) & Delivery (overdue or <= 3 days)
            for (item in summaries) {
                val w = item.woman
                if (w.status != PwStatus.ACTIVE_ANC) continue
                val areaLabel = areaNameById[w.areaId] ?: unknownArea
                val lmp = container.rules.effectiveLmp(w.lmpDate, w.eddOverrideDate)
                val edd = w.edd(container.rules)
                val eddStr = edd.format(NotifDateFmt)
                val visitDates = ancByPw[w.id].orEmpty().map { it.visitDate }
                val windows = container.rules.ancStates(lmp, w.registrationDate, visitDates, today)

                // Exact user rule: if ANC 1, 2, 3 are all missed, notify ONLY latest missed (ANC 3).
                val missedWins = windows.filter { it.state == DueState.MISSED }.map { it.window }.sorted()
                val latestMissed = ChildHealth.latestMissedAncWindow(missedWins)
                if (latestMissed != null) {
                    missedAncByMother[w.id] = missedWins
                    val winObj = windows.first { it.window == latestMissed }
                    val endStr = winObj.end.format(NotifDateFmt)
                    addDue(
                        w.id, areaLabel, w.name,
                        DueAlertItem(
                            id = "anc_m_${w.id}_$latestMissed",
                            pwId = w.id,
                            areaName = areaLabel,
                            motherName = w.name,
                            subtitle = String.format(ancSubFmt, item.weeks, eddStr),
                            badgeText = String.format(ancMissedNFmt, latestMissed),
                            statusText = String.format(overdueFmt, endStr),
                            kind = DueAlertKind.ANC_MISSED,
                            isOverdue = true,
                            sortKey = ChronoUnit.DAYS.between(today, winObj.end) - 100L,
                            targetTab = 1,
                        ),
                    )
                }

                // Active DUE window
                windows.firstOrNull { it.state == DueState.DUE }?.let { win ->
                    val endStr = win.end.format(NotifDateFmt)
                    addDue(
                        w.id, areaLabel, w.name,
                        DueAlertItem(
                            id = "anc_d_${w.id}_${win.window}",
                            pwId = w.id,
                            areaName = areaLabel,
                            motherName = w.name,
                            subtitle = String.format(ancSubFmt, item.weeks, eddStr),
                            badgeText = String.format(ancDueNFmt, win.window),
                            statusText = String.format(todayFmt, endStr),
                            kind = DueAlertKind.ANC_DUE,
                            isOverdue = false,
                            sortKey = 0L,
                            targetTab = 1,
                        ),
                    )
                }

                // Upcoming ANC window starting within strictly next 3 days
                windows.firstOrNull {
                    it.state == DueState.UPCOMING &&
                        ChronoUnit.DAYS.between(today, it.start) in 1L..ChildHealth.UPCOMING_NOTIFY_DAYS
                }?.let { win ->
                    val daysAhead = ChronoUnit.DAYS.between(today, win.start)
                    addDue(
                        w.id, areaLabel, w.name,
                        DueAlertItem(
                            id = "anc_u_${w.id}_${win.window}",
                            pwId = w.id,
                            areaName = areaLabel,
                            motherName = w.name,
                            subtitle = String.format(ancSubFmt, item.weeks, eddStr),
                            badgeText = String.format(ancSoonNFmt, win.window, daysAhead),
                            statusText = String.format(upcomingFmt, daysAhead, win.start.format(NotifDateFmt)),
                            kind = DueAlertKind.ANC_DUE,
                            isOverdue = false,
                            sortKey = daysAhead,
                            targetTab = 1,
                        ),
                    )
                }

                // Delivery due: overdue (any days passed) OR due within strictly next 3 days
                val delDiff = ChronoUnit.DAYS.between(today, edd)
                if (delDiff <= ChildHealth.UPCOMING_NOTIFY_DAYS) {
                    val statusTxt = when {
                        delDiff < 0L -> String.format(overdueFmt, eddStr)
                        delDiff == 0L -> String.format(todayFmt, eddStr)
                        else -> String.format(upcomingFmt, delDiff, eddStr)
                    }
                    addDue(
                        w.id, areaLabel, w.name,
                        DueAlertItem(
                            id = "del_${w.id}",
                            pwId = w.id,
                            areaName = areaLabel,
                            motherName = w.name,
                            subtitle = String.format(ancSubFmt, item.weeks, eddStr),
                            badgeText = deliveryDueLabel,
                            statusText = statusTxt,
                            kind = DueAlertKind.DELIVERY_DUE,
                            isOverdue = delDiff < 0L,
                            sortKey = delDiff - 50L,
                            targetTab = 2,
                        ),
                    )
                }
            }

            // 2. Mother PNC visits (ALL overdue + upcoming <= 3 days)
            for (row in pncRows) {
                val areaLabel = areaNameById[row.areaId] ?: unknownArea
                val diff = ChronoUnit.DAYS.between(today, row.scheduledDate)
                val dateStr = row.scheduledDate.format(NotifDateFmt)
                val statusTxt = when {
                    diff < 0L -> String.format(overdueFmt, dateStr)
                    diff == 0L -> String.format(todayFmt, dateStr)
                    else -> String.format(upcomingFmt, diff, dateStr)
                }
                addDue(
                    row.pwId, areaLabel, row.motherName,
                    DueAlertItem(
                        id = "pnc_${row.pwId}_${row.dayNumber}",
                        pwId = row.pwId,
                        areaName = areaLabel,
                        motherName = row.motherName,
                        subtitle = String.format(pncFmt, row.dayNumber),
                        badgeText = String.format(pncFmt, row.dayNumber),
                        statusText = statusTxt,
                        kind = DueAlertKind.PNC,
                        isOverdue = diff < 0L,
                        sortKey = diff,
                        targetTab = 2,
                    ),
                )
            }

            // 3. Newborn HBNC visits (ALL overdue + upcoming <= 3 days)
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
                addDue(
                    row.pwId, areaLabel, row.motherName,
                    DueAlertItem(
                        id = "hbnc_${row.pwId}_${row.babyLabel}_${row.dayNumber}",
                        pwId = row.pwId,
                        areaName = areaLabel,
                        motherName = row.motherName,
                        babyLabel = row.babyLabel,
                        subtitle = "${row.babyLabel} · $label",
                        badgeText = String.format(hbncFmt, row.dayNumber),
                        statusText = statusTxt,
                        kind = DueAlertKind.HBNC,
                        isOverdue = diff < 0L,
                        sortKey = diff,
                        targetTab = 2,
                    ),
                )
            }

            // Collapse to ONE single notification card per mother
            val groupedMothers = rawDueByMother.entries.mapNotNull { (pwId, list) ->
                val meta = motherMeta[pwId] ?: return@mapNotNull null
                val sorted = list.sortedWith(compareBy<DueAlertItem> { !it.isOverdue }.thenBy { it.sortKey })
                val babyNames = sorted.mapNotNull { it.babyLabel?.takeIf { b -> b.isNotBlank() } }.distinct()
                GroupedMotherDueAlert(
                    pwId = pwId,
                    areaName = meta.first,
                    motherName = meta.second,
                    babyNames = babyNames,
                    items = sorted,
                    missedAncNumbers = missedAncByMother[pwId].orEmpty(),
                    primaryItem = sorted.first(),
                    overdueCount = sorted.count { it.isOverdue },
                    upcomingCount = sorted.count { !it.isOverdue },
                )
            }

            val dueByArea = groupedMothers
                .groupBy { it.areaName }
                .entries
                .sortedBy { it.key.lowercase() }
                .map { (area, list) ->
                    area to list.sortedWith(
                        compareBy<GroupedMotherDueAlert> { it.overdueCount == 0 }
                            .thenBy { it.primaryItem.sortKey }
                            .thenBy { it.motherName },
                    )
                }

            // 4. Newborn Immunization (NIS / UIP): ALL overdue + upcoming <= 3 days, ONE row per mother!
            val vacByMother = LinkedHashMap<Long, MutableList<VaccineAlertEntry>>()
            val vacMeta = HashMap<Long, Pair<String, String>>()
            for (nb in newbornRows) {
                if (!nb.outcomeType.contains("LIVE", ignoreCase = true)) continue
                val childMeta = ChildHealth.decodeMeta(nb.notes)
                val babyName = childMeta.childName.ifBlank { nb.babyLabel }
                val evaluated = ChildHealth.evaluateSchedule(
                    deliveryDate = nb.deliveryDate,
                    today = today,
                    recordedDoses = childMeta.doses,
                    jeEndemicDistrict = childMeta.jeEndemicDistrict,
                )
                val notifiable = ChildHealth.filterNotifiableVaccines(evaluated, ChildHealth.UPCOMING_NOTIFY_DAYS)
                if (notifiable.isEmpty()) continue
                val areaLabel = areaNameById[nb.areaId] ?: unknownArea
                vacMeta[nb.pwId] = areaLabel to nb.motherName
                val bucket = vacByMother.getOrPut(nb.pwId) { ArrayList() }
                for (dose in notifiable) {
                    bucket.add(
                        VaccineAlertEntry(
                            id = "${nb.pwId}_${babyName}_${dose.def.id}",
                            babyName = babyName,
                            shortName = dose.def.shortName,
                            vaccinesDetail = "${dose.def.fullName} (${dose.def.doseText})",
                            dueDate = dose.dueDate,
                            status = dose.status,
                            daysFromToday = dose.daysFromToday,
                        ),
                    )
                }
            }

            val groupedVaccines = vacByMother.entries.mapNotNull { (pwId, entries) ->
                val meta = vacMeta[pwId] ?: return@mapNotNull null
                val sorted = entries.sortedWith(compareBy<VaccineAlertEntry> { it.status != DoseStatus.OVERDUE }.thenBy { it.daysFromToday })
                GroupedMotherVaccineAlert(
                    pwId = pwId,
                    areaName = meta.first,
                    motherName = meta.second,
                    entries = sorted,
                    primaryEntry = sorted.first(),
                    overdueCount = sorted.count { it.status == DoseStatus.OVERDUE },
                    dueSoonCount = sorted.count { it.status != DoseStatus.OVERDUE },
                )
            }

            val immByArea = groupedVaccines
                .groupBy { it.areaName }
                .entries
                .sortedBy { it.key.lowercase() }
                .map { (area, list) ->
                    area to list.sortedWith(
                        compareBy<GroupedMotherVaccineAlert> { it.overdueCount == 0 }
                            .thenBy { it.primaryEntry.daysFromToday }
                            .thenBy { it.motherName },
                    )
                }

            OnDemandAlertsBundle(
                dueByArea = dueByArea,
                immunizationByArea = immByArea,
                totalDueMothers = groupedMothers.size,
                totalImmunizationMothers = groupedVaccines.size,
            )
        }
        bundle = computed
        loadingOnDemand = false
    }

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

    val visibleDueByArea = remember(bundle.dueByArea, dismissedToday) {
        bundle.dueByArea.mapNotNull { (area, list) ->
            val kept = list.filterNot { "due_${it.pwId}" in dismissedToday }
            if (kept.isEmpty()) null else area to kept
        }
    }
    val visibleImmByArea = remember(bundle.immunizationByArea, dismissedToday) {
        bundle.immunizationByArea.mapNotNull { (area, list) ->
            val kept = list.filterNot { "vac_${it.pwId}" in dismissedToday }
            if (kept.isEmpty()) null else area to kept
        }
    }
    val visibleDueCount = remember(visibleDueByArea) { visibleDueByArea.sumOf { it.second.size } }
    val visibleImmCount = remember(visibleImmByArea) { visibleImmByArea.sumOf { it.second.size } }

    val tAll = stringResource(R.string.notif_tab_all)
    val tSync = stringResource(R.string.notif_tab_sync)
    val tDue = stringResource(R.string.notif_tab_due)
    val tVac = stringResource(R.string.notif_tab_vaccine)
    val totalSyncEvents = feedState.events.size
    val totalAll = totalSyncEvents + visibleDueCount + visibleImmCount
    val filterTabs = remember(tAll, tSync, tDue, tVac, totalAll, totalSyncEvents, visibleDueCount, visibleImmCount) {
        listOf(
            if (totalAll > 0) "$tAll ($totalAll)" else tAll,
            if (totalSyncEvents > 0) "$tSync ($totalSyncEvents)" else tSync,
            if (visibleDueCount > 0) "$tDue ($visibleDueCount)" else tDue,
            if (visibleImmCount > 0) "$tVac ($visibleImmCount)" else tVac,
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
            item(key = "filter-hud", contentType = "filter") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CupertinoSegmentedControl(
                        options = filterTabs,
                        selected = filterTab,
                        onSelect = { filterTab = it },
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        PinkText(
                            stringResource(R.string.notif_swipe_hint),
                            style = PinkType.caption,
                            color = c.textTertiary,
                        )
                        if (dismissedToday.isNotEmpty()) {
                            Box(
                                Modifier.pressScaleClickable(role = Role.Button, shape = CircleShape) {
                                    container.notificationFeed.restoreAllDismissedAlerts()
                                    lastClearedUndo = null
                                }
                                    .background(c.accentSoft)
                                    .padding(horizontal = 9.dp, vertical = 3.dp),
                            ) {
                                PinkText(
                                    stringResource(R.string.notif_restore_dismissed, dismissedToday.size),
                                    style = NotifBadgeBold,
                                    color = c.accentDeep,
                                )
                            }
                        }
                    }
                }
            }

            if (filterTab == 0 || filterTab == 1) {
                item(key = "sync-hub-header", contentType = "sec_header") {
                    NotifSectionHeader(title = stringResource(R.string.notif_sec_sync_hub), accentTone = c.hbnc)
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
                            modifier = Modifier.iosScrollMotion("sync_area_$areaName"),
                        ) {
                            events.forEachIndexed { idx, ev ->
                                if (idx > 0) Hairline(startInset = 16.dp)
                                key(ev.id) {
                                    SwipeToClearNotificationRow(
                                        onClear = {
                                            val removed = container.notificationFeed.dismissSyncEvent(ev.id)
                                            if (removed != null) {
                                                lastClearedUndo = clearedToastLabel to {
                                                    container.notificationFeed.restoreSyncEvent(removed)
                                                }
                                            }
                                        },
                                    ) {
                                        SyncActivityEventRow(ev, isNew = ev.timestampMs > initialSeenFeedMs, nowMs = nowMs)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (filterTab == 0 || filterTab == 2) {
                item(key = "due-header", contentType = "sec_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        NotifSectionHeader(title = stringResource(R.string.notif_sec_due), accentTone = c.ancDue)
                        PinkText(
                            stringResource(R.string.notif_window_note),
                            Modifier.padding(start = 6.dp),
                            PinkType.caption,
                            c.textTertiary,
                        )
                    }
                }
                if (loadingOnDemand) {
                    item(key = "due-loading", contentType = "loading") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.Center) { CupertinoSpinner(size = 24.dp) }
                    }
                } else if (visibleDueByArea.isEmpty()) {
                    item(key = "due-empty", contentType = "empty") {
                        NotifEmptyCard(stringResource(R.string.notif_sec_due_empty))
                    }
                } else {
                    items(
                        items = visibleDueByArea,
                        key = { (area, _) -> "due_area_$area" },
                        contentType = { "due_area_card" },
                    ) { (areaName, mothers) ->
                        AreaNotificationCard(
                            areaName = areaName,
                            count = mothers.size,
                            areaTone = c.ancDue,
                            modifier = Modifier.iosScrollMotion("due_area_$areaName"),
                        ) {
                            mothers.forEachIndexed { idx, motherGroup ->
                                if (idx > 0) Hairline(startInset = 22.dp)
                                val alertKey = "due_${motherGroup.pwId}"
                                key(alertKey) {
                                    SwipeToClearNotificationRow(
                                        onClear = {
                                            container.notificationFeed.dismissAlertForToday(alertKey, todayIso)
                                            lastClearedUndo = "${motherGroup.motherName} · $clearedToastLabel" to {
                                                container.notificationFeed.restoreAlertForToday(alertKey, todayIso)
                                            }
                                        },
                                    ) {
                                        GroupedMotherDueRow(
                                            group = motherGroup,
                                            onClick = { selectedDueMother = motherGroup },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (filterTab == 0 || filterTab == 3) {
                item(key = "vac-header", contentType = "sec_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        NotifSectionHeader(title = stringResource(R.string.notif_sec_vaccine), accentTone = c.pnc)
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
                        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.Center) { CupertinoSpinner(size = 24.dp) }
                    }
                } else if (visibleImmByArea.isEmpty()) {
                    item(key = "vac-empty", contentType = "empty") {
                        NotifEmptyCard(stringResource(R.string.notif_sec_vaccine_empty))
                    }
                } else {
                    items(
                        items = visibleImmByArea,
                        key = { (area, _) -> "vac_area_$area" },
                        contentType = { "vac_area_card" },
                    ) { (areaName, groups) ->
                        AreaNotificationCard(
                            areaName = areaName,
                            count = groups.size,
                            areaTone = c.pnc,
                            modifier = Modifier.iosScrollMotion("vac_area_$areaName"),
                        ) {
                            groups.forEachIndexed { idx, group ->
                                if (idx > 0) Hairline(startInset = 22.dp)
                                val alertKey = "vac_${group.pwId}"
                                key(alertKey) {
                                    SwipeToClearNotificationRow(
                                        onClear = {
                                            container.notificationFeed.dismissAlertForToday(alertKey, todayIso)
                                            lastClearedUndo = "${group.motherName} · $clearedToastLabel" to {
                                                container.notificationFeed.restoreAlertForToday(alertKey, todayIso)
                                            }
                                        },
                                    ) {
                                        GroupedMotherVaccineRow(
                                            group = group,
                                            overdueFmt = overdueFmt,
                                            todayFmt = todayFmt,
                                            upcomingFmt = upcomingFmt,
                                            onClick = { selectedVaccineMother = group },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val motion = LocalMotionLevel.current
        AnimatedVisibility(
            visible = lastClearedUndo != null,
            modifier = Modifier.align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            enter = if (motion == AnimationLevel.NONE) fadeIn(androidx.compose.animation.core.snap())
            else slideInVertically { it / 2 } + fadeIn(IosMotion.MinimalFloat),
            exit = if (motion == AnimationLevel.NONE) fadeOut(androidx.compose.animation.core.snap())
            else slideOutVertically { it / 2 } + fadeOut(IosMotion.MinimalFloat),
        ) {
            lastClearedUndo?.let { (msg, undoAction) ->
                val blurOn = LocalBlurEnabled.current
                val pillBg = (if (c.isDark) c.surface else c.textPrimary).let {
                    if (blurOn) it.copy(alpha = 0.88f) else it
                }
                Row(
                    Modifier.fillMaxWidth()
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(0.75.dp, c.hairline.copy(alpha = if (blurOn) 0.9f else 1f), CircleShape)
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PinkText(
                        msg,
                        Modifier.weight(1f),
                        PinkType.footnote,
                        if (c.isDark) c.textPrimary else c.surface,
                        maxLines = 1,
                    )
                    Box(
                        Modifier.pressScaleClickable(role = Role.Button, shape = CircleShape) {
                            undoAction()
                            lastClearedUndo = null
                        }
                            .background(c.accent)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        PinkText(
                            stringResource(R.string.notif_undo_btn),
                            style = NotifBadgeBold,
                            color = c.onAccent,
                        )
                    }
                }
            }
        }
    }

    // ---- Drill-down Sheet: Single Mother's Due & Overdue Breakdown -> Open Profile ----
    selectedDueMother?.let { group ->
        CupertinoSheet(
            visible = true,
            onDismiss = { selectedDueMother = null },
            title = group.motherName,
        ) {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val summary = when {
                    group.overdueCount > 0 && group.upcomingCount > 0 ->
                        stringResource(R.string.notif_summary_overdue_due, group.overdueCount, group.upcomingCount)
                    group.overdueCount > 0 -> stringResource(R.string.notif_summary_overdue_only, group.overdueCount)
                    else -> stringResource(R.string.notif_summary_due_only, group.upcomingCount)
                }
                PinkText(
                    "${group.areaName} · $summary",
                    style = PinkType.footnote,
                    color = c.textSecondary,
                )
                if (group.missedAncNumbers.size > 1) {
                    val missedList = group.missedAncNumbers.joinToString(", ") { "ANC $it" }
                    Box(
                        Modifier.fillMaxWidth().clip(ChipShape).background(c.highRisk.fill)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        PinkText(
                            stringResource(R.string.notif_anc_missed_full_note, missedList),
                            style = PinkType.caption,
                            color = c.highRisk.ink,
                        )
                    }
                }
                InsetGroupedSection {
                    group.items.forEach { item ->
                        val tone = when (item.kind) {
                            DueAlertKind.ANC_MISSED -> c.highRisk
                            DueAlertKind.ANC_DUE -> c.ancDue
                            DueAlertKind.DELIVERY_DUE -> c.deliveryDue
                            DueAlertKind.PNC -> c.pnc
                            DueAlertKind.HBNC -> c.hbnc
                        }
                        row {
                            GroupedRow(
                                title = item.badgeText,
                                subtitle = "${item.subtitle} · ${item.statusText}",
                                trailing = { Pill(if (item.isOverdue) "Overdue" else "Due", if (item.isOverdue) c.highRisk else tone) },
                                onClick = {
                                    selectedDueMother = null
                                    onOpenWomanTab(group.pwId, item.targetTab)
                                },
                            )
                        }
                    }
                }
                CupertinoButton(
                    text = stringResource(R.string.notif_open_profile_btn),
                    onClick = {
                        selectedDueMother = null
                        onOpenWomanTab(group.pwId, group.primaryItem.targetTab)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    kind = ButtonKind.PRIMARY,
                )
            }
        }
    }

    // ---- Drill-down Sheet: Child NIS Vaccines Due / Overdue -> Open Child & Vaccine Tab ----
    selectedVaccineMother?.let { group ->
        CupertinoSheet(
            visible = true,
            onDismiss = { selectedVaccineMother = null },
            title = group.motherName,
        ) {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InsetGroupedSection {
                    group.entries.forEach { entry ->
                        val dateStr = entry.dueDate.format(NotifDateFmt)
                        val stText = when (entry.status) {
                            DoseStatus.OVERDUE -> String.format(overdueFmt, dateStr)
                            DoseStatus.DUE_TODAY -> String.format(todayFmt, dateStr)
                            else -> String.format(upcomingFmt, entry.daysFromToday, dateStr)
                        }
                        row {
                            GroupedRow(
                                title = "${entry.babyName} · ${entry.shortName}",
                                subtitle = "${entry.vaccinesDetail}\n$stText",
                                trailing = {
                                    Pill(
                                        if (entry.status == DoseStatus.OVERDUE) "Overdue" else "Due",
                                        if (entry.status == DoseStatus.OVERDUE) c.highRisk else c.pnc,
                                    )
                                },
                                onClick = {
                                    selectedVaccineMother = null
                                    onOpenWomanTab(group.pwId, 3)
                                },
                            )
                        }
                    }
                }
                CupertinoButton(
                    text = stringResource(R.string.notif_open_child_tab_btn),
                    onClick = {
                        selectedVaccineMother = null
                        onOpenWomanTab(group.pwId, 3)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    kind = ButtonKind.PRIMARY,
                )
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
        Box(Modifier.size(width = 4.dp, height = 14.dp).clip(RailShape).background(accentTone.ink))
        PinkText(title.uppercase(), style = NotifBadgeBold, color = c.textSecondary)
    }
}

/**
 * Instant, zero-delay Apple iOS-style swipe-to-left notification row:
 * - COMPLETE: Smooth rubber-band drag -> fast velocity-aware slide-out (75-135 ms) with
 *             simultaneous fade-out of the red Clear pill -> immediate dismissal (zero spring tail delay).
 * - MINIMAL: Crisp 95 ms slide-out -> immediate dismissal.
 * - NONE: Instant snap-clear past threshold.
 */
@Composable
private fun SwipeToClearNotificationRow(
    onClear: () -> Unit,
    content: @Composable () -> Unit,
) {
    val c = Pink.colors
    val motion = LocalMotionLevel.current
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    var clearing by remember { mutableStateOf(false) }

    val dragState = rememberDraggableState { delta ->
        if (clearing) return@rememberDraggableState
        val w = rowWidthPx.coerceAtLeast(360f)
        val raw = (offsetX.value + delta).coerceAtMost(0f)
        val clamped = if (motion == AnimationLevel.COMPLETE) {
            val softLimit = -w * 0.48f
            if (raw < softLimit) softLimit + (raw - softLimit) * 0.42f else raw
        } else {
            raw.coerceAtLeast(-w * 0.72f)
        }
        scope.launch { offsetX.snapTo(clamped) }
    }

    Box(
        Modifier.fillMaxWidth()
            .clipToBounds()
            .onSizeChanged { rowWidthPx = it.width.toFloat() },
    ) {
        val w = rowWidthPx.coerceAtLeast(360f)
        val threshold = w * 0.28f
        val dragAbs = abs(offsetX.value)
        val revealProgress = (dragAbs / threshold).coerceIn(0f, 1.2f)
        // As the row finishes flying off past 65% width, dissolve the red Clear bar too so nothing lingers.
        val exitFade = if (clearing && dragAbs > w * 0.60f) {
            (1f - ((dragAbs - w * 0.60f) / (w * 0.40f))).coerceIn(0f, 1f)
        } else 1f

        if (offsetX.value < -2f) {
            Box(
                Modifier.matchParentSize()
                    .background(c.highRisk.ink.copy(alpha = (0.14f + 0.78f * revealProgress.coerceAtMost(1f)) * exitFade))
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    Modifier.graphicsLayer {
                        val s = if (motion == AnimationLevel.COMPLETE) 0.84f + 0.16f * revealProgress.coerceAtMost(1f) else 1f
                        scaleX = s
                        scaleY = s
                        alpha = revealProgress.coerceIn(0f, 1f) * exitFade
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PinkIcon(R.drawable.ic_clear, null, tint = androidx.compose.ui.graphics.Color.White, size = 18.dp)
                    PinkText(
                        stringResource(R.string.notif_swipe_clear),
                        style = NotifBadgeBold,
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                }
            }
        }

        Box(
            Modifier.fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
                .background(c.surface)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = !clearing,
                    onDragStopped = { velocity ->
                        val shouldClear = offsetX.value <= -threshold || velocity < -850f
                        scope.launch {
                            if (shouldClear) {
                                clearing = true
                                val remaining = w - abs(offsetX.value)
                                when (motion) {
                                    AnimationLevel.NONE -> offsetX.snapTo(-w)
                                    AnimationLevel.MINIMAL -> offsetX.animateTo(
                                        -w,
                                        tween(durationMillis = 90, easing = FastOutSlowInEasing),
                                    )
                                    AnimationLevel.COMPLETE -> {
                                        val dur = MotionStore.swipeExitDurationMs(remaining, w, velocity)
                                        offsetX.animateTo(
                                            -w,
                                            tween(durationMillis = dur, easing = FastOutSlowInEasing),
                                        )
                                    }
                                }
                                onClear()
                            } else {
                                when (motion) {
                                    AnimationLevel.NONE -> offsetX.snapTo(0f)
                                    AnimationLevel.MINIMAL -> offsetX.animateTo(0f, IosMotion.MinimalFloat)
                                    AnimationLevel.COMPLETE -> offsetX.animateTo(0f, IosMotion.SwipeReturnSpring)
                                }
                            }
                        }
                    },
                ),
        ) {
            content()
        }
    }
}

@Composable
private fun AreaNotificationCard(
    areaName: String,
    count: Int,
    areaTone: Tone,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Pink.colors
    Column(
        modifier.fillMaxWidth()
            .clip(AreaCardShape)
            .background(c.surface)
            .border(
                width = if (c.isDark) 0.75.dp else 0.5.dp,
                color = if (c.isDark) c.hairline else areaTone.ink.copy(alpha = 0.22f),
                shape = AreaCardShape,
            ),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .background(if (c.isDark) areaTone.fill.copy(alpha = 0.55f) else areaTone.fill.copy(alpha = 0.65f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PinkIcon(R.drawable.ic_location, null, tint = areaTone.ink, size = 16.dp)
            PinkText(areaName, Modifier.weight(1f), style = PinkType.headline, color = c.textPrimary, maxLines = 1)
            Box(
                Modifier.clip(CircleShape)
                    .background(c.surface.copy(alpha = 0.88f))
                    .border(0.5.dp, areaTone.ink.copy(alpha = 0.35f), CircleShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                PinkText(stringResource(R.string.notif_area_count, count), style = NotifBadgeBold, color = areaTone.ink)
            }
        }
        Hairline()
        content()
    }
}

@Composable
private fun GroupedMotherDueRow(
    group: GroupedMotherDueAlert,
    onClick: () -> Unit,
) {
    val c = Pink.colors
    val p = group.primaryItem
    val tone = when {
        p.isOverdue -> c.highRisk
        p.kind == DueAlertKind.ANC_DUE -> c.ancDue
        p.kind == DueAlertKind.DELIVERY_DUE -> c.deliveryDue
        p.kind == DueAlertKind.PNC -> c.pnc
        else -> c.hbnc
    }
    val extraCount = group.items.size - 1
    val subLine = buildString {
        if (group.babyNames.isNotEmpty()) {
            append("Baby: ")
            append(group.babyNames.joinToString(", "))
            append(" · ")
        }
        append(p.statusText)
        if (extraCount > 0) {
            append(" · ")
            append(String.format("+%d more", extraCount))
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .pressScaleClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(width = 3.5.dp, height = 38.dp)
                .clip(RailShape)
                .background(tone.ink),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PinkText(group.motherName, Modifier.weight(1f, fill = false), style = PinkType.headline, maxLines = 1)
                Pill(p.badgeText, tone)
            }
            PinkText(subLine, style = NotifCaptionTnum, color = if (p.isOverdue) c.highRisk.ink else c.textSecondary, maxLines = 1)
            if (group.items.size > 1) {
                val summary = when {
                    group.overdueCount > 0 && group.upcomingCount > 0 ->
                        stringResource(R.string.notif_summary_overdue_due, group.overdueCount, group.upcomingCount)
                    group.overdueCount > 0 -> stringResource(R.string.notif_summary_overdue_only, group.overdueCount)
                    else -> stringResource(R.string.notif_summary_due_only, group.upcomingCount)
                }
                PinkText(summary, style = PinkType.caption, color = tone.ink, maxLines = 1)
            }
        }
        PinkIcon(R.drawable.ic_chevron_right, null, tint = c.textTertiary, size = 15.dp)
    }
}

@Composable
private fun GroupedMotherVaccineRow(
    group: GroupedMotherVaccineAlert,
    overdueFmt: String,
    todayFmt: String,
    upcomingFmt: String,
    onClick: () -> Unit,
) {
    val c = Pink.colors
    val p = group.primaryEntry
    val isOverdue = p.status == DoseStatus.OVERDUE
    val tone = if (isOverdue) c.highRisk else c.pnc
    val dateStr = p.dueDate.format(NotifDateFmt)
    val whenTxt = when (p.status) {
        DoseStatus.OVERDUE -> String.format(overdueFmt, dateStr)
        DoseStatus.DUE_TODAY -> String.format(todayFmt, dateStr)
        else -> String.format(upcomingFmt, p.daysFromToday, dateStr)
    }
    val extra = group.entries.size - 1
    val subLine = if (extra > 0) "${p.babyName} · $whenTxt · +$extra more" else "${p.babyName} · $whenTxt"
    Row(
        Modifier.fillMaxWidth()
            .pressScaleClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(width = 3.5.dp, height = 38.dp).clip(RailShape).background(tone.ink))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PinkText(group.motherName, Modifier.weight(1f, fill = false), style = PinkType.headline, maxLines = 1)
                Pill(p.shortName, tone)
            }
            PinkText(subLine, style = NotifCaptionTnum, color = if (isOverdue) c.highRisk.ink else c.textSecondary, maxLines = 1)
            if (group.overdueCount > 0 || group.dueSoonCount > 0) {
                val badge = if (group.overdueCount > 0) stringResource(R.string.notif_vacc_overdue_n, group.overdueCount)
                else stringResource(R.string.notif_vacc_due_n, group.dueSoonCount)
                PinkText(badge, style = PinkType.caption, color = tone.ink, maxLines = 1)
            }
        }
        PinkIcon(R.drawable.ic_chevron_right, null, tint = c.textTertiary, size = 15.dp)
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
            Modifier.padding(top = 3.dp).size(width = 3.5.dp, height = 38.dp)
                .clip(RailShape)
                .background(if (isNew) c.accent else c.hbnc.ink.copy(alpha = 0.55f)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PinkText(
                    text = if (event.actorName.isNotBlank()) stringResource(R.string.notif_synced_by, event.actorName, ago)
                    else stringResource(R.string.notif_synced_time_only, ago),
                    modifier = Modifier.weight(1f),
                    style = NotifCaptionTnum,
                    color = c.textSecondary,
                    maxLines = 1,
                )
                Pill(stringResource(if (isWa) R.string.notif_source_whatsapp else R.string.notif_source_cloud), if (isWa) c.noRisk else c.hbnc)
                if (isNew) Pill(stringResource(R.string.notif_unread_badge), Tone(c.accentDeep, c.accentSoft))
            }
            if (event.newWomenCount > 0) {
                val namesPreview = event.newWomenNames.joinToString(", ")
                PinkText(
                    if (namesPreview.isNotBlank()) stringResource(R.string.notif_new_pw_detail, event.newWomenCount, namesPreview)
                    else stringResource(R.string.notif_new_pw_detail_plain, event.newWomenCount),
                    style = PinkType.subhead,
                    color = c.textPrimary,
                )
            } else if (event.updatedWomenCount > 0 && event.totalVisits == 0) {
                PinkText(stringResource(R.string.notif_updated_pw_detail, event.updatedWomenCount), style = PinkType.subhead, color = c.textPrimary)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (event.newWomenCount > 0) Pill(stringResource(R.string.notif_new_pw_badge, event.newWomenCount), c.noRisk)
                if (event.ancCount > 0) Pill(stringResource(R.string.notif_visits_anc, event.ancCount), c.ancDue)
                if (event.deliveryCount > 0) Pill(stringResource(R.string.notif_visits_delivery, event.deliveryCount), c.deliveryDue)
                if (event.pncCount > 0) Pill(stringResource(R.string.notif_visits_pnc, event.pncCount), c.pnc)
                if (event.hbncCount > 0) Pill(stringResource(R.string.notif_visits_hbnc, event.hbncCount), c.hbnc)
            }
        }
    }
}

@Composable
private fun OfflineSyncStatusCard(onOpenSettings: () -> Unit) {
    val c = Pink.colors
    Row(
        Modifier.fillMaxWidth().clip(HudCardShape).background(c.surface).border(0.5.dp, c.hairline, HudCardShape)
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
                .background(c.accentSoft).padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            PinkText(stringResource(R.string.notif_open_settings), style = NotifBadgeBold, color = c.accentDeep)
        }
    }
}

@Composable
private fun NotifEmptyCard(text: String) {
    val c = Pink.colors
    Box(
        Modifier.fillMaxWidth().clip(AreaCardShape).background(c.surface).border(0.5.dp, c.hairline, AreaCardShape)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        PinkText(text, style = PinkType.footnote, color = c.textSecondary)
    }
}
