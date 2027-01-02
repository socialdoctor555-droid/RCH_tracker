package org.rch.register.domain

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
 * using pure Kotlin (zero Android runtime dependencies so JVM unit tests run cleanly)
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

    private fun esc(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                '%' -> sb.append("%25")
                '|' -> sb.append("%7C")
                ';' -> sb.append("%3B")
                ',' -> sb.append("%2C")
                '[' -> sb.append("%5B")
                ']' -> sb.append("%5D")
                '\n' -> sb.append("%0A")
                '\r' -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unesc(raw: String): String {
        if ('%' !in raw) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            if (raw[i] == '%' && i + 2 < raw.length) {
                val hex = raw.substring(i + 1, i + 3)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                    sb.append(code.toChar())
                    i += 3
                    continue
                }
            }
            sb.append(raw[i])
            i++
        }
        return sb.toString()
    }

    fun extractPlainNotes(raw: String): String {
        val withoutJanani = JananiEnrollment.stripMarker(raw)
        val start = withoutJanani.indexOf(MARKER_PREFIX)
        if (start < 0) return withoutJanani.trim()
        val end = withoutJanani.indexOf(MARKER_SUFFIX, start + MARKER_PREFIX.length)
        return if (end > start) {
            (withoutJanani.substring(0, start) + withoutJanani.substring(end + 1)).trim()
        } else {
            withoutJanani.substring(0, start).trim()
        }
    }

    fun parseRecords(raw: String): List<PreviousPregnancyRecord> {
        val start = raw.indexOf(MARKER_PREFIX)
        if (start < 0) return emptyList()
        val end = raw.indexOf(MARKER_SUFFIX, start + MARKER_PREFIX.length)
        if (end <= start) return emptyList()
        val payload = raw.substring(start + MARKER_PREFIX.length, end).trim()
        if (payload.isEmpty()) return emptyList()

        return payload.split(';').mapIndexedNotNull { idx, entry ->
            if (entry.isBlank()) return@mapIndexedNotNull null
            val parts = entry.split('|')
            if (parts.size < 2) return@mapIndexedNotNull null
            val recIndex = parts.getOrNull(0)?.toIntOrNull() ?: (idx + 1)
            val outcome = runCatching {
                PrevPregnancyOutcome.valueOf(parts.getOrNull(1).orEmpty())
            }.getOrDefault(PrevPregnancyOutcome.LIVE_BIRTH)
            val mode = runCatching {
                PreviousDelivery.valueOf(parts.getOrNull(2).orEmpty())
            }.getOrDefault(if (outcome == PrevPregnancyOutcome.ABORTION) PreviousDelivery.NONE else PreviousDelivery.NORMAL)
            val dateIso = unesc(parts.getOrNull(3).orEmpty()).trim()
            val birthWt = unesc(parts.getOrNull(4).orEmpty()).trim()
            val abType = runCatching {
                PrevAbortionType.valueOf(parts.getOrNull(5).orEmpty())
            }.getOrDefault(PrevAbortionType.SPONTANEOUS)
            val compsRaw = parts.getOrNull(6).orEmpty()
            val comps = if (compsRaw.isBlank()) {
                emptySet()
            } else {
                compsRaw.split(',').mapNotNull { token ->
                    unesc(token).trim().takeIf { it.isNotEmpty() }
                }.toCollection(LinkedHashSet())
            }
            PreviousPregnancyRecord(
                index = recIndex,
                outcome = outcome,
                deliveryMode = mode,
                deliveryDateIso = dateIso,
                birthWeightKg = birthWt,
                abortionType = abType,
                complications = comps,
            )
        }
    }

    fun encode(plainNotes: String, records: List<PreviousPregnancyRecord>): String {
        val cleanNotes = extractPlainNotes(plainNotes)
        if (records.isEmpty()) return cleanNotes
        val encodedBody = records.mapIndexed { idx, rec ->
            val mode = if (rec.isDelivery) rec.deliveryMode.name else PreviousDelivery.NONE.name
            val wt = if (rec.isDelivery) esc(rec.birthWeightKg.trim()) else ""
            val abType = if (rec.isDelivery) "" else rec.abortionType.name
            val comps = if (rec.isDelivery && rec.complications.isNotEmpty()) {
                rec.complications.joinToString(",") { esc(it.trim()) }
            } else ""
            listOf(
                (idx + 1).toString(),
                rec.outcome.name,
                mode,
                esc(rec.deliveryDateIso.trim()),
                wt,
                abType,
                comps,
            ).joinToString("|")
        }.joinToString(";")
        val block = "$MARKER_PREFIX$encodedBody$MARKER_SUFFIX"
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
