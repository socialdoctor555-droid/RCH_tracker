package org.rch.register.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.rch.register.R
import org.rch.register.R.string as S
import org.rch.register.data.db.*
import org.rch.register.data.repository.PhotoSlot
import org.rch.register.di.AppContainer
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

private val ErrorBannerShape = RoundedCornerShape(14.dp)
private val FormSemiBoldFootnote = PinkType.footnote.copy(fontWeight = FontWeight.SemiBold)
private val NumberKeyboard = KeyboardOptions(keyboardType = KeyboardType.Number)

private val PreviousDeliveryOptions = options<PreviousDelivery>()
private val TestResultOptions = options<TestResult>()
private val BloodGroupOptions = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-").map { it to it }
private val SugarTestOptions = options<SugarTest>()
private val UrineLevelOptions = options<UrineLevel>()
private val UsgTypeOptions = options<UsgType>()
private val DeliveryPlaceOptions = options<DeliveryPlace>()
private val DeliveryModeOptions = options<DeliveryMode>()
private val BabyCountOptions = (1..4).map { "$it" to "$it" }
private val SexOptions = options<Sex>()
private val BabyOutcomeOptions = options<OutcomeType>().filter { it.first != "MIXED" }

private val ObstetricKeys = setOf(
    "gravida", "para", "livingChildren", "abortions", "lastDeliveryDate",
    "priorTwoTdWithinThreeYears", "previousDeliveryMode", "previousStillbirth",
    "previousPreEclampsia", "previousComplicationsNotes",
)
private val LabsKeys = setOf(
    "bloodGroup", "hbsAgStatus", "malariaStatus", "hivStatus", "syphilisVdrlStatus",
    "tshNotes", "diabetes", "hypertension", "tuberculosis", "thyroid", "cardiac",
    "multiplePregnancy", "medicalHistoryNotes",
)
private val RiskPmsmaKeys = setOf(
    "manualHighRiskOverride", "manualHighRiskNotes", "pmsmaCompleted", "pmsmaDate",
)
private val WomanDateKeys = setOf(
    "dateOfBirth", "registrationDate", "lmpDate", "eddOverrideDate", "lastDeliveryDate", "pmsmaDate",
)
private val AncDateKeys = setOf("visitDate", "tdDate", "usgDate", "nextVisitDueDate")

@Composable
private fun FormTopBar(
    title: String,
    onBack: () -> Unit,
    saveLabel: Int = S.action_save,
    onSave: () -> Unit,
) {
    val colors = Pink.colors
    CupertinoTopBar(
        title = title,
        collapsed = true,
        leading = { CircleIconButton(R.drawable.ic_back, stringResource(R.string.back), onBack) },
        trailing = {
            Row(
                Modifier.height(38.dp)
                    .pressScaleClickable(shape = CircleShape, onClick = onSave)
                    .background(colors.accent)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                PinkIcon(R.drawable.ic_check, null, tint = colors.onAccent, size = 16.dp)
                PinkText(
                    stringResource(saveLabel),
                    style = FormSemiBoldFootnote,
                    color = colors.onAccent,
                    maxLines = 1,
                )
            }
        },
    )
}

