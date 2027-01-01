package org.rch.register.domain

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class PrevPregnancyOutcome {
    LIVE_BIRTH,
    ABORTION,
    STILLBIRTH,
    NEONATAL_DEATH,
}

enum class PrevAbortionType {
    SPONTANEOUS,
    INDUCED,
}

/**
 * Structured previous-pregnancy entry aligned with MoHFW / NHM India RCH & MCP Card
 * obstetric history guidelines (outcome, delivery mode, date, birth weight, complications).
 */
data class PreviousPregnancyRecord(
    val index: Int,
    val outcome: PrevPregnancyOutcome = PrevPregnancyOutcome.LIVE_BIRTH,
    val deliveryMode: PreviousDelivery = PreviousDelivery.NORMAL,
    val deliveryDateIso: String = "",
    val birthWeightKg: String = "",
    val abortionType: PrevAbortionType = PrevAbortionType.SPONTANEOUS,
    val complications: Set<String> = emptySet(),
) {
    val isDelivery: Boolean
        get() = outcome != PrevPregnancyOutcome.ABORTION
}

data class ObstetricSummary(
    val gravida: Int,
    val para: Int,
    val livingChildren: Int,
    val abortions: Int,
    val previousDeliveryMode: PreviousDelivery,
    val previousStillbirth: Boolean,
    val previousPreEclampsia: Boolean,
    val latestDeliveryDate: LocalDate?,
    val riskAlerts: List<String>,
)

/**
 * Encodes/decodes structured previous-pregnancy cards inside `previousComplicationsNotes`
 * with zero Room schema changes, while auto-deriving G-P-L-A and MoHFW high-risk flags.
 */
object ObstetricHistory {
    private const val MARKER_PREFIX = "[MAATRINI_OBH:"
    private const val MARKER_SUFFIX = "]"

    const val COMP_PREECLAMPSIA = "Pre-eclampsia / High BP"
    const val COMP_PPH = "PPH / Severe bleeding"
    const val COMP_OBSTRUCTED = "Obstructed labour"
    const val COMP_TWINS = "Twins / Multiple"
    const val COMP_OTHER = "Other complication"

    val ALL_COMPLICATIONS = listOf(
        COMP_PREECLAMPSIA,
        COMP_PPH,
        COMP_OBSTRUCTED,
        COMP_TWINS,
        COMP_OTHER,
    )

    fun extractPlainNotes(raw: String): String {
        val start = raw.indexOf(MARKER_PREFIX)
        if (start < 0) return raw.trim()
        val end = raw.indexOf(MARKER_SUFFIX, start + MARKER_PREFIX.length)
        val cleaned = if (end > start) {
            (raw.substring(0, start) + raw.substring(end + 1)).trim()
        } else {
            raw.substring(0, start).trim()
        }
        return cleaned
    }

