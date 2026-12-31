package org.rch.register.data.sync

import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class DoseStatus { GIVEN, SKIPPED, DUE_TODAY, UPCOMING, OVERDUE, NOT_APPLICABLE }

data class NisVaccineDef(
    val id: String,
    val groupLabel: String,
    val shortName: String,
    val fullName: String,
    val dueAgeDays: Long,
    val doseText: String,
    val routeAndSite: String,
    val note: String = "",
    val endemicOnly: Boolean = false,
)

data class VaccineDoseRecord(
    val status: String = "", // "GIVEN" or "SKIPPED"
    val date: String = "",   // ISO yyyy-MM-dd
    val batch: String = "",
    val site: String = "",
    val notes: String = "",
)

data class EvaluatedVaccineDose(
    val def: NisVaccineDef,
    val dueDate: LocalDate,
    val status: DoseStatus,
    val daysFromToday: Long, // negative = overdue days, 0 = today, positive = days ahead
    val record: VaccineDoseRecord?,
)

data class ChildImmunizationAlert(
    val pwId: Long,
    val areaId: Long,
    val motherName: String,
    val childName: String,
    val deliveryDate: LocalDate,
    val doses: List<EvaluatedVaccineDose>,
    val earliestDaysFromToday: Long,
)

data class DashboardImmunizationStats(
    val dueItems: List<ChildImmunizationAlert> = emptyList(),
    val overdueItems: List<ChildImmunizationAlert> = emptyList(),
) {
    val dueCount: Int get() = dueItems.size
    val overdueCount: Int get() = overdueItems.size
}

data class HbycVisitRecord(
    val month: Int, // 3, 6, 9, 12, 15
    val completed: Boolean = false,
    val visitDate: String = "",
    val weightKg: Double? = null,
    val lengthCm: Double? = null,
    val feedingPractice: String = "",
    val notes: String = "",
)

data class ChildProfileMeta(
    val childName: String = "",
    val birthLengthCm: Double? = null,
    val headCircumferenceCm: Double? = null,
    val chestCircumferenceCm: Double? = null,
    val gestationalAgeTerm: String = "", // Term / Preterm / Post-term
    val apgar1Min: Int? = null,
    val apgar5Min: Int? = null,
    val criedAtBirth: Boolean? = null,
    val earlyBreastfeeding1Hr: Boolean? = null,
    val vitaminKGiven: Boolean? = null,
    val bloodGroup: String = "",
    val uwinOrRchId: String = "",
    val birthRegNumber: String = "",
    val mcpCardIssued: Boolean? = null,
    // RBSK 2.0 Newborn Screening (4Ds)
    val birthDefectScreen: String = "",     // Normal / Suspected / Not done
    val cchdPulseOxScreen: String = "",     // Pass / Fail / Not done
    val hearingOaeScreen: String = "",      // Pass / Refer / Not done
    val metabolicScreen: String = "",       // Normal / Abnormal / Pending / Not done
    val screeningNotes: String = "",
    // State-specific UIP toggle
    val jeEndemicDistrict: Boolean = false,
    // NIS doses & HBYC visits
    val doses: Map<String, VaccineDoseRecord> = emptyMap(),
    val hbycVisits: Map<Int, HbycVisitRecord> = emptyMap(),
)

/**
 * Pure-Kotlin Indian National Immunization Schedule (NIS / UIP — MoHFW / U-WIN) definitions,
 * HBYC milestones, RBSK 2.0 / MCP card newborn profile codec, and notification rules.
 *
 * Structured metadata is appended into NewbornEntity.notes using a versioned marker so it
 * stays encrypted in SQLCipher and automatically syncs across .rchbak, .rchsync, and Supabase
 * with ZERO database migration and ZERO SQL changes.
 */
object ChildHealth {
    const val UPCOMING_NOTIFY_DAYS = 3L
    private const val MARKER_START = "[[EMA_CHILD_V1:"
    private const val MARKER_END = "]]"