@Composable
private fun FormErrorBanner(
    invalidFields: List<String>,
    failed: Boolean,
) {
    if (invalidFields.isEmpty() && !failed) return
    val errTone = Pink.colors.fieldError
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (invalidFields.isNotEmpty()) {
            Box(
                Modifier.fillMaxWidth()
                    .clip(ErrorBannerShape)
                    .background(errTone.fill)
                    .border(1.dp, errTone.ink, ErrorBannerShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                PinkText(
                    stringResource(S.f_check_fields, invalidFields.joinToString(", ")),
                    style = FormSemiBoldFootnote,
                    color = errTone.ink,
                )
            }
        }
        if (failed) {
            Box(
                Modifier.fillMaxWidth()
                    .clip(ErrorBannerShape)
                    .background(errTone.fill)
                    .border(1.dp, errTone.ink, ErrorBannerShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                PinkText(
                    stringResource(S.f_save_failed),
                    style = FormSemiBoldFootnote,
                    color = errTone.ink,
                )
            }
        }
    }
}

@Composable
fun WomanForm(container: AppContainer, old: PregnantWomanEntity?, modifier: Modifier, onBack: () -> Unit, onDone: () -> Unit) {
    val model: PwFormViewModel = viewModel(factory = ViewModels.form(container))
    val areas by model.areas.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val f = rememberForm {
        old?.let(::fieldsOf) ?: mapOf("registrationDate" to today.show(), "gravida" to "1")
    }
    var aadhaar by remember { mutableStateOf("") } // never written to saved state
    val originalPhotos = remember(old?.id) {
        setOfNotNull(old?.profilePhotoPath, old?.aadhaarFrontPhotoPath, old?.aadhaarBackPhotoPath)
    }
    val replacedOriginalPhotos = remember(old?.id) { mutableStateListOf<String>() }
    var obstetricExpanded by rememberSaveable(old?.id) { mutableStateOf(false) }
    var labsExpanded by rememberSaveable(old?.id) { mutableStateOf(false) }
    var riskPmsmaExpanded by rememberSaveable(old?.id) { mutableStateOf(false) }
    val areaOptions = remember(areas) { areas.map { it.id.toString() to displayName(it.name) } }

    val errRequired = stringResource(S.f_err_required)
    val errBadNum = stringResource(S.f_err_invalid_number)
    val errBadDate = stringResource(S.f_err_invalid_date)
    val errFuture = stringResource(S.f_err_future_date)
    val errAgeRange = stringResource(S.f_err_age_range)
    val errNoDigitsName = stringResource(R.string.v5_err_no_digits_name)
    val errMobile10 = stringResource(R.string.v5_err_mobile_10)
    val errAbha14 = stringResource(R.string.v5_err_abha_14)
    val errAadhaar12 = stringResource(R.string.v5_err_aadhaar_12)
    val errHeightRange = stringResource(R.string.v5_err_height_range)
    val errWeightRange = stringResource(R.string.v5_err_weight_range)
    var aadhaarError by remember { mutableStateOf<String?>(null) }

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

    val previewDob by remember(f) { derivedStateOf { f.peekDate("dateOfBirth") } }
    val calculatedAge = remember(previewDob, today) {
        previewDob?.let { Period.between(it, today).years.coerceAtLeast(0) }
    }
    LaunchedEffect(calculatedAge) {
        if (calculatedAge != null) {
            f.values["ageYears"] = calculatedAge.toString()
            f.clearError("ageYears")
            f.clearError("dateOfBirth")
        }
    }
    val dobAgeHelper = calculatedAge?.let { stringResource(S.cal_dob_age_preview, it) }

    val previewLmp by remember(f) { derivedStateOf { f.peekDate("lmpDate") } }
    val previewEddOverride by remember(f) { derivedStateOf { f.peekDate("eddOverrideDate") } }
    LaunchedEffect(previewEddOverride) {
        if (previewEddOverride != null) f.clearError("lmpDate")
    }
    val lmpHelper = remember(previewLmp, previewEddOverride, today) {
        val anchor = previewLmp ?: previewEddOverride?.let(container.rules::lmpFromEdd)
        if (anchor == null) null else {
            val edd = container.rules.effectiveEdd(anchor, previewEddOverride)
            val effLmp = container.rules.effectiveLmp(anchor, previewEddOverride)
            val days = ChronoUnit.DAYS.between(effLmp, today).coerceAtLeast(0).toInt()
            Triple(edd.displayDate(), days / 7, days % 7)
        }
    }?.let { (eddStr, w, d) -> stringResource(S.cal_lmp_preview, eddStr, w, d) }

    val errorFields by remember(f) { derivedStateOf { f.errorFieldNames() } }
    val profilePhotoPath by remember(f) { derivedStateOf { f.optional("profilePhotoPath") } }
    val aadhaarFrontPath by remember(f) { derivedStateOf { f.optional("aadhaarFrontPhotoPath") } }
    val aadhaarBackPath by remember(f) { derivedStateOf { f.optional("aadhaarBackPhotoPath") } }
    val consentRecorded by remember(f) { derivedStateOf { f.flag("aadhaarConsentRecorded") } }

    fun submit() {
        f.beginValidation()
        val now = LocalDate.now()
        val edd = f.date("eddOverrideDate")
        val lmpDirect = f.date("lmpDate")
        val lmp = lmpDirect ?: edd?.let(container.rules::lmpFromEdd)
        aadhaarError = null
        val registered = f.date("registrationDate")
        val dob = f.date("dateOfBirth")
        val age = dob?.let { Period.between(it, now).years.coerceAtLeast(0) }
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

        if (area == null) f.markError("areaId", errRequired)
        if (row.name.isEmpty()) f.markError("name", errRequired)
        else if (InputValidators.containsDigits(row.name)) f.markError("name", errNoDigitsName)
        if (InputValidators.containsDigits(row.husbandOrGuardianName)) f.markError("husbandOrGuardianName", errNoDigitsName)
        if (InputValidators.containsDigits(row.caste)) f.markError("caste", errNoDigitsName)
        if (dob == null) {
            f.markError("dateOfBirth", errRequired)
        } else if (age == null || age !in 10..60) {
            f.markError("dateOfBirth", errAgeRange)
        }
        if (!InputValidators.isValidMobileOptional(row.mobileNumber)) {
            f.markError("mobileNumber", errMobile10)
        }
        if (!InputValidators.isValidAbhaOptional(row.rchMcpId.orEmpty())) {
            f.markError("rchMcpId", errAbha14)
        }
        if (!InputValidators.isValidAadhaarOptional(aadhaar)) {
            aadhaarError = errAadhaar12
            f.markError("aadhaarNumber", errAadhaar12)
        }
        if (!InputValidators.isValidHeightCm(row.heightCm)) f.markError("heightCm", errHeightRange)
        if (!InputValidators.isValidAdultWeightKg(row.bookingWeightKg)) f.markError("bookingWeightKg", errWeightRange)
        if (registered == null) f.markError("registrationDate", errRequired)
        else if (registered.isAfter(now)) f.markError("registrationDate", errFuture)
        if (lmp == null) f.markError("lmpDate", errRequired)
        else if (lmp.isAfter(now)) {
            f.markError(if (lmpDirect != null) "lmpDate" else "eddOverrideDate", errFuture)
        }
        f.badKeys.forEach { key ->
            f.markError(key, if (key in WomanDateKeys) errBadDate else errBadNum)
        }

        val secret = if (f.flag("removeAadhaar")) "" else aadhaar.ifEmpty { null }
        if (f.errors.isEmpty() && aadhaarError == null) {
            model.save(row, secret, replacedOriginalPhotos.toList(), onDone)
        } else {
            if (f.errors.keys.any { it in ObstetricKeys }) obstetricExpanded = true
            if (f.errors.keys.any { it in LabsKeys }) labsExpanded = true
            if (f.errors.keys.any { it in RiskPmsmaKeys }) riskPmsmaExpanded = true
            scope.launch { scrollState.animateScrollTo(0) }
        }
    }

    Column(modifier.fillMaxSize()) {
        FormTopBar(
            title = stringResource(if (old == null) S.add_woman else S.f_edit_woman),
            onBack = onBack,
            onSave = ::submit,
        )
        FormColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), scrollState) {
        FormErrorBanner(errorFields, failed)

        DraftPhotosSection(
            container = container,
            profilePhotoPath = profilePhotoPath,
            aadhaarFrontPath = aadhaarFrontPath,
            aadhaarBackPath = aadhaarBackPath,
            consentRecorded = consentRecorded,
            busy = busy,
            onConsentChange = { f.values["aadhaarConsentRecorded"] = it.toString() },
            onCapture = { slot, file -> model.importCapture(file) { name -> updateDraftPhoto(slot, name) } },
            onPick = { slot, uri -> model.importPicked(uri) { name -> updateDraftPhoto(slot, name) } },
            onDelete = { slot -> updateDraftPhoto(slot, null) },
        )

        val legacyDobHint = if (previewDob == null && old != null && old.dateOfBirth == null && old.ageYears > 0) {
            stringResource(R.string.v5_dob_legacy_hint, old.ageYears)
        } else null
        InsetGroupedSection(header = stringResource(S.sec_identity)) {
            row { f.Choice("areaId", S.f_areaId, areaOptions, optional = false) }
            row { f.Input("name", S.f_name) { InputValidators.filterPersonName(it, 60) } }
            row { f.Input("husbandOrGuardianName", S.f_husbandOrGuardianName) { InputValidators.filterPersonName(it, 60) } }
            row {
                f.Date(
                    k = "dateOfBirth",
                    label = S.f_dateOfBirth,
                    optional = false,
                    minDate = today.minusYears(65),
                    maxDate = today.minusYears(10),
                    defaultMonth = YearMonth.from(today.minusYears(old?.ageYears?.toLong()?.coerceIn(14L, 55L) ?: 22L)),
                    startInMonthYearPicker = true,
                    helperText = dobAgeHelper ?: legacyDobHint,
                )
            }
            row {
                GroupedRow(
                    title = stringResource(S.f_ageYears),
                    value = calculatedAge?.let { stringResource(S.age_years_value, it) }
                        ?: stringResource(R.string.v5_age_auto_placeholder),
                    showChevron = false,
                )
            }
            row { f.Input("caste", S.f_caste) { InputValidators.filterPersonName(it, 40) } }
            row {
                f.Input("mobileNumber", S.f_mobileNumber, KeyboardType.Phone, placeholder = "10 digits") {
                    InputValidators.filterDigits(it, InputValidators.MOBILE_DIGITS)
                }
            }
            row {
                f.Input("rchMcpId", S.f_rchMcpId, KeyboardType.Number, placeholder = "14 digits") {
                    InputValidators.filterDigits(it, InputValidators.ABHA_DIGITS)
                }
            }
            row {
                val aadhaarLabel = stringResource(S.f_aadhaar)
                f.labels["aadhaarNumber"] = aadhaarLabel
                CupertinoTextField(
                    value = aadhaar,
                    onValueChange = { v ->
                        aadhaar = InputValidators.filterDigits(v, InputValidators.AADHAAR_DIGITS)
                        aadhaarError = null
                        f.clearError("aadhaarNumber")
                    },
                    label = aadhaarLabel,
                    inline = true,
                    placeholder = "12 digits",
                    error = aadhaarError,
                    keyboardOptions = NumberKeyboard,
                )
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
            row { f.Number("heightCm", S.f_heightCm, placeholder = "e.g. 155") { InputValidators.filterDecimal(it, 3, 1) } }
            row { f.Number("bookingWeightKg", S.f_bookingWeightKg, placeholder = "e.g. 54.5") { InputValidators.filterDecimal(it, 3, 1) } }
        }

        val colors = Pink.colors
        val obstetricFilled by remember(f) {
            derivedStateOf {
                var n = 0
                if (f.text("gravida").let { it.isNotEmpty() && it != "1" }) n++
                if (f.text("para").let { it.isNotEmpty() && it != "0" }) n++
                if (f.text("livingChildren").let { it.isNotEmpty() && it != "0" }) n++
                if (f.text("abortions").let { it.isNotEmpty() && it != "0" }) n++
                if (f.optional("lastDeliveryDate") != null) n++
                if (f.flag("priorTwoTdWithinThreeYears")) n++
                if (f.text("previousDeliveryMode").let { it.isNotEmpty() && it != PreviousDelivery.NONE.name }) n++
                if (f.flag("previousStillbirth")) n++
                if (f.flag("previousPreEclampsia")) n++
                if (f.optional("previousComplicationsNotes") != null) n++
                n
            }
        }
        val obstetricHasError by remember(f) { derivedStateOf { f.errors.keys.any { it in ObstetricKeys } } }

        CollapsibleGroupedSection(
            title = stringResource(S.sec_obstetric),
            expanded = obstetricExpanded,
            onToggle = { obstetricExpanded = !obstetricExpanded },
            badgeText = when {
                obstetricHasError -> stringResource(S.sec_check_fields)
                obstetricFilled > 0 -> stringResource(S.sec_filled_count, obstetricFilled)
                else -> stringResource(S.sec_optional)
            },
            badgeTone = when {
                obstetricHasError -> colors.fieldError
                obstetricFilled > 0 -> Tone(colors.accentDeep, colors.accentSoft)
                else -> Tone(colors.textSecondary, colors.muted)
            },
            hasError = obstetricHasError,
        ) {
            row { f.WheelNumber("gravida", S.f_gravida, 1..InputValidators.MAX_OBSTETRIC_VALUE, defaultValue = 1) }
            row { f.WheelNumber("para", S.f_para, 0..InputValidators.MAX_OBSTETRIC_VALUE, defaultValue = 0) }
            row { f.WheelNumber("livingChildren", S.f_livingChildren, 0..InputValidators.MAX_OBSTETRIC_VALUE, defaultValue = 0) }
            row { f.WheelNumber("abortions", S.f_abortions, 0..InputValidators.MAX_OBSTETRIC_VALUE, defaultValue = 0) }
            row { f.Date("lastDeliveryDate", S.f_lastDeliveryDate, optional = true, minDate = today.minusYears(40), maxDate = today) }
            row { f.Check("priorTwoTdWithinThreeYears", S.f_priorTwoTdWithinThreeYears) }
            row { f.Choice("previousDeliveryMode", S.f_previousDeliveryMode, PreviousDeliveryOptions) }
            row { f.Check("previousStillbirth", S.f_previousStillbirth) }
            row { f.Check("previousPreEclampsia", S.f_previousPreEclampsia) }
            row { f.Input("previousComplicationsNotes", S.f_previousComplicationsNotes) }
        }

        val labsFilled by remember(f) {
            derivedStateOf {
                var n = 0
                if (f.optional("bloodGroup") != null) n++
                if (f.text("hbsAgStatus").let { it.isNotEmpty() && it != TestResult.NOT_DONE.name }) n++
                if (f.text("malariaStatus").let { it.isNotEmpty() && it != TestResult.NOT_DONE.name }) n++
                if (f.text("hivStatus").let { it.isNotEmpty() && it != TestResult.NOT_DONE.name }) n++
                if (f.text("syphilisVdrlStatus").let { it.isNotEmpty() && it != TestResult.NOT_DONE.name }) n++
                if (f.optional("tshNotes") != null) n++
                if (f.flag("diabetes")) n++
                if (f.flag("hypertension")) n++
                if (f.flag("tuberculosis")) n++
                if (f.flag("thyroid")) n++
                if (f.flag("cardiac")) n++
                if (f.flag("multiplePregnancy")) n++
                if (f.optional("medicalHistoryNotes") != null) n++
                n
            }
        }
        val labsHasError by remember(f) { derivedStateOf { f.errors.keys.any { it in LabsKeys } } }

        CollapsibleGroupedSection(
            title = stringResource(S.sec_labs),
            expanded = labsExpanded,
            onToggle = { labsExpanded = !labsExpanded },
            badgeText = when {
                labsHasError -> stringResource(S.sec_check_fields)
                labsFilled > 0 -> stringResource(S.sec_filled_count, labsFilled)
                else -> stringResource(S.sec_optional)
            },
            badgeTone = when {
                labsHasError -> colors.fieldError
                labsFilled > 0 -> Tone(colors.accentDeep, colors.accentSoft)
                else -> Tone(colors.textSecondary, colors.muted)
            },
            hasError = labsHasError,
        ) {
            row { f.Choice("bloodGroup", S.f_bloodGroup, BloodGroupOptions) }
            row { f.Choice("hbsAgStatus", S.f_hbsAgStatus, TestResultOptions) }
            row { f.Choice("malariaStatus", S.f_malariaStatus, TestResultOptions) }
            row { f.Choice("hivStatus", S.f_hivStatus, TestResultOptions) }
            row { f.Choice("syphilisVdrlStatus", S.f_syphilisVdrlStatus, TestResultOptions) }
            row { f.Input("tshNotes", S.f_tshNotes) }
            row { f.Check("diabetes", S.f_diabetes) }
            row { f.Check("hypertension", S.f_hypertension) }
            row { f.Check("tuberculosis", S.f_tuberculosis) }
            row { f.Check("thyroid", S.f_thyroid) }
            row { f.Check("cardiac", S.f_cardiac) }
            row { f.Check("multiplePregnancy", S.f_multiplePregnancy) }
            row { f.Input("medicalHistoryNotes", S.f_medicalHistoryNotes) }
        }

        val riskPmsmaFilled by remember(f) {
            derivedStateOf {
                var n = 0
                if (f.flag("manualHighRiskOverride")) n++
                if (f.optional("manualHighRiskNotes") != null) n++
                if (f.flag("pmsmaCompleted")) n++
                if (f.optional("pmsmaDate") != null) n++
                n
            }
        }
        val riskPmsmaHasError by remember(f) { derivedStateOf { f.errors.keys.any { it in RiskPmsmaKeys } } }

        CollapsibleGroupedSection(
            title = stringResource(S.sec_risk_pmsma),
            expanded = riskPmsmaExpanded,
            onToggle = { riskPmsmaExpanded = !riskPmsmaExpanded },
            badgeText = when {
                riskPmsmaHasError -> stringResource(S.sec_check_fields)
                riskPmsmaFilled > 0 -> stringResource(S.sec_filled_count, riskPmsmaFilled)
                else -> stringResource(S.sec_optional)
            },
            badgeTone = when {
                riskPmsmaHasError -> colors.fieldError
                riskPmsmaFilled > 0 -> Tone(colors.accentDeep, colors.accentSoft)
                else -> Tone(colors.textSecondary, colors.muted)
            },
            hasError = riskPmsmaHasError,
        ) {
            row { f.Check("manualHighRiskOverride", S.f_manualHighRiskOverride) }
            row { f.Input("manualHighRiskNotes", S.f_manualHighRiskNotes) }
            row { f.Check("pmsmaCompleted", S.f_pmsmaCompleted) }
            row { f.Date("pmsmaDate", S.f_pmsmaDate, optional = true, maxDate = today) }
        }
        }
    }
}

