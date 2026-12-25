package org.rch.register.ui.main

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rch.register.R
import org.rch.register.data.db.AreaEntity
import org.rch.register.di.AppContainer
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.viewmodel.AreaViewModel
import org.rch.register.ui.viewmodel.BackupViewModel
import org.rch.register.ui.viewmodel.ViewModels
import java.time.LocalDate

@Composable
fun AreasScreen(model: AreaViewModel, areas: List<AreaEntity>, modifier: Modifier) {
    var name by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf(0L) }
    val failed by model.failed.collectAsStateWithLifecycle()
    val colors = Pink.colors

    FormColumn(modifier) {
        InsetGroupedSection(header = stringResource(R.string.area_editor_header)) {
            row {
                CupertinoTextField(
                    value = name,
                    onValueChange = { name = it; model.clearError() },
                    label = stringResource(R.string.area_name),
                    inline = true,
                    error = if (failed) stringResource(R.string.area_error) else null,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (editingId != 0L) {
                CupertinoButton(
                    stringResource(R.string.action_cancel), { editingId = 0; name = ""; model.clearError() },
                    Modifier.weight(1f), ButtonKind.SOFT,
                )
            }
            CupertinoButton(
                text = stringResource(if (editingId == 0L) R.string.area_add else R.string.action_save),
                onClick = {
                    val old = areas.firstOrNull { it.id == editingId }
                    model.save(old?.copy(name = name) ?: AreaEntity(name = name, createdAt = 0)) {
                        name = ""
                        editingId = 0
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = name.isNotBlank(),
            )
        }

        if (areas.isNotEmpty()) {
            InsetGroupedSection(header = stringResource(R.string.area_list_header)) {
                areas.forEach { area ->
                    row(58.dp) {
                        GroupedRow(
                            title = displayName(area.name),
                            icon = R.drawable.ic_location,
                            showChevron = false,
                            trailing = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        Modifier.pressScaleClickable(shape = CircleShape) {
                                            editingId = area.id; name = area.name; model.clearError()
                                        }.background(colors.accentSoft).padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) { PinkText(stringResource(R.string.area_rename), style = PinkType.caption, color = colors.accentDeep) }
                                    Box(
                                        Modifier.pressScaleClickable(shape = CircleShape) { model.delete(area) }
                                            .background(colors.highRisk.fill).padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) { PinkText(stringResource(R.string.action_delete), style = PinkType.caption, color = colors.highRisk.ink) }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(container: AppContainer, modifier: Modifier) {
    val model: BackupViewModel = viewModel(factory = ViewModels.backup(container))
    val busy by model.busy.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val themeStore = LocalThemeStore.current
    val colors = Pink.colors
    // Only the chosen file is saved across a re-lock, never the password.
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var restoring by rememberSaveable { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    fun reset() { done = false; model.clearError() }

    val create = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) {
        if (it != null) { restoring = false; target = it.toString() }
    }
    val open = rememberLauncherForActivityResult(OpenDocument()) {
        if (it != null) { restoring = true; target = it.toString() }
    }
    val csv = rememberLauncherForActivityResult(CreateDocument("text/csv")) {
        if (it != null) model.exportCsv(it) { done = true }
    }

    FormColumn(modifier) {
        InsetGroupedSection(header = stringResource(R.string.theme_header)) {
            row {
                Box(Modifier.padding(12.dp)) {
                    val modes = ThemeMode.entries
                    CupertinoSegmentedControl(
                        options = listOf(
                            stringResource(R.string.theme_light),
                            stringResource(R.string.theme_dark),
                            stringResource(R.string.theme_system),
                        ),
                        selected = modes.indexOf(themeStore.mode),
                        onSelect = { themeStore.mode = modes[it] },
                    )
                }
            }
        }

        InsetGroupedSection(header = stringResource(R.string.backup_header)) {
            row {
                Box(Modifier.padding(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CupertinoButton(
                            stringResource(R.string.backup_create),
                            { reset(); create.launch("janani-${LocalDate.now()}.rchbak") },
                            Modifier.fillMaxWidth(), ButtonKind.PRIMARY, enabled = !busy,
                        )
                        CupertinoButton(
                            stringResource(R.string.backup_restore),
                            { reset(); open.launch(arrayOf("*/*")) },
                            Modifier.fillMaxWidth(), ButtonKind.SOFT, enabled = !busy,
                        )
                    }
                }
            }
        }

        InsetGroupedSection(header = stringResource(R.string.export_header)) {
            row {
                Box(Modifier.padding(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CupertinoButton(
                            stringResource(R.string.csv_export),
                            { reset(); csv.launch("janani-register-${LocalDate.now()}.csv") },
                            Modifier.fillMaxWidth(), ButtonKind.SOFT, enabled = !busy,
                        )
                        PinkText(stringResource(R.string.csv_warning), style = PinkType.footnote, color = colors.textSecondary)
                    }
                }
            }
        }

        if (busy) Box(Modifier.fillMaxWidth(), Alignment.Center) { CupertinoSpinner() }
        if (done) PinkText(stringResource(R.string.done), style = PinkType.headline, color = colors.noRisk.ink)
        if (failed) PinkText(stringResource(R.string.failed), style = PinkType.footnote, color = colors.highRisk.ink)
    }

    val file = target ?: return
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    fun close() { target = null; password = ""; again = "" }

    CupertinoSheet(
        visible = true,
        onDismiss = ::close,
        title = stringResource(if (restoring) R.string.backup_restore else R.string.backup_create),
    ) {
        PinkText(
            stringResource(if (restoring) R.string.restore_warning else R.string.password_lost),
            style = PinkType.footnote,
            color = if (restoring) colors.highRisk.ink else colors.textSecondary,
        )
        CupertinoTextField(
            value = password, onValueChange = { password = it },
            label = stringResource(R.string.password),
            visualTransformation = PasswordVisualTransformation(),
        )
        if (!restoring) {
            CupertinoTextField(
                value = again, onValueChange = { again = it },
                label = stringResource(R.string.password_again),
                visualTransformation = PasswordVisualTransformation(),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(stringResource(R.string.action_cancel), ::close, Modifier.weight(1f), ButtonKind.SOFT)
            CupertinoButton(
                text = stringResource(if (restoring) R.string.backup_restore else R.string.backup_create),
                onClick = {
                    val chars = password.toCharArray()
                    if (restoring) model.restore(file.toUri(), chars) { done = true }
                    else model.backup(file.toUri(), chars) { done = true }
                    close()
                },
                modifier = Modifier.weight(1f),
                kind = if (restoring) ButtonKind.DESTRUCTIVE else ButtonKind.PRIMARY,
                enabled = password.length >= 8 && (restoring || password == again),
            )
        }
    }
}
