package org.rch.register.data.db

import org.rch.register.domain.*
import java.time.LocalDate

fun PregnantWomanEntity.riskProfile() = RiskProfile(
    age = ageYears, para = para, heightCm = heightCm,
    rhNegative = bloodGroup?.trim()?.endsWith("-") == true,
    hiv = hivStatus, hbsAg = hbsAgStatus, syphilis = syphilisVdrlStatus,
    multiplePregnancy = multiplePregnancy, priorLscs = previousDeliveryMode == PreviousDelivery.LSCS,
    priorStillbirth = previousStillbirth, priorPreEclampsia = previousPreEclampsia,
    chronicCondition = diabetes || hypertension || tuberculosis || thyroid || cardiac,
    manualOverride = manualHighRiskOverride,
)

fun AncVisitEntity.reading() = Reading(
    visitDate, hbGramsPerDl, bpSystolic, bpDiastolic, bloodSugarTestType, bloodSugarMgDl, urineAlbumin)

fun PregnantWomanEntity.edd(rules: ClinicalRules): LocalDate = rules.effectiveEdd(lmpDate, eddOverrideDate)