@Composable
fun AncForm(
    container: AppContainer,
    model: PwDetailViewModel,
    woman: PregnantWomanEntity,
    visits: List<AncVisitEntity>,
    old: AncVisitEntity?,
    failed: Boolean,
    modifier: Modifier,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val busy by model.busy.collectAsStateWithLifecycle()
    val originalReportPhotos = remember(old?.id) { old?.reportPhotoList().orEmpty().toSet() }
    var reportPhotosEncoded by rememberSaveable(old?.id) { mutableStateOf(old?.reportPhotoPaths.orEmpty()) }
    var removedOriginalEncoded by rememberSaveable(old?.id) { mutableStateOf("") }
    val reportPhotos = remember(reportPhotosEncoded) { VisitPhotoPaths.parse(reportPhotosEncoded) }
    val removedOriginalPhotos = remember(removedOriginalEncoded) { VisitPhotoPaths.parse(removedOriginalEncoded) }

    fun addReportPhotos(newNames: List<String>) {
        reportPhotosEncoded = VisitPhotoPaths.encode(reportPhotos + newNames)
    }

    fun removeReportPhotoAt(index: Int) {
        if (index !in reportPhotos.indices) return
        val mutable = reportPhotos.toMutableList()
        val removed = mutable.removeAt(index)
        reportPhotosEncoded = VisitPhotoPaths.encode(mutable)
        if (removed in originalReportPhotos) {
            removedOriginalEncoded = VisitPhotoPaths.encode(removedOriginalPhotos + removed)
        } else {
            model.deleteUnusedPhotos(listOf(removed))
        }
    }

    fun replaceReportPhotoAt(index: Int, newName: String) {
        if (index !in reportPhotos.indices) {
            addReportPhotos(listOf(newName))
            return
        }
        val mutable = reportPhotos.toMutableList()
        val prev = mutable[index]
        mutable[index] = newName
        reportPhotosEncoded = VisitPhotoPaths.encode(mutable)
        if (prev != newName) {
            if (prev in originalReportPhotos) {
                removedOriginalEncoded = VisitPhotoPaths.encode(removedOriginalPhotos + prev)
            } else {
                model.deleteUnusedPhotos(listOf(prev))
            }
        }
    }

    fun handleBack() {
        model.deleteUnusedPhotos(reportPhotos.filter { it !in originalReportPhotos })
        onBack()
    }
    BackHandler(onBack = ::handleBack)

    val f = rememberForm {
        if (old == null) {
            mapOf("visitDate" to today.show())
        } else {
            val base = fieldsOf(old).toMutableMap()
            if (old.tdDoseGiven == TdDose.NONE) {
                base.remove("tdDoseGiven")
                base.remove("tdDate")
            } else if (old.tdDate == null) {
                base["tdDate"] = old.visitDate.show()
            }
            base
        }
    }

    val otherTdVisits = remember(visits, old?.id) {
        visits.filter { it.id != old?.id && it.tdDoseGiven != TdDose.NONE }
    }
    val otherTdDoses = remember(otherTdVisits) { otherTdVisits.map { it.tdDoseGiven }.toSet() }
    val tdAlreadyComplete = remember(otherTdVisits, otherTdDoses) {
        TdDose.TD_2 in otherTdDoses ||
            TdDose.TD_BOOSTER in otherTdDoses ||
            otherTdVisits.count { it.tdDoseGiven == TdDose.TD_1 || it.tdDoseGiven == TdDose.TD_2 } >= 2
    }
    val showTdFields = !tdAlreadyComplete || (old != null && old.tdDoseGiven != TdDose.NONE)
    val tdOptions = remember(otherTdDoses, old?.tdDoseGiven) {
        TdDose.entries
            .filter { dose -> dose != TdDose.NONE && (dose == old?.tdDoseGiven || dose !in otherTdDoses) }
            .map { it.name to pretty(it) }
    }

    val selectedTdText by remember(f) { derivedStateOf { f.text("tdDoseGiven") } }
    val errorFields by remember(f) { derivedStateOf { f.errorFieldNames() } }
    LaunchedEffect(selectedTdText) {
        if (selectedTdText.isEmpty() || selectedTdText == TdDose.NONE.name) {
            f.values.remove("tdDate")
            f.clearError("tdDate")
        }
    }

    val errRequired = stringResource(S.f_err_required)
    val errBadNum = stringResource(S.f_err_invalid_number)
    val errBadDate = stringResource(S.f_err_invalid_date)
    val errFuture = stringResource(S.f_err_future_date)
    val errWeightRange = stringResource(R.string.v5_err_weight_range)
    val errBpRange = stringResource(R.string.v5_err_bp_range)
    val errPulseRange = stringResource(R.string.v5_err_pulse_range)
    val errHbRange = stringResource(R.string.v5_err_hb_range)
    val errSugarRange = stringResource(R.string.v5_err_sugar_range)
    val errFhRange = stringResource(R.string.v5_err_fh_range)
    val errAgRange = stringResource(R.string.v5_err_ag_range)
    val errFhsRange = stringResource(R.string.v5_err_fhs_range)

    fun submit() {
        f.beginValidation()
        val now = LocalDate.now()
        val date = f.date("visitDate")
        val tdDose = if (showTdFields) f.pick("tdDoseGiven", TdDose.NONE) else (old?.tdDoseGiven ?: TdDose.NONE)
        val tdDateVal = if (showTdFields) f.date("tdDate") else old?.tdDate
        val row = AncVisitEntity(
            id = old?.id ?: 0, pwId = 0, visitNumber = old?.visitNumber ?: 0,
            recordUuid = old?.recordUuid ?: UUID.randomUUID().toString(),
            usgEncryptedPhotoPath = old?.usgEncryptedPhotoPath,
            reportPhotoPaths = VisitPhotoPaths.encode(reportPhotos),
            visitDate = date ?: now, pogWeeksAtVisit = 0,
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
            tdDoseGiven = tdDose,
            tdDate = if (tdDose != TdDose.NONE) tdDateVal else null,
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
        if (date == null) f.markError("visitDate", errRequired)
        else if (date.isAfter(now)) f.markError("visitDate", errFuture)
        if (showTdFields) {
            if (tdDose != TdDose.NONE) {
                if (tdDateVal == null) f.markError("tdDate", errRequired)
                else if (tdDateVal.isAfter(now)) f.markError("tdDate", errFuture)
            } else if (tdDateVal != null) {
                f.markError("tdDoseGiven", errRequired)
            }
        }
        if (!InputValidators.isValidAdultWeightKg(row.weightKg)) f.markError("weightKg", errWeightRange)
        if (!InputValidators.isValidBpSystolic(row.bpSystolic)) f.markError("bpSystolic", errBpRange)
        if (!InputValidators.isValidBpDiastolic(row.bpDiastolic)) f.markError("bpDiastolic", errBpRange)
        if (!InputValidators.isValidPulse(row.pulseBpm)) f.markError("pulseBpm", errPulseRange)
        if (!InputValidators.isValidHb(row.hbGramsPerDl)) f.markError("hbGramsPerDl", errHbRange)
        if (!InputValidators.isValidBloodSugar(row.bloodSugarMgDl)) f.markError("bloodSugarMgDl", errSugarRange)
        if (!InputValidators.isValidFundalHeight(row.fundalHeightCm)) f.markError("fundalHeightCm", errFhRange)
        if (!InputValidators.isValidAbdominalGirth(row.abdominalGirthCm)) f.markError("abdominalGirthCm", errAgRange)
        if (!InputValidators.isValidFhs(row.fhsRateBpm)) f.markError("fhsRateBpm", errFhsRange)
        f.badKeys.forEach { key ->
            f.markError(key, if (key in AncDateKeys) errBadDate else errBadNum)
        }
        if (f.errors.isEmpty()) model.saveVisit(row, removedOriginalPhotos, onDone)
        else scope.launch { scrollState.animateScrollTo(0) }
    }

    Column(modifier.fillMaxSize()) {
        FormTopBar(
            title = stringResource(if (old == null) S.f_add_anc else S.f_edit_anc),
            onBack = ::handleBack,
            onSave = ::submit,
        )
        FormColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), scrollState) {
        FormErrorBanner(errorFields, failed)

        AncProfilePhotoCard(container, model, woman)

        InsetGroupedSection(header = stringResource(S.sec_vitals)) {
            row { f.Date("visitDate", S.f_visitDate, optional = false, maxDate = today) }
            row { f.Number("weightKg", S.f_weightKg) { InputValidators.filterDecimal(it, 3, 1) } }
            row { f.Number("bpSystolic", S.f_bpSystolic, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Number("bpDiastolic", S.f_bpDiastolic, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Number("pulseBpm", S.f_pulseBpm, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Number("hbGramsPerDl", S.f_hbGramsPerDl) { InputValidators.filterDecimal(it, 2, 1) } }
            row { f.Choice("bloodSugarTestType", S.f_bloodSugarTestType, SugarTestOptions) }
            row { f.Number("bloodSugarMgDl", S.f_bloodSugarMgDl, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Choice("urineAlbumin", S.f_urineAlbumin, UrineLevelOptions) }
            row { f.Choice("urineSugar", S.f_urineSugar, UrineLevelOptions) }
        }

        VisitReportPhotosSection(
            container = container,
            photoPaths = reportPhotos,
            busy = busy,
            onCapture = { file -> model.importVisitCapture(file) { name -> addReportPhotos(listOf(name)) } },
            onPickMultiple = { uris -> model.importVisitPickedMultiple(uris) { names -> addReportPhotos(names) } },
            onReplaceCapture = { idx, file -> model.importVisitCapture(file) { name -> replaceReportPhotoAt(idx, name) } },
            onReplacePick = { idx, uri -> model.importVisitPicked(uri) { name -> replaceReportPhotoAt(idx, name) } },
            onDelete = ::removeReportPhotoAt,
        )

        InsetGroupedSection(header = stringResource(S.sec_exam)) {
            row { f.Check("pallorPresent", S.f_pallorPresent) }
            row { f.Check("jaundicePresent", S.f_jaundicePresent) }
            row { f.Check("pedalEdemaPresent", S.f_pedalEdemaPresent) }
            row { f.Number("fundalHeightCm", S.f_fundalHeightCm) { InputValidators.filterDecimal(it, 2, 1) } }
            row { f.Number("abdominalGirthCm", S.f_abdominalGirthCm) { InputValidators.filterDecimal(it, 3, 1) } }
            row { f.Choice("fhsPresent", S.f_fhsPresent, yesNo) }
            row { f.Number("fhsRateBpm", S.f_fhsRateBpm, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Input("fetalPresentation", S.f_fetalPresentation) { InputValidators.filterPersonName(it, 40) } }
            row { f.Choice("fetalMovementsNormal", S.f_fetalMovementsNormal, yesNo) }
        }

        InsetGroupedSection(header = stringResource(S.sec_interventions)) {
            if (showTdFields) {
                row { f.Choice("tdDoseGiven", S.f_tdDoseGiven, tdOptions) }
                row { f.Date("tdDate", S.f_tdDate, optional = true, maxDate = today) }
            }
            row { f.Number("ifaTabletsDispensed", S.f_ifaTabletsDispensed, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Number("calciumTabletsDispensed", S.f_calciumTabletsDispensed, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Check("albendazole400mgGiven", S.f_albendazole400mgGiven) }
            row { f.Check("counselledBirthPreparedness", S.f_counselledBirthPreparedness) }
        }

        InsetGroupedSection(header = stringResource(S.sec_usg)) {
            row { f.Check("usgDone", S.f_usgDone) }
            row { f.Date("usgDate", S.f_usgDate, optional = true, maxDate = today) }
            row { f.Choice("usgType", S.f_usgType, UsgTypeOptions) }
            row { f.Input("usgSummary", S.f_usgSummary) }
        }

        InsetGroupedSection(header = stringResource(S.sec_followup)) {
            row { f.Input("dangerSignsNotes", S.f_dangerSignsNotes) }
            row { f.Input("referredToFacility", S.f_referredToFacility) }
            row { f.Date("nextVisitDueDate", S.f_nextVisitDueDate, optional = true, maxDate = today.plusDays(320)) }
            row { f.Input("remarks", S.f_remarks) }
        }

        }
    }
}

@Composable
fun DeliveryForm(
    model: PwDetailViewModel, woman: PregnantWomanEntity, failed: Boolean, modifier: Modifier, onBack: () -> Unit, onDone: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val f = rememberForm { mapOf("deliveryDate" to today.show(), "babyCount" to "1") }
    val count by remember(f) { derivedStateOf { f.text("babyCount").toIntOrNull() ?: 1 } }
    val errorFields by remember(f) { derivedStateOf { f.errorFieldNames() } }

    val errRequired = stringResource(S.f_err_required)
    val errBadNum = stringResource(S.f_err_invalid_number)
    val errBadDate = stringResource(S.f_err_invalid_date)
    val errFuture = stringResource(S.f_err_future_date)
    val errBeforeLmp = stringResource(S.f_err_before_lmp)
    val errHbRange = stringResource(R.string.v5_err_hb_range)
    val errBabyWtRange = stringResource(R.string.v5_err_baby_weight_range)

    fun submit() {
        f.beginValidation()
        val now = LocalDate.now()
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
        if (date == null) f.markError("deliveryDate", errRequired)
        else if (date.isAfter(now)) f.markError("deliveryDate", errFuture)
        else if (date.isBefore(woman.lmpDate)) f.markError("deliveryDate", errBeforeLmp)
        if (f.text("deliveryPlace").isEmpty()) f.markError("deliveryPlace", errRequired)
        if (f.text("deliveryMode").isEmpty()) f.markError("deliveryMode", errRequired)
        if (!InputValidators.isValidHb(hb)) f.markError("pncHbGramsPerDl", errHbRange)
        for (i in 1..count) {
            if (f.text("outcomeType$i").isEmpty()) f.markError("outcomeType$i", errRequired)
            if (!InputValidators.isValidBabyWeightKg(babies[i - 1].birthWeightKg)) {
                f.markError("birthWeightKg$i", errBabyWtRange)
            }
        }
        f.badKeys.forEach { key ->
            f.markError(key, if (key == "deliveryDate") errBadDate else errBadNum)
        }
        if (f.errors.isEmpty() && date != null) model.recordDelivery(
            DeliveryOutcomeEntity(
                pwId = woman.id, deliveryDate = date,
                deliveryPlace = f.pick("deliveryPlace", DeliveryPlace.HOME),
                deliveryMode = f.pick("deliveryMode", DeliveryMode.NORMAL),
                outcomeType = babies.map { it.outcomeType }.distinct().singleOrNull() ?: OutcomeType.MIXED,
                babyCount = count, pncHbGramsPerDl = hb,
                motherComplicationsNotes = f.text("motherComplicationsNotes"),
            ),
            babies, onDone,
        ) else scope.launch { scrollState.animateScrollTo(0) }
    }

    Column(modifier.fillMaxSize()) {
        FormTopBar(
            title = stringResource(S.f_record_delivery),
            onBack = onBack,
            onSave = ::submit,
        )
        FormColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), scrollState) {
        FormErrorBanner(errorFields, failed)

        InsetGroupedSection(header = stringResource(S.sec_delivery)) {
            row { f.Date("deliveryDate", S.f_deliveryDate, optional = false, minDate = woman.lmpDate, maxDate = today) }
            row { f.Choice("deliveryPlace", S.f_deliveryPlace, DeliveryPlaceOptions, optional = false) }
            row { f.Choice("deliveryMode", S.f_deliveryMode, DeliveryModeOptions, optional = false) }
            row { f.Choice("babyCount", S.f_babyCount, BabyCountOptions, optional = false) }
            row { f.Number("pncHbGramsPerDl", S.f_pncHbGramsPerDl) { InputValidators.filterDecimal(it, 2, 1) } }
            row { f.Input("motherComplicationsNotes", S.f_motherComplicationsNotes) }
        }

        for (i in 1..count) {
            InsetGroupedSection(header = stringResource(S.sec_baby_n, i)) {
                row { f.Input("label$i", S.f_label) { InputValidators.filterPersonName(it, 50) } }
                row { f.Choice("sex$i", S.f_sex, SexOptions) }
                row { f.Number("birthWeightKg$i", S.f_birthWeightKg) { InputValidators.filterDecimal(it, 1, 2) } }
                row {
                    f.Choice(
                        "outcomeType$i", S.f_outcomeType,
                        BabyOutcomeOptions, optional = false,
                    )
                }
                row { f.Check("sncuAdmission$i", S.f_sncuAdmission) }
                row { f.Input("notes$i", S.f_notes) }
            }
        }

        }
    }
}

@Composable
fun PncForm(
    container: AppContainer,
    model: PwDetailViewModel,
    old: PncVisitEntity,
    modifier: Modifier,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val busy by model.busy.collectAsStateWithLifecycle()
    val originalReportPhotos = remember(old.id) { old.reportPhotoList().toSet() }
    var reportPhotosEncoded by rememberSaveable(old.id) { mutableStateOf(old.reportPhotoPaths) }
    var removedOriginalEncoded by rememberSaveable(old.id) { mutableStateOf("") }
    val reportPhotos = remember(reportPhotosEncoded) { VisitPhotoPaths.parse(reportPhotosEncoded) }
    val removedOriginalPhotos = remember(removedOriginalEncoded) { VisitPhotoPaths.parse(removedOriginalEncoded) }

    fun addReportPhotos(newNames: List<String>) {
        reportPhotosEncoded = VisitPhotoPaths.encode(reportPhotos + newNames)
    }

    fun removeReportPhotoAt(index: Int) {
        if (index !in reportPhotos.indices) return
        val mutable = reportPhotos.toMutableList()
        val removed = mutable.removeAt(index)
        reportPhotosEncoded = VisitPhotoPaths.encode(mutable)
        if (removed in originalReportPhotos) {
            removedOriginalEncoded = VisitPhotoPaths.encode(removedOriginalPhotos + removed)
        } else {
            model.deleteUnusedPhotos(listOf(removed))
        }
    }

    fun replaceReportPhotoAt(index: Int, newName: String) {
        if (index !in reportPhotos.indices) {
            addReportPhotos(listOf(newName))
            return
        }
        val mutable = reportPhotos.toMutableList()
        val prev = mutable[index]
        mutable[index] = newName
        reportPhotosEncoded = VisitPhotoPaths.encode(mutable)
        if (prev != newName) {
            if (prev in originalReportPhotos) {
                removedOriginalEncoded = VisitPhotoPaths.encode(removedOriginalPhotos + prev)
            } else {
                model.deleteUnusedPhotos(listOf(prev))
            }
        }
    }

    fun handleBack() {
        model.deleteUnusedPhotos(reportPhotos.filter { it !in originalReportPhotos })
        onBack()
    }
    BackHandler(onBack = ::handleBack)

    val f = rememberForm { mapOf("actualVisitDate" to today.show()) + fieldsOf(old) }
    val errorFields by remember(f) { derivedStateOf { f.errorFieldNames() } }

    val errRequired = stringResource(S.f_err_required)
    val errBadNum = stringResource(S.f_err_invalid_number)
    val errBadDate = stringResource(S.f_err_invalid_date)
    val errFuture = stringResource(S.f_err_future_date)
    val errBpRange = stringResource(R.string.v5_err_bp_range)
    val errPulseRange = stringResource(R.string.v5_err_pulse_range)
    val errTempRange = stringResource(R.string.v5_err_temp_range)

    fun save(status: FollowUpStatus) {
        f.beginValidation()
        val now = LocalDate.now()
        val visitDate = f.date("actualVisitDate")
        val row = old.copy(
            status = status, actualVisitDate = visitDate,
            bpSystolic = f.int("bpSystolic"), bpDiastolic = f.int("bpDiastolic"), pulseBpm = f.int("pulseBpm"),
            temperatureC = f.num("temperatureC"), lochiaNormal = f.maybe("lochiaNormal"),
            breastfeedingOk = f.maybe("breastfeedingOk"), csectionWoundOk = f.maybe("csectionWoundOk"),
            ifaCalciumContinued = f.maybe("ifaCalciumContinued"),
            familyPlanningCounselled = f.flag("familyPlanningCounselled"),
            dangerSigns = f.text("dangerSigns"), referralNotes = f.text("referralNotes"),
            reportPhotoPaths = VisitPhotoPaths.encode(reportPhotos),
        )
        if (status == FollowUpStatus.DONE) {
            if (visitDate == null) f.markError("actualVisitDate", errRequired)
            else if (visitDate.isAfter(now)) f.markError("actualVisitDate", errFuture)
        }
        f.badKeys.forEach { key ->
            f.markError(key, if (key == "actualVisitDate") errBadDate else errBadNum)
        }
        if (!InputValidators.isValidBpSystolic(row.bpSystolic)) f.markError("bpSystolic", errBpRange)
        if (!InputValidators.isValidBpDiastolic(row.bpDiastolic)) f.markError("bpDiastolic", errBpRange)
        if (!InputValidators.isValidPulse(row.pulseBpm)) f.markError("pulseBpm", errPulseRange)
        if (!InputValidators.isValidTempC(row.temperatureC)) f.markError("temperatureC", errTempRange)
        if (f.errors.isEmpty()) model.updatePnc(row, removedOriginalPhotos, onDone)
        else scope.launch { scrollState.animateScrollTo(0) }
    }

    Column(modifier.fillMaxSize()) {
        FormTopBar(
            title = stringResource(S.f_pnc_visit_title, old.dayNumber),
            onBack = ::handleBack,
            saveLabel = S.action_save,
            onSave = { save(FollowUpStatus.DONE) },
        )
        FormColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), scrollState) {
        FormErrorBanner(errorFields, false)

        InsetGroupedSection(header = stringResource(S.sec_pnc_check)) {
            row { f.Date("actualVisitDate", S.f_actualVisitDate, optional = false, maxDate = today) }
            row { f.Number("bpSystolic", S.f_bpSystolic, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Number("bpDiastolic", S.f_bpDiastolic, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Number("pulseBpm", S.f_pulseBpm, KeyboardType.Number) { InputValidators.filterDigits(it, 3) } }
            row { f.Number("temperatureC", S.f_temperatureC) { InputValidators.filterDecimal(it, 2, 1) } }
            row { f.Choice("lochiaNormal", S.f_lochiaNormal, yesNo) }
            row { f.Choice("breastfeedingOk", S.f_breastfeedingOk, yesNo) }
            row { f.Choice("csectionWoundOk", S.f_csectionWoundOk, yesNo) }
            row { f.Choice("ifaCalciumContinued", S.f_ifaCalciumContinued, yesNo) }
            row { f.Check("familyPlanningCounselled", S.f_familyPlanningCounselled) }
            row { f.Input("dangerSigns", S.f_dangerSignsNotes) }
            row { f.Input("referralNotes", S.f_referralNotes) }
        }

        VisitReportPhotosSection(
            container = container,
            photoPaths = reportPhotos,
            busy = busy,
            onCapture = { file -> model.importVisitCapture(file) { name -> addReportPhotos(listOf(name)) } },
            onPickMultiple = { uris -> model.importVisitPickedMultiple(uris) { names -> addReportPhotos(names) } },
            onReplaceCapture = { idx, file -> model.importVisitCapture(file) { name -> replaceReportPhotoAt(idx, name) } },
            onReplacePick = { idx, uri -> model.importVisitPicked(uri) { name -> replaceReportPhotoAt(idx, name) } },
            onDelete = ::removeReportPhotoAt,
        )

        CupertinoButton(stringResource(S.f_mark_skip), { save(FollowUpStatus.SKIPPED) }, Modifier.fillMaxWidth(), ButtonKind.SOFT)
        }
    }
}

@Composable
fun HbncForm(
    container: AppContainer,
    model: PwDetailViewModel,
    old: HbncVisitEntity,
    modifier: Modifier,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val busy by model.busy.collectAsStateWithLifecycle()
    val originalReportPhotos = remember(old.id) { old.reportPhotoList().toSet() }
    var reportPhotosEncoded by rememberSaveable(old.id) { mutableStateOf(old.reportPhotoPaths) }
    var removedOriginalEncoded by rememberSaveable(old.id) { mutableStateOf("") }
    val reportPhotos = remember(reportPhotosEncoded) { VisitPhotoPaths.parse(reportPhotosEncoded) }
    val removedOriginalPhotos = remember(removedOriginalEncoded) { VisitPhotoPaths.parse(removedOriginalEncoded) }

    fun addReportPhotos(newNames: List<String>) {
        reportPhotosEncoded = VisitPhotoPaths.encode(reportPhotos + newNames)
    }

    fun removeReportPhotoAt(index: Int) {
        if (index !in reportPhotos.indices) return
        val mutable = reportPhotos.toMutableList()
        val removed = mutable.removeAt(index)
        reportPhotosEncoded = VisitPhotoPaths.encode(mutable)
        if (removed in originalReportPhotos) {
            removedOriginalEncoded = VisitPhotoPaths.encode(removedOriginalPhotos + removed)
        } else {
            model.deleteUnusedPhotos(listOf(removed))
        }
    }

    fun replaceReportPhotoAt(index: Int, newName: String) {
        if (index !in reportPhotos.indices) {
            addReportPhotos(listOf(newName))
            return
        }
        val mutable = reportPhotos.toMutableList()
        val prev = mutable[index]
        mutable[index] = newName
        reportPhotosEncoded = VisitPhotoPaths.encode(mutable)
        if (prev != newName) {
            if (prev in originalReportPhotos) {
                removedOriginalEncoded = VisitPhotoPaths.encode(removedOriginalPhotos + prev)
            } else {
                model.deleteUnusedPhotos(listOf(prev))
            }
        }
    }

    fun handleBack() {
        model.deleteUnusedPhotos(reportPhotos.filter { it !in originalReportPhotos })
        onBack()
    }
    BackHandler(onBack = ::handleBack)

    val f = rememberForm { mapOf("actualVisitDate" to today.show()) + fieldsOf(old) }
    val errorFields by remember(f) { derivedStateOf { f.errorFieldNames() } }

    val errRequired = stringResource(S.f_err_required)
    val errBadNum = stringResource(S.f_err_invalid_number)
    val errBadDate = stringResource(S.f_err_invalid_date)
    val errFuture = stringResource(S.f_err_future_date)
    val errBabyWtRange = stringResource(R.string.v5_err_baby_weight_range)
    val errTempRange = stringResource(R.string.v5_err_temp_range)

    fun save(status: FollowUpStatus) {
        f.beginValidation()
        val now = LocalDate.now()
        val visitDate = f.date("actualVisitDate")
        val row = old.copy(
            status = status, actualVisitDate = visitDate,
            babyWeightKg = f.num("babyWeightKg"), temperatureC = f.num("temperatureC"),
            cordStatus = f.text("cordStatus"), feedingStatus = f.text("feedingStatus"),
            lethargy = f.flag("lethargy"), poorSucking = f.flag("poorSucking"),
            fastBreathing = f.flag("fastBreathing"), jaundice = f.flag("jaundice"),
            feverOrHypothermia = f.flag("feverOrHypothermia"),
            skinPustulesOrSepsis = f.flag("skinPustulesOrSepsis"), referralNotes = f.text("referralNotes"),
            reportPhotoPaths = VisitPhotoPaths.encode(reportPhotos),
        )
        if (status == FollowUpStatus.DONE) {
            if (visitDate == null) f.markError("actualVisitDate", errRequired)
            else if (visitDate.isAfter(now)) f.markError("actualVisitDate", errFuture)
        }
        f.badKeys.forEach { key ->
            f.markError(key, if (key == "actualVisitDate") errBadDate else errBadNum)
        }
        if (!InputValidators.isValidBabyWeightKg(row.babyWeightKg)) f.markError("babyWeightKg", errBabyWtRange)
        if (!InputValidators.isValidTempC(row.temperatureC)) f.markError("temperatureC", errTempRange)
        if (f.errors.isEmpty()) model.updateHbnc(row, removedOriginalPhotos, onDone)
        else scope.launch { scrollState.animateScrollTo(0) }
    }

    Column(modifier.fillMaxSize()) {
        FormTopBar(
            title = stringResource(S.f_hbnc_visit_title, old.dayNumber),
            onBack = ::handleBack,
            saveLabel = S.action_save,
            onSave = { save(FollowUpStatus.DONE) },
        )
        FormColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), scrollState) {
        FormErrorBanner(errorFields, false)

        InsetGroupedSection(header = stringResource(S.sec_hbnc_check)) {
            row { f.Date("actualVisitDate", S.f_actualVisitDate, optional = false, maxDate = today) }
            row { f.Number("babyWeightKg", S.f_babyWeightKg) { InputValidators.filterDecimal(it, 1, 2) } }
            row { f.Number("temperatureC", S.f_temperatureC) { InputValidators.filterDecimal(it, 2, 1) } }
            row { f.Input("cordStatus", S.f_cordStatus) }
            row { f.Input("feedingStatus", S.f_feedingStatus) }
            row { f.Input("referralNotes", S.f_referralNotes) }
        }

        VisitReportPhotosSection(
            container = container,
            photoPaths = reportPhotos,
            busy = busy,
            onCapture = { file -> model.importVisitCapture(file) { name -> addReportPhotos(listOf(name)) } },
            onPickMultiple = { uris -> model.importVisitPickedMultiple(uris) { names -> addReportPhotos(names) } },
            onReplaceCapture = { idx, file -> model.importVisitCapture(file) { name -> replaceReportPhotoAt(idx, name) } },
            onReplacePick = { idx, uri -> model.importVisitPicked(uri) { name -> replaceReportPhotoAt(idx, name) } },
            onDelete = ::removeReportPhotoAt,
        )

        InsetGroupedSection(header = stringResource(S.sec_danger_signs)) {
            row { f.Check("lethargy", S.f_lethargy) }
            row { f.Check("poorSucking", S.f_poorSucking) }
            row { f.Check("fastBreathing", S.f_fastBreathing) }
            row { f.Check("jaundice", S.f_jaundice) }
            row { f.Check("feverOrHypothermia", S.f_feverOrHypothermia) }
            row { f.Check("skinPustulesOrSepsis", S.f_skinPustulesOrSepsis) }
        }
        CupertinoButton(stringResource(S.f_mark_skip), { save(FollowUpStatus.SKIPPED) }, Modifier.fillMaxWidth(), ButtonKind.SOFT)
        }
    }
}
