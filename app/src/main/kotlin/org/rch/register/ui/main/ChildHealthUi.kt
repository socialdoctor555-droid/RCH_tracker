package org.rch.register.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rch.register.R
import org.rch.register.data.db.NewbornEntity
import org.rch.register.data.repository.BabyRecord
import org.rch.register.data.repository.PwDetail
import org.rch.register.data.db.AreaEntity
import org.rch.register.data.sync.ChildHealth
import org.rch.register.data.sync.ChildImmunizationAlert
import org.rch.register.data.sync.ChildProfileMeta
import org.rch.register.data.sync.DoseStatus
import org.rch.register.data.sync.EvaluatedVaccineDose
import org.rch.register.data.sync.HbycVisitRecord
import org.rch.register.data.sync.VaccineDoseRecord
import org.rch.register.di.AppContainer
import org.rch.register.domain.DueState
import org.rch.register.domain.InputValidators
import org.rch.register.domain.Sex
import org.rch.register.domain.SyncState
import org.rch.register.ui.cupertino.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val ChildCardShape = RoundedCornerShape(22.dp)
private val ChildMiniDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
private val ChildBoldCaption = PinkType.caption.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")

private val GEST_TERM_OPTIONS = listOf("Term (≥37w)", "Preterm (<37w)", "Post-term (>42w)")
private val SCREEN_OPTIONS = listOf("Normal", "Suspected", "Not done")
private val PASS_FAIL_OPTIONS = listOf("Pass", "Refer / Fail", "Not done")
private val METABOLIC_OPTIONS = listOf("Normal", "Abnormal", "Pending", "Not done")
private val FEEDING_OPTIONS = listOf("Exclusive BF", "Complementary + BF", "Mixed / Formula", "Poor / Concern")

private fun formatBabyAge(dob: LocalDate, today: LocalDate): String {
    if (dob.isAfter(today)) return "0 days"
    val days = ChronoUnit.DAYS.between(dob, today)
    return when {
        days < 60L -> "$days day(s)"
        days < 730L -> "${ChronoUnit.MONTHS.between(dob, today)} mo"
        else -> {
            val yrs = ChronoUnit.YEARS.between(dob, today)
            val mos = ChronoUnit.MONTHS.between(dob.plusYears(yrs), today)
            "${yrs}y ${mos}m"
        }
    }
}

private fun GroupScope.childKV(labelRes: Int, value: String?) {
    if (value.isNullOrBlank()) return
    row { GroupedRow(title = stringResource(labelRes), value = value, showChevron = false) }
}

private fun boolYesNo(v: Boolean?): String? = when (v) {
    true -> "Yes"
    false -> "No"
    null -> null
}

