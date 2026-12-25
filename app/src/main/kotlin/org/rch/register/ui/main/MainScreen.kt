package org.rch.register.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.rch.register.R
import org.rch.register.data.repository.Kpi
import org.rch.register.di.AppContainer
import org.rch.register.ui.viewmodel.ViewModels

/** Routes: home, areas, settings, area:<id>, kpi:<name>. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(container: AppContainer) {
    var route by rememberSaveable { mutableStateOf("home") }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val areaModel: org.rch.register.ui.viewmodel.AreaViewModel = viewModel(factory = ViewModels.areas(container))
    val areas by areaModel.areas.collectAsStateWithLifecycle()
    val openWoman: (Long) -> Unit = { route = "pw:$it" }
    fun go(target: String) {
        route = target
        scope.launch { drawer.close() }
    }
    BackHandler(route != "home" || drawer.isOpen) { go(if (drawer.isOpen) route else "home") }

    val kpi = if (route.startsWith("kpi:")) Kpi.valueOf(route.removePrefix("kpi:")) else null
    val areaId = if (route.startsWith("area:")) route.removePrefix("area:").toLong() else null
    val title = when {
        kpi != null -> stringResource(kpi.label())
        areaId != null -> areas.firstOrNull { it.id == areaId }?.name.orEmpty()
        route == "new" -> stringResource(R.string.add_woman)
        route.startsWith("pw:") -> stringResource(R.string.app_name)
        route == "areas" -> stringResource(R.string.areas_manage)
        route == "settings" -> stringResource(R.string.settings)
        else -> stringResource(R.string.dashboard_title)
    }

    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                NavigationDrawerItem({ Text(stringResource(R.string.dashboard_title)) }, route == "home", { go("home") })
                HorizontalDivider()
                for (area in areas) {
                    NavigationDrawerItem({ Text(area.name) }, areaId == area.id, { go("area:${area.id}") })
                }
                HorizontalDivider()
                NavigationDrawerItem({ Text(stringResource(R.string.areas_manage)) }, route == "areas", { go("areas") })
            }
        }
    }) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        if (route == "home") IconButton({ scope.launch { drawer.open() } }) {
                            Icon(Icons.Filled.Menu, stringResource(R.string.menu))
                        } else IconButton({ go("home") }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                    },
                    actions = {
                        IconButton({ go("settings") }) {
                            Icon(Icons.Filled.Settings, stringResource(R.string.settings))
                        }
                    },
                )
            },
            floatingActionButton = {
                if (route == "home") FloatingActionButton({ go("new") }) {
                    Icon(Icons.Filled.Add, stringResource(R.string.add_woman))
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            val modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()
            when {
                route == "new" -> WomanForm(container, null, modifier) { go("home") }
                route.startsWith("pw:") -> DetailScreen(container, route.removePrefix("pw:").toLong(), modifier)
                route == "areas" -> AreasScreen(areaModel, areas, modifier)
                route == "settings" -> SettingsScreen(container, modifier)
                kpi != null || areaId != null -> FilteredList(container, areaId, kpi, openWoman, modifier)
                else -> Dashboard(container, { go("kpi:${it.name}") }, openWoman, modifier)
            }
        }
    }
}