    val HBYC_MONTHS: List<Int> = listOf(3, 6, 9, 12, 15)

    // Official India National Immunization Schedule (NIS / U-WIN, MoHFW)
    val NIS_VACCINES: List<NisVaccineDef> = listOf(
        // At Birth
        NisVaccineDef(
            id = "BCG", groupLabel = "At Birth", shortName = "BCG",
            fullName = "Bacillus Calmette–Guérin (TB)", dueAgeDays = 0L,
            doseText = "0.05 mL (<1 mo) / 0.1 mL (>1 mo)", routeAndSite = "Intradermal · Left upper arm",
            note = "Can be given up to 1 year of age.",
        ),
        NisVaccineDef(
            id = "OPV_0", groupLabel = "At Birth", shortName = "OPV-0",
            fullName = "Oral Polio Vaccine (bOPV Birth)", dueAgeDays = 0L,
            doseText = "2 drops", routeAndSite = "Oral",
            note = "Give within first 15 days of life.",
        ),
        NisVaccineDef(
            id = "HEPB_0", groupLabel = "At Birth", shortName = "Hep-B Birth",
            fullName = "Hepatitis B Birth Dose", dueAgeDays = 0L,
            doseText = "0.5 mL", routeAndSite = "IM · Anterolateral mid-thigh",
            note = "Give within 24 hours of birth.",
        ),
        // 6 Weeks
        NisVaccineDef(
            id = "OPV_1", groupLabel = "6 Weeks", shortName = "OPV-1",
            fullName = "Oral Polio Vaccine (bOPV-1)", dueAgeDays = 42L,
            doseText = "2 drops", routeAndSite = "Oral",
        ),
        NisVaccineDef(
            id = "PENTA_1", groupLabel = "6 Weeks", shortName = "Pentavalent-1",
            fullName = "DPT + Hep B + Hib (Dose 1)", dueAgeDays = 42L,
            doseText = "0.5 mL", routeAndSite = "IM · Left mid-thigh",
        ),
        NisVaccineDef(
            id = "FIPV_1", groupLabel = "6 Weeks", shortName = "fIPV-1",
            fullName = "Fractional IPV (Dose 1)", dueAgeDays = 42L,
            doseText = "0.1 mL", routeAndSite = "Intradermal · Right upper arm",
        ),
        NisVaccineDef(
            id = "RVV_1", groupLabel = "6 Weeks", shortName = "RVV-1",
            fullName = "Rotavirus Vaccine (Dose 1)", dueAgeDays = 42L,
            doseText = "5 drops / 2.5 mL", routeAndSite = "Oral",
        ),
        NisVaccineDef(
            id = "PCV_1", groupLabel = "6 Weeks", shortName = "PCV-1",
            fullName = "Pneumococcal Conjugate (Dose 1)", dueAgeDays = 42L,
            doseText = "0.5 mL", routeAndSite = "IM · Right mid-thigh",
        ),
        // 10 Weeks
        NisVaccineDef(
            id = "OPV_2", groupLabel = "10 Weeks", shortName = "OPV-2",
            fullName = "Oral Polio Vaccine (bOPV-2)", dueAgeDays = 70L,
            doseText = "2 drops", routeAndSite = "Oral",
        ),
        NisVaccineDef(
            id = "PENTA_2", groupLabel = "10 Weeks", shortName = "Pentavalent-2",
            fullName = "DPT + Hep B + Hib (Dose 2)", dueAgeDays = 70L,
            doseText = "0.5 mL", routeAndSite = "IM · Left mid-thigh",
        ),
        NisVaccineDef(
            id = "RVV_2", groupLabel = "10 Weeks", shortName = "RVV-2",
            fullName = "Rotavirus Vaccine (Dose 2)", dueAgeDays = 70L,
            doseText = "5 drops / 2.5 mL", routeAndSite = "Oral",
        ),
        // 14 Weeks
        NisVaccineDef(
            id = "OPV_3", groupLabel = "14 Weeks", shortName = "OPV-3",
            fullName = "Oral Polio Vaccine (bOPV-3)", dueAgeDays = 98L,
            doseText = "2 drops", routeAndSite = "Oral",
        ),
        NisVaccineDef(
            id = "PENTA_3", groupLabel = "14 Weeks", shortName = "Pentavalent-3",
            fullName = "DPT + Hep B + Hib (Dose 3)", dueAgeDays = 98L,
            doseText = "0.5 mL", routeAndSite = "IM · Left mid-thigh",
        ),
        NisVaccineDef(
            id = "FIPV_2", groupLabel = "14 Weeks", shortName = "fIPV-2",
            fullName = "Fractional IPV (Dose 2)", dueAgeDays = 98L,
            doseText = "0.1 mL", routeAndSite = "Intradermal · Right upper arm",
        ),
        NisVaccineDef(
            id = "RVV_3", groupLabel = "14 Weeks", shortName = "RVV-3",
            fullName = "Rotavirus Vaccine (Dose 3)", dueAgeDays = 98L,
            doseText = "5 drops / 2.5 mL", routeAndSite = "Oral",
        ),
        NisVaccineDef(
            id = "PCV_2", groupLabel = "14 Weeks", shortName = "PCV-2",
            fullName = "Pneumococcal Conjugate (Dose 2)", dueAgeDays = 98L,
            doseText = "0.5 mL", routeAndSite = "IM · Right mid-thigh",
        ),
        // 9–12 Months
        NisVaccineDef(
            id = "MR_1", groupLabel = "9–12 Months", shortName = "MR-1",
            fullName = "Measles-Rubella (Dose 1)", dueAgeDays = 270L,
            doseText = "0.5 mL", routeAndSite = "Subcutaneous · Right upper arm",
            note = "Catch-up available up to 5 years.",
        ),
        NisVaccineDef(
            id = "FIPV_3", groupLabel = "9–12 Months", shortName = "fIPV-3",
            fullName = "Fractional IPV (Dose 3)", dueAgeDays = 270L,
            doseText = "0.1 mL", routeAndSite = "Intradermal · Left upper arm",
            note = "Added under UIP nationwide from Jan 2023.",
        ),
        NisVaccineDef(
            id = "PCV_B", groupLabel = "9–12 Months", shortName = "PCV Booster",
            fullName = "Pneumococcal Conjugate Booster", dueAgeDays = 270L,
            doseText = "0.5 mL", routeAndSite = "IM · Right mid-thigh",
        ),
        NisVaccineDef(
            id = "JE_1", groupLabel = "9–12 Months", shortName = "JE-1*",
            fullName = "Japanese Encephalitis (Dose 1)", dueAgeDays = 270L,
            doseText = "0.5 mL", routeAndSite = "Subcutaneous · Left upper arm",
            note = "Endemic districts only.", endemicOnly = true,
        ),
        NisVaccineDef(
            id = "VITA_1", groupLabel = "9–12 Months", shortName = "Vit-A 1",
            fullName = "Vitamin A (1st dose)", dueAgeDays = 270L,
            doseText = "1 mL (1 lakh IU)", routeAndSite = "Oral",
        ),
        // 16–24 Months
        NisVaccineDef(
            id = "MR_2", groupLabel = "16–24 Months", shortName = "MR-2",
            fullName = "Measles-Rubella (Dose 2)", dueAgeDays = 485L,
            doseText = "0.5 mL", routeAndSite = "Subcutaneous · Right upper arm",
        ),
        NisVaccineDef(
            id = "DPT_B1", groupLabel = "16–24 Months", shortName = "DPT Booster-1",
            fullName = "DPT Booster (Dose 1)", dueAgeDays = 485L,
            doseText = "0.5 mL", routeAndSite = "IM · Anterolateral mid-thigh",
            note = "Catch-up available up to 7 years.",
        ),
        NisVaccineDef(
            id = "OPV_B", groupLabel = "16–24 Months", shortName = "OPV Booster",
            fullName = "Oral Polio Booster (bOPV)", dueAgeDays = 485L,
            doseText = "2 drops", routeAndSite = "Oral",
        ),
        NisVaccineDef(
            id = "JE_2", groupLabel = "16–24 Months", shortName = "JE-2*",
            fullName = "Japanese Encephalitis (Dose 2)", dueAgeDays = 485L,
            doseText = "0.5 mL", routeAndSite = "Subcutaneous · Left upper arm",
            note = "Endemic districts only.", endemicOnly = true,
        ),
        NisVaccineDef(
            id = "VITA_2", groupLabel = "16–24 Months", shortName = "Vit-A 2",
            fullName = "Vitamin A (2nd dose)", dueAgeDays = 485L,
            doseText = "2 mL (2 lakh IU)", routeAndSite = "Oral",
        ),
        // Vitamin A follow-ups (every 6 months up to 5 years)
        NisVaccineDef("VITA_3", "Vitamin A (2–5 Yrs)", "Vit-A 3 (24m)", "Vitamin A (3rd dose)", 730L, "2 mL (2 lakh IU)", "Oral"),
        NisVaccineDef("VITA_4", "Vitamin A (2–5 Yrs)", "Vit-A 4 (30m)", "Vitamin A (4th dose)", 912L, "2 mL (2 lakh IU)", "Oral"),
        NisVaccineDef("VITA_5", "Vitamin A (2–5 Yrs)", "Vit-A 5 (36m)", "Vitamin A (5th dose)", 1095L, "2 mL (2 lakh IU)", "Oral"),
        NisVaccineDef("VITA_6", "Vitamin A (2–5 Yrs)", "Vit-A 6 (42m)", "Vitamin A (6th dose)", 1277L, "2 mL (2 lakh IU)", "Oral"),
        NisVaccineDef("VITA_7", "Vitamin A (2–5 Yrs)", "Vit-A 7 (48m)", "Vitamin A (7th dose)", 1460L, "2 mL (2 lakh IU)", "Oral"),
        NisVaccineDef("VITA_8", "Vitamin A (2–5 Yrs)", "Vit-A 8 (54m)", "Vitamin A (8th dose)", 1642L, "2 mL (2 lakh IU)", "Oral"),
        NisVaccineDef("VITA_9", "Vitamin A (2–5 Yrs)", "Vit-A 9 (60m)", "Vitamin A (9th dose)", 1825L, "2 mL (2 lakh IU)", "Oral"),
        // 5–6 Years, 10 Years, 16 Years
        NisVaccineDef(
            id = "DPT_B2", groupLabel = "5–6 Years", shortName = "DPT Booster-2",
            fullName = "DPT Booster (Dose 2)", dueAgeDays = 1825L,
            doseText = "0.5 mL", routeAndSite = "IM · Upper arm",
            note = "Catch-up available up to 7 years.",
        ),
        NisVaccineDef(
            id = "TD_10", groupLabel = "10 Years", shortName = "Td-10",
            fullName = "Tetanus & Diphtheria (10 yrs)", dueAgeDays = 3650L,
            doseText = "0.5 mL", routeAndSite = "IM · Upper arm",
        ),
        NisVaccineDef(
            id = "TD_16", groupLabel = "16 Years", shortName = "Td-16",
            fullName = "Tetanus & Diphtheria (16 yrs)", dueAgeDays = 5840L,
            doseText = "0.5 mL", routeAndSite = "IM · Upper arm",
        ),
    )

