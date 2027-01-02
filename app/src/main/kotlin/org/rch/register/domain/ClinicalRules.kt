package org.rch.register.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** All cutoffs in one place. VERIFY every default against the state NHM manual and ICMR STW before field use. */
data class ClinicalRuleConfig(
    val pregnancyDays: Long = 280,
    val ancWindows: List<IntRange> = listOf(0..12, 14..26, 28..34, 36..40),
    val ancGraceDays: Long = 0,
    val treatPriorUnregisteredWindowsAsMissed: Boolean = false,
    val deliveryDueWithinDays: Long = 14,
    val minAge: Int = 19, val maxAge: Int = 35, val maxPara: Int = 4,
    val minHeightCm: Double = 145.0,
    val minWeightKg: Double = 40.0,
    val minBmi: Double = 18.5,
    val obeseBmi: Double = 30.0,
    val anaemiaHb: Double = 11.0, val ivIronHb: Double = 9.0, val severeHb: Double = 7.0,
    val highSystolic: Int = 140, val highDiastolic: Int = 90,
    val urgentSystolic: Int = 160, val urgentDiastolic: Int = 110,
    val lowSystolic: Int = 90, val lowDiastolic: Int = 60,
    val glucoseLoadCutoff: Int = 140, val rbsCutoff: Int = 140, val fbsCutoff: Int = 92,
    val lowSugarCutoff: Int = 70,
    val minPulseBpm: Int = 60, val maxPulseBpm: Int = 100,
    val minAbortionsRisk: Int = 3,
    val bmiRiskNote: Double = 23.0,
    val td2GapDays: Long = 28,
    val pncDays: List<Int> = listOf(1, 3, 7, 14, 28, 42),
    val hbncInstitutionalDays: List<Int> = listOf(3, 7, 14, 21, 28, 42),
    val hbncHomeDays: List<Int> = listOf(1, 3, 7, 14, 21, 28, 42),
    val jointVisitDays: Set<Int> = setOf(3, 7),
    /** true: delivery date is Day 0, so "Day 3" is delivery date + 3. */
    val birthIsDayZero: Boolean = true,
    val followUpGraceDays: Long = 1,
)

enum class DueState { UPCOMING, DUE, MISSED, COMPLETED, NOT_APPLICABLE }
data class AncWindowState(val window: Int, val start: LocalDate, val end: LocalDate, val state: DueState)
data class ScheduledVisit(val dayNumber: Int, val date: LocalDate, val joint: Boolean = false)

enum class RiskFlag {
    AGE, PARA, HEIGHT, UNDERWEIGHT, OBESITY, RH_NEGATIVE, HIV, HBSAG, SYPHILIS, MALARIA,
    MULTIPLE, PRIOR_LSCS, PRIOR_STILLBIRTH, PRIOR_PRE_ECLAMPSIA, RECURRENT_ABORTIONS,
    CHRONIC, ANAEMIA, BLOOD_PRESSURE, LOW_BP, BLOOD_SUGAR, LOW_BLOOD_SUGAR,
    URINE_ALBUMIN, ABNORMAL_PULSE, MANUAL
}
enum class Alert { IV_IRON_REVIEW, URGENT_SEVERE_ANAEMIA, URGENT_BP }

