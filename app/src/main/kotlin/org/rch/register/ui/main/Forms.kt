package org.rch.register.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rch.register.R.string as S
import org.rch.register.data.db.*
import org.rch.register.di.AppContainer
import org.rch.register.data.repository.PhotoSlot
import org.rch.register.domain.*
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.viewmodel.PwDetailViewModel
import org.rch.register.ui.viewmodel.PwFormViewModel
import org.rch.register.ui.viewmodel.ViewModels
import java.time.LocalDate
import java.time.Period
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.UUID

@Composable
private fun SaveButton(invalid: Boolean, failed: Boolean, label: Int = S.action_save, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (invalid) PinkText(stringResource(S.f_check_fields), style = PinkType.footnote, color = Pink.colors.highRisk.ink)
        if (failed) PinkText(stringResource(S.f_save_failed), style = PinkType.footnote, color = Pink.colors.highRisk.ink)
        CupertinoButton(stringResource(label), onClick, Modifier.fillMaxWidth(), ButtonKind.PRIMARY)
    }
}

@Composable
fun WomanForm(container: AppContainer, old: PregnantWomanEntity?, modifier: Modifier, onDone: () -> Unit) {
    val model: PwFormViewModel = viewModel(factory = ViewModels.form(container))
    val areas by model.areas.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    val f = rememberForm {
        old?.let(::fieldsOf) ?: mapOf("registrationDate" to today.show(), "gravida" to "1")
    }
    var aadhaar by remember { mutableStateOf("") } // never written to saved state
    var invalid by remember { mutableStateOf(false) }
    val originalPhotos = remember(old?.id) {
        setOfNotNull(old?.profilePhotoPath, old?.aadhaarFrontPhotoPath, old?.aadhaarBackPhotoPath)
    }
    val replacedOriginalPhotos = remember(old?.id) { mutableStateListOf<String>() }

    fun slotKey(slot: PhotoSlot) = when (slot) {
        PhotoSlot.PROFILE -> "profilePhotoPath"
        PhotoSlot.AADHAAR_FRONT -> "aadhaarFrontPhotoPath"
        PhotoSlot.AADHAAR_BACK -> "aadhaarBackPhotoPath"
    }

    fun updateDraftPhoto(slot: PhotoSlot, newName: String?) {
        val key = slotKey(slot)
        val prev = f.optional(key)
        if (newName == null) f.values.remove(key) else f.values[key] = newName
        if (prev != null && prev != newName) {
            if (prev in originalPhotos) {
                if (prev !in replacedOriginalPhotos) replacedOriginalPhotos.add(prev)
            } else {
                model.deleteUnusedPhoto(prev)
            }
        }
    }

    val previewDob = f.peekDate("dateOfBirth")
    val calculatedAge = remember(previewDob, today) {
        previewDob?.let { Period.between(it, today).years.coerceAtLeast(0) }
    }
    LaunchedEffect(calculatedAge) {
        if (calculatedAge != null) {
            f.values["ageYears"] = calculatedAge.toString()
        }
    }
    val dobAgeHelper = calculatedAge?.let { stringResource(S.cal_dob_age_preview, it) }

    val previewLmp = f.peekDate("lmpDate")
    val previewEddOverride = f.peekDate("eddOverrideDate")
    val lmpHelper = remember(previewLmp, previewEddOverride, today) {
        val anchor = previewLmp ?: previewEddOverride?.let(container.rules::lmpFromEdd)
        if (anchor == null) null else {
            val edd = container.rules.effectiveEdd(anchor, previewEddOverride)
            val effLmp = container.rules.effectiveLmp(anchor, previewEddOverride)
            val days = ChronoUnit.DAYS.between(effLmp, today).coerceAtLeast(0).toInt()
            Triple(edd.displayDate(), days / 7, days % 7)
        }
    }?.let { (eddStr, w, d) -> stringResource(S.cal_lmp_preview, eddStr, w, d) }

    FormColumn(modifier) {
        DraftPhotosSection(
            container = container,
            profilePhotoPath = f.optional("profilePhotoPath"),
            aadhaarFrontPath = f.optional("aadhaarFrontPhotoPath"),
            aadhaarBackPath = f.optional("aadhaarBackPhotoPath"),
            consentRecorded = f.flag("aadhaarConsentRecorded"),
            busy = busy,
            onConsentChange = { f.values["aadhaarConsentRecorded"] = it.toString() },
            onCapture = { slot, file -> model.importCapture(file) { name -> updateDraftPhoto(slot, name) } },
            onPick = { slot, uri -> model.importPicked(uri) { name -> updateDraftPhoto(slot, name) } },
            onDelete = { slot -> updateDraftPhoto(slot, null) },
        )

        InsetGroupedSection(header = stringResource(S.sec_identity)) {
            row { f.Choice("areaId", S.f_areaId, areas.map { it.id.toString() to displayName(it.name) }, optional = false) }
            row { f.Input("name", S.f_name) }
            row { f.Input("husbandOrGuardianName", S.f_husbandOrGuardianName) }
            row {
                f.Date(
                    k = "dateOfBirth",
                    label = S.f_dateOfBirth,
                    optional = true,
                    minDate = today.minusYears(65),
                    maxDate = today.minusYears(10),
                    defaultMonth = YearMonth.from(today.minusYears(22)),
                    startInMonthYearPicker = true,
                    helperText = dobAgeHelper,
                )
            }
            if (previewDob == null) {
                row { f.Number("ageYears", S.f_ageYears) }
            }
            row { f.Input("caste", S.f_caste) }
            row { f.Input("mobileNumber", S.f_mobileNumber, KeyboardType.Phone) }
            row { f.Input("rchMcpId", S.f_rchMcpId) }
            row {
                Column {
                    CupertinoTextField(
                        value = aadhaar,
                        onValueChange = { v -> aadhaar = v.filter(Char::isDigit) },
                        label = stringResource(S.f_aadhaar),
                        inline = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    if (aadhaar.isNotEmpty() && aadhaar.length != 12) {
                        PinkText(
                            stringResource(S.aadhaar_length_warning),
                            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                            PinkType.footnote,
                            Pink.colors.ancMissed.ink,
                        )
                    }
                }
            }
            if (old?.aadhaarEncrypted != null) {
                row { f.Check("removeAadhaar", S.f_remove_aadhaar) }
            }
        }

        InsetGroupedSection(header = stringResource(S.sec_pregnancy)) {
            row { f.Date("registrationDate", S.f_registrationDate, optional = false, maxDate = today) }
            row {
                f.Date(
                    k = "lmpDate",
                    label = S.f_lmpDate,
                    optional = previewEddOverride != null,
                    maxDate = today,
                    helperText = lmpHelper,
                )
            }
            row { f.Date("eddOverrideDate", S.f_eddOverrideDate, optional = true, maxDate = today.plusDays(320)) }
            row { f.Input("eddOverrideReason", S.f_eddOverrideReason) }
            row { f.Number("heightCm", S.f_heightCm) }
            row { f.Number("bookingWeightKg", S.f_bookingWeightKg) }
        }

        InsetGroupedSection(header = stringResource(S.sec_obstetric)) {
            row { f.Number("gravida", S.f_gravida) }
            row { f.Number("para", S.f_para) }
            row { f.Number("livingChildren", S.f_livingChildren) }
            row { f.Number("abortions", S.f_abortions) }
            row { f.Date("lastDeliveryDate", S.f_lastDeliveryDate, optional = true, minDate = today.minusYears(40), maxDate = today) }
            row { f.Check("priorTwoTdWithinThreeYears", S.f_priorTwoTdWithinThreeYears) }
            row { f.Choice("previousDeliveryMode", S.f_previousDeliveryMode, options<PreviousDelivery>()) }
            row { f.Check("previousStillbirth", S.f_previousStillbirth) }
            row { f.Check("previousPreEclampsia", S.f_previousPreEclampsia) }
            row { f.Input("previousComplicationsNotes", S.f_previousComplicationsNotes) }
        }

        InsetGroupedSection(header = stringResource(S.sec_labs)) {
            row { f.Choice("bloodGroup", S.f_bloodGroup, listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-").map { it to it }) }
            row { f.Choice("hbsAgStatus", S.f_hbsAgStatus, options<TestResult>()) }
            row { f.Choice("malariaStatus", S.f_malariaStatus, options<TestResult>()) }
            row { f.Choice("hivStatus", S.f_hivStatus, options<TestResult>()) }
            row { f.Choice("syphilisVdrlStatus", S.f_syphilisVdrlStatus, options<TestResult>()) }
            row { f.Input("tshNotes", S.f_tshNotes) }
            row { f.Check("diabetes", S.f_diabetes) }
            row { f.Check("hypertension", S.f_hypertension) }
            row { f.Check("tuberculosis", S.f_tuberculosis) }
            row { f.Check("thyroid", S.f_thyroid) }
            row { f.Check("cardiac", S.f_cardiac) }
            row { f.Check("multiplePregnancy", S.f_multiplePregnancy) }
            row { f.Input("medicalHistoryNotes", S.f_medicalHistoryNotes) }
        }

        InsetGroupedSection(header = stringResource(S.sec_risk_pmsma)) {
            row { f.Check("manualHighRiskOverride", S.f_manualHighRiskOverride) }
            row { f.Input("manualHighRiskNotes", S.f_manualHighRiskNotes) }
            row { f.Check("pmsmaCompleted", S.f_pmsmaCompleted) }
            row { f.Date("pmsmaDate", S.f_pmsmaDate, optional = true, maxDate = today) }
        }

        SaveButton(invalid, failed) {
            f.bad = false
            val now = LocalDate.now()
            val edd = f.date("eddOverrideDate")
            val lmp = f.date("lmpDate") ?: edd?.let(container.rules::lmpFromEdd)
            val registered = f.date("registrationDate")
            val dob = f.date("dateOfBirth")
            val age = dob?.let { Period.between(it, now).years.coerceAtLeast(0) } ?: f.int("ageYears")
            val area = f.text("areaId").toLongOrNull()
            val base = old ?: PregnantWomanEntity(
                recordUuid = UUID.randomUUID().toString(), areaId = 0, name = "", husbandOrGuardianName = "",
                ageYears = 0, registrationDate = now, lmpDate = now, updatedAt = 0,
            )
            val row = base.copy(
                areaId = area ?: 0, name = f.text("name"), husbandOrGuardianName = f.text("husbandOrGuardianName"),
                ageYears = age ?: 0, dateOfBirth = dob, caste = f.text("caste"), mobileNumber = f.text("mobileNumber"),
                rchMcpId = f.optional("rchMcpId"),
                profilePhotoPath = f.optional("profilePhotoPath"),
                aadhaarFrontPhotoPath = f.optional("aadhaarFrontPhotoPath"),
                aadhaarBackPhotoPath = f.optional("aadhaarBackPhotoPath"),
                aadhaarConsentRecorded = f.flag("aadhaarConsentRecorded"),
                aadhaarPhotoCapturedAt = if (f.optional("aadhaarFrontPhotoPath") != null || f.optional("aadhaarBackPhotoPath") != null) {
                    if (f.optional("aadhaarFrontPhotoPath") != old?.aadhaarFrontPhotoPath ||
                        f.optional("aadhaarBackPhotoPath") != old?.aadhaarBackPhotoPath
                    ) System.currentTimeMillis() else (old?.aadhaarPhotoCapturedAt ?: System.currentTimeMillis())
                } else null,
                registrationDate = registered ?: now, lmpDate = lmp ?: now,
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
                lmp == null || lmp.isAfter(now) || registered == null || registered.isAfter(now)
            val secret = if (f.flag("removeAadhaar")) "" else aadhaar.ifEmpty { null }
            if (!invalid) model.save(row, secret, replacedOriginalPhotos.toList(), onDone)
        }
    }
}

@Composable
fun AncForm(
    container: AppContainer,
    model: PwDetailViewModel,
    woman: PregnantWomanEntity,
    old: AncVisitEntity?,
    failed: Boolean,
    modifier: Modifier,
    onDone: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val f = rememberForm { old?.let(::fieldsOf) ?: mapOf("visitDate" to today.show()) }
    var invalid by remember { mutableStateOf(false) }

    FormColumn(modifier) {
        AncProfilePhotoCard(container, model, woman)

        InsetGroupedSection(header = stringResource(S.sec_vitals)) {
            row { f.Date("visitDate", S.f_visitDate, optional = false, maxDate = today) }
            row { f.Number("weightKg", S.f_weightKg) }
            row { f.Number("bpSystolic", S.f_bpSystolic) }
            row { f.Number("bpDiastolic", S.f_bpDiastolic) }
            row { f.Number("pulseBpm", S.f_pulseBpm) }
            row { f.Number("hbGramsPerDl", S.f_hbGramsPerDl) }
            row { f.Choice("bloodSugarTestType", S.f_bloodSugarTestType, options<SugarTest>()) }
            row { f.Number("bloodSugarMgDl", S.f_bloodSugarMgDl) }
            row { f.Choice("urineAlbumin", S.f_urineAlbumin, options<UrineLevel>()) }
            row { f.Choice("urineSugar", S.f_urineSugar, options<UrineLevel>()) }
        }

        InsetGroupedSection(header = stringResource(S.sec_exam)) {
            row { f.Check("pallorPresent", S.f_pallorPresent) }
            row { f.Check("jaundicePresent", S.f_jaundicePresent) }
            row { f.Check("pedalEdemaPresent", S.f_pedalEdemaPresent) }
            row { f.Number("fundalHeightCm", S.f_fundalHeightCm) }
            row { f.Number("abdominalGirthCm", S.f_abdominalGirthCm) }
            row { f.Choice("fhsPresent", S.f_fhsPresent, yesNo) }
            row { f.Number("fhsRateBpm", S.f_fhsRateBpm) }
            row { f.Input("fetalPresentation", S.f_fetalPresentation) }
            row { f.Choice("fetalMovementsNormal", S.f_fetalMovementsNormal, yesNo) }
        }

        InsetGroupedSection(header = stringResource(S.sec_interventions)) {
            row { f.Choice("tdDoseGiven", S.f_tdDoseGiven, options<TdDose>()) }
            row { f.Number("ifaTabletsDispensed", S.f_ifaTabletsDispensed) }
            row { f.Number("calciumTabletsDispensed", S.f_calciumTabletsDispensed) }
            row { f.Check("albendazole400mgGiven", S.f_albendazole400mgGiven) }
            row { f.Check("counselledBirthPreparedness", S.f_counselledBirthPreparedness) }
        }

        InsetGroupedSection(header = stringResource(S.sec_usg)) {
            row { f.Check("usgDone", S.f_usgDone) }
            row { f.Date("usgDate", S.f_usgDate, optional = true, maxDate = today) }
            row { f.Choice("usgType", S.f_usgType, options<UsgType>()) }
            row { f.Input("usgSummary", S.f_usgSummary) }
        }

        InsetGroupedSection(header = stringResource(S.sec_followup)) {
            row { f.Input("dangerSignsNotes", S.f_dangerSignsNotes) }
            row { f.Input("referredToFacility", S.f_referredToFacility) }
            row { f.Date("nextVisitDueDate", S.f_nextVisitDueDate, optional = true, maxDate = today.plusDays(320)) }
            row { f.Input("remarks", S.f_remarks) }
        }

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
    val today = remember { LocalDate.now() }
    val f = rememberForm { mapOf("deliveryDate" to today.show(), "babyCount" to "1") }
    var invalid by remember { mutableStateOf(false) }
    val count = f.text("babyCount").toIntOrNull() ?: 1

    FormColumn(modifier) {
        InsetGroupedSection(header = stringResource(S.sec_delivery)) {
            row { f.Date("deliveryDate", S.f_deliveryDate, optional = false, minDate = woman.lmpDate, maxDate = today) }
            row { f.Choice("deliveryPlace", S.f_deliveryPlace, options<DeliveryPlace>(), optional = false) }
            row { f.Choice("deliveryMode", S.f_deliveryMode, options<DeliveryMode>(), optional = false) }
            row { f.Choice("babyCount", S.f_babyCount, (1..4).map { "$it" to "$it" }, optional = false) }
            row { f.Number("pncHbGramsPerDl", S.f_pncHbGramsPerDl) }
            row { f.Input("motherComplicationsNotes", S.f_motherComplicationsNotes) }
        }

        for (i in 1..count) {
            InsetGroupedSection(header = stringResource(S.sec_baby_n, i)) {
                row { f.Input("label$i", S.f_label) }
                row { f.Choice("sex$i", S.f_sex, options<Sex>()) }
                row { f.Number("birthWeightKg$i", S.f_birthWeightKg) }
                row {
                    f.Choice(
                        "outcomeType$i", S.f_outcomeType,
                        options<OutcomeType>().filter { it.first != "MIXED" }, optional = false,
                    )
                }
                row { f.Check("sncuAdmission$i", S.f_sncuAdmission) }
                row { f.Input("notes$i", S.f_notes) }
            }
        }

        SaveButton(invalid, failed) {
            f.bad = false
            val date = f.date("deliveryDate")
            val babies = (1..count).map { i ->
                NewbornEntity(
                    babyIndex = i, label = f.optional("label$i") ?: "Baby $i",
                    sex = f.pick("sex$i", Sex.UNDETERMINED), birthWeightKg = f.num("birthWeightKg$i"),
                    outcomeType = f.pick("outcomeType$i", OutcomeType.LIVE_BIRTH),
                    sncuAdmission = f.flag("sncuAdmission$i"), notes = f.text("notes$i"),
                )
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
                    motherComplicationsNotes = f.text("motherComplicationsNotes"),
                ),
                babies, onDone,
            )
        }
    }
}

@Composable
fun PncForm(model: PwDetailViewModel, old: PncVisitEntity, modifier: Modifier, onDone: () -> Unit) {
    val today = remember { LocalDate.now() }
    val f = rememberForm { mapOf("actualVisitDate" to today.show()) + fieldsOf(old) }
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
            dangerSigns = f.text("dangerSigns"), referralNotes = f.text("referralNotes"),
        )
        invalid = f.bad
        if (!invalid) { model.updatePnc(row); onDone() }
    }

    FormColumn(modifier) {
        InsetGroupedSection(header = stringResource(S.sec_pnc_check)) {
            row { f.Date("actualVisitDate", S.f_actualVisitDate, optional = false, maxDate = today) }
            row { f.Number("bpSystolic", S.f_bpSystolic) }
            row { f.Number("bpDiastolic", S.f_bpDiastolic) }
            row { f.Number("pulseBpm", S.f_pulseBpm) }
            row { f.Number("temperatureC", S.f_temperatureC) }
            row { f.Choice("lochiaNormal", S.f_lochiaNormal, yesNo) }
            row { f.Choice("breastfeedingOk", S.f_breastfeedingOk, yesNo) }
            row { f.Choice("csectionWoundOk", S.f_csectionWoundOk, yesNo) }
            row { f.Choice("ifaCalciumContinued", S.f_ifaCalciumContinued, yesNo) }
            row { f.Check("familyPlanningCounselled", S.f_familyPlanningCounselled) }
            row { f.Input("dangerSigns", S.f_dangerSignsNotes) }
            row { f.Input("referralNotes", S.f_referralNotes) }
        }
        SaveButton(invalid, false, S.f_mark_done) { save(FollowUpStatus.DONE) }
        CupertinoButton(stringResource(S.f_mark_skip), { save(FollowUpStatus.SKIPPED) }, Modifier.fillMaxWidth(), ButtonKind.SOFT)
    }
}

@Composable
fun HbncForm(model: PwDetailViewModel, old: HbncVisitEntity, modifier: Modifier, onDone: () -> Unit) {
    val today = remember { LocalDate.now() }
    val f = rememberForm { mapOf("actualVisitDate" to today.show()) + fieldsOf(old) }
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
            skinPustulesOrSepsis = f.flag("skinPustulesOrSepsis"), referralNotes = f.text("referralNotes"),
        )
        invalid = f.bad
        if (!invalid) { model.updateHbnc(row); onDone() }
    }

    FormColumn(modifier) {
        InsetGroupedSection(header = stringResource(S.sec_hbnc_check)) {
            row { f.Date("actualVisitDate", S.f_actualVisitDate, optional = false, maxDate = today) }
            row { f.Number("babyWeightKg", S.f_babyWeightKg) }
            row { f.Number("temperatureC", S.f_temperatureC) }
            row { f.Input("cordStatus", S.f_cordStatus) }
            row { f.Input("feedingStatus", S.f_feedingStatus) }
            row { f.Input("referralNotes", S.f_referralNotes) }
        }
        InsetGroupedSection(header = stringResource(S.sec_danger_signs)) {
            row { f.Check("lethargy", S.f_lethargy) }
            row { f.Check("poorSucking", S.f_poorSucking) }
            row { f.Check("fastBreathing", S.f_fastBreathing) }
            row { f.Check("jaundice", S.f_jaundice) }
            row { f.Check("feverOrHypothermia", S.f_feverOrHypothermia) }
            row { f.Check("skinPustulesOrSepsis", S.f_skinPustulesOrSepsis) }
        }
        SaveButton(invalid, false, S.f_mark_done) { save(FollowUpStatus.DONE) }
        CupertinoButton(stringResource(S.f_mark_skip), { save(FollowUpStatus.SKIPPED) }, Modifier.fillMaxWidth(), ButtonKind.SOFT)
    }
}