    /**
     * Pure-Kotlin NIS schedule evaluator (zero Android dependencies for JVM unit tests).
     * - Overdue doses (dueDate < today, unrecorded) stay OVERDUE regardless of days passed.
     * - Upcoming doses within 3 days notify cleanly as UPCOMING.
     */
    fun evaluateSchedule(
        deliveryDate: LocalDate,
        today: LocalDate,
        recordedDoses: Map<String, VaccineDoseRecord>,
        jeEndemicDistrict: Boolean,
    ): List<EvaluatedVaccineDose> {
        return NIS_VACCINES.map { def ->
            val dueDate = deliveryDate.plusDays(def.dueAgeDays)
            val diff = ChronoUnit.DAYS.between(today, dueDate)
            val rec = recordedDoses[def.id]
            val status = when {
                def.endemicOnly && !jeEndemicDistrict && rec?.status != "GIVEN" -> DoseStatus.NOT_APPLICABLE
                rec?.status == "GIVEN" -> DoseStatus.GIVEN
                rec?.status == "SKIPPED" -> DoseStatus.SKIPPED
                diff < 0L -> DoseStatus.OVERDUE
                diff == 0L -> DoseStatus.DUE_TODAY
                else -> DoseStatus.UPCOMING
            }
            EvaluatedVaccineDose(
                def = def,
                dueDate = dueDate,
                status = status,
                daysFromToday = diff,
                record = rec,
            )
        }
    }