data class RiskProfile(
    val age: Int, val para: Int, val heightCm: Double?, val rhNegative: Boolean,
    val hiv: TestResult, val hbsAg: TestResult, val syphilis: TestResult,
    val multiplePregnancy: Boolean, val priorLscs: Boolean, val priorStillbirth: Boolean,
    val priorPreEclampsia: Boolean, val chronicCondition: Boolean, val manualOverride: Boolean,
    val bookingWeightKg: Double? = null,
    val malaria: TestResult = TestResult.NOT_DONE,
    val abortions: Int = 0,
    val diabetes: Boolean = false,
    val hypertension: Boolean = false,
    val tuberculosis: Boolean = false,
    val thyroid: Boolean = false,
    val cardiac: Boolean = false,
    val manualNotes: String = "",
)
data class Reading(
    val date: LocalDate, val hb: Double?, val systolic: Int?, val diastolic: Int?,
    val sugarTest: SugarTest, val sugar: Int?, val albumin: UrineLevel,
    val weightKg: Double? = null,
    val pulseBpm: Int? = null,
)
/** High risk if any flag, from any visit. Alerts use only the latest recorded value. */
data class RiskResult(
    val flags: Set<RiskFlag>,
    val alerts: Set<Alert>,
    val reasons: List<String> = emptyList(),
) {
    val isHighRisk get() = flags.isNotEmpty()
}
data class TdAdvice(val dose: TdDose, val dueDate: LocalDate?)
data class WeightGain(val minKg: Double, val maxKg: Double)

class ClinicalRules(val config: ClinicalRuleConfig = ClinicalRuleConfig()) {

    fun effectiveEdd(lmp: LocalDate, override: LocalDate?): LocalDate = override ?: lmp.plusDays(config.pregnancyDays)
    fun lmpFromEdd(edd: LocalDate): LocalDate = edd.minusDays(config.pregnancyDays)
    fun effectiveLmp(lmp: LocalDate, override: LocalDate?) = lmpFromEdd(effectiveEdd(lmp, override))
    fun gestationalWeeks(lmp: LocalDate, on: LocalDate): Int =
        (ChronoUnit.DAYS.between(lmp, on) / 7).toInt().coerceAtLeast(0)

    /** Gap weeks belong to the earlier window; anything after the last start belongs to the last. */
    fun windowFor(weeks: Int): Int = config.ancWindows.indexOfLast { weeks >= it.first }.coerceAtLeast(0) + 1

    fun ancStates(lmp: LocalDate, registration: LocalDate, visits: List<LocalDate>, asOf: LocalDate): List<AncWindowState> {
        val done = if (visits.isEmpty()) emptySet() else HashSet<Int>(visits.size * 2).apply {
            for (v in visits) add(windowFor(gestationalWeeks(lmp, v)))
        }
        return config.ancWindows.mapIndexed { i, weeks ->
            val start = lmp.plusWeeks(weeks.first.toLong())
            val end = lmp.plusWeeks(weeks.last.toLong()).plusDays(6)
            val state = when {
                i + 1 in done -> DueState.COMPLETED
                end.isBefore(registration) && !config.treatPriorUnregisteredWindowsAsMissed -> DueState.NOT_APPLICABLE
                asOf.isBefore(start) -> DueState.UPCOMING
                !asOf.isAfter(end.plusDays(config.ancGraceDays)) -> DueState.DUE
                else -> DueState.MISSED
            }
            AncWindowState(i + 1, start, end, state)
        }
    }

