package org.rch.register.ui.main

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import org.rch.register.ui.viewmodel.AreaViewModel
import org.rch.register.ui.viewmodel.BackupViewModel
import org.rch.register.ui.viewmodel.ViewModels
import java.time.LocalDate

@Composable
fun AreasScreen(model: AreaViewModel, areas: List<AreaEntity>, modifier: Modifier) {
    var name by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf(0L) }
    val failed by model.failed.collectAsStateWithLifecycle()
    Column(modifier.padding(16.dp)) {
        OutlinedTextField(name, { name = it; model.clearError() }, singleLine = true,
            label = { Text(stringResource(R.string.area_name)) }, modifier = Modifier.fillMaxWidth())
        Button(
            enabled = name.isNotBlank(),
            onClick = {
                val old = areas.firstOrNull { it.id == editingId }
                model.save(old?.copy(name = name) ?: AreaEntity(name = name, createdAt = 0)) {
                    name = ""
                    editingId = 0
                }
            },
        ) { Text(stringResource(if (editingId == 0L) R.string.area_add else R.string.action_save)) }
        if (failed) Text(stringResource(R.string.area_error), color = MaterialTheme.colorScheme.error)
        LazyColumn {
            items(areas, key = { it.id }) { area ->
                ListItem(
                    headlineContent = { Text(area.name) },
                    trailingContent = {
                        Row {
                            TextButton({ editingId = area.id; name = area.name }) {
                                Text(stringResource(R.string.area_rename))
                            }
                            TextButton({ model.delete(area) }) { Text(stringResource(R.string.action_delete)) }
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun SettingsScreen(container: AppContainer, modifier: Modifier) {
    val model: BackupViewModel = viewModel(factory = ViewModels.backup(container))
    val busy by model.busy.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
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

    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val full = Modifier.fillMaxWidth()
        Button({ reset(); create.launch("rch-${LocalDate.now()}.rchbak") }, full, !busy) {
            Text(stringResource(R.string.backup_create))
        }
        OutlinedButton({ reset(); open.launch(arrayOf("*/*")) }, full, !busy) {
            Text(stringResource(R.string.backup_restore))
        }
        OutlinedButton({ reset(); csv.launch("rch-register-${LocalDate.now()}.csv") }, full, !busy) {
            Text(stringResource(R.string.csv_export))
        }
        Text(stringResource(R.string.csv_warning))
        if (busy) LinearProgressIndicator(full)
        if (done) Text(stringResource(R.string.done))
        if (failed) Text(stringResource(R.string.failed), color = MaterialTheme.colorScheme.error)
    }

    val file = target ?: return
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    fun close() { target = null; password = ""; again = "" }
    AlertDialog(
        onDismissRequest = ::close,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (restoring) R.string.restore_warning else R.string.password_lost))
                OutlinedTextField(password, { password = it }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.password)) })
                if (!restoring) OutlinedTextField(again, { again = it }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.password_again)) })
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.length >= 8 && (restoring || password == again),
                onClick = {
                    val chars = password.toCharArray()
                    if (restoring) model.restore(file.toUri(), chars) { done = true }
                    else model.backup(file.toUri(), chars) { done = true }
                    close()
                },
            ) { Text(stringResource(if (restoring) R.string.backup_restore else R.string.backup_create)) }
        },
        dismissButton = { TextButton(::close) { Text(stringResource(R.string.action_cancel)) } },
    )
}