    /**
     * Returns ONLY vaccine doses that should trigger a notification:
     * - ALL overdue doses (no limit on days passed),
     * - Due today, and
     * - Upcoming within strictly [upcomingDays] (default 3 days).
     */
    fun filterNotifiableVaccines(
        evaluated: List<EvaluatedVaccineDose>,
        upcomingDays: Long = UPCOMING_NOTIFY_DAYS,
    ): List<EvaluatedVaccineDose> = evaluated.filter {
        when (it.status) {
            DoseStatus.OVERDUE, DoseStatus.DUE_TODAY -> true
            DoseStatus.UPCOMING -> it.daysFromToday in 1L..upcomingDays
            DoseStatus.GIVEN, DoseStatus.SKIPPED, DoseStatus.NOT_APPLICABLE -> false
        }
    }

    /**
     * Evaluates a single live newborn row into optional due-soon (today..+3d) and
     * overdue (< today, unbounded) immunization alerts for Dashboard KPI cards & lists.
     */
    fun evaluateChildAlerts(
        pwId: Long,
        areaId: Long,
        motherName: String,
        babyLabel: String,
        deliveryDate: LocalDate,
        outcomeType: String,
        rawNotes: String?,
        today: LocalDate,
        upcomingDays: Long = UPCOMING_NOTIFY_DAYS,
    ): Pair<ChildImmunizationAlert?, ChildImmunizationAlert?> {
        if (!outcomeType.contains("LIVE", ignoreCase = true)) return null to null
        val meta = decodeMeta(rawNotes)
        val childName = meta.childName.ifBlank { babyLabel }
        val evaluated = evaluateSchedule(deliveryDate, today, meta.doses, meta.jeEndemicDistrict)
        val dueSoon = evaluated.filter {
            it.status == DoseStatus.DUE_TODAY ||
                (it.status == DoseStatus.UPCOMING && it.daysFromToday in 1L..upcomingDays)
        }.sortedBy { it.daysFromToday }
        val overdue = evaluated.filter { it.status == DoseStatus.OVERDUE }
            .sortedBy { it.daysFromToday }

        val dueAlert = if (dueSoon.isNotEmpty()) {
            ChildImmunizationAlert(
                pwId = pwId,
                areaId = areaId,
                motherName = motherName,
                childName = childName,
                deliveryDate = deliveryDate,
                doses = dueSoon,
                earliestDaysFromToday = dueSoon.first().daysFromToday,
            )
        } else null
        val overdueAlert = if (overdue.isNotEmpty()) {
            ChildImmunizationAlert(
                pwId = pwId,
                areaId = areaId,
                motherName = motherName,
                childName = childName,
                deliveryDate = deliveryDate,
                doses = overdue,
                earliestDaysFromToday = overdue.first().daysFromToday,
            )
        } else null
        return dueAlert to overdueAlert
    }