    fun isDeliveryDue(edd: LocalDate, asOf: LocalDate) = ChronoUnit.DAYS.between(asOf, edd) <= config.deliveryDueWithinDays

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v).removeSuffix(".0")

    private fun isLowBp(r: Reading): Boolean =
        (r.systolic != null && r.systolic > 0 && r.systolic < config.lowSystolic) ||
            (r.diastolic != null && r.diastolic > 0 && r.diastolic < config.lowDiastolic)

    private fun isHighSugar(r: Reading): Boolean {
        val cutoff = when (r.sugarTest) {
            SugarTest.DIPSI_2HR, SugarTest.OGTT -> config.glucoseLoadCutoff
            SugarTest.RBS -> config.rbsCutoff
            SugarTest.FBS -> config.fbsCutoff
            SugarTest.NONE -> null
        }
        return cutoff != null && r.sugar != null && r.sugar >= cutoff
    }

    private fun isLowSugar(r: Reading): Boolean =
        r.sugar != null && r.sugar > 0 && r.sugar < config.lowSugarCutoff

    private fun isAbnormalPulse(r: Reading): Boolean =
        r.pulseBpm != null && r.pulseBpm > 0 &&
            (r.pulseBpm < config.minPulseBpm || r.pulseBpm > config.maxPulseBpm)

    fun risk(p: RiskProfile, readings: List<Reading>): RiskResult {
        val c = config
        val flags = linkedSetOf<RiskFlag>()
        val reasons = mutableListOf<String>()
        val sorted = if (readings.size <= 1) readings else readings.sortedByDescending { it.date }

        fun add(condition: Boolean, flag: RiskFlag, reason: String) {
            if (condition) {
                flags.add(flag)
                reasons.add(reason)
            }
        }

        // Single pass over sorted readings to capture latest matching clinical findings & alerts.
        var lowHbReading: Reading? = null
        var highBpReading: Reading? = null
        var lowBpReading: Reading? = null
        var highSugarReading: Reading? = null
        var lowSugarReading: Reading? = null
        var albuminReading: Reading? = null
        var pulseReading: Reading? = null
        var latestWeight: Double? = null
        var latestHb: Double? = null
        var latestBpReading: Reading? = null

        for (r in sorted) {
            if (lowHbReading == null && r.hb != null && r.hb < c.anaemiaHb) lowHbReading = r
            if (highBpReading == null && isBp(r, c.highSystolic, c.highDiastolic)) highBpReading = r
            if (lowBpReading == null && isLowBp(r)) lowBpReading = r
            if (highSugarReading == null && isHighSugar(r)) highSugarReading = r
            if (lowSugarReading == null && isLowSugar(r)) lowSugarReading = r
            if (albuminReading == null && r.albumin >= UrineLevel.PLUS_1) albuminReading = r
            if (pulseReading == null && isAbnormalPulse(r)) pulseReading = r
            if (latestWeight == null && r.weightKg != null && r.weightKg > 0.0) latestWeight = r.weightKg
            if (latestHb == null && r.hb != null) latestHb = r.hb
            if (latestBpReading == null && (r.systolic != null || r.diastolic != null)) latestBpReading = r
        }

        // 1. Clinical vitals & labs from ANC readings (highest clinical urgency first)
        if (lowHbReading != null) {
            val hb = lowHbReading.hb!!
            flags.add(RiskFlag.ANAEMIA)
            reasons.add(
                when {
                    hb < c.severeHb -> "Severe low hemoglobin (${fmt1(hb)} g/dL)"
                    hb < c.ivIronHb -> "Moderate low hemoglobin (${fmt1(hb)} g/dL)"
                    else -> "Low hemoglobin (${fmt1(hb)} g/dL)"
                },
            )
        }

        if (highBpReading != null) {
            flags.add(RiskFlag.BLOOD_PRESSURE)
            val bpLabel = "${highBpReading.systolic ?: "—"}/${highBpReading.diastolic ?: "—"}"
            val severe = isBp(highBpReading, c.urgentSystolic, c.urgentDiastolic)
            reasons.add(if (severe) "Severe high BP ($bpLabel)" else "High BP ($bpLabel)")
        }

        if (lowBpReading != null) {
            flags.add(RiskFlag.LOW_BP)
            val bpLabel = "${lowBpReading.systolic ?: "—"}/${lowBpReading.diastolic ?: "—"}"
            reasons.add("Low BP ($bpLabel)")
        }

        if (highSugarReading != null) {
            flags.add(RiskFlag.BLOOD_SUGAR)
            reasons.add("High blood sugar (${highSugarReading.sugar} mg/dL)")
        }

        if (lowSugarReading != null) {
            flags.add(RiskFlag.LOW_BLOOD_SUGAR)
            reasons.add("Low blood sugar (${lowSugarReading.sugar} mg/dL)")
        }

        if (albuminReading != null) {
            flags.add(RiskFlag.URINE_ALBUMIN)
            val level = albuminReading.albumin.name.replace("PLUS_", "+")
            reasons.add("Urine albumin ($level)")
        }

        if (pulseReading != null) {
            val pulse = pulseReading.pulseBpm!!
            flags.add(RiskFlag.ABNORMAL_PULSE)
            reasons.add(if (pulse > c.maxPulseBpm) "High pulse ($pulse bpm)" else "Low pulse ($pulse bpm)")
        }

        // 2. Weight & BMI (underweight < 40 kg or BMI < 18.5; obesity BMI >= 30.0)
        val baseWeight = p.bookingWeightKg?.takeIf { it > 0 }
        val weightForBmi = baseWeight ?: latestWeight
        val computedBmi = if (weightForBmi != null && p.heightCm != null) bmi(weightForBmi, p.heightCm) else null
        val lowWeightVal = when {
            latestWeight != null && latestWeight < c.minWeightKg -> latestWeight
            baseWeight != null && baseWeight < c.minWeightKg -> baseWeight
            else -> null
        }
        val lowBmiVal = computedBmi?.takeIf { it < c.minBmi }
        if (lowWeightVal != null || lowBmiVal != null) {
            flags.add(RiskFlag.UNDERWEIGHT)
            reasons.add(
                when {
                    lowWeightVal != null && lowBmiVal != null ->
                        "Underweight (${fmt1(lowWeightVal)} kg, BMI ${fmt1(lowBmiVal)})"
                    lowWeightVal != null -> "Underweight (${fmt1(lowWeightVal)} kg)"
                    lowBmiVal != null -> "Underweight (BMI ${fmt1(lowBmiVal)})"
                    else -> "Underweight"
                },
            )
        } else if (computedBmi != null && computedBmi >= c.obeseBmi) {
            flags.add(RiskFlag.OBESITY)
            reasons.add("Obesity (BMI ${fmt1(computedBmi)})")
        }

        // 3. Maternal baseline & obstetric risk factors (MoHFW / PMSMA criteria)
        if (p.age < c.minAge) {
            flags.add(RiskFlag.AGE)
            reasons.add("Teenage / young age (${p.age}y)")
        } else if (p.age > c.maxAge) {
            flags.add(RiskFlag.AGE)
            reasons.add("Age > ${c.maxAge} (${p.age}y)")
        }
        add(p.heightCm != null && p.heightCm > 0 && p.heightCm < c.minHeightCm,
            RiskFlag.HEIGHT, "Short stature (${fmt1(p.heightCm ?: 0.0)} cm)")
        add(p.para > c.maxPara, RiskFlag.PARA, "Grand multipara (P${p.para})")
        add(p.abortions >= c.minAbortionsRisk, RiskFlag.RECURRENT_ABORTIONS, "Recurrent abortions (A${p.abortions})")
        add(p.rhNegative, RiskFlag.RH_NEGATIVE, "Rh negative")
        add(p.hiv == TestResult.POSITIVE, RiskFlag.HIV, "HIV positive")
        add(p.hbsAg == TestResult.POSITIVE, RiskFlag.HBSAG, "HBsAg positive")
        add(p.syphilis == TestResult.POSITIVE, RiskFlag.SYPHILIS, "Syphilis positive")
        add(p.malaria == TestResult.POSITIVE, RiskFlag.MALARIA, "Malaria positive")
        add(p.multiplePregnancy, RiskFlag.MULTIPLE, "Multiple pregnancy")
        add(p.priorLscs, RiskFlag.PRIOR_LSCS, "Previous C-section")
        add(p.priorStillbirth, RiskFlag.PRIOR_STILLBIRTH, "Previous stillbirth")
        add(p.priorPreEclampsia, RiskFlag.PRIOR_PRE_ECLAMPSIA, "Previous pre-eclampsia")

        if (p.chronicCondition || p.diabetes || p.hypertension || p.tuberculosis || p.thyroid || p.cardiac) {
            flags.add(RiskFlag.CHRONIC)
            val specific = buildList {
                if (p.diabetes) add("Diabetes")
                if (p.hypertension) add("Chronic hypertension")
                if (p.tuberculosis) add("TB")
                if (p.thyroid) add("Thyroid")
                if (p.cardiac) add("Cardiac disease")
            }
            if (specific.isNotEmpty()) reasons.addAll(specific)
            else reasons.add("Chronic illness")
        }

        if (p.manualOverride) {
            flags.add(RiskFlag.MANUAL)
            val note = p.manualNotes.trim()
            reasons.add(if (note.isNotEmpty()) "Manual: $note" else "Manual high risk")
        }

        // 4. Urgent latest-reading alerts
        val alerts = mutableSetOf<Alert>()
        latestHb?.let {
            if (it < c.severeHb) alerts.add(Alert.URGENT_SEVERE_ANAEMIA)
            else if (it < c.ivIronHb) alerts.add(Alert.IV_IRON_REVIEW)
        }
        latestBpReading?.let {
            if (isBp(it, c.urgentSystolic, c.urgentDiastolic)) alerts.add(Alert.URGENT_BP)
        }
        return RiskResult(flags, alerts, reasons)
    }

    private fun isBp(r: Reading, sys: Int, dia: Int) = (r.systolic ?: 0) >= sys || (r.diastolic ?: 0) >= dia

    /** Returns NONE when the schedule is complete. */
    fun tdAdvice(priorTwoWithin3Years: Boolean, given: Map<TdDose, LocalDate>, asOf: LocalDate): TdAdvice = when {
        TdDose.TD_BOOSTER in given || TdDose.TD_2 in given -> TdAdvice(TdDose.NONE, null)
        TdDose.TD_1 in given -> TdAdvice(TdDose.TD_2, given.getValue(TdDose.TD_1).plusDays(config.td2GapDays))
        priorTwoWithin3Years -> TdAdvice(TdDose.TD_BOOSTER, asOf)
        else -> TdAdvice(TdDose.TD_1, asOf)
    }

    fun bmi(weightKg: Double, heightCm: Double): Double? =
        if (weightKg <= 0 || heightCm <= 0) null else weightKg / ((heightCm / 100) * (heightCm / 100))

    /** IOM 2009 total gain, singleton pregnancy. */
    fun recommendedGain(bmi: Double): WeightGain = when {
        bmi < 18.5 -> WeightGain(12.5, 18.0)
        bmi < 25.0 -> WeightGain(11.5, 16.0)
        bmi < 30.0 -> WeightGain(7.0, 11.5)
        else -> WeightGain(5.0, 9.0)
    }

    private fun dayDate(delivery: LocalDate, day: Int) =
        delivery.plusDays((if (config.birthIsDayZero) day else day - 1).toLong())

    fun pncSchedule(delivery: LocalDate) = config.pncDays.map { ScheduledVisit(it, dayDate(delivery, it)) }

    fun hbncSchedule(delivery: LocalDate, place: DeliveryPlace, outcome: OutcomeType): List<ScheduledVisit> {
        if (outcome != OutcomeType.LIVE_BIRTH) return emptyList()
        val days = if (place == DeliveryPlace.HOME) config.hbncHomeDays else config.hbncInstitutionalDays
        return days.map { ScheduledVisit(it, dayDate(delivery, it), it in config.jointVisitDays) }
    }

    fun followUpState(status: FollowUpStatus, scheduled: LocalDate, asOf: LocalDate): DueState = when {
        status == FollowUpStatus.DONE -> DueState.COMPLETED
        status == FollowUpStatus.SKIPPED -> DueState.NOT_APPLICABLE
        asOf.isBefore(scheduled) -> DueState.UPCOMING
        !asOf.isAfter(scheduled.plusDays(config.followUpGraceDays)) -> DueState.DUE
        else -> DueState.MISSED
    }
}
