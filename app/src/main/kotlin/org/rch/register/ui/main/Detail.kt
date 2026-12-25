package org.rch.register.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rch.register.R
import org.rch.register.R.string as S
import org.rch.register.di.AppContainer
import org.rch.register.domain.PwStatus
import org.rch.register.ui.viewmodel.PwDetailViewModel
import org.rch.register.ui.viewmodel.ViewModels
import java.time.LocalDate

@Composable
private fun Line(label: Int, value: Any?) {
    val shown = when (value) {
        null, "", false -> return
        true -> "Yes"
        is LocalDate -> value.show()
        else -> pretty(value)
    }
    Text(stringResource(label) + ": " + shown)
}

@Composable
fun DetailScreen(container: AppContainer, pwId: Long, modifier: Modifier) {
    val model: PwDetailViewModel = viewModel(key = "pw-$pwId", factory = ViewModels.detail(container, pwId))
    val detail by model.detail.collectAsStateWithLifecycle()
    val aadhaar by model.aadhaar.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    // "", "edit", "anc", "delivery", "pnc:<id>" or "hbnc:<id>"
    var page by rememberSaveable { mutableStateOf("") }
    var statusMenu by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PwStatus?>(null) }
    var shown by remember { mutableStateOf(false) }
    val d = detail ?: return
    val w = d.woman
    val close: () -> Unit = { page = ""; model.clearError() }
    BackHandler(page.isNotEmpty()) { close() }
    LaunchedEffect(w.aadhaarEncrypted) { model.hide(); model.reveal() }

    when {
        page == "edit" -> WomanForm(container, w, modifier, close)
        page == "anc" -> AncForm(model, null, failed, modifier, close)
        page.startsWith("anc:") -> d.visits.firstOrNull { "anc:${it.id}" == page }
            ?.let { AncForm(model, it, failed, modifier, close) }
        page == "delivery" -> DeliveryForm(model, w, failed, modifier, close)
        page.startsWith("pnc:") -> d.pnc.firstOrNull { "pnc:${it.id}" == page }
            ?.let { PncForm(model, it, modifier, close) }
        page.startsWith("hbnc:") -> d.delivery?.babies?.flatMap { it.visits }
            ?.firstOrNull { "hbnc:${it.id}" == page }?.let { HbncForm(model, it, modifier, close) }
        else -> FormColumn(modifier) {
            Text(w.name, style = MaterialTheme.typography.headlineSmall)
            Text("${d.weeks} weeks · EDD ${d.edd.show()} · ${pretty(w.status)}")
            Text(stringResource(if (d.risk.isHighRisk) S.badge_red else S.badge_green),
                color = if (d.risk.isHighRisk) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            for (alert in d.risk.alerts) Text(pretty(alert), color = MaterialTheme.colorScheme.error)
            Row {
                TextButton({ page = "edit" }) { Text(stringResource(S.f_edit)) }
                if (w.status == PwStatus.ACTIVE_ANC) {
                    TextButton({ page = "delivery" }) { Text(stringResource(S.f_record_delivery)) }
                }
            }
            Box {
                TextButton({ statusMenu = true }) { Text(stringResource(S.f_change_status)) }
                DropdownMenu(statusMenu, { statusMenu = false }) {
                    val current = if (d.delivery == null) PwStatus.ACTIVE_ANC else PwStatus.DELIVERED_PNC_HBNC
                    val ending = if (d.delivery == null)
                        listOf(PwStatus.ABORTION, PwStatus.MIGRATED_OUT, PwStatus.CLOSED)
                    else listOf(PwStatus.MIGRATED_OUT, PwStatus.CLOSED)
                    for (status in (ending + current).filter { it != w.status }) {
                        DropdownMenuItem({ Text(pretty(status)) }, {
                            pending = status
                            statusMenu = false
                        })
                    }
                }
            }
            pending?.let { status ->
                AlertDialog(
                    onDismissRequest = { pending = null },
                    text = { Text(stringResource(R.string.status_confirm, pretty(status))) },
                    confirmButton = {
                        TextButton({ model.changeStatus(status, ""); pending = null }) {
                            Text(stringResource(R.string.confirm))
                        }
                    },
                    dismissButton = {
                        TextButton({ pending = null }) { Text(stringResource(R.string.action_cancel)) }
                    },
                )
            }
            TabRow(tab) {
                listOf(S.f_tab_profile, S.f_tab_anc, S.f_tab_after).forEachIndexed { i, label ->
                    Tab(tab == i, { tab = i; shown = false }, text = { Text(stringResource(label)) })
                }
            }
            when (tab) {
                0 -> {
                    Line(S.f_husbandOrGuardianName, w.husbandOrGuardianName)
                    Line(S.f_ageYears, w.ageYears)
                    Line(S.f_mobileNumber, w.mobileNumber)
                    Line(S.f_rchMcpId, w.rchMcpId)
                    Line(S.f_caste, w.caste)
                    Line(S.f_registrationDate, w.registrationDate)
                    Line(S.f_lmpDate, w.lmpDate)
                    Line(S.f_bloodGroup, w.bloodGroup)
                    Line(S.f_hivStatus, w.hivStatus)
                    Line(S.f_hbsAgStatus, w.hbsAgStatus)
                    Line(S.f_syphilisVdrlStatus, w.syphilisVdrlStatus)
                    Text("G${w.gravida} P${w.para} L${w.livingChildren} A${w.abortions}")
                    d.bmi?.let {
                        Text("BMI %.1f".format(it) +
                            if (it >= container.rules.config.bmiRiskNote) " (overweight risk)" else "")
                    }
                    d.recommendedGain?.let { Text("Total gain ${it.minKg}–${it.maxKg} kg") }
                    if (d.risk.flags.isNotEmpty()) Text(d.risk.flags.joinToString { pretty(it) })
                    aadhaar?.let { number ->
                        val masked = "•".repeat((number.length - 4).coerceAtLeast(0)) + number.takeLast(4)
                        Text("Aadhaar: " + if (shown) number else masked)
                        TextButton({ shown = !shown }) {
                            Text(stringResource(if (shown) S.f_hide else S.f_show))
                        }
                    }
                    AadhaarPhotos(container, model, w)
                }
                1 -> {
                    d.weightGainKg?.let { Text("Weight gain %.1f kg".format(it)) }
                    Text("Td: ${pretty(d.td.dose)} ${d.td.dueDate?.show().orEmpty()}")
                    for (win in d.ancWindows) Text("ANC ${win.window}: ${pretty(win.state)} · ${win.start.show()}")
                    if (w.status == PwStatus.ACTIVE_ANC) {
                        Button({ page = "anc" }) { Text(stringResource(S.f_add_anc)) }
                    }
                    for (v in d.visits) Card(Modifier.fillMaxWidth().clickable { page = "anc:${v.id}" }) {
                        Column(Modifier.padding(12.dp)) {
                            Text("#${v.visitNumber} · ${v.visitDate.show()} · ${v.pogWeeksAtVisit} weeks")
                            Line(S.f_hbGramsPerDl, v.hbGramsPerDl)
                            v.bpSystolic?.let { Text("BP $it/${v.bpDiastolic ?: "—"}") }
                            Line(S.f_weightKg, v.weightKg)
                            Line(S.f_dangerSignsNotes, v.dangerSignsNotes)
                        }
                    }
                }
                else -> {
                    d.delivery?.let { record ->
                        Line(S.f_deliveryDate, record.outcome.deliveryDate)
                        Line(S.f_deliveryPlace, record.outcome.deliveryPlace)
                        Line(S.f_outcomeType, record.outcome.outcomeType)
                    }
                    for (v in d.pnc) {
                        val state = container.rules.followUpState(v.status, v.scheduledDate, LocalDate.now())
                        Text("PNC day ${v.dayNumber} · ${v.scheduledDate.show()} · ${pretty(state)}",
                            Modifier.fillMaxWidth().clickable { page = "pnc:${v.id}" }.padding(vertical = 12.dp))
                    }
                    for (record in d.delivery?.babies.orEmpty()) {
                        HorizontalDivider()
                        Text("${record.baby.label} · ${pretty(record.baby.outcomeType)}")
                        for (v in record.visits) {
                            val state = container.rules.followUpState(v.status, v.scheduledDate, LocalDate.now())
                            Text("HBNC day ${v.dayNumber} · ${v.scheduledDate.show()} · ${pretty(state)}",
                                Modifier.fillMaxWidth().clickable { page = "hbnc:${v.id}" }.padding(vertical = 12.dp))
                            if (v.jointAnmCho) Text(stringResource(S.f_joint),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