    /**
     * Selects strictly the latest missed ANC window number (e.g., if ANC 1, 2, 3 are all missed,
     * returns 3 for the notification badge while keeping 1, 2, 3 visible inside the mother's profile).
     */
    fun latestMissedAncWindow(missedWindowNumbers: List<Int>): Int? = missedWindowNumbers.maxOrNull()

    /** Classifies newborn birth weight per standard Indian pediatric / WHO cutoffs. */
    fun birthWeightTag(kg: Double?): String? = when {
        kg == null || kg <= 0.0 -> null
        kg < 1.0 -> "ELBW (<1.0 kg)"
        kg < 1.5 -> "VLBW (<1.5 kg)"
        kg < 2.5 -> "LBW (<2.5 kg)"
        kg > 4.0 -> "Macrosomia (>4.0 kg)"
        else -> "Normal (≥2.5 kg)"
    }

    /** Strips any embedded child-meta block so plain free-text notes remain untouched. */
    fun extractPlainNotes(rawNotes: String?): String {
        if (rawNotes.isNullOrBlank()) return ""
        val start = rawNotes.indexOf(MARKER_START)
        if (start < 0) return rawNotes.trim()
        val end = rawNotes.indexOf(MARKER_END, start + MARKER_START.length)
        if (end < 0) return rawNotes.substring(0, start).trim()
        val before = rawNotes.substring(0, start).trim()
        val after = rawNotes.substring(end + MARKER_END.length).trim()
        return listOf(before, after).filter { it.isNotEmpty() }.joinToString("\n")
    }

