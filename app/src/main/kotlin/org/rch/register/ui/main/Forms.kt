package org.rch.register.ui.main

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rch.register.R.string as S
import org.rch.register.data.db.*
import org.rch.register.di.AppContainer
import org.rch.register.domain.*
import org.rch.register.ui.viewmodel.PwDetailViewModel
import org.rch.register.ui.viewmodel.PwFormViewModel
import org.rch.register.ui.viewmodel.ViewModels
import java.time.LocalDate
import java.util.UUID

@Composable
private fun SaveButton(invalid: Boolean, failed: Boolean, label: Int = S.action_save, onClick: () -> Unit) {
    if (invalid) Text(stringResource(S.f_check_fields), color = MaterialTheme.colorScheme.error)
    if (failed) Text(stringResource(S.f_save_failed), color = MaterialTheme.colorScheme.error)
    Button(onClick) { Text(stringResource(label)) }
}

@Composable
fun WomanForm(container: AppContainer, old: PregnantWomanEntity?, modifier: Modifier, onDone: () -> Unit) {
    val model: PwFormViewModel = viewModel(factory = ViewModels.form(container))
    val areas by model.areas.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val f = rememberForm {
        old?.let(::fieldsOf) ?: mapOf("registrationDate" to LocalDate.now().show(), "gravida" to "1")
    }
    var aadhaar by remember { mutableStateOf("") } // never written to saved state
    var invalid by remember { mutableStateOf(false) }
    FormColumn(modifier) {
        f.Choice("areaId", S.f_areaId, areas.map { it.id.toString() to it.name })
        f.Input("name", S.f_name)
        f.Input("husbandOrGuardianName", S.f_husbandOrGuardianName)
        f.Number("ageYears", S.f_ageYears)
        f.Input("caste", S.f_caste)
        f.Input("mobileNumber", S.f_mobileNumber, KeyboardType.Phone)
        f.Input("rchMcpId", S.f_rchMcpId)
        OutlinedTextField(aadhaar, { v -> aadhaar = v.filter(Char::isDigit) },
            label = { Text(stringResource(S.f_aadhaar)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        if (aadhaar.isNotEmpty() && aadhaar.length != 12) Text(stringResource(S.aadhaar_length_warning))
        if (old?.aadhaarEncrypted != null) f.Check("removeAadhaar", S.f_remove_aadhaar)
        f.Date("registrationDate", S.f_registrationDate)
        f.Date("lmpDate", S.f_lmpDate)
        f.Date("eddOverrideDate", S.f_eddOverrideDate)
        f.Input("eddOverrideReason", S.f_eddOverrideReason)
        f.Number("heightCm", S.f_heightCm)
        f.Number("bookingWeightKg", S.f_bookingWeightKg)
        f.Number("gravida", S.f_gravida)
        f.Number("para", S.f_para)
        f.Number("livingChildren", S.f_livingChildren)
        f.Number("abortions", S.f_abortions)
        f.Date("lastDeliveryDate", S.f_lastDeliveryDate)
        f.Check("priorTwoTdWithinThreeYears", S.f_priorTwoTdWithinThreeYears)
        f.Choice("previousDeliveryMode", S.f_previousDeliveryMode, options<PreviousDelivery>())
        f.Check("previousStillbirth", S.f_previousStillbirth)
        f.Check("previousPreEclampsia", S.f_previousPreEclampsia)
        f.Input("previousComplicationsNotes", S.f_previousComplicationsNotes)
        f.Choice("bloodGroup", S.f_bloodGroup,
            listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-").map { it to it })
        f.Choice("hbsAgStatus", S.f_hbsAgStatus, options<TestResult>())
        f.Choice("malariaStatus", S.f_malariaStatus, options<TestResult>())
        f.Choice("hivStatus", S.f_hivStatus, options<TestResult>())
        f.Choice("syphilisVdrlStatus", S.f_syphilisVdrlStatus, options<TestResult>())
        f.Input("tshNotes", S.f_tshNotes)
        f.Check("diabetes", S.f_diabetes)
        f.Check("hypertension", S.f_hypertension)
        f.Check("tuberculosis", S.f_tuberculosis)
        f.Check("thyroid", S.f_thyroid)
        f.Check("cardiac", S.f_cardiac)
        f.Check("multiplePregnancy", S.f_multiplePregnancy)
        f.Input("medicalHistoryNotes", S.f_medicalHistoryNotes)
        f.Check("manualHighRiskOverride", S.f_manualHighRiskOverride)
        f.Input("manualHighRiskNotes", S.f_manualHighRiskNotes)
        f.Check("pmsmaCompleted", S.f_pmsmaCompleted)
        f.Date("pmsmaDate", S.f_pmsmaDate)
        SaveButton(invalid, failed) {
            f.bad = false
            val today = LocalDate.now()
            val edd = f.date("eddOverrideDate")
            val lmp = f.date("lmpDate") ?: edd?.let(container.rules::lmpFromEdd)
            val registered = f.date("registrationDate")
            val age = f.int("ageYears")
            val area = f.text("areaId").toLongOrNull()
            val base = old ?: PregnantWomanEntity(
                recordUuid = UUID.randomUUID().toString(), areaId = 0, name = "", husbandOrGuardianName = "",
                ageYears = 0, registrationDate = today, lmpDate = today, updatedAt = 0)
            val row = base.copy(
                areaId = area ?: 0, name = f.text("name"), husbandOrGuardianName = f.text("husbandOrGuardianName"),
                ageYears = age ?: 0, caste = f.text("caste"), mobileNumber = f.text("mobileNumber"),
                rchMcpId = f.optional("rchMcpId"), registrationDate = registered ?: today, lmpDate = lmp ?: today,
                eddOverrideDate = edd, eddOverrideReason = f.optional("eddOverrideReason"),
                heightCm = f.num("heightCm"), bookingWeightKg = f.num("bookingWeightKg"),
                gravida = f.int("gravida") ?: 1, para = f.int("para") ?: 0,
                livingChildren = f.int("livingChildren") ?: 0, abortions = f.int("abortions") ?: 0,
                lastDeliveryDate = f.date("lastDeliveryDate"),
                priorTwoTdWithinThreeYears = f.flag("priorTwoTdWithinThreeYears"),
                previousDeliveryMode = f.pick("previousDeliveryMode", PreviousDelivery.NONE),
                previousStillbirth = f.flag("previousStillbirth"),
                previousPreEclampsia = f.flag("previousPreEclampsia"),
                previousComplicationsNotes = f.text("previousComplicationsNotes"),
                bloodGroup = f.optional("bloodGroup"),
                hbsAgStatus = f.pick("hbsAgStatus", TestResult.NOT_DONE),
                malariaStatus = f.pick("malariaStatus", TestResult.NOT_DONE),
                hivStatus = f.pick("hivStatus", TestResult.NOT_DONE),
                syphilisVdrlStatus = f.pick("syphilisVdrlStatus", TestResult.NOT_DONE),
                tshNotes = f.optional("tshNotes"), diabetes = f.flag("diabetes"),
                hypertension = f.flag("hypertension"), tuberculosis = f.flag("tuberculosis"),
                thyroid = f.flag("thyroid"), cardiac = f.flag("cardiac"),
                multiplePregnancy = f.flag("multiplePregnancy"),
                medicalHistoryNotes = f.text("medicalHistoryNotes"),
                manualHighRiskOverride = f.flag("manualHighRiskOverride"),
                manualHighRiskNotes = f.text("manualHighRiskNotes"),
                pmsmaCompleted = f.flag("pmsmaCompleted"), pmsmaDate = f.date("pmsmaDate"),
            )
            invalid = f.bad || area == null || row.name.isEmpty() || age == null || age !in 10..60 ||
                lmp == null || lmp.isAfter(today) || registered == null || registered.isAfter(today)
            val secret = if (f.flag("removeAadhaar")) "" else aadhaar.ifEmpty { null }
            if (!invalid) model.save(row, secret, onDone)
        }
    }
}

@Composable
fun AncForm(
    model: PwDetailViewModel, old: AncVisitEntity?, failed: Boolean, modifier: Modifier, onDone: () -> Unit,
) {
    val f = rememberForm { old?.let(::fieldsOf) ?: mapOf("visitDate" to LocalDate.now().show()) }
    var invalid by remember { mutableStateOf(false) }
    FormColumn(modifier) {
        f.Date("visitDate", S.f_visitDate)
        f.Number("weightKg", S.f_weightKg)
        f.Number("bpSystolic", S.f_bpSystolic)
        f.Number("bpDiastolic", S.f_bpDiastolic)
        f.Number("pulseBpm", S.f_pulseBpm)
        f.Number("hbGramsPerDl", S.f_hbGramsPerDl)
        f.Choice("bloodSugarTestType", S.f_bloodSugarTestType, options<SugarTest>())
        f.Number("bloodSugarMgDl", S.f_bloodSugarMgDl)
        f.Choice("urineAlbumin", S.f_urineAlbumin, options<UrineLevel>())
        f.Choice("urineSugar", S.f_urineSugar, options<UrineLevel>())
        f.Check("pallorPresent", S.f_pallorPresent)
        f.Check("jaundicePresent", S.f_jaundicePresent)
        f.Check("pedalEdemaPresent", S.f_pedalEdemaPresent)
        f.Number("fundalHeightCm", S.f_fundalHeightCm)
        f.Number("abdominalGirthCm", S.f_abdominalGirthCm)
        f.Choice("fhsPresent", S.f_fhsPresent, yesNo)
        f.Number("fhsRateBpm", S.f_fhsRateBpm)
        f.Input("fetalPresentation", S.f_fetalPresentation)
        f.Choice("fetalMovementsNormal", S.f_fetalMovementsNormal, yesNo)
        f.Choice("tdDoseGiven", S.f_tdDoseGiven, options<TdDose>())
        f.Number("ifaTabletsDispensed", S.f_ifaTabletsDispensed)
        f.Number("calciumTabletsDispensed", S.f_calciumTabletsDispensed)
        f.Check("albendazole400mgGiven", S.f_albendazole400mgGiven)
        f.Check("counselledBirthPreparedness", S.f_counselledBirthPreparedness)
        f.Check("usgDone", S.f_usgDone)
        f.Date("usgDate", S.f_usgDate)
        f.Choice("usgType", S.f_usgType, options<UsgType>())
        f.Input("usgSummary", S.f_usgSummary)
        f.Input("dangerSignsNotes", S.f_dangerSignsNotes)
        f.Input("referredToFacility", S.f_referredToFacility)
        f.Date("nextVisitDueDate", S.f_nextVisitDueDate)
        f.Input("remarks", S.f_remarks)
        SaveButton(invalid, failed) {
            f.bad = false
            val date = f.date("visitDate")
            val row = AncVisitEntity(
                id = old?.id ?: 0, pwId = 0, visitNumber = old?.visitNumber ?: 0,
                usgEncryptedPhotoPath = old?.usgEncryptedPhotoPath, visitDate = date ?: LocalDate.now(), pogWeeksAtVisit = 0,
                weightKg = f.num("weightKg"), bpSystolic = f.int("bpSystolic"), bpDiastolic = f.int("bpDiastolic"),
                pulseBpm = f.int("pulseBpm"), hbGramsPerDl = f.num("hbGramsPerDl"),
                bloodSugarTestType = f.pick("bloodSugarTestType", SugarTest.NONE),
                bloodSugarMgDl = f.int("bloodSugarMgDl"),
                urineAlbumin = f.pick("urineAlbumin", UrineLevel.NOT_DONE),
                urineSugar = f.pick("urineSugar", UrineLevel.NOT_DONE),
                pallorPresent = f.flag("pallorPresent"), jaundicePresent = f.flag("jaundicePresent"),
                pedalEdemaPresent = f.flag("pedalEdemaPresent"), fundalHeightCm = f.num("fundalHeightCm"),
                abdominalGirthCm = f.num("abdominalGirthCm"), fhsPresent = f.maybe("fhsPresent"),
                fhsRateBpm = f.int("fhsRateBpm"), fetalPresentation = f.optional("fetalPresentation"),
                fetalMovementsNormal = f.maybe("fetalMovementsNormal"),
                tdDoseGiven = f.pick("tdDoseGiven", TdDose.NONE),
                ifaTabletsDispensed = f.int("ifaTabletsDispensed") ?: 0,
                calciumTabletsDispensed = f.int("calciumTabletsDispensed") ?: 0,
                albendazole400mgGiven = f.flag("albendazole400mgGiven"),
                counselledBirthPreparedness = f.flag("counselledBirthPreparedness"),
                usgDone = f.flag("usgDone"), usgDate = f.date("usgDate"),
                usgType = UsgType.entries.firstOrNull { it.name == f.text("usgType") },
                usgSummary = f.text("usgSummary"), dangerSignsNotes = f.text("dangerSignsNotes"),
                referredToFacility = f.optional("referredToFacility"),
                nextVisitDueDate = f.date("nextVisitDueDate"), remarks = f.text("remarks"),
            )
            invalid = f.bad || date == null || date.isAfter(LocalDate.now())
            if (!invalid) model.saveVisit(row, onDone)
        }
    }
}

@Composable
fun DeliveryForm(
    model: PwDetailViewModel, woman: PregnantWomanEntity, failed: Boolean, modifier: Modifier, onDone: () -> Unit,
) {
    val f = rememberForm { mapOf("babyCount" to "1") }
    var invalid by remember { mutableStateOf(false) }
    val count = f.text("babyCount").toIntOrNull() ?: 1
    FormColumn(modifier) {
        f.Date("deliveryDate", S.f_deliveryDate)
        f.Choice("deliveryPlace", S.f_deliveryPlace, options<DeliveryPlace>())
        f.Choice("deliveryMode", S.f_deliveryMode, options<DeliveryMode>())
        f.Choice("babyCount", S.f_babyCount, (1..4).map { "$it" to "$it" })
        f.Number("pncHbGramsPerDl", S.f_pncHbGramsPerDl)
        f.Input("motherComplicationsNotes", S.f_motherComplicationsNotes)
        for (i in 1..count) {
            HorizontalDivider()
            Text("#$i")
            f.Input("label$i", S.f_label)
            f.Choice("sex$i", S.f_sex, options<Sex>())
            f.Number("birthWeightKg$i", S.f_birthWeightKg)
            f.Choice("outcomeType$i", S.f_outcomeType, options<OutcomeType>().filter { it.first != "MIXED" })
            f.Check("sncuAdmission$i", S.f_sncuAdmission)
            f.Input("notes$i", S.f_notes)
        }
        SaveButton(invalid, failed) {
            f.bad = false
            val date = f.date("deliveryDate")
            val babies = (1..count).map { i ->
                NewbornEntity(
                    babyIndex = i, label = f.optional("label$i") ?: "Baby $i",
                    sex = f.pick("sex$i", Sex.UNDETERMINED), birthWeightKg = f.num("birthWeightKg$i"),
                    outcomeType = f.pick("outcomeType$i", OutcomeType.LIVE_BIRTH),
                    sncuAdmission = f.flag("sncuAdmission$i"), notes = f.text("notes$i"))
            }
            val hb = f.num("pncHbGramsPerDl")
            // Place, mode and each outcome must be chosen, because they decide the visit schedule.
            invalid = f.bad || date == null || date.isAfter(LocalDate.now()) || date.isBefore(woman.lmpDate) ||
                f.text("deliveryPlace").isEmpty() || f.text("deliveryMode").isEmpty() ||
                (1..count).any { f.text("outcomeType$it").isEmpty() }
            if (!invalid && date != null) model.recordDelivery(
                DeliveryOutcomeEntity(
                    pwId = woman.id, deliveryDate = date,
                    deliveryPlace = f.pick("deliveryPlace", DeliveryPlace.HOME),
                    deliveryMode = f.pick("deliveryMode", DeliveryMode.NORMAL),
                    outcomeType = babies.map { it.outcomeType }.distinct().singleOrNull() ?: OutcomeType.MIXED,
                    babyCount = count, pncHbGramsPerDl = hb,
                    motherComplicationsNotes = f.text("motherComplicationsNotes")),
                babies, onDone)
        }
    }
}

@Composable
fun PncForm(model: PwDetailViewModel, old: PncVisitEntity, modifier: Modifier, onDone: () -> Unit) {
    val f = rememberForm { mapOf("actualVisitDate" to LocalDate.now().show()) + fieldsOf(old) }
    var invalid by remember { mutableStateOf(false) }
    fun save(status: FollowUpStatus) {
        f.bad = false
        val row = old.copy(
            status = status, actualVisitDate = f.date("actualVisitDate"),
            bpSystolic = f.int("bpSystolic"), bpDiastolic = f.int("bpDiastolic"), pulseBpm = f.int("pulseBpm"),
            temperatureC = f.num("temperatureC"), lochiaNormal = f.maybe("lochiaNormal"),
            breastfeedingOk = f.maybe("breastfeedingOk"), csectionWoundOk = f.maybe("csectionWoundOk"),
            ifaCalciumContinued = f.maybe("ifaCalciumContinued"),
            familyPlanningCounselled = f.flag("familyPlanningCounselled"),
            dangerSigns = f.text("dangerSigns"), referralNotes = f.text("referralNotes"))
        invalid = f.bad
        if (!invalid) { model.updatePnc(row); onDone() }
    }
    FormColumn(modifier) {
        f.Date("actualVisitDate", S.f_actualVisitDate)
        f.Number("bpSystolic", S.f_bpSystolic)
        f.Number("bpDiastolic", S.f_bpDiastolic)
        f.Number("pulseBpm", S.f_pulseBpm)
        f.Number("temperatureC", S.f_temperatureC)
        f.Choice("lochiaNormal", S.f_lochiaNormal, yesNo)
        f.Choice("breastfeedingOk", S.f_breastfeedingOk, yesNo)
        f.Choice("csectionWoundOk", S.f_csectionWoundOk, yesNo)
        f.Choice("ifaCalciumContinued", S.f_ifaCalciumContinued, yesNo)
        f.Check("familyPlanningCounselled", S.f_familyPlanningCounselled)
        f.Input("dangerSigns", S.f_dangerSignsNotes)
        f.Input("referralNotes", S.f_referralNotes)
        SaveButton(invalid, false, S.f_mark_done) { save(FollowUpStatus.DONE) }
        TextButton({ save(FollowUpStatus.SKIPPED) }) { Text(stringResource(S.f_mark_skip)) }
    }
}

@Composable
fun HbncForm(model: PwDetailViewModel, old: HbncVisitEntity, modifier: Modifier, onDone: () -> Unit) {
    val f = rememberForm { mapOf("actualVisitDate" to LocalDate.now().show()) + fieldsOf(old) }
    var invalid by remember { mutableStateOf(false) }
    fun save(status: FollowUpStatus) {
        f.bad = false
        val row = old.copy(
            status = status, actualVisitDate = f.date("actualVisitDate"),
            babyWeightKg = f.num("babyWeightKg"), temperatureC = f.num("temperatureC"),
            cordStatus = f.text("cordStatus"), feedingStatus = f.text("feedingStatus"),
            lethargy = f.flag("lethargy"), poorSucking = f.flag("poorSucking"),
            fastBreathing = f.flag("fastBreathing"), jaundice = f.flag("jaundice"),
            feverOrHypothermia = f.flag("feverOrHypothermia"),
            skinPustulesOrSepsis = f.flag("skinPustulesOrSepsis"), referralNotes = f.text("referralNotes"))
        invalid = f.bad
        if (!invalid) { model.updateHbnc(row); onDone() }
    }
    FormColumn(modifier) {
        f.Date("actualVisitDate", S.f_actualVisitDate)
        f.Number("babyWeightKg", S.f_babyWeightKg)
        f.Number("temperatureC", S.f_temperatureC)
        f.Input("cordStatus", S.f_cordStatus)
        f.Input("feedingStatus", S.f_feedingStatus)
        f.Check("lethargy", S.f_lethargy)
        f.Check("poorSucking", S.f_poorSucking)
        f.Check("fastBreathing", S.f_fastBreathing)
        f.Check("jaundice", S.f_jaundice)
        f.Check("feverOrHypothermia", S.f_feverOrHypothermia)
        f.Check("skinPustulesOrSepsis", S.f_skinPustulesOrSepsis)
        f.Input("referralNotes", S.f_referralNotes)
        SaveButton(invalid, false, S.f_mark_done) { save(FollowUpStatus.DONE) }
        TextButton({ save(FollowUpStatus.SKIPPED) }) { Text(stringResource(S.f_mark_skip)) }
    }
}