/**
 * 4th tab inside Mother's Profile: complete Newborn / Child Profile, RBSK 2.0 screening,
 * HBYC (3–15 mo) home visits, and official India National Immunization Schedule (NIS / UIP).
 * Saves directly inside NewbornEntity (encrypted SQLCipher + auto-synced across all modes).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChildAndVaccineTab(
    container: AppContainer,
    detail: PwDetail,
    today: LocalDate,
    onJumpToDeliveryTab: () -> Unit,
) {
    val colors = Pink.colors
    val scope = rememberCoroutineScope()
    val delivery = detail.delivery
    if (delivery == null || delivery.babies.isEmpty()) {
        Box(
            Modifier.fillMaxWidth().clip(ChildCardShape).background(colors.surface).padding(22.dp),
            contentAlignment = Alignment.Center,
        ) {
            PinkText(stringResource(R.string.child_no_delivery), style = PinkType.footnote, color = colors.textSecondary)
        }
        return
    }

    val deliveryDate = delivery.outcome.deliveryDate
    var selectedBabyIdx by remember(delivery.babies.size) { mutableIntStateOf(0) }
    val activeRecord: BabyRecord = delivery.babies.getOrElse(selectedBabyIdx) { delivery.babies.first() }
    val baby = activeRecord.baby
    val meta = remember(baby.notes) { ChildHealth.decodeMeta(baby.notes) }
    val displayChildName = meta.childName.ifBlank { baby.label }
    val isLiveBirth = baby.outcomeType.name.contains("LIVE", ignoreCase = true)

    var editingProfile by remember { mutableStateOf(false) }
    var editingDose by remember { mutableStateOf<EvaluatedVaccineDose?>(null) }
    var editingHbycMonth by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var toastMsg by remember { mutableStateOf<String?>(null) }
    val savedMsg = stringResource(R.string.child_save_ok)

    fun persistBaby(
        updatedEntity: NewbornEntity,
        updatedMeta: ChildProfileMeta,
        onComplete: () -> Unit = {},
    ) {
        saving = true
        scope.launch {
            withContext(Dispatchers.IO) {
                val encodedNotes = ChildHealth.encodeIntoNotes(updatedEntity.notes, updatedMeta)
                val actor = container.syncSession.actorDisplayName()
                val finalRow = updatedEntity.copy(
                    notes = encodedNotes,
                    updatedAt = System.currentTimeMillis(),
                    updatedByName = actor,
                    syncState = SyncState.PENDING_PUSH,
                )
                container.database.syncDao().updateNewborn(finalRow)
                if (container.syncSession.state.value.isSupabaseActive) {
                    container.syncManager.onLocalDataChanged()
                }
            }
            saving = false
            toastMsg = savedMsg
            onComplete()
        }
    }

    // Twin / multiple-birth selector
    if (delivery.babies.size > 1) {
        val babyNames = remember(delivery.babies) {
            delivery.babies.map { br ->
                val m = ChildHealth.decodeMeta(br.baby.notes)
                m.childName.ifBlank { br.baby.label }
            }
        }
        CupertinoSegmentedControl(
            options = babyNames,
            selected = selectedBabyIdx.coerceIn(0, babyNames.lastIndex),
            onSelect = { selectedBabyIdx = it; toastMsg = null },
        )
    }

    // Child Hero Summary Card
    val bwTag = remember(baby.birthWeightKg) { ChildHealth.birthWeightTag(baby.birthWeightKg) }
    val ageStr = remember(deliveryDate, today) { formatBabyAge(deliveryDate, today) }
    val hbncDone = remember(activeRecord.visits, today) { activeRecord.visits.count { container.rules.followUpState(it.status, it.scheduledDate, today) == DueState.COMPLETED } }
    val hbncTotal = activeRecord.visits.size

    Column(
        Modifier.fillMaxWidth()
            .clip(ChildCardShape)
            .background(colors.surface)
            .then(if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, ChildCardShape) else Modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(R.drawable.ic_baby, colors.hbnc, size = 48.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PinkText(displayChildName, style = PinkType.title)
                PinkText(
                    "${deliveryDate.format(ChildMiniDateFmt)} · $ageStr",
                    style = PinkType.footnote,
                    color = colors.textSecondary,
                )
            }
            if (saving) CupertinoSpinner(size = 20.dp)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(pretty(baby.sex), Tone(colors.accentDeep, colors.accentSoft))
            Pill(pretty(baby.outcomeType), if (isLiveBirth) colors.noRisk else colors.highRisk)
            bwTag?.let { tag ->
                val isLow = (baby.birthWeightKg ?: 9.0) < 2.5
                Pill(tag, if (isLow) colors.highRisk else colors.noRisk)
            }
            if (baby.sncuAdmission) Pill("SNCU / NICU", colors.ancMissed)
        }
        CupertinoButton(
            text = stringResource(R.string.child_edit_btn),
            onClick = { editingProfile = true },
            modifier = Modifier.fillMaxWidth(),
            kind = ButtonKind.SOFT,
            enabled = !saving,
        )
    }

    toastMsg?.let { msg ->
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.noRisk.fill)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            PinkText(msg, style = PinkType.footnote, color = colors.noRisk.ink)
        }
    }

    // 1. Newborn Birth Details (MCP Card / Indian Pediatric Standards)
    val plainNotes = remember(baby.notes) { ChildHealth.extractPlainNotes(baby.notes) }
    InsetGroupedSection(header = stringResource(R.string.child_profile_header)) {
        childKV(R.string.child_birth_weight, baby.birthWeightKg?.let { "$it kg" })
        childKV(R.string.child_birth_length, meta.birthLengthCm?.let { "$it cm" })
        childKV(R.string.child_head_circ, meta.headCircumferenceCm?.let { "$it cm" })
        childKV(R.string.child_chest_circ, meta.chestCircumferenceCm?.let { "$it cm" })
        childKV(R.string.child_gest_term, meta.gestationalAgeTerm)
        if (meta.apgar1Min != null || meta.apgar5Min != null) {
            childKV(R.string.child_apgar, "${meta.apgar1Min ?: "—"} / ${meta.apgar5Min ?: "—"}")
        }
        childKV(R.string.child_cried, boolYesNo(meta.criedAtBirth))
        childKV(R.string.child_bf1hr, boolYesNo(meta.earlyBreastfeeding1Hr))
        childKV(R.string.child_vitk, boolYesNo(meta.vitaminKGiven))
        childKV(R.string.child_blood_group, meta.bloodGroup)
        childKV(R.string.child_uwin_id, meta.uwinOrRchId)
        childKV(R.string.child_birth_reg, meta.birthRegNumber)
        childKV(R.string.child_mcp_card, boolYesNo(meta.mcpCardIssued))
        if (plainNotes.isNotBlank()) childKV(R.string.child_notes, plainNotes)
        if (hbncTotal > 0) {
            row {
                GroupedRow(
                    title = stringResource(R.string.child_hbnc_summary_title),
                    subtitle = stringResource(R.string.child_hbnc_summary_sub),
                    value = stringResource(R.string.child_hbnc_summary_val, hbncDone, hbncTotal),
                    onClick = onJumpToDeliveryTab,
                )
            }
        }
    }

    // 2. RBSK 2.0 Newborn Screening (4Ds)
    val hasAnyScreen = meta.birthDefectScreen.isNotBlank() || meta.cchdPulseOxScreen.isNotBlank() ||
        meta.hearingOaeScreen.isNotBlank() || meta.metabolicScreen.isNotBlank() || meta.screeningNotes.isNotBlank()
    if (hasAnyScreen || isLiveBirth) {
        InsetGroupedSection(header = stringResource(R.string.child_rbsk_header)) {
            childKV(R.string.child_birth_defect, meta.birthDefectScreen.ifBlank { "Not recorded" })
            childKV(R.string.child_cchd, meta.cchdPulseOxScreen.ifBlank { "Not recorded" })
            childKV(R.string.child_hearing, meta.hearingOaeScreen.ifBlank { "Not recorded" })
            childKV(R.string.child_metabolic, meta.metabolicScreen.ifBlank { "Not recorded" })
            childKV(R.string.child_screen_notes, meta.screeningNotes)
        }
    }

    if (!isLiveBirth) {
        Box(
            Modifier.fillMaxWidth().clip(ChildCardShape).background(colors.surface).padding(18.dp),
        ) {
            PinkText(stringResource(R.string.child_non_live_note), style = PinkType.footnote, color = colors.textSecondary)
        }
    } else {
        // 3. National Immunization Schedule (NIS · UIP)
        val evaluated = remember(deliveryDate, today, meta.doses, meta.jeEndemicDistrict) {
            ChildHealth.evaluateSchedule(deliveryDate, today, meta.doses, meta.jeEndemicDistrict)
        }
        val applicable = remember(evaluated) { evaluated.filter { it.status != DoseStatus.NOT_APPLICABLE } }
        val givenCount = remember(applicable) { applicable.count { it.status == DoseStatus.GIVEN } }
        val groupedDoses = remember(evaluated) { evaluated.groupBy { it.def.groupLabel } }

        val lblGiven = stringResource(R.string.child_nis_given)
        val lblSkipped = stringResource(R.string.child_nis_skipped)
        val lblOverdue = stringResource(R.string.child_nis_overdue)
        val lblToday = stringResource(R.string.child_nis_due_today)
        val lblUpcoming = stringResource(R.string.child_nis_upcoming)
        val lblNa = stringResource(R.string.child_nis_na)
        val dueDateFmt = stringResource(R.string.child_due_date_fmt)
        val givenDateFmt = stringResource(R.string.child_given_date_fmt)

        InsetGroupedSection(header = stringResource(R.string.child_nis_header)) {
            row {
                GroupedRow(
                    title = stringResource(R.string.child_nis_progress, givenCount, applicable.size),
                    subtitle = "Tap any vaccine below to mark Given, Skip/N/A, or edit date & batch.",
                    showChevron = false,
                )
            }
            row {
                GroupedRow(
                    title = stringResource(R.string.child_je_toggle_title),
                    subtitle = stringResource(R.string.child_je_toggle_sub),
                    showChevron = false,
                    trailing = {
                        CupertinoSwitch(
                            checked = meta.jeEndemicDistrict,
                            enabled = !saving,
                            onCheckedChange = { checked ->
                                persistBaby(baby, meta.copy(jeEndemicDistrict = checked))
                            },
                        )
                    },
                )
            }
        }

        groupedDoses.forEach { (ageGroup, doses) ->
            InsetGroupedSection(header = ageGroup) {
                doses.forEach { item ->
                    val statusLabel = when (item.status) {
                        DoseStatus.GIVEN -> lblGiven
                        DoseStatus.SKIPPED -> lblSkipped
                        DoseStatus.OVERDUE -> lblOverdue
                        DoseStatus.DUE_TODAY -> lblToday
                        DoseStatus.UPCOMING -> lblUpcoming
                        DoseStatus.NOT_APPLICABLE -> lblNa
                    }
                    val tone = when (item.status) {
                        DoseStatus.GIVEN -> colors.noRisk
                        DoseStatus.OVERDUE -> colors.highRisk
                        DoseStatus.DUE_TODAY -> colors.ancDue
                        DoseStatus.UPCOMING -> colors.deliveryDue
                        DoseStatus.SKIPPED, DoseStatus.NOT_APPLICABLE -> Tone(colors.textSecondary, colors.muted)
                    }
                    val dateInfo = when {
                        item.status == DoseStatus.GIVEN && !item.record?.date.isNullOrBlank() -> {
                            val rawDate = item.record?.date.orEmpty()
                            val dStr = runCatching { LocalDate.parse(rawDate).format(ChildMiniDateFmt) }
                                .getOrDefault(rawDate)
                            String.format(givenDateFmt, dStr)
                        }
                        else -> String.format(dueDateFmt, item.dueDate.format(ChildMiniDateFmt))
                    }
                    val subParts = listOfNotNull(
                        dateInfo,
                        item.def.routeAndSite,
                        item.def.note.takeIf { it.isNotBlank() && item.status != DoseStatus.GIVEN },
                    ).joinToString(" · ")
                    row {
                        GroupedRow(
                            title = "${item.def.shortName} · ${item.def.doseText}",
                            subtitle = subParts,
                            trailing = { Pill(statusLabel, tone) },
                            onClick = if (item.status != DoseStatus.NOT_APPLICABLE) {
                                { editingDose = item }
                            } else null,
                        )
                    }
                }
            }
        }

        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.accentSoft.copy(alpha = 0.6f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            PinkText(stringResource(R.string.child_nis_hpv_note), style = PinkType.caption, color = colors.textSecondary)
        }

        // 4. HBYC Home Visits (3, 6, 9, 12, 15 months — MoHFW / NHM)
        val lblHbycDone = stringResource(R.string.child_hbyc_completed)
        val lblHbycPending = stringResource(R.string.child_hbyc_pending)
        InsetGroupedSection(header = stringResource(R.string.child_hbyc_header)) {
            ChildHealth.HBYC_MONTHS.forEach { month ->
                val rec = meta.hbycVisits[month]
                val dueDate = deliveryDate.plusMonths(month.toLong())
                val done = rec?.completed == true
                val sub = listOfNotNull(
                    if (done && !rec?.visitDate.isNullOrBlank()) {
                        val rawVd = rec?.visitDate.orEmpty()
                        runCatching { LocalDate.parse(rawVd).format(ChildMiniDateFmt) }.getOrDefault(rawVd)
                    } else String.format(dueDateFmt, dueDate.format(ChildMiniDateFmt)),
                    rec?.weightKg?.let { "$it kg" },
                    rec?.lengthCm?.let { "$it cm" },
                    rec?.feedingPractice?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                row {
                    GroupedRow(
                        title = stringResource(R.string.child_hbyc_month_title, month),
                        subtitle = sub,
                        trailing = {
                            Pill(
                                if (done) lblHbycDone else lblHbycPending,
                                if (done) colors.noRisk else if (dueDate.isBefore(today)) colors.highRisk else colors.pnc,
                            )
                        },
                        onClick = { editingHbycMonth = month },
                    )
                }
            }
        }
    }

    // ---- Modal 1: Edit Newborn / Child Profile + RBSK 2.0 Screening ----
    if (editingProfile) {
        EditChildProfileSheet(
            baby = baby,
            meta = meta,
            saving = saving,
            onDismiss = { if (!saving) editingProfile = false },
            onSave = { updatedBaby, updatedMeta ->
                persistBaby(updatedBaby, updatedMeta) { editingProfile = false }
            },
        )
    }

    // ---- Modal 2: Record / Edit NIS Vaccine Dose ----
    editingDose?.let { doseItem ->
        EditVaccineDoseSheet(
            item = doseItem,
            today = today,
            saving = saving,
            onDismiss = { if (!saving) editingDose = null },
            onSave = { newRecord ->
                val updatedMap = HashMap(meta.doses)
                if (newRecord == null) updatedMap.remove(doseItem.def.id)
                else updatedMap[doseItem.def.id] = newRecord
                persistBaby(baby, meta.copy(doses = updatedMap)) { editingDose = null }
            },
        )
    }

    // ---- Modal 3: Record / Edit HBYC Visit ----
    editingHbycMonth?.let { month ->
        EditHbycVisitSheet(
            month = month,
            current = meta.hbycVisits[month] ?: HbycVisitRecord(month = month),
            today = today,
            saving = saving,
            onDismiss = { if (!saving) editingHbycMonth = null },
            onSave = { record ->
                val updatedMap = HashMap(meta.hbycVisits)
                updatedMap[month] = record
                persistBaby(baby, meta.copy(hbycVisits = updatedMap)) { editingHbycMonth = null }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionChipRow(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val c = Pink.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PinkText(label, style = PinkType.footnote, color = c.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { opt ->
                val active = opt == selected
                Box(
                    Modifier.pressScaleClickable(shape = CircleShape) { onSelect(if (active) "" else opt) }
                        .background(if (active) c.accentSoft else c.field)
                        .border(
                            width = if (active) 1.dp else 0.5.dp,
                            color = if (active) c.accent else c.hairline,
                            shape = CircleShape,
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    PinkText(
                        opt,
                        style = ChildBoldCaption,
                        color = if (active) c.accentDeep else c.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditChildProfileSheet(
    baby: NewbornEntity,
    meta: ChildProfileMeta,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (NewbornEntity, ChildProfileMeta) -> Unit,
) {
    var childName by remember { mutableStateOf(meta.childName.ifBlank { baby.label }) }
    var sex by remember { mutableStateOf(baby.sex) }
    var weight by remember { mutableStateOf(baby.birthWeightKg?.toString().orEmpty()) }
    var length by remember { mutableStateOf(meta.birthLengthCm?.toString().orEmpty()) }
    var headCirc by remember { mutableStateOf(meta.headCircumferenceCm?.toString().orEmpty()) }
    var chestCirc by remember { mutableStateOf(meta.chestCircumferenceCm?.toString().orEmpty()) }
    var gestTerm by remember { mutableStateOf(meta.gestationalAgeTerm) }
    var apgar1 by remember { mutableStateOf(meta.apgar1Min?.toString().orEmpty()) }
    var apgar5 by remember { mutableStateOf(meta.apgar5Min?.toString().orEmpty()) }
    var cried by remember { mutableStateOf(meta.criedAtBirth == true) }
    var bf1Hr by remember { mutableStateOf(meta.earlyBreastfeeding1Hr == true) }
    var vitK by remember { mutableStateOf(meta.vitaminKGiven == true) }
    var sncu by remember { mutableStateOf(baby.sncuAdmission) }
    var mcpCard by remember { mutableStateOf(meta.mcpCardIssued == true) }
    var bloodGroup by remember { mutableStateOf(meta.bloodGroup) }
    var uwinId by remember { mutableStateOf(meta.uwinOrRchId) }
    var birthReg by remember { mutableStateOf(meta.birthRegNumber) }
    var birthDefect by remember { mutableStateOf(meta.birthDefectScreen) }
    var cchd by remember { mutableStateOf(meta.cchdPulseOxScreen) }
    var oae by remember { mutableStateOf(meta.hearingOaeScreen) }
    var metabolic by remember { mutableStateOf(meta.metabolicScreen) }
    var screenNotes by remember { mutableStateOf(meta.screeningNotes) }
    var plainNotes by remember { mutableStateOf(ChildHealth.extractPlainNotes(baby.notes)) }

    CupertinoSheet(visible = true, onDismiss = onDismiss, title = stringResource(R.string.child_edit_btn)) {
        Column(
            Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CupertinoTextField(
                value = childName,
                onValueChange = { childName = InputValidators.filterPersonName(it, 50) },
                label = stringResource(R.string.child_name_label),
                placeholder = stringResource(R.string.child_name_placeholder),
            )
            val sexLabels = remember { Sex.entries.map { pretty(it) } }
            CupertinoSegmentedControl(
                options = sexLabels,
                selected = Sex.entries.indexOf(sex).coerceAtLeast(0),
                onSelect = { sex = Sex.entries[it] },
            )
            InsetGroupedSection(header = "Birth Measurements") {
                row {
                    CupertinoTextField(
                        weight, { weight = InputValidators.filterDecimal(it, 1, 2) }, stringResource(R.string.child_birth_weight),
                        inline = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                row {
                    CupertinoTextField(
                        length, { length = InputValidators.filterDecimal(it, 3, 1) }, stringResource(R.string.child_birth_length),
                        inline = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                row {
                    CupertinoTextField(
                        headCirc, { headCirc = InputValidators.filterDecimal(it, 3, 1) }, stringResource(R.string.child_head_circ),
                        inline = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                row {
                    CupertinoTextField(
                        chestCirc, { chestCirc = InputValidators.filterDecimal(it, 3, 1) }, stringResource(R.string.child_chest_circ),
                        inline = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                row { OptionChipRow(stringResource(R.string.child_gest_term), GEST_TERM_OPTIONS, gestTerm) { gestTerm = it } }
                row {
                    CupertinoTextField(
                        apgar1, { if (it.length <= 2) apgar1 = it.filter(Char::isDigit) },
                        stringResource(R.string.child_apgar1), inline = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                row {
                    CupertinoTextField(
                        apgar5, { if (it.length <= 2) apgar5 = it.filter(Char::isDigit) },
                        stringResource(R.string.child_apgar5), inline = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            }
            InsetGroupedSection(header = "Immediate Newborn Care") {
                row {
                    GroupedRow(
                        title = stringResource(R.string.child_cried), showChevron = false,
                        trailing = { CupertinoSwitch(cried, { cried = it }) },
                    )
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.child_bf1hr), showChevron = false,
                        trailing = { CupertinoSwitch(bf1Hr, { bf1Hr = it }) },
                    )
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.child_vitk), showChevron = false,
                        trailing = { CupertinoSwitch(vitK, { vitK = it }) },
                    )
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.child_sncu), showChevron = false,
                        trailing = { CupertinoSwitch(sncu, { sncu = it }) },
                    )
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.child_mcp_card), showChevron = false,
                        trailing = { CupertinoSwitch(mcpCard, { mcpCard = it }) },
                    )
                }
            }
            InsetGroupedSection(header = "IDs & Blood Group") {
                row { CupertinoTextField(bloodGroup, { bloodGroup = InputValidators.filterBloodGroup(it) }, stringResource(R.string.child_blood_group), inline = true) }
                row {
                    CupertinoTextField(
                        uwinId,
                        { uwinId = InputValidators.filterDigits(it, InputValidators.UWIN_RCH_DIGITS) },
                        stringResource(R.string.child_uwin_id),
                        inline = true,
                        placeholder = "14 digits",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                row { CupertinoTextField(birthReg, { birthReg = it.take(24) }, stringResource(R.string.child_birth_reg), inline = true) }
            }
            InsetGroupedSection(header = stringResource(R.string.child_rbsk_header)) {
                row { OptionChipRow(stringResource(R.string.child_birth_defect), SCREEN_OPTIONS, birthDefect) { birthDefect = it } }
                row { OptionChipRow(stringResource(R.string.child_cchd), PASS_FAIL_OPTIONS, cchd) { cchd = it } }
                row { OptionChipRow(stringResource(R.string.child_hearing), PASS_FAIL_OPTIONS, oae) { oae = it } }
                row { OptionChipRow(stringResource(R.string.child_metabolic), METABOLIC_OPTIONS, metabolic) { metabolic = it } }
                row { CupertinoTextField(screenNotes, { screenNotes = it }, stringResource(R.string.child_screen_notes), singleLine = false) }
            }
            CupertinoTextField(plainNotes, { plainNotes = it }, stringResource(R.string.child_notes), singleLine = false)

            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(stringResource(R.string.action_cancel), onDismiss, Modifier.weight(1f), ButtonKind.SOFT, enabled = !saving)
                CupertinoButton(
                    stringResource(R.string.action_save),
                    {
                        val cleanName = childName.trim().ifBlank { baby.label }
                        val updatedBaby = baby.copy(
                            label = cleanName,
                            sex = sex,
                            birthWeightKg = weight.trim().toDoubleOrNull()?.takeIf { it > 0.0 },
                            sncuAdmission = sncu,
                            notes = plainNotes.trim(),
                        )
                        val updatedMeta = meta.copy(
                            childName = cleanName,
                            birthLengthCm = length.trim().toDoubleOrNull()?.takeIf { it > 0.0 },
                            headCircumferenceCm = headCirc.trim().toDoubleOrNull()?.takeIf { it > 0.0 },
                            chestCircumferenceCm = chestCirc.trim().toDoubleOrNull()?.takeIf { it > 0.0 },
                            gestationalAgeTerm = gestTerm,
                            apgar1Min = apgar1.toIntOrNull()?.coerceIn(0, 10),
                            apgar5Min = apgar5.toIntOrNull()?.coerceIn(0, 10),
                            criedAtBirth = cried,
                            earlyBreastfeeding1Hr = bf1Hr,
                            vitaminKGiven = vitK,
                            bloodGroup = bloodGroup.trim(),
                            uwinOrRchId = uwinId.trim(),
                            birthRegNumber = birthReg.trim(),
                            mcpCardIssued = mcpCard,
                            birthDefectScreen = birthDefect,
                            cchdPulseOxScreen = cchd,
                            hearingOaeScreen = oae,
                            metabolicScreen = metabolic,
                            screeningNotes = screenNotes.trim(),
                        )
                        onSave(updatedBaby, updatedMeta)
                    },
                    Modifier.weight(1f),
                    ButtonKind.PRIMARY,
                    enabled = !saving,
                )
            }
        }
    }
}

@Composable
private fun EditVaccineDoseSheet(
    item: EvaluatedVaccineDose,
    today: LocalDate,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (VaccineDoseRecord?) -> Unit,
) {
    val c = Pink.colors
    val existing = item.record
    var givenDate by remember {
        mutableStateOf(
            existing?.date?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today,
        )
    }
    var batch by remember { mutableStateOf(existing?.batch.orEmpty()) }
    var site by remember { mutableStateOf(existing?.site.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }

    CupertinoSheet(visible = true, onDismiss = onDismiss, title = item.def.shortName) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PinkText(
                "${item.def.fullName}\n${item.def.doseText} · ${item.def.routeAndSite}",
                style = PinkType.footnote,
                color = c.textSecondary,
            )
            if (item.def.note.isNotBlank()) {
                PinkText(item.def.note, style = PinkType.caption, color = c.accentDeep)
            }
            InsetGroupedSection {
                row {
                    CupertinoDateFieldRow(
                        label = stringResource(R.string.child_nis_date_given),
                        value = givenDate,
                        onValueChange = { if (it != null) givenDate = it },
                        optional = false,
                        maxDate = today,
                    )
                }
                row { CupertinoTextField(batch, { batch = it }, stringResource(R.string.child_nis_batch), inline = true) }
                row { CupertinoTextField(site, { site = it }, stringResource(R.string.child_nis_facility), inline = true) }
                row { CupertinoTextField(notes, { notes = it }, stringResource(R.string.child_nis_remarks), inline = true) }
            }
            CupertinoButton(
                stringResource(R.string.child_nis_mark_given),
                {
                    onSave(
                        VaccineDoseRecord(
                            status = "GIVEN",
                            date = givenDate.toString(),
                            batch = batch.trim(),
                            site = site.trim(),
                            notes = notes.trim(),
                        ),
                    )
                },
                Modifier.fillMaxWidth(),
                ButtonKind.PRIMARY,
                enabled = !saving,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CupertinoButton(
                    stringResource(R.string.child_nis_mark_skipped),
                    {
                        onSave(
                            VaccineDoseRecord(
                                status = "SKIPPED",
                                date = givenDate.toString(),
                                notes = notes.trim(),
                            ),
                        )
                    },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                    enabled = !saving,
                )
                if (existing != null) {
                    CupertinoButton(
                        stringResource(R.string.child_nis_clear),
                        { onSave(null) },
                        Modifier.weight(1f),
                        ButtonKind.DESTRUCTIVE,
                        enabled = !saving,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditHbycVisitSheet(
    month: Int,
    current: HbycVisitRecord,
    today: LocalDate,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (HbycVisitRecord) -> Unit,
) {
    var completed by remember { mutableStateOf(current.completed) }
    var visitDate by remember {
        mutableStateOf(
            current.visitDate.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today,
        )
    }
    var weight by remember { mutableStateOf(current.weightKg?.toString().orEmpty()) }
    var length by remember { mutableStateOf(current.lengthCm?.toString().orEmpty()) }
    var feeding by remember { mutableStateOf(current.feedingPractice) }
    var notes by remember { mutableStateOf(current.notes) }

    CupertinoSheet(
        visible = true,
        onDismiss = onDismiss,
        title = stringResource(R.string.child_hbyc_month_title, month),
    ) {
        InsetGroupedSection {
            row {
                GroupedRow(
                    title = stringResource(R.string.child_hbyc_completed),
                    showChevron = false,
                    trailing = { CupertinoSwitch(completed, { completed = it }) },
                )
            }
            row {
                CupertinoDateFieldRow(
                    label = stringResource(R.string.child_hbyc_visit_date),
                    value = visitDate,
                    onValueChange = { if (it != null) visitDate = it },
                    optional = false,
                    maxDate = today,
                )
            }
            row {
                CupertinoTextField(
                    weight, { weight = InputValidators.filterDecimal(it, 2, 2) }, stringResource(R.string.child_hbyc_weight),
                    inline = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            row {
                CupertinoTextField(
                    length, { length = InputValidators.filterDecimal(it, 3, 1) }, stringResource(R.string.child_hbyc_length),
                    inline = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            row { OptionChipRow(stringResource(R.string.child_hbyc_feeding), FEEDING_OPTIONS, feeding) { feeding = it } }
            row { CupertinoTextField(notes, { notes = it }, stringResource(R.string.child_notes), singleLine = false) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(stringResource(R.string.action_cancel), onDismiss, Modifier.weight(1f), ButtonKind.SOFT, enabled = !saving)
            CupertinoButton(
                stringResource(R.string.action_save),
                {
                    onSave(
                        HbycVisitRecord(
                            month = month,
                            completed = completed,
                            visitDate = visitDate.toString(),
                            weightKg = weight.trim().toDoubleOrNull()?.takeIf { it > 0.0 },
                            lengthCm = length.trim().toDoubleOrNull()?.takeIf { it > 0.0 },
                            feedingPractice = feeding,
                            notes = notes.trim(),
                        ),
                    )
                },
                Modifier.weight(1f),
                ButtonKind.PRIMARY,
                enabled = !saving,
            )
        }
    }
}

private val ImmRowTopShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
private val ImmRowBottomShape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
private val ImmDateShortFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

/**
 * Searchable drill-down list opened from the Dashboard's
 * "Child immunization due" and "Immunization overdue" KPI cards.
 * Tapping any child jumps straight into the mother's Child & Vaccine tab.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImmunizationListScreen(
    items: List<ChildImmunizationAlert>,
    areas: List<AreaEntity>,
    overdueOnly: Boolean,
    today: LocalDate,
    onBack: () -> Unit,
    onOpenChild: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Pink.colors
    val title = stringResource(if (overdueOnly) R.string.imm_list_overdue_title else R.string.imm_list_due_title)
    val subNote = stringResource(if (overdueOnly) R.string.imm_list_overdue_sub else R.string.imm_list_due_sub)
    val emptyText = stringResource(if (overdueOnly) R.string.imm_list_empty_overdue else R.string.imm_list_empty_due)
    val overdueFmt = stringResource(R.string.notif_status_overdue)
    val todayFmt = stringResource(R.string.notif_status_today)
    val upcomingFmt = stringResource(R.string.notif_status_upcoming)

    var query by rememberSaveable(overdueOnly) { mutableStateOf("") }
    val areaNames = remember(areas) { areas.associate { it.id to displayName(it.name) } }
    val shown = remember(items, query, areaNames) {
        val q = query.trim()
        if (q.isEmpty()) items
        else items.filter { item ->
            item.childName.contains(q, ignoreCase = true) ||
                item.motherName.contains(q, ignoreCase = true) ||
                areaNames[item.areaId].orEmpty().contains(q, ignoreCase = true) ||
                item.doses.any { it.def.shortName.contains(q, ignoreCase = true) }
        }
    }

    val listState = rememberLazyListState()
    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val accentTone = if (overdueOnly) c.highRisk else c.deliveryDue

    Column(modifier.fillMaxSize()) {
        CupertinoTopBar(
            title,
            collapsed,
            leading = { CircleIconButton(R.drawable.ic_back, stringResource(R.string.back), onBack) },
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = if (maxWidth > 872.dp) (maxWidth - 840.dp) / 2 else 16.dp
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(
                    start = side,
                    end = side,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp,
                ),
            ) {
                item(key = "title") {
                    Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        CupertinoLargeTitle(title)
                        PinkText(subNote, style = PinkType.caption, color = c.textSecondary)
                    }
                }
                item(key = "search") {
                    CupertinoSearchBar(
                        query,
                        { query = it },
                        stringResource(R.string.imm_list_search_hint),
                        Modifier.padding(bottom = 12.dp),
                    )
                }
                if (shown.isEmpty()) {
                    item(key = "empty") {
                        Box(
                            Modifier.fillMaxWidth().clip(ChildCardShape).background(c.surface).padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            PinkText(emptyText, style = PinkType.footnote, color = c.textSecondary)
                        }
                    }
                } else {
                    val unassignedLabel = "Unassigned Area"
                    val groupedByArea = shown
                        .groupBy { areaNames[it.areaId]?.takeIf { n -> n.isNotBlank() } ?: unassignedLabel }
                        .entries
                        .sortedBy { it.key.lowercase() }
                    groupedByArea.forEach { (areaTitle, areaChildren) ->
                        item(key = "imm_hdr_$areaTitle", contentType = "area_header") {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PinkIcon(R.drawable.ic_location, null, tint = accentTone.ink, size = 15.dp)
                                PinkText(areaTitle, Modifier.weight(1f), style = PinkType.headline, color = c.textPrimary, maxLines = 1)
                                Pill("${areaChildren.size}", accentTone)
                            }
                        }
                        val lastIndex = areaChildren.lastIndex
                        itemsIndexed(
                            items = areaChildren,
                            key = { idx, item -> "imm_${areaTitle}_${item.pwId}_${item.childName}_$idx" },
                            contentType = { _, _ -> "imm_row" },
                        ) { index, item ->
                            val rowShape = when {
                                index == 0 && index == lastIndex -> ChildCardShape
                                index == 0 -> ImmRowTopShape
                                index == lastIndex -> ImmRowBottomShape
                                else -> RectangleShape
                            }
                            val ageStr = formatBabyAge(item.deliveryDate, today)
                            val firstDose = item.doses.first()
                            val dateStr = firstDose.dueDate.format(ImmDateShortFmt)
                            val timingStr = when {
                                firstDose.daysFromToday < 0L -> String.format(overdueFmt, dateStr)
                                firstDose.daysFromToday == 0L -> String.format(todayFmt, dateStr)
                                else -> String.format(upcomingFmt, firstDose.daysFromToday, dateStr)
                            }
                            val metaLine = "Mother: ${item.motherName} · $ageStr"

                            Column(Modifier.fillMaxWidth().iosScrollMotion("imm_${item.pwId}_${item.childName}").clip(rowShape).background(c.surface)) {
                                if (index > 0) Hairline(startInset = 64.dp)
                                Row(
                                    Modifier.fillMaxWidth()
                                        .pressScaleClickable(pressedScale = 0.985f) { onOpenChild(item.pwId) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    IconBadge(R.drawable.ic_vaccine, accentTone, size = 38.dp)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        PinkText(item.childName, style = PinkType.headline, maxLines = 1)
                                        PinkText(metaLine, style = PinkType.footnote, color = c.textSecondary, maxLines = 1)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            item.doses.take(4).forEach { dose ->
                                                Pill(dose.def.shortName, accentTone)
                                            }
                                            if (item.doses.size > 4) {
                                                Pill("+${item.doses.size - 4} more", Tone(c.textSecondary, c.muted))
                                            }
                                        }
                                        PinkText(timingStr, style = ChildBoldCaption, color = accentTone.ink, maxLines = 1)
                                    }
                                    PinkIcon(R.drawable.ic_chevron_right, null, tint = c.textTertiary, size = 16.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