    fun decodeMeta(rawNotes: String?): ChildProfileMeta {
        if (rawNotes.isNullOrBlank()) return ChildProfileMeta()
        val start = rawNotes.indexOf(MARKER_START)
        if (start < 0) return ChildProfileMeta()
        val jsonStart = start + MARKER_START.length
        val end = rawNotes.indexOf(MARKER_END, jsonStart)
        if (end < 0) return ChildProfileMeta()
        val jsonStr = rawNotes.substring(jsonStart, end)
        return runCatching { parseMetaJson(jsonStr) }.getOrDefault(ChildProfileMeta())
    }

    fun encodeIntoNotes(existingRawNotes: String?, meta: ChildProfileMeta): String {
        val plain = extractPlainNotes(existingRawNotes)
        val jsonStr = buildMetaJson(meta)
        return if (plain.isEmpty()) "$MARKER_START$jsonStr$MARKER_END"
        else "$plain\n$MARKER_START$jsonStr$MARKER_END"
    }

    private fun JSONObject.putOpt(key: String, value: Any?) {
        if (value == null) return
        if (value is String && value.isEmpty()) return
        put(key, value)
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)

    private fun JSONObject.optBoolOrNull(key: String): Boolean? =
        if (!has(key) || isNull(key)) null else optBoolean(key)

    private fun buildMetaJson(m: ChildProfileMeta): String {
        val obj = JSONObject()
        obj.putOpt("cn", m.childName.trim())
        obj.putOpt("bl", m.birthLengthCm)
        obj.putOpt("hc", m.headCircumferenceCm)
        obj.putOpt("cc", m.chestCircumferenceCm)
        obj.putOpt("ga", m.gestationalAgeTerm)
        obj.putOpt("a1", m.apgar1Min)
        obj.putOpt("a5", m.apgar5Min)
        obj.putOpt("cry", m.criedAtBirth)
        obj.putOpt("bf1", m.earlyBreastfeeding1Hr)
        obj.putOpt("vk", m.vitaminKGiven)
        obj.putOpt("bg", m.bloodGroup)
        obj.putOpt("uid", m.uwinOrRchId)
        obj.putOpt("brn", m.birthRegNumber)
        obj.putOpt("mcp", m.mcpCardIssued)
        obj.putOpt("bd", m.birthDefectScreen)
        obj.putOpt("cchd", m.cchdPulseOxScreen)
        obj.putOpt("oae", m.hearingOaeScreen)
        obj.putOpt("met", m.metabolicScreen)
        obj.putOpt("sn", m.screeningNotes.trim())
        if (m.jeEndemicDistrict) obj.put("je", true)

        if (m.doses.isNotEmpty()) {
            val dosesObj = JSONObject()
            for ((k, v) in m.doses) {
                if (v.status.isEmpty()) continue
                val d = JSONObject().put("s", v.status)
                d.putOpt("d", v.date)
                d.putOpt("b", v.batch)
                d.putOpt("f", v.site)
                d.putOpt("n", v.notes)
                dosesObj.put(k, d)
            }
            if (dosesObj.length() > 0) obj.put("dz", dosesObj)
        }

        if (m.hbycVisits.isNotEmpty()) {
            val hObj = JSONObject()
            for ((month, v) in m.hbycVisits) {
                if (!v.completed && v.visitDate.isEmpty() && v.weightKg == null && v.lengthCm == null && v.notes.isEmpty()) continue
                val entry = JSONObject().put("c", v.completed)
                entry.putOpt("d", v.visitDate)
                entry.putOpt("w", v.weightKg)
                entry.putOpt("l", v.lengthCm)
                entry.putOpt("fp", v.feedingPractice)
                entry.putOpt("n", v.notes)
                hObj.put(month.toString(), entry)
            }
            if (hObj.length() > 0) obj.put("hb", hObj)
        }
        return obj.toString()
    }

