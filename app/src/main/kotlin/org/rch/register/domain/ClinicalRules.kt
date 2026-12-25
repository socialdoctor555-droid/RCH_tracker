package org.rch.register.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** All cutoffs in one place. VERIFY every default against the state NHM manual and ICMR STW before field use. */
data class ClinicalRuleConfig(
    val pregnancyDays: Long = 280,
    val ancWindows: List<IntRange> = listOf(0..12, 14..26, 28..34, 36..40),
    val ancGraceDays: Long = 0,
    val treatPriorUnregisteredWindowsAsMissed: Boolean = false,
    val deliveryDueWithinDays: Long = 14,
    val minAge: Int = 19, val maxAge: Int = 35, val maxPara: Int = 4,
    val minHeightCm: Double = 145.0,
    val anaemiaHb: Double = 11.0, val ivIronHb: Double = 9.0, val severeHb: Double = 7.0,
    val highSystolic: Int = 140, val highDiastolic: Int = 90,
    val urgentSystolic: Int = 160, val urgentDiastolic: Int = 110,
    val glucoseLoadCutoff: Int = 140, val rbsCutoff: Int = 140, val fbsCutoff: Int = 92,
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
    AGE, PARA, HEIGHT, RH_NEGATIVE, HIV, HBSAG, SYPHILIS, MULTIPLE, PRIOR_LSCS, PRIOR_STILLBIRTH,
    PRIOR_PRE_ECLAMPSIA, CHRONIC, ANAEMIA, BLOOD_PRESSURE, BLOOD_SUGAR, URINE_ALBUMIN, MANUAL
}
enum class Alert { IV_IRON_REVIEW, URGENT_SEVERE_ANAEMIA, URGENT_BP }

data class RiskProfile(
    val age: Int, val para: Int, val heightCm: Double?, val rhNegative: Boolean,
    val hiv: TestResult, val hbsAg: TestResult, val syphilis: TestResult,
    val multiplePregnancy: Boolean, val priorLscs: Boolean, val priorStillbirth: Boolean,
    val priorPreEclampsia: Boolean, val chronicCondition: Boolean, val manualOverride: Boolean,
)
data class Reading(
    val date: LocalDate, val hb: Double?, val systolic: Int?, val diastolic: Int?,
    val sugarTest: SugarTest, val sugar: Int?, val albumin: UrineLevel,
)
/** High risk if any flag, from any visit. Alerts use only the latest recorded value. */
data class RiskResult(val flags: Set<RiskFlag>, val alerts: Set<Alert>) {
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
        val done = visits.map { windowFor(gestationalWeeks(lmp, it)) }.toSet()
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

    fun risk(p: RiskProfile, readings: List<Reading>): RiskResult {
        val c = config
        val flags = mutableSetOf<RiskFlag>()
        fun flag(condition: Boolean, f: RiskFlag) { if (condition) flags.add(f) }
        flag(p.age < c.minAge || p.age > c.maxAge, RiskFlag.AGE)
        flag(p.para > c.maxPara, RiskFlag.PARA)
        flag(p.heightCm != null && p.heightCm < c.minHeightCm, RiskFlag.HEIGHT)
        flag(p.rhNegative, RiskFlag.RH_NEGATIVE)
        flag(p.hiv == TestResult.POSITIVE, RiskFlag.HIV)
        flag(p.hbsAg == TestResult.POSITIVE, RiskFlag.HBSAG)
        flag(p.syphilis == TestResult.POSITIVE, RiskFlag.SYPHILIS)
        flag(p.multiplePregnancy, RiskFlag.MULTIPLE)
        flag(p.priorLscs, RiskFlag.PRIOR_LSCS)
        flag(p.priorStillbirth, RiskFlag.PRIOR_STILLBIRTH)
        flag(p.priorPreEclampsia, RiskFlag.PRIOR_PRE_ECLAMPSIA)
        flag(p.chronicCondition, RiskFlag.CHRONIC)
        flag(p.manualOverride, RiskFlag.MANUAL)
        for (r in readings) {
            flag(r.hb != null && r.hb < c.anaemiaHb, RiskFlag.ANAEMIA)
            flag(isBp(r, c.highSystolic, c.highDiastolic), RiskFlag.BLOOD_PRESSURE)
            val cutoff = when (r.sugarTest) {
                SugarTest.DIPSI_2HR, SugarTest.OGTT -> c.glucoseLoadCutoff
                SugarTest.RBS -> c.rbsCutoff
                SugarTest.FBS -> c.fbsCutoff
                SugarTest.NONE -> null
            }
            flag(cutoff != null && r.sugar != null && r.sugar >= cutoff, RiskFlag.BLOOD_SUGAR)
            flag(r.albumin >= UrineLevel.PLUS_1, RiskFlag.URINE_ALBUMIN)
        }
        val alerts = mutableSetOf<Alert>()
        val sorted = readings.sortedByDescending { it.date }
        sorted.firstNotNullOfOrNull { it.hb }?.let {
            if (it < c.severeHb) alerts.add(Alert.URGENT_SEVERE_ANAEMIA)
            else if (it < c.ivIronHb) alerts.add(Alert.IV_IRON_REVIEW)
        }
        sorted.firstOrNull { it.systolic != null || it.diastolic != null }?.let {
            if (isBp(it, c.urgentSystolic, c.urgentDiastolic)) alerts.add(Alert.URGENT_BP)
        }
        return RiskResult(flags, alerts)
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
