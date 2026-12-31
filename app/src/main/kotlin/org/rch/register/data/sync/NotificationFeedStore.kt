package org.rch.register.data.sync

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class SyncActivityEvent(
    val id: String,
    val timestampMs: Long,
    val source: String, // "SUPABASE" or "WHATSAPP"
    val areaUuid: String,
    val areaName: String,
    val actorName: String,
    val newWomenCount: Int = 0,
    val newWomenNames: List<String> = emptyList(),
    val updatedWomenCount: Int = 0,
    val ancCount: Int = 0,
    val deliveryCount: Int = 0,
    val pncCount: Int = 0,
    val hbncCount: Int = 0,
) {
    val totalVisits: Int get() = ancCount + deliveryCount + pncCount + hbncCount
    val hasChanges: Boolean get() = newWomenCount > 0 || updatedWomenCount > 0 || totalVisits > 0
}

data class NotificationFeedState(
    val events: List<SyncActivityEvent> = emptyList(),
    val lastSeenFeedAtMs: Long = 0L,
    val lastSeenDueDate: String = "",
    val dismissedAlertDate: String = "",
    val dismissedAlertIds: Set<String> = emptySet(),
) {
    val unreadSyncCount: Int
        get() = events.count { it.timestampMs > lastSeenFeedAtMs }

    fun activeDismissedIds(todayIso: String): Set<String> =
        NotificationFeedStore.effectiveDismissedForDay(dismissedAlertDate, dismissedAlertIds, todayIso)
}

enum class ImmunizationUrgency { OVERDUE, DUE_TODAY, UPCOMING }

data class NewbornImmunizationMilestone(
    val milestoneLabel: String,
    val vaccines: String,
    val dueDate: LocalDate,
    val urgency: ImmunizationUrgency,
    val daysFromToday: Long,
)

/**
 * Lightweight, zero-background-drain notification feed store.
 * Stores up to 40 compact area-wise ASHA/Team sync summaries in private SharedPreferences
 * using non-blocking apply() and computes newborn UIP immunization windows in pure Kotlin.
 */
class NotificationFeedStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<NotificationFeedState> = _state.asStateFlow()

    fun recordSyncEvents(newEvents: List<SyncActivityEvent>) {
        val meaningful = newEvents.filter { it.hasChanges }
        if (meaningful.isEmpty()) return
        synchronized(lock) {
            val current = _state.value
            val merged = (meaningful + current.events)
                .sortedByDescending { it.timestampMs }
                .take(MAX_EVENTS)
            prefs.edit()
                .putString(K_EVENTS, serializeEvents(merged))
                .apply()
            _state.value = current.copy(events = merged)
        }
    }

    fun markAllRead(todayIso: String = LocalDate.now().toString()) {
        val nowMs = System.currentTimeMillis()
        synchronized(lock) {
            val current = _state.value
            val latestTs = maxOf(nowMs, current.events.maxOfOrNull { it.timestampMs } ?: 0L)
            if (current.lastSeenFeedAtMs >= latestTs && current.lastSeenDueDate == todayIso) return
            prefs.edit()
                .putLong(K_LAST_SEEN_FEED, latestTs)
                .putString(K_LAST_SEEN_DUE_DATE, todayIso)
                .apply()
            _state.value = current.copy(
                lastSeenFeedAtMs = latestTs,
                lastSeenDueDate = todayIso,
            )
        }
    }

    /** Swipes away a single ASHA/Team sync event and returns it for instant Undo. */
    fun dismissSyncEvent(eventId: String): SyncActivityEvent? {
        synchronized(lock) {
            val current = _state.value
            val removed = current.events.firstOrNull { it.id == eventId } ?: return null
            val remaining = current.events.filterNot { it.id == eventId }
            prefs.edit().putString(K_EVENTS, serializeEvents(remaining)).apply()
            _state.value = current.copy(events = remaining)
            return removed
        }
    }

    fun restoreSyncEvent(event: SyncActivityEvent) {
        synchronized(lock) {
            val current = _state.value
            if (current.events.any { it.id == event.id }) return
            val merged = (current.events + event)
                .sortedByDescending { it.timestampMs }
                .take(MAX_EVENTS)
            prefs.edit().putString(K_EVENTS, serializeEvents(merged)).apply()
            _state.value = current.copy(events = merged)
        }
    }

    /** Swipes away a due/vaccine notification card for today (auto-resets tomorrow). */
    fun dismissAlertForToday(alertId: String, todayIso: String = LocalDate.now().toString()) {
        synchronized(lock) {
            val current = _state.value
            val baseSet = effectiveDismissedForDay(current.dismissedAlertDate, current.dismissedAlertIds, todayIso)
            val updated = HashSet<String>(baseSet.size + 1).apply {
                addAll(baseSet)
                add(alertId)
            }
            prefs.edit()
                .putString(K_DISMISSED_DATE, todayIso)
                .putStringSet(K_DISMISSED_IDS, updated)
                .apply()
            _state.value = current.copy(dismissedAlertDate = todayIso, dismissedAlertIds = updated)
        }
    }

    fun restoreAlertForToday(alertId: String, todayIso: String = LocalDate.now().toString()) {
        synchronized(lock) {
            val current = _state.value
            val baseSet = effectiveDismissedForDay(current.dismissedAlertDate, current.dismissedAlertIds, todayIso)
            val updated = HashSet<String>(baseSet).apply { remove(alertId) }
            prefs.edit()
                .putString(K_DISMISSED_DATE, todayIso)
                .putStringSet(K_DISMISSED_IDS, updated)
                .apply()
            _state.value = current.copy(dismissedAlertDate = todayIso, dismissedAlertIds = updated)
        }
    }

    fun restoreAllDismissedAlerts() {
        synchronized(lock) {
            val current = _state.value
            prefs.edit().remove(K_DISMISSED_DATE).remove(K_DISMISSED_IDS).apply()
            _state.value = current.copy(dismissedAlertDate = "", dismissedAlertIds = emptySet())
        }
    }

    fun clearSyncEvents() {
        synchronized(lock) {
            val nowMs = System.currentTimeMillis()
            val current = _state.value
            prefs.edit()
                .remove(K_EVENTS)
                .putLong(K_LAST_SEEN_FEED, nowMs)
                .apply()
            _state.value = current.copy(
                events = emptyList(),
                lastSeenFeedAtMs = nowMs,
            )
        }
    }

    private fun loadState(): NotificationFeedState {
        val raw = prefs.getString(K_EVENTS, null)
        val events = if (raw.isNullOrBlank()) emptyList() else parseEvents(raw)
        val seenFeed = prefs.getLong(K_LAST_SEEN_FEED, 0L)
        val seenDue = prefs.getString(K_LAST_SEEN_DUE_DATE, "").orEmpty()
        val disDate = prefs.getString(K_DISMISSED_DATE, "").orEmpty()
        val disIds = HashSet(prefs.getStringSet(K_DISMISSED_IDS, emptySet()).orEmpty())
        return NotificationFeedState(
            events = events,
            lastSeenFeedAtMs = seenFeed,
            lastSeenDueDate = seenDue,
            dismissedAlertDate = disDate,
            dismissedAlertIds = disIds,
        )
    }

    companion object {
        const val PREFS_NAME = "notif_feed"
        const val SOURCE_SUPABASE = "SUPABASE"
        const val SOURCE_WHATSAPP = "WHATSAPP"
        private const val K_EVENTS = "events_json"
        private const val K_LAST_SEEN_FEED = "last_seen_feed_ms"
        private const val K_LAST_SEEN_DUE_DATE = "last_seen_due_date"
        private const val K_DISMISSED_DATE = "dismissed_alert_date"
        private const val K_DISMISSED_IDS = "dismissed_alert_ids"
        private const val MAX_EVENTS = 40

        fun effectiveDismissedForDay(
            storedDate: String,
            storedIds: Set<String>,
            todayIso: String,
        ): Set<String> = if (storedDate == todayIso) storedIds else emptySet()

        private data class UipScheduleItem(
            val label: String,
            val dayOffset: Long,
            val overdueWindowDays: Long,
            val vaccines: String,
        )

        // Standard Indian UIP newborn & early infant immunization schedule
        private val UIP_SCHEDULE = listOf(
            UipScheduleItem("Birth Dose", 0L, 14L, "BCG · OPV-0 · Hep-B Birth"),
            UipScheduleItem("6 Weeks", 42L, 14L, "OPV-1 · Pentavalent-1 · RVV-1 · fIPV-1 · PCV-1"),
            UipScheduleItem("10 Weeks", 70L, 14L, "OPV-2 · Pentavalent-2 · RVV-2"),
            UipScheduleItem("14 Weeks", 98L, 14L, "OPV-3 · Pentavalent-3 · RVV-3 · fIPV-2 · PCV-2"),
            UipScheduleItem("9 Months", 270L, 21L, "MR-1 · JE-1 · PCV-Booster · Vit-A"),
        )

        /**
         * Returns the active or upcoming (within 7 days) UIP immunization milestone for a live newborn.
         * Pure-Kotlin helper with zero Android dependencies for JVM unit testing.
         */
        fun computeNewbornImmunizationDue(
            deliveryDate: LocalDate,
            today: LocalDate,
            upcomingLeadDays: Long = 7L,
        ): NewbornImmunizationMilestone? {
            if (deliveryDate.isAfter(today)) return null
            for (item in UIP_SCHEDULE) {
                val due = deliveryDate.plusDays(item.dayOffset)
                val diff = ChronoUnit.DAYS.between(today, due) // negative = overdue, 0 = today, positive = upcoming
                if (diff in -item.overdueWindowDays..upcomingLeadDays) {
                    val urgency = when {
                        diff < 0L -> ImmunizationUrgency.OVERDUE
                        diff == 0L -> ImmunizationUrgency.DUE_TODAY
                        else -> ImmunizationUrgency.UPCOMING
                    }
                    return NewbornImmunizationMilestone(
                        milestoneLabel = item.label,
                        vaccines = item.vaccines,
                        dueDate = due,
                        urgency = urgency,
                        daysFromToday = diff,
                    )
                }
            }
            return null
        }

        /** Pure deterministic rule for showing the static unread dot next to the Dashboard bell icon. */
        fun shouldShowBellDot(
            unreadSyncCount: Int,
            hasSyncError: Boolean,
            pendingSyncCount: Int,
            hasDueAlertsToday: Boolean,
            lastSeenDueDate: String,
            todayIso: String,
        ): Boolean = unreadSyncCount > 0 ||
            hasSyncError ||
            pendingSyncCount > 0 ||
            (hasDueAlertsToday && lastSeenDueDate != todayIso)

        fun serializeEvents(events: List<SyncActivityEvent>): String {
            val arr = JSONArray()
            for (ev in events) {
                val names = JSONArray()
                ev.newWomenNames.forEach { names.put(it) }
                arr.put(
                    JSONObject()
                        .put("id", ev.id)
                        .put("ts", ev.timestampMs)
                        .put("src", ev.source)
                        .put("au", ev.areaUuid)
                        .put("an", ev.areaName)
                        .put("ac", ev.actorName)
                        .put("nw", ev.newWomenCount)
                        .put("nwn", names)
                        .put("uw", ev.updatedWomenCount)
                        .put("anc", ev.ancCount)
                        .put("del", ev.deliveryCount)
                        .put("pnc", ev.pncCount)
                        .put("hbnc", ev.hbncCount),
                )
            }
            return arr.toString()
        }

        fun parseEvents(raw: String): List<SyncActivityEvent> = runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<SyncActivityEvent>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val namesArr = obj.optJSONArray("nwn")
                val names = if (namesArr != null) {
                    List(namesArr.length()) { idx -> namesArr.optString(idx) }.filter { it.isNotBlank() }
                } else emptyList()
                out.add(
                    SyncActivityEvent(
                        id = obj.optString("id", "$i"),
                        timestampMs = obj.optLong("ts", 0L),
                        source = obj.optString("src", SOURCE_SUPABASE),
                        areaUuid = obj.optString("au", ""),
                        areaName = obj.optString("an", ""),
                        actorName = obj.optString("ac", ""),
                        newWomenCount = obj.optInt("nw", 0),
                        newWomenNames = names,
                        updatedWomenCount = obj.optInt("uw", 0),
                        ancCount = obj.optInt("anc", 0),
                        deliveryCount = obj.optInt("del", 0),
                        pncCount = obj.optInt("pnc", 0),
                        hbncCount = obj.optInt("hbnc", 0),
                    ),
                )
            }
            out
        }.getOrDefault(emptyList())
    }
}
