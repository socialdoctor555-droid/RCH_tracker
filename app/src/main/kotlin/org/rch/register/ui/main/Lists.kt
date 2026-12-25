package org.rch.register.ui.main

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rch.register.R
import org.rch.register.data.repository.Kpi
import org.rch.register.data.repository.PwSummary
import org.rch.register.di.AppContainer
import org.rch.register.ui.viewmodel.DashboardViewModel
import org.rch.register.ui.viewmodel.PwListViewModel
import org.rch.register.ui.viewmodel.ViewModels

fun Kpi.label(): Int = when (this) {
    Kpi.ANC_DUE -> R.string.kpi_anc_due
    Kpi.ANC_MISSED -> R.string.kpi_anc_missed
    Kpi.DELIVERY_DUE -> R.string.kpi_delivery_due
    Kpi.HIGH_RISK -> R.string.kpi_high_risk
    Kpi.PNC_DUE -> R.string.kpi_pnc_due
    Kpi.HBNC_DUE -> R.string.kpi_hbnc_due
}

@Composable
fun Dashboard(container: AppContainer, onKpi: (Kpi) -> Unit, onWoman: (Long) -> Unit, modifier: Modifier) {
    val model: DashboardViewModel = viewModel(factory = ViewModels.dashboard(container))
    val query by model.query.collectAsStateWithLifecycle()
    val results by model.results.collectAsStateWithLifecycle()
    val counts by model.counts.collectAsStateWithLifecycle()
    Column(modifier.padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = query, onValueChange = { model.query.value = it }, singleLine = true,
            label = { Text(stringResource(R.string.search_hint)) }, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        if (query.isNotBlank()) PwList(results, onWoman, Modifier.fillMaxSize())
        else LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 88.dp),
        ) {
            items(Kpi.entries) { kpi ->
                Card(onClick = { onKpi(kpi) }, modifier = Modifier.heightIn(min = 130.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("${counts[kpi] ?: 0}", style = MaterialTheme.typography.displaySmall)
                        Text(stringResource(kpi.label()))
                    }
                }
            }
        }
    }
}

@Composable
fun FilteredList(container: AppContainer, areaId: Long?, kpi: Kpi?, onWoman: (Long) -> Unit, modifier: Modifier) {
    val model: PwListViewModel = viewModel(key = "list-$areaId-$kpi", factory = ViewModels.list(container, areaId, kpi))
    val women by model.women.collectAsStateWithLifecycle()
    PwList(women, onWoman, modifier)
}

@Composable
private fun PwList(women: List<PwSummary>, onWoman: (Long) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    if (women.isEmpty()) {
        Text(stringResource(R.string.empty_list), modifier.padding(16.dp))
        return
    }
    LazyColumn(modifier) {
        items(women, key = { it.woman.id }) { item ->
            val badges = listOfNotNull(
                stringResource(if (item.highRisk) R.string.badge_red else R.string.badge_green),
                if (item.ancMissed) stringResource(R.string.badge_missed) else null,
                if (item.ancDue) stringResource(R.string.badge_due) else null,
                if (item.deliveryDue) stringResource(R.string.badge_delivery) else null,
                if (item.pncDue) stringResource(R.string.badge_pnc) else null,
                if (item.hbncDueBabies > 0) stringResource(R.string.badge_hbnc) else null,
            )
            ListItem(
                modifier = Modifier.clickable { onWoman(item.woman.id) },
                headlineContent = { Text(item.woman.name) },
                supportingContent = {
                    Column {
                        Text(stringResource(R.string.row_info, item.woman.husbandOrGuardianName, item.weeks))
                        Text(badges.joinToString(" · "),
                            color = if (item.highRisk) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary)
                    }
                },
                trailingContent = {
                    if (item.woman.mobileNumber.isNotBlank()) IconButton({
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", item.woman.mobileNumber, null)))
                        } catch (e: ActivityNotFoundException) {
                            // Tablets without a dialler have nothing to open.
                        }
                    }) { Icon(Icons.Filled.Call, stringResource(R.string.call)) }
                },
            )
            HorizontalDivider()
        }
    }
}