    fun parseRecords(raw: String): List<PreviousPregnancyRecord> {
        val start = raw.indexOf(MARKER_PREFIX)
        if (start < 0) return emptyList()
        val end = raw.indexOf(MARKER_SUFFIX, start + MARKER_PREFIX.length)
        if (end <= start) return emptyList()
        val jsonText = raw.substring(start + MARKER_PREFIX.length, end)
        return runCatching {
            val arr = JSONArray(jsonText)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                val outcome = runCatching {
                    PrevPregnancyOutcome.valueOf(obj.optString("o", PrevPregnancyOutcome.LIVE_BIRTH.name))
                }.getOrDefault(PrevPregnancyOutcome.LIVE_BIRTH)
                val mode = runCatching {
                    PreviousDelivery.valueOf(obj.optString("m", PreviousDelivery.NORMAL.name))
                }.getOrDefault(PreviousDelivery.NORMAL)
                val abType = runCatching {
                    PrevAbortionType.valueOf(obj.optString("at", PrevAbortionType.SPONTANEOUS.name))
                }.getOrDefault(PrevAbortionType.SPONTANEOUS)
                val compsArr = obj.optJSONArray("c")
                val comps = LinkedHashSet<String>()
                if (compsArr != null) {
                    for (j in 0 until compsArr.length()) {
                        val c = compsArr.optString(j, "").trim()
                        if (c.isNotEmpty()) comps.add(c)
                    }
                }
                PreviousPregnancyRecord(
                    index = obj.optInt("i", i + 1),
                    outcome = outcome,
                    deliveryMode = mode,
                    deliveryDateIso = obj.optString("d", ""),
                    birthWeightKg = obj.optString("w", ""),
                    abortionType = abType,
                    complications = comps,
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encode(plainNotes: String, records: List<PreviousPregnancyRecord>): String {
        val cleanNotes = extractPlainNotes(plainNotes)
        if (records.isEmpty()) return cleanNotes
        val arr = JSONArray()
        records.forEachIndexed { idx, rec ->
            val obj = JSONObject()
                .put("i", idx + 1)
                .put("o", rec.outcome.name)
            if (rec.isDelivery) {
                obj.put("m", rec.deliveryMode.name)
                if (rec.birthWeightKg.isNotBlank()) obj.put("w", rec.birthWeightKg.trim())
                if (rec.complications.isNotEmpty()) {
                    val cArr = JSONArray()
                    rec.complications.forEach { cArr.put(it) }
                    obj.put("c", cArr)
                }
            } else {
                obj.put("at", rec.abortionType.name)
            }
            if (rec.deliveryDateIso.isNotBlank()) obj.put("d", rec.deliveryDateIso.trim())
            arr.put(obj)
        }
        val block = "$MARKER_PREFIX$arr$MARKER_SUFFIX"
        return if (cleanNotes.isEmpty()) block else "$cleanNotes\n$block"
    }

    /** Seeds editable cards from legacy G/P/L/A columns when an older mother is opened for editing. */
    fun seedFromLegacy(
        gravida: Int,
        para: Int,
        livingChildren: Int,
        abortions: Int,
        lastDeliveryDate: LocalDate?,
        previousDeliveryMode: PreviousDelivery,
        previousStillbirth: Boolean,
        previousPreEclampsia: Boolean,
        rawNotes: String,
    ): List<PreviousPregnancyRecord> {
        val parsed = parseRecords(rawNotes)
        if (parsed.isNotEmpty()) return parsed
        val prevCount = (gravida - 1).coerceIn(0, InputValidators.MAX_OBSTETRIC_VALUE - 1)
        if (prevCount == 0) return emptyList()

        val list = ArrayList<PreviousPregnancyRecord>(prevCount)
        var remLive = livingChildren.coerceAtLeast(0)
        var remStill = if (previousStillbirth) 1 else 0
        var remNeonatal = (para - remLive - remStill).coerceAtLeast(0)
        var remAbort = abortions.coerceAtLeast(0)

        for (idx in 1..prevCount) {
            val outcome = when {
                remLive > 0 -> { remLive--; PrevPregnancyOutcome.LIVE_BIRTH }
                remStill > 0 -> { remStill--; PrevPregnancyOutcome.STILLBIRTH }
                remNeonatal > 0 -> { remNeonatal--; PrevPregnancyOutcome.NEONATAL_DEATH }
                remAbort > 0 -> { remAbort--; PrevPregnancyOutcome.ABORTION }
                else -> PrevPregnancyOutcome.LIVE_BIRTH
            }
            val isLast = idx == prevCount
            val mode = if (outcome != PrevPregnancyOutcome.ABORTION && previousDeliveryMode != PreviousDelivery.NONE) {
                previousDeliveryMode
            } else PreviousDelivery.NORMAL
            val comps = buildSet {
                if (isLast && previousPreEclampsia && outcome != PrevPregnancyOutcome.ABORTION) {
                    add(COMP_PREECLAMPSIA)
                }
            }
            list.add(
                PreviousPregnancyRecord(
                    index = idx,
                    outcome = outcome,
                    deliveryMode = mode,
                    deliveryDateIso = if (isLast && outcome != PrevPregnancyOutcome.ABORTION && lastDeliveryDate != null) {
                        lastDeliveryDate.toString()
                    } else "",
                    complications = comps,
                ),
            )
        }
        return list
    }

    /** Resizes card list cleanly when the user changes Gravida (2..9) without discarding filled cards. */
    fun resize(existing: List<PreviousPregnancyRecord>, targetPrevCount: Int): List<PreviousPregnancyRecord> {
        val n = targetPrevCount.coerceIn(0, InputValidators.MAX_OBSTETRIC_VALUE - 1)
        if (n == 0) return emptyList()
        return List(n) { idx ->
            existing.getOrNull(idx)?.copy(index = idx + 1) ?: PreviousPregnancyRecord(index = idx + 1)
        }
    }

    /**
     * Auto-calculates G-P-L-A, worst prior delivery mode, high-risk flags, and MoHFW
     * Bad Obstetric History alerts from structured previous-pregnancy cards.
     */
    fun summarize(
        records: List<PreviousPregnancyRecord>,
        currentLmp: LocalDate? = null,
        fallbackLastDeliveryDate: LocalDate? = null,
        livingOverride: Int? = null,
    ): ObstetricSummary {
        if (records.isEmpty()) {
            return ObstetricSummary(
                gravida = 1,
                para = 0,
                livingChildren = 0,
                abortions = 0,
                previousDeliveryMode = PreviousDelivery.NONE,
                previousStillbirth = false,
                previousPreEclampsia = false,
                latestDeliveryDate = null,
                riskAlerts = emptyList(),
            )
        }

        val gravida = (records.size + 1).coerceIn(2, InputValidators.MAX_OBSTETRIC_VALUE)
        var para = 0
        var live = 0
        var abortions = 0
        var stillbirths = 0
        var neonatalDeaths = 0
        var hasLscs = false
        var hasAssisted = false
        var hasPreEclampsia = false
        var hasPph = false
        var hasObstructed = false
        var latestDelDate: LocalDate? = null

        for (rec in records) {
            if (rec.outcome == PrevPregnancyOutcome.ABORTION) {
                abortions++
            } else {
                para++
                when (rec.outcome) {
                    PrevPregnancyOutcome.LIVE_BIRTH -> live++
                    PrevPregnancyOutcome.STILLBIRTH -> stillbirths++
                    PrevPregnancyOutcome.NEONATAL_DEATH -> neonatalDeaths++
                    PrevPregnancyOutcome.ABORTION -> Unit
                }
                when (rec.deliveryMode) {
                    PreviousDelivery.LSCS -> hasLscs = true
                    PreviousDelivery.ASSISTED -> hasAssisted = true
                    else -> Unit
                }
                if (COMP_PREECLAMPSIA in rec.complications) hasPreEclampsia = true
                if (COMP_PPH in rec.complications) hasPph = true
                if (COMP_OBSTRUCTED in rec.complications) hasObstructed = true
                val parsedDate = rec.deliveryDateIso.takeIf { it.isNotBlank() }?.let {
                    runCatching { LocalDate.parse(it) }.getOrNull()
                }
                if (parsedDate != null && (latestDelDate == null || parsedDate.isAfter(latestDelDate))) {
                    latestDelDate = parsedDate
                }
            }
        }

        val effectiveLastDate = latestDelDate ?: fallbackLastDeliveryDate
        val prevMode = when {
            para == 0 -> PreviousDelivery.NONE
            hasLscs -> PreviousDelivery.LSCS
            hasAssisted -> PreviousDelivery.ASSISTED
            else -> PreviousDelivery.NORMAL
        }
        val effectiveLiving = (livingOverride ?: live).coerceIn(0, InputValidators.MAX_OBSTETRIC_VALUE)

        val alerts = buildList {
            if (hasLscs) add("Previous Caesarean (LSCS)")
            if (stillbirths > 0) add("Previous stillbirth")
            if (neonatalDeaths > 0) add("Previous neonatal / child loss")
            if (hasPreEclampsia) add("Previous pre-eclampsia / high BP")
            if (hasPph) add("Previous PPH / severe bleeding")
            if (hasObstructed) add("Previous obstructed labour")
            if (abortions >= 2) add("History of $abortions abortions (BOH risk)")
            if (para >= 4) add("Grand multipara (Para $para)")
            if (effectiveLastDate != null && currentLmp != null && !currentLmp.isBefore(effectiveLastDate)) {
                val monthsGap = ChronoUnit.MONTHS.between(effectiveLastDate, currentLmp)
                if (monthsGap < 18L) add("Short birth spacing (${monthsGap} mo since last delivery)")
            }
        }

        return ObstetricSummary(
            gravida = gravida,
            para = para,
            livingChildren = effectiveLiving,
            abortions = abortions,
            previousDeliveryMode = prevMode,
            previousStillbirth = stillbirths > 0,
            previousPreEclampsia = hasPreEclampsia,
            latestDeliveryDate = effectiveLastDate,
            riskAlerts = alerts,
        )
    }

    fun outcomeLabel(outcome: PrevPregnancyOutcome): String = when (outcome) {
        PrevPregnancyOutcome.LIVE_BIRTH -> "Live birth"
        PrevPregnancyOutcome.ABORTION -> "Abortion"
        PrevPregnancyOutcome.STILLBIRTH -> "Stillbirth"
        PrevPregnancyOutcome.NEONATAL_DEATH -> "Neonatal / child loss"
    }

    fun modeLabel(mode: PreviousDelivery): String = when (mode) {
        PreviousDelivery.NORMAL -> "Normal"
        PreviousDelivery.LSCS -> "LSCS (C-Sec)"
        PreviousDelivery.ASSISTED -> "Assisted"
        PreviousDelivery.NONE -> "None"
    }

    fun formatRecordLine(rec: PreviousPregnancyRecord): String {
        val parts = mutableListOf(outcomeLabel(rec.outcome))
        if (rec.isDelivery) {
            parts.add(modeLabel(rec.deliveryMode))
            if (rec.birthWeightKg.isNotBlank()) parts.add("${rec.birthWeightKg} kg")
        } else {
            parts.add(if (rec.abortionType == PrevAbortionType.SPONTANEOUS) "Spontaneous" else "Induced / MTP")
        }
        if (rec.deliveryDateIso.isNotBlank()) {
            val formatted = runCatching {
                val d = LocalDate.parse(rec.deliveryDateIso)
                "${d.dayOfMonth} ${d.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${d.year}"
            }.getOrDefault(rec.deliveryDateIso)
            parts.add(formatted)
        }
        if (rec.complications.isNotEmpty()) {
            parts.add(rec.complications.joinToString(", "))
        }
        return parts.joinToString(" · ")
    }
}
