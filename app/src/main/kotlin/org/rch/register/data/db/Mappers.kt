package org.rch.register.data.db

import org.rch.register.domain.*
import java.time.LocalDate
import java.time.Period

fun PregnantWomanEntity.currentAgeYears(asOf: LocalDate = LocalDate.now()): Int =
    dateOfBirth?.let { Period.between(it, asOf).years.coerceAtLeast(0) } ?: ageYears

fun PregnantWomanEntity.riskProfile() = RiskProfile(
    age = currentAgeYears(), para = para, heightCm = heightCm,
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

/** Dedicated profile photo if set; otherwise defaults to Aadhaar card photo, or null (blank). */
fun PregnantWomanEntity.displayPhotoPath(): String? =
    profilePhotoPath ?: aadhaarFrontPhotoPath ?: aadhaarBackPhotoPath
