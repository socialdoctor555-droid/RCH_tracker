package org.rch.register.ui.main

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rch.register.R
import org.rch.register.R.string as S
import org.rch.register.data.db.currentAgeYears
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rch.register.data.backup.AutoBackupManager
import org.rch.register.data.db.displayPhotoPath
import org.rch.register.data.db.VisitPhotoPaths
import org.rch.register.data.sync.StaffRole
import org.rch.register.data.sync.SyncManager
import org.rch.register.di.AppContainer
import org.rch.register.domain.DueState
import org.rch.register.domain.JananiEnrollment
import org.rch.register.domain.ObstetricHistory
import org.rch.register.domain.PwStatus
import org.rch.register.domain.TdDose
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.viewmodel.PwDetailViewModel
import org.rch.register.ui.viewmodel.ViewModels
import java.time.LocalDate

private val DetailCardShape = RoundedCornerShape(22.dp)
private val DeleteBtnShape = RoundedCornerShape(16.dp)
private val RiskBoxShape = RoundedCornerShape(14.dp)
private val RiskChipStyle = PinkType.caption.copy(fontFeatureSettings = "tnum")

@Composable
private fun dueTone(state: DueState): Tone {
    val c = Pink.colors
    return when (state) {
        DueState.COMPLETED -> c.noRisk
        DueState.DUE -> c.ancDue
        DueState.MISSED -> c.ancMissed
        DueState.UPCOMING, DueState.NOT_APPLICABLE -> Tone(c.textSecondary, c.muted)
    }
}