    private fun parseMetaJson(jsonStr: String): ChildProfileMeta {
        val obj = JSONObject(jsonStr)
        val doses = LinkedHashMap<String, VaccineDoseRecord>()
        obj.optJSONObject("dz")?.let { dosesObj ->
            val it = dosesObj.keys()
            while (it.hasNext()) {
                val id = it.next()
                val d = dosesObj.optJSONObject(id) ?: continue
                doses[id] = VaccineDoseRecord(
                    status = d.optString("s", ""),
                    date = d.optString("d", ""),
                    batch = d.optString("b", ""),
                    site = d.optString("f", ""),
                    notes = d.optString("n", ""),
                )
            }
        }
        val hbyc = LinkedHashMap<Int, HbycVisitRecord>()
        obj.optJSONObject("hb")?.let { hObj ->
            val it = hObj.keys()
            while (it.hasNext()) {
                val mStr = it.next()
                val m = mStr.toIntOrNull() ?: continue
                val e = hObj.optJSONObject(mStr) ?: continue
                hbyc[m] = HbycVisitRecord(
                    month = m,
                    completed = e.optBoolean("c", false),
                    visitDate = e.optString("d", ""),
                    weightKg = e.optDoubleOrNull("w"),
                    lengthCm = e.optDoubleOrNull("l"),
                    feedingPractice = e.optString("fp", ""),
                    notes = e.optString("n", ""),
                )
            }
        }
        return ChildProfileMeta(
            childName = obj.optString("cn", ""),
            birthLengthCm = obj.optDoubleOrNull("bl"),
            headCircumferenceCm = obj.optDoubleOrNull("hc"),
            chestCircumferenceCm = obj.optDoubleOrNull("cc"),
            gestationalAgeTerm = obj.optString("ga", ""),
            apgar1Min = obj.optIntOrNull("a1"),
            apgar5Min = obj.optIntOrNull("a5"),
            criedAtBirth = obj.optBoolOrNull("cry"),
            earlyBreastfeeding1Hr = obj.optBoolOrNull("bf1"),
            vitaminKGiven = obj.optBoolOrNull("vk"),
            bloodGroup = obj.optString("bg", ""),
            uwinOrRchId = obj.optString("uid", ""),
            birthRegNumber = obj.optString("brn", ""),
            mcpCardIssued = obj.optBoolOrNull("mcp"),
            birthDefectScreen = obj.optString("bd", ""),
            cchdPulseOxScreen = obj.optString("cchd", ""),
            hearingOaeScreen = obj.optString("oae", ""),
            metabolicScreen = obj.optString("met", ""),
            screeningNotes = obj.optString("sn", ""),
            jeEndemicDistrict = obj.optBoolean("je", false),
            doses = doses,
            hbycVisits = hbyc,
        )
    }
}
