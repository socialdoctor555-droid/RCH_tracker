package org.rch.register.domain

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ClinicalRulesTest {
    private val rules = ClinicalRules()
    private val lmp = LocalDate.of(2026, 1, 1)
    private fun week(w: Long) = lmp.plusWeeks(w)
    private val normal = RiskProfile(25, 0, 155.0, false, TestResult.NEGATIVE, TestResult.NEGATIVE,
        TestResult.NEGATIVE, false, false, false, false, false, false)
    private fun reading(hb: Double? = null, sys: Int? = null, fbs: Int? = null) =
        Reading(lmp, hb, sys, null, SugarTest.FBS, fbs, UrineLevel.NIL)

    @Test fun eddAndBackCalculation() {
        assertEquals(lmp.plusDays(280), rules.effectiveEdd(lmp, null))
        assertEquals(lmp, rules.lmpFromEdd(lmp.plusDays(280)))
    }
    @Test fun gapWeeksGoToEarlierWindow() {
        assertEquals(listOf(1, 1, 2, 2, 3, 4), listOf(12, 13, 14, 27, 35, 41).map(rules::windowFor))
    }
    @Test fun lateRegistrationIsNotMissed() {
        val states = rules.ancStates(lmp, week(20), emptyList(), week(20))
        assertEquals(DueState.NOT_APPLICABLE, states[0].state)
        assertEquals(DueState.DUE, states[1].state)
        assertEquals(DueState.UPCOMING, states[2].state)
    }
    @Test fun uncompletedWindowBecomesMissed() {
        assertEquals(DueState.MISSED, rules.ancStates(lmp, lmp, emptyList(), week(13))[0].state)
    }
    @Test fun riskCutoffs() {
        assertFalse(rules.risk(normal, listOf(reading(11.0, 139, 91))).isHighRisk)
        assertEquals(setOf(RiskFlag.ANAEMIA, RiskFlag.BLOOD_PRESSURE, RiskFlag.BLOOD_SUGAR),
            rules.risk(normal, listOf(reading(10.9, 140, 92))).flags)
        assertEquals(setOf(Alert.URGENT_SEVERE_ANAEMIA, Alert.URGENT_BP),
            rules.risk(normal, listOf(reading(6.9, 160))).alerts)
        assertTrue(rules.risk(normal.copy(age = 18), emptyList()).isHighRisk)
    }
    @Test fun extendedHighRiskCriteriaAndReasons() {
        val underweightAndLowHb = rules.risk(
            normal,
            listOf(Reading(lmp, hb = 8.0, systolic = 86, diastolic = 56, sugarTest = SugarTest.RBS, sugar = 64,
                albumin = UrineLevel.NIL, weightKg = 24.0, pulseBpm = 112)),
        )
        assertTrue(RiskFlag.ANAEMIA in underweightAndLowHb.flags)
        assertTrue(RiskFlag.UNDERWEIGHT in underweightAndLowHb.flags)
        assertTrue(RiskFlag.LOW_BP in underweightAndLowHb.flags)
        assertTrue(RiskFlag.LOW_BLOOD_SUGAR in underweightAndLowHb.flags)
        assertTrue(RiskFlag.ABNORMAL_PULSE in underweightAndLowHb.flags)
        assertTrue(underweightAndLowHb.reasons.any { it.contains("Underweight", ignoreCase = true) })
        assertTrue(underweightAndLowHb.reasons.any { it.contains("hemoglobin", ignoreCase = true) })

        val obeseMalaria = rules.risk(
            normal.copy(bookingWeightKg = 75.0, heightCm = 155.0, malaria = TestResult.POSITIVE, abortions = 3),
            emptyList(),
        )
        assertTrue(RiskFlag.OBESITY in obeseMalaria.flags)
        assertTrue(RiskFlag.MALARIA in obeseMalaria.flags)
        assertTrue(RiskFlag.RECURRENT_ABORTIONS in obeseMalaria.flags)
    }
    @Test fun tdSchedule() {
        assertEquals(TdDose.TD_BOOSTER, rules.tdAdvice(true, emptyMap(), lmp).dose)
        assertEquals(lmp.plusDays(28), rules.tdAdvice(false, mapOf(TdDose.TD_1 to lmp), lmp).dueDate)
    }
    @Test fun hbncSchedules() {
        fun count(place: DeliveryPlace, o: OutcomeType) = rules.hbncSchedule(lmp, place, o).size
        assertEquals(6, count(DeliveryPlace.PHC, OutcomeType.LIVE_BIRTH))
        assertEquals(7, count(DeliveryPlace.HOME, OutcomeType.LIVE_BIRTH))
        assertEquals(0, count(DeliveryPlace.HOME, OutcomeType.STILLBIRTH))
    }
    @Test fun followUpStates() {
        fun state(after: Long) = rules.followUpState(FollowUpStatus.PENDING, lmp, lmp.plusDays(after))
        assertEquals(DueState.UPCOMING, state(-1))
        assertEquals(DueState.DUE, state(1))
        assertEquals(DueState.MISSED, state(2))
    }
}