private fun GroupScope.detailLine(label: Int, value: Any?) {
    val shown = when (value) {
        null, "", false -> return
        true -> "Yes"
        is LocalDate -> value.displayDate()
        else -> pretty(value)
    }
    row { GroupedRow(title = stringResource(label), value = shown, showChevron = false) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(container: AppContainer, pwId: Long, modifier: Modifier, initialTab: Int = 0, onBack: () -> Unit) {
    val model: PwDetailViewModel = viewModel(key = "pw-$pwId", factory = ViewModels.detail(container, pwId))
    val today by model.today.collectAsStateWithLifecycle()
    val detail by model.detail.collectAsStateWithLifecycle()
    val aadhaar by model.aadhaar.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    var tab by rememberSaveable(pwId, initialTab) { mutableStateOf(initialTab.coerceIn(0, 3)) }
    var page by rememberSaveable { mutableStateOf("") }
    var statusSheet by remember { mutableStateOf(false) }
    var pendingStatus by remember { mutableStateOf<PwStatus?>(null) }
    var statusDate by remember { mutableStateOf(today) }
    var statusNotes by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    var profileSheet by remember { mutableStateOf(false) }
    val syncSession by container.syncSession.state.collectAsStateWithLifecycle()
    val detailScope = rememberCoroutineScope()
    var showClearCloudPhotos by remember { mutableStateOf(false) }
    var clearingCloudPhotos by remember { mutableStateOf(false) }
    var cloudPhotoMsg by remember { mutableStateOf<String?>(null) }
    var cloudPhotoErr by remember { mutableStateOf(false) }
    var showDeleteMother by remember { mutableStateOf(false) }
    var deletingMother by remember { mutableStateOf(false) }
    var deleteMotherError by remember { mutableStateOf<String?>(null) }
    var savingJanani by remember { mutableStateOf(false) }
    val canDeleteMother = SyncManager.canDeleteMother(syncSession)

    val d = detail ?: return
    val w = d.woman
    val colors = Pink.colors
    val context = LocalContext.current
    val close: () -> Unit = { page = ""; model.clearError() }
    BackHandler(page.isNotEmpty()) { close() }
    LaunchedEffect(w.aadhaarEncrypted) { shown = false; model.hide() }

    when {
        page == "edit" -> WomanForm(container, w, modifier, onBack = close, onDone = close)
        page == "anc" -> AncForm(container, model, w, d.visits, null, failed, modifier, onBack = close, onDone = close)
        page.startsWith("anc:") -> d.visits.firstOrNull { "anc:${it.id}" == page }
            ?.let { AncForm(container, model, w, d.visits, it, failed, modifier, onBack = close, onDone = close) }
        page == "delivery" -> DeliveryForm(model, w, failed, modifier, onBack = close, onDone = close)
        page.startsWith("pnc:") -> d.pnc.firstOrNull { "pnc:${it.id}" == page }
            ?.let { PncForm(container, model, it, modifier, onBack = close, onDone = close) }
        page.startsWith("hbnc:") -> d.delivery?.babies?.flatMap { it.visits }
            ?.firstOrNull { "hbnc:${it.id}" == page }?.let { HbncForm(container, model, it, modifier, onBack = close, onDone = close) }
        else -> Column(modifier.fillMaxSize()) {
            CupertinoTopBar(
                title = w.name,
                collapsed = true,
                leading = { CircleIconButton(R.drawable.ic_back, stringResource(R.string.back), onBack) },
            )
            FormColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding()) {
            // Header card
            Column(
                Modifier.fillMaxWidth().clip(DetailCardShape).background(colors.surface)
                    .then(if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, DetailCardShape) else Modifier)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PatientAvatar(
                        container = container,
                        photoPath = w.displayPhotoPath(),
                        size = 56.dp,
                        showCameraBadge = true,
                        onClick = { profileSheet = true },
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        PinkText(w.name, style = PinkType.title)
                        PinkText(
                            "${d.weeks}w · EDD ${d.edd.displayDate()}",
                            style = PinkType.stat, color = colors.textSecondary,
                        )
                        if (w.updatedByName.isNotBlank()) {
                            val ago = remember(w.updatedAt) {
                                if (w.updatedAt > 0L) AutoBackupManager.formatTimeAgo((System.currentTimeMillis() - w.updatedAt).coerceAtLeast(0L))
                                else ""
                            }
                            PinkText(
                                text = if (ago.isNotBlank()) {
                                    stringResource(R.string.sync_updated_by_time, w.updatedByName, ago)
                                } else {
                                    stringResource(R.string.sync_updated_by, w.updatedByName)
                                },
                                style = PinkType.caption,
                                color = colors.textTertiary,
                                maxLines = 1,
                            )
                        }
                    }
                    if (w.mobileNumber.isNotBlank()) {
                        val call = stringResource(R.string.call)
                        Box(
                            Modifier.size(44.dp).pressScaleClickable(onClickLabel = call, shape = CircleShape) {
                                try {
                                    context.startActivity(
                                        Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", w.mobileNumber, null)),
                                    )
                                } catch (_: ActivityNotFoundException) { }
                            }.background(colors.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) { PinkIcon(R.drawable.ic_phone, call, tint = colors.accentDeep, size = 20.dp) }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Pill(
                        stringResource(if (d.risk.isHighRisk) S.badge_red else S.badge_green),
                        if (d.risk.isHighRisk) colors.highRisk else colors.noRisk,
                    )
                    Pill(pretty(w.status), Tone(colors.accentDeep, colors.accentSoft))
                    d.risk.alerts.forEach { alert -> Pill(pretty(alert), colors.highRisk) }
                }

                if (d.risk.isHighRisk && d.risk.reasons.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RiskBoxShape)
                            .background(colors.highRisk.fill)
                            .border(0.5.dp, colors.highRisk.ink.copy(alpha = 0.25f), RiskBoxShape)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        PinkText(
                            stringResource(S.f_risk_reasons),
                            style = PinkType.caption,
                            color = colors.highRisk.ink.copy(alpha = 0.85f),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            d.risk.reasons.forEach { reason ->
                                PinkText(
                                    reason,
                                    Modifier.clip(CircleShape)
                                        .background(colors.surface.copy(alpha = if (colors.isDark) 0.55f else 0.85f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                    RiskChipStyle,
                                    colors.highRisk.ink,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                val deleteIconButton: @Composable () -> Unit = {
                    val deleteCd = stringResource(R.string.pw_delete_cd)
                    Box(
                        Modifier.size(48.dp)
                            .pressScaleClickable(
                                enabled = !deletingMother,
                                onClickLabel = deleteCd,
                                shape = DeleteBtnShape,
                                onClick = {
                                    deleteMotherError = null
                                    showDeleteMother = true
                                },
                            )
                            .background(colors.highRisk.fill)
                            .border(
                                width = if (colors.isDark) 0.75.dp else 0.5.dp,
                                color = colors.highRisk.ink.copy(alpha = 0.35f),
                                shape = DeleteBtnShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        PinkIcon(R.drawable.ic_trash, deleteCd, tint = colors.highRisk.ink, size = 20.dp)
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CupertinoButton(stringResource(S.f_edit), { page = "edit" }, Modifier.weight(1f), ButtonKind.SOFT)
                    if (w.status == PwStatus.ACTIVE_ANC) {
                        CupertinoButton(
                            stringResource(S.f_record_delivery), { page = "delivery" },
                            Modifier.weight(1f), ButtonKind.PRIMARY,
                        )
                    } else {
                        CupertinoButton(
                            stringResource(S.f_change_status), { statusSheet = true },
                            Modifier.weight(1f), ButtonKind.SOFT,
                        )
                        if (canDeleteMother) {
                            deleteIconButton()
                        }
                    }
                }
                if (w.status == PwStatus.ACTIVE_ANC) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CupertinoButton(
                            stringResource(S.f_change_status), { statusSheet = true },
                            Modifier.weight(1f), ButtonKind.SOFT,
                        )
                        if (canDeleteMother) {
                            deleteIconButton()
                        }
                    }
                }
            }

            val jananiEnrolled = remember(w.previousComplicationsNotes) {
                JananiEnrollment.isEnrolled(w.previousComplicationsNotes)
            }
            val jananiTone = if (jananiEnrolled) colors.noRisk else colors.ancMissed
            Row(
                Modifier.fillMaxWidth()
                    .clip(DetailCardShape)
                    .background(colors.surface)
                    .border(
                        width = if (!jananiEnrolled) 1.dp else 0.5.dp,
                        color = if (!jananiEnrolled) colors.ancMissed.ink.copy(alpha = 0.4f)
                        else if (colors.isDark) colors.hairline else colors.surface,
                        shape = DetailCardShape,
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconBadge(
                    icon = if (jananiEnrolled) R.drawable.ic_check else R.drawable.ic_janani_pending,
                    tone = jananiTone,
                    size = 36.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    PinkText(stringResource(R.string.janani_enrolled_title), style = PinkType.headline)
                    PinkText(
                        stringResource(
                            if (jananiEnrolled) R.string.janani_enrolled_yes_sub
                            else R.string.janani_enrolled_no_sub,
                        ),
                        style = PinkType.caption,
                        color = if (jananiEnrolled) colors.noRisk.ink else colors.ancMissed.ink,
                    )
                }
                CupertinoSwitch(
                    checked = jananiEnrolled,
                    enabled = !savingJanani,
                    onCheckedChange = { checked ->
                        savingJanani = true
                        val updatedNotes = JananiEnrollment.withEnrolled(w.previousComplicationsNotes, checked)
                        detailScope.launch {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    container.repository.saveWoman(
                                        w.copy(previousComplicationsNotes = updatedNotes),
                                        null,
                                    )
                                }
                            }
                            savingJanani = false
                        }
                    },
                )
            }

            val tProfile = stringResource(S.f_tab_profile)
            val tAnc = stringResource(S.f_tab_anc)
            val tAfter = stringResource(S.f_tab_after)
            val tChild = stringResource(R.string.child_tab_label)
            val tabOptions = remember(tProfile, tAnc, tAfter, tChild) { listOf(tProfile, tAnc, tAfter, tChild) }
            CupertinoSegmentedControl(
                options = tabOptions,
                selected = tab,
                onSelect = { tab = it; shown = false },
            )

            val motionLevel = LocalMotionLevel.current
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    when (motionLevel) {
                        AnimationLevel.NONE -> EnterTransition.None togetherWith ExitTransition.None
                        AnimationLevel.MINIMAL -> fadeIn(tween(100)) togetherWith fadeOut(tween(80))
                        AnimationLevel.COMPLETE -> {
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(IosMotion.FluidOffset) { dir * it / 3 } + fadeIn(tween(160))) togetherWith
                                (slideOutHorizontally(IosMotion.FluidOffset) { -dir * it / 3 } + fadeOut(tween(140)))
                        }
                    }
                },
                label = "detailTabSlide",
            ) { activeTab ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (activeTab) {
                0 -> {
                    val prevCards = remember(w.previousComplicationsNotes) {
                        ObstetricHistory.parseRecords(w.previousComplicationsNotes)
                    }
                    val plainObNotes = remember(w.previousComplicationsNotes) {
                        ObstetricHistory.extractPlainNotes(w.previousComplicationsNotes)
                    }
                    val isPrimi = w.gravida <= 1 && w.para == 0 && w.livingChildren == 0 && w.abortions == 0 && prevCards.isEmpty()
                    InsetGroupedSection(header = stringResource(S.sec_identity)) {
                        detailLine(S.f_husbandOrGuardianName, w.husbandOrGuardianName)
                        detailLine(S.f_dateOfBirth, w.dateOfBirth)
                        row {
                            GroupedRow(
                                title = stringResource(S.f_ageYears),
                                value = stringResource(S.age_years_value, w.currentAgeYears()),
                                showChevron = false,
                            )
                        }
                        detailLine(S.f_caste, w.caste)
                        detailLine(S.f_mobileNumber, w.mobileNumber)
                        detailLine(S.f_rchMcpId, w.rchMcpId)
                        detailLine(S.f_bloodGroup, w.bloodGroup)
                        detailLine(S.f_registrationDate, w.registrationDate)
                        detailLine(S.f_lmpDate, w.lmpDate)
                        detailLine(S.f_eddOverrideDate, w.eddOverrideDate)
                        detailLine(S.f_lastDeliveryDate, w.lastDeliveryDate)
                        detailLine(S.f_pmsmaDate, w.pmsmaDate)
                        detailLine(S.f_status_date, w.statusChangedDate)
                        detailLine(S.f_status_notes, w.statusReasonNotes)
                        row {
                            GroupedRow(
                                title = stringResource(S.sec_obstetric),
                                value = if (isPrimi) stringResource(R.string.v5_ob_primi_badge)
                                else "G${w.gravida} P${w.para} L${w.livingChildren} A${w.abortions}",
                                subtitle = plainObNotes.takeIf { it.isNotBlank() },
                                showChevron = false,
                            )
                        }
                        prevCards.forEach { rec ->
                            row {
                                GroupedRow(
                                    title = stringResource(R.string.v5_ob_prev_card_header, rec.index),
                                    subtitle = ObstetricHistory.formatRecordLine(rec),
                                    showChevron = false,
                                )
                            }
                        }
                    }

                    InsetGroupedSection(header = stringResource(S.sec_labs)) {
                        detailLine(S.f_hivStatus, w.hivStatus)
                        detailLine(S.f_hbsAgStatus, w.hbsAgStatus)
                        detailLine(S.f_malariaStatus, w.malariaStatus)
                        detailLine(S.f_syphilisVdrlStatus, w.syphilisVdrlStatus)
                        d.bmi?.let { bmi ->
                            row {
                                val suffix = if (bmi >= container.rules.config.bmiRiskNote) {
                                    " (${stringResource(R.string.overweight_risk_note)})"
                                } else ""
                                GroupedRow(title = "BMI", value = "%.1f%s".format(bmi, suffix), showChevron = false)
                            }
                        }
                        d.recommendedGain?.let { g ->
                            row {
                                GroupedRow(
                                    title = stringResource(S.f_recommended_gain),
                                    value = "${g.minKg}–${g.maxKg} kg",
                                    showChevron = false,
                                )
                            }
                        }
                        if (d.risk.reasons.isNotEmpty()) {
                            val riskSummary = d.risk.reasons.joinToString(" · ")
                            row {
                                GroupedRow(
                                    title = stringResource(S.f_risk_reasons),
                                    subtitle = riskSummary,
                                    showChevron = false,
                                )
                            }
                        }
                    }

                    val hasStoredAadhaar = w.aadhaarEncrypted != null
                    if (hasStoredAadhaar) {
                        InsetGroupedSection(header = stringResource(S.sec_id_docs)) {
                            row {
                                val displayed = if (shown && aadhaar != null) aadhaar.orEmpty() else "••••••••••••"
                                GroupedRow(
                                    title = stringResource(S.f_aadhaar),
                                    subtitle = displayed,
                                    showChevron = false,
                                    trailing = {
                                        Box(
                                            Modifier.pressScaleClickable(shape = CircleShape) {
                                                if (shown) {
                                                    shown = false
                                                    model.hide()
                                                } else {
                                                    shown = true
                                                    model.reveal()
                                                }
                                            }
                                                .background(colors.accentSoft)
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            PinkText(
                                                stringResource(if (shown) S.f_hide else S.f_show),
                                                style = PinkType.caption, color = colors.accentDeep,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }

                    AadhaarPhotos(container, model, w, showHeader = !hasStoredAadhaar)

                    val hasAnyPhoto = w.profilePhotoPath != null ||
                        w.aadhaarFrontPhotoPath != null ||
                        w.aadhaarBackPhotoPath != null ||
                        d.visits.any { it.usgEncryptedPhotoPath != null || it.reportPhotoPaths.isNotBlank() } ||
                        d.pnc.any { it.reportPhotoPaths.isNotBlank() } ||
                        d.delivery?.babies.orEmpty().any { b -> b.visits.any { it.reportPhotoPaths.isNotBlank() } }
                    if (syncSession.isSupabaseActive && syncSession.profile?.role == StaffRole.ANM && hasAnyPhoto) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CupertinoButton(
                                text = stringResource(R.string.sync_clear_cloud_photos_btn),
                                onClick = { showClearCloudPhotos = true },
                                modifier = Modifier.fillMaxWidth(),
                                kind = ButtonKind.SOFT,
                                enabled = !clearingCloudPhotos,
                            )
                            cloudPhotoMsg?.let { msg ->
                                PinkText(
                                    msg,
                                    style = PinkType.footnote,
                                    color = if (cloudPhotoErr) colors.highRisk.ink else colors.noRisk.ink,
                                )
                            }
                        }
                    }
                }

                1 -> {
                    val tdSummary = remember(d.visits) {
                        val recorded = d.visits
                            .filter { it.tdDoseGiven != TdDose.NONE }
                            .map { v -> "${pretty(v.tdDoseGiven)} · ${(v.tdDate ?: v.visitDate).displayDate()}" }
                        val complete = d.visits.any { it.tdDoseGiven == TdDose.TD_2 || it.tdDoseGiven == TdDose.TD_BOOSTER } ||
                            d.visits.count { it.tdDoseGiven == TdDose.TD_1 || it.tdDoseGiven == TdDose.TD_2 } >= 2
                        recorded to complete
                    }
                    val (recordedTd, tdComplete) = tdSummary
                    InsetGroupedSection(header = stringResource(S.sec_anc_schedule)) {
                        d.weightGainKg?.let { gain ->
                            row {
                                GroupedRow(
                                    title = stringResource(S.f_weight_gain),
                                    value = "%+.1f kg".format(gain),
                                    showChevron = false,
                                )
                            }
                        }
                        row {
                            GroupedRow(
                                title = stringResource(S.f_td_vaccination),
                                subtitle = recordedTd.takeIf { it.isNotEmpty() }?.joinToString("  •  "),
                                showChevron = false,
                                trailing = when {
                                    tdComplete -> { { Pill(stringResource(S.td_completed), colors.noRisk) } }
                                    recordedTd.isNotEmpty() && d.td.dose != TdDose.NONE && d.td.dueDate != null -> {
                                        {
                                            Pill(
                                                stringResource(S.td_next_due, pretty(d.td.dose), d.td.dueDate.displayDate()),
                                                colors.ancDue,
                                            )
                                        }
                                    }
                                    else -> null
                                },
                            )
                        }
                        d.ancWindows.forEach { win ->
                            row {
                                GroupedRow(
                                    title = "ANC ${win.window}",
                                    subtitle = "${win.start.displayDate()} – ${win.end.displayDate()}",
                                    showChevron = false,
                                    trailing = { Pill(pretty(win.state), dueTone(win.state)) },
                                )
                            }
                        }
                    }

                    if (w.status == PwStatus.ACTIVE_ANC) {
                        CupertinoButton(
                            stringResource(S.f_add_anc), { page = "anc" },
                            Modifier.fillMaxWidth(), ButtonKind.PRIMARY, icon = R.drawable.ic_plus,
                        )
                    }

                    if (d.visits.isEmpty()) {
                        Box(
                            Modifier.fillMaxWidth().clip(DetailCardShape)
                                .background(colors.surface).padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) { PinkText(stringResource(R.string.no_visits_yet), color = colors.textSecondary) }
                    } else {
                        val docOne = stringResource(R.string.visit_reports_badge_one)
                        val docManyFmt = stringResource(R.string.visit_reports_badge_many)
                        InsetGroupedSection(header = stringResource(S.sec_anc_history)) {
                            d.visits.forEach { v ->
                                val docCount = VisitPhotoPaths.count(v.reportPhotoPaths)
                                val docBadge = when (docCount) {
                                    0 -> null
                                    1 -> docOne
                                    else -> String.format(docManyFmt, docCount)
                                }
                                val metrics = listOfNotNull(
                                    v.hbGramsPerDl?.let { "Hb $it" },
                                    v.bpSystolic?.let { "BP $it/${v.bpDiastolic ?: "—"}" },
                                    v.weightKg?.let { "$it kg" },
                                    v.tdDoseGiven.takeIf { it != TdDose.NONE }
                                        ?.let { "${pretty(it)} ${(v.tdDate ?: v.visitDate).displayDate()}" },
                                    docBadge,
                                    v.dangerSignsNotes.takeIf { it.isNotBlank() },
                                    v.updatedByName.takeIf { it.isNotBlank() }?.let { "by $it" },
                                ).joinToString(" · ").ifBlank { null }
                                row {
                                    GroupedRow(
                                        title = "#${v.visitNumber} · ${v.visitDate.displayDate()}",
                                        subtitle = listOf("${v.pogWeeksAtVisit}w", metrics).filterNotNull().joinToString(" · "),
                                        onClick = { page = "anc:${v.id}" },
                                    )
                                }
                            }
                        }
                    }
                }

                2 -> {
                    val delivery = d.delivery
                    if (delivery == null) {
                        Box(
                            Modifier.fillMaxWidth().clip(DetailCardShape)
                                .background(colors.surface).padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) { PinkText(stringResource(R.string.no_delivery_yet), color = colors.textSecondary) }
                    } else {
                        InsetGroupedSection(header = stringResource(S.sec_delivery)) {
                            detailLine(S.f_deliveryDate, delivery.outcome.deliveryDate)
                            detailLine(S.f_deliveryPlace, delivery.outcome.deliveryPlace)
                            detailLine(S.f_deliveryMode, delivery.outcome.deliveryMode)
                            detailLine(S.f_outcomeType, delivery.outcome.outcomeType)
                        }
                    }

                    val postDocOne = stringResource(R.string.visit_reports_badge_one)
                    val postDocManyFmt = stringResource(R.string.visit_reports_badge_many)
                    if (d.pnc.isNotEmpty()) {
                        InsetGroupedSection(header = stringResource(S.sec_pnc_schedule)) {
                            d.pnc.forEach { v ->
                                val state = container.rules.followUpState(v.status, v.scheduledDate, today)
                                val docCount = VisitPhotoPaths.count(v.reportPhotoPaths)
                                val docBadge = when (docCount) {
                                    0 -> null
                                    1 -> postDocOne
                                    else -> String.format(postDocManyFmt, docCount)
                                }
                                row {
                                    val pncSub = listOfNotNull(
                                        v.actualVisitDate?.displayDate() ?: v.scheduledDate.displayDate(),
                                        docBadge,
                                        v.updatedByName.takeIf { it.isNotBlank() }?.let { "by $it" },
                                    ).joinToString(" · ")
                                    GroupedRow(
                                        title = "PNC Day ${v.dayNumber}",
                                        subtitle = pncSub,
                                        trailing = { Pill(pretty(state), dueTone(state)) },
                                        onClick = { page = "pnc:${v.id}" },
                                    )
                                }
                            }
                        }
                    }

                    delivery?.babies.orEmpty().forEach { record ->
                        InsetGroupedSection(header = "${record.baby.label} · ${pretty(record.baby.outcomeType)}") {
                            record.visits.forEach { v ->
                                val state = container.rules.followUpState(v.status, v.scheduledDate, today)
                                val docCount = VisitPhotoPaths.count(v.reportPhotoPaths)
                                val docBadge = when (docCount) {
                                    0 -> null
                                    1 -> postDocOne
                                    else -> String.format(postDocManyFmt, docCount)
                                }
                                row {
                                    val sub = listOfNotNull(
                                        v.actualVisitDate?.displayDate() ?: v.scheduledDate.displayDate(),
                                        if (v.jointAnmCho) stringResource(S.f_joint) else null,
                                        docBadge,
                                        v.updatedByName.takeIf { it.isNotBlank() }?.let { "by $it" },
                                    ).joinToString(" · ")
                                    GroupedRow(
                                        title = "HBNC Day ${v.dayNumber}",
                                        subtitle = sub,
                                        trailing = { Pill(pretty(state), dueTone(state)) },
                                        onClick = { page = "hbnc:${v.id}" },
                                    )
                                }
                            }
                        }
                    }
                }

                else -> ChildAndVaccineTab(
                    container = container,
                    detail = d,
                    today = today,
                    onJumpToDeliveryTab = { tab = 2 },
                )
            }
            }
            }
            }
        }
    }

    ProfilePhotoSheet(
        visible = profileSheet,
        onDismiss = { profileSheet = false },
        container = container,
        model = model,
        woman = w,
    )

    if (showDeleteMother && canDeleteMother) {
        val deleteFailText = stringResource(R.string.pw_delete_failed)
        CupertinoSheet(
            visible = true,
            onDismiss = { if (!deletingMother) showDeleteMother = false },
            title = stringResource(R.string.pw_delete_title, w.name),
        ) {
            PinkText(
                stringResource(R.string.pw_delete_body),
                style = PinkType.footnote,
                color = colors.textSecondary,
            )
            deleteMotherError?.let { err ->
                PinkText(err, style = PinkType.footnote, color = colors.highRisk.ink)
            }
            if (deletingMother) {
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), Alignment.Center) {
                    CupertinoSpinner(size = 24.dp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    { showDeleteMother = false },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                    enabled = !deletingMother,
                )
                CupertinoButton(
                    stringResource(R.string.pw_delete_confirm),
                    {
                        if (deletingMother || !SyncManager.canDeleteMother(syncSession)) return@CupertinoButton
                        deletingMother = true
                        deleteMotherError = null
                        val photoFiles = (
                            listOfNotNull(
                                w.profilePhotoPath,
                                w.aadhaarFrontPhotoPath,
                                w.aadhaarBackPhotoPath,
                            ) + d.visits.flatMap { v ->
                                listOfNotNull(v.usgEncryptedPhotoPath) + VisitPhotoPaths.parse(v.reportPhotoPaths)
                            } + d.pnc.flatMap { v ->
                                VisitPhotoPaths.parse(v.reportPhotoPaths)
                            } + d.delivery?.babies.orEmpty().flatMap { b ->
                                b.visits.flatMap { v -> VisitPhotoPaths.parse(v.reportPhotoPaths) }
                            }
                        ).distinct()
                        val targetPwId = w.id
                        val isSupabaseAnm = syncSession.isSupabaseActive && syncSession.profile?.role == StaffRole.ANM
                        detailScope.launch {
                            val res = runCatching {
                                withContext(Dispatchers.IO) {
                                    if (isSupabaseAnm) {
                                        // Best-effort cloud photo cleanup before tombstoning locally.
                                        runCatching { container.syncManager.deleteCloudPhotosForWoman(targetPwId) }
                                    }
                                    val now = System.currentTimeMillis()
                                    val actor = container.syncSession.actorDisplayName()
                                    container.database.syncDao().softDeleteWomanCascade(targetPwId, now, actor)
                                    for (photoName in photoFiles) {
                                        runCatching { container.photos.delete(photoName) }
                                    }
                                    if (isSupabaseAnm) {
                                        container.syncManager.onLocalDataChanged()
                                    }
                                }
                            }
                            deletingMother = false
                            if (res.isSuccess) {
                                showDeleteMother = false
                                onBack()
                            } else {
                                deleteMotherError = res.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                                    ?: deleteFailText
                            }
                        }
                    },
                    Modifier.weight(1f),
                    ButtonKind.DESTRUCTIVE,
                    enabled = !deletingMother,
                )
            }
        }
    }

    if (showClearCloudPhotos) {
        val clearedFmt = stringResource(R.string.sync_clear_cloud_photos_done)
        val noneText = stringResource(R.string.sync_clear_cloud_photos_none)
        CupertinoSheet(
            visible = true,
            onDismiss = { if (!clearingCloudPhotos) showClearCloudPhotos = false },
            title = stringResource(R.string.sync_clear_cloud_photos_title),
        ) {
            PinkText(
                stringResource(R.string.sync_clear_cloud_photos_body),
                style = PinkType.footnote,
                color = colors.textSecondary,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    { showClearCloudPhotos = false },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                    enabled = !clearingCloudPhotos,
                )
                CupertinoButton(
                    stringResource(R.string.sync_clear_cloud_photos_btn),
                    {
                        clearingCloudPhotos = true
                        showClearCloudPhotos = false
                        detailScope.launch {
                            val res = container.syncManager.deleteCloudPhotosForWoman(w.id)
                            clearingCloudPhotos = false
                            if (res.isSuccess) {
                                val count = res.getOrDefault(0)
                                cloudPhotoErr = false
                                cloudPhotoMsg = if (count > 0) String.format(clearedFmt, count) else noneText
                            } else {
                                cloudPhotoErr = true
                                cloudPhotoMsg = res.exceptionOrNull()?.message ?: "Failed to remove cloud photo copy."
                            }
                        }
                    },
                    Modifier.weight(1f),
                    ButtonKind.DESTRUCTIVE,
                    enabled = !clearingCloudPhotos,
                )
            }
        }
    }

    // Status picker sheet
    val hasDelivery = d.delivery != null
    val choices = remember(hasDelivery, w.status) {
        val current = if (!hasDelivery) PwStatus.ACTIVE_ANC else PwStatus.DELIVERED_PNC_HBNC
        val ending = if (!hasDelivery) listOf(PwStatus.ABORTION, PwStatus.MIGRATED_OUT, PwStatus.CLOSED)
        else listOf(PwStatus.MIGRATED_OUT, PwStatus.CLOSED)
        (ending + current).filter { it != w.status }
    }

    CupertinoSheet(visible = statusSheet, onDismiss = { statusSheet = false }, title = stringResource(S.f_change_status)) {
        InsetGroupedSection {
            choices.forEach { status ->
                row {
                    GroupedRow(title = pretty(status)) {
                        statusSheet = false
                        statusDate = today
                        statusNotes = ""
                        pendingStatus = status
                    }
                }
            }
        }
    }

    // Status confirmation + status-change date sheet
    pendingStatus?.let { status ->
        CupertinoSheet(
            visible = true,
            onDismiss = { pendingStatus = null },
            title = stringResource(R.string.status_confirm, pretty(status)),
        ) {
            InsetGroupedSection {
                row {
                    CupertinoDateFieldRow(
                        label = stringResource(S.f_status_date),
                        value = statusDate,
                        onValueChange = { if (it != null) statusDate = it },
                        optional = false,
                        minDate = w.lmpDate,
                        maxDate = today,
                    )
                }
                row {
                    CupertinoTextField(
                        value = statusNotes,
                        onValueChange = { statusNotes = it },
                        label = stringResource(S.f_status_notes),
                        inline = true,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel), { pendingStatus = null },
                    Modifier.weight(1f), ButtonKind.SOFT,
                )
                CupertinoButton(
                    stringResource(R.string.confirm),
                    {
                        model.changeStatus(status, statusNotes.trim(), statusDate)
                        pendingStatus = null
                    },
                    Modifier.weight(1f), ButtonKind.PRIMARY,
                )
            }
        }
    }
}
