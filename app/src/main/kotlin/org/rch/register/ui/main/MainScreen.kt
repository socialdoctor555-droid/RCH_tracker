package org.rch.register.ui.main

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rch.register.R
import org.rch.register.data.db.AreaEntity
import org.rch.register.data.repository.Kpi
import org.rch.register.data.sync.StaffRole
import org.rch.register.data.sync.LoginMethod
import org.rch.register.data.sync.ChildHealth
import org.rch.register.data.sync.ChildImmunizationAlert
import org.rch.register.data.sync.DashboardImmunizationStats
import org.rch.register.data.sync.NotificationFeedStore
import org.rch.register.data.sync.ProfileActivityState
import org.rch.register.data.sync.SyncMode
import org.rch.register.data.sync.SyncRunState
import org.rch.register.data.sync.SyncSessionState
import org.rch.register.di.AppContainer
import org.rch.register.domain.JananiEnrollment
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.viewmodel.AreaViewModel
import org.rch.register.ui.viewmodel.ViewModels
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val DRAWER_WIDTH = 300.dp
private fun routeDepth(r: String): Int = when {
    r == "home" -> 0
    r.startsWith("pw:") -> 2
    else -> 1
}

private val DialogCardShape = RoundedCornerShape(26.dp)
private val SidebarShape = RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp)
private val LogoShape = RoundedCornerShape(12.dp)
private val SidebarAreaShape = RoundedCornerShape(18.dp)
private val SidebarRowShape = RoundedCornerShape(14.dp)
private val SidebarCountStyle = PinkType.caption.copy(fontFeatureSettings = "tnum")

/** Routes: home, areas, settings, area:<id>, kpi:<name>. */
@Composable
fun MainScreen(
    container: AppContainer,
    unlockSession: Int = 0,
    incomingSyncUri: Uri? = null,
    onConsumeIncomingSyncUri: () -> Unit = {},
) {
    val motionLevel = container.motionStore.level
    val blurEnabled = container.motionStore.blurEnabled
    CompositionLocalProvider(
        LocalMotionLevel provides motionLevel,
        LocalBlurEnabled provides blurEnabled,
    ) {
    MainScreenBody(
        container = container,
        unlockSession = unlockSession,
        incomingSyncUri = incomingSyncUri,
        onConsumeIncomingSyncUri = onConsumeIncomingSyncUri,
    )
    }
}

@Composable
private fun MainScreenBody(
    container: AppContainer,
    unlockSession: Int,
    incomingSyncUri: Uri?,
    onConsumeIncomingSyncUri: () -> Unit,
) {
    val motionLevel = LocalMotionLevel.current
    val blurEnabled = LocalBlurEnabled.current
    var route by rememberSaveable { mutableStateOf("home") }
    var drawerOpen by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val areaModel: AreaViewModel = viewModel(factory = ViewModels.areas(container))
    val areas by areaModel.areas.collectAsStateWithLifecycle()
    val perArea by areaModel.womenPerArea.collectAsStateWithLifecycle()
    val autoBackupState by container.autoBackup.state.collectAsStateWithLifecycle()
    val syncSession by container.syncSession.state.collectAsStateWithLifecycle()
    val profileActivity by container.profileActivity.state.collectAsStateWithLifecycle()
    val notifFeedState by container.notificationFeed.state.collectAsStateWithLifecycle()
    val dashboardToday by container.repository.today.collectAsStateWithLifecycle()
    val dashboardSummaries by container.repository.summaries.collectAsStateWithLifecycle()
    val activeNewbornsFlow = remember(container) { container.database.syncDao().observeActiveNewbornAlerts() }
    val activeNewborns by activeNewbornsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val immStats by produceState(DashboardImmunizationStats(), activeNewborns, dashboardToday) {
        value = withContext(Dispatchers.Default) {
            val dueList = ArrayList<ChildImmunizationAlert>()
            val overdueList = ArrayList<ChildImmunizationAlert>()
            for (nb in activeNewborns) {
                val (dueAlert, overdueAlert) = ChildHealth.evaluateChildAlerts(
                    pwId = nb.pwId,
                    areaId = nb.areaId,
                    motherName = nb.motherName,
                    babyLabel = nb.babyLabel,
                    deliveryDate = nb.deliveryDate,
                    outcomeType = nb.outcomeType,
                    rawNotes = nb.notes,
                    today = dashboardToday,
                )
                if (dueAlert != null) dueList.add(dueAlert)
                if (overdueAlert != null) overdueList.add(overdueAlert)
            }
            DashboardImmunizationStats(
                dueItems = dueList.sortedWith(compareBy<ChildImmunizationAlert> { it.earliestDaysFromToday }.thenBy { it.childName }),
                overdueItems = overdueList.sortedWith(compareBy<ChildImmunizationAlert> { it.earliestDaysFromToday }.thenBy { it.childName }),
            )
        }
    }
    var showStaffManageSheet by rememberSaveable { mutableStateOf(false) }
    var pwReturnRoute by rememberSaveable { mutableStateOf("home") }
    var pwInitialTab by rememberSaveable { mutableIntStateOf(0) }
    val syncRunState = if (syncSession.isSupabaseMode) {
        container.syncManager.runState.collectAsStateWithLifecycle().value
    } else {
        SyncRunState.Idle
    }
    val pendingSyncCount = if (syncSession.isSupabaseMode) {
        container.repository.pendingSyncCount.collectAsStateWithLifecycle(initialValue = 0).value
    } else {
        0
    }
    var autoBackupRunning by remember { mutableStateOf(false) }
    var manualBannerBackupRunning by remember { mutableStateOf(false) }
    var autoBackupFailed by remember { mutableStateOf(false) }
    var checkedSession by rememberSaveable { mutableStateOf(-1) }
    var dismissedBannerSession by rememberSaveable { mutableStateOf(-1) }
    var showWaSendSheet by rememberSaveable { mutableStateOf(false) }
    var waSendPreselectedAreaId by rememberSaveable { mutableStateOf<Long?>(null) }
    var waImportUriStr by rememberSaveable { mutableStateOf<String?>(null) }
    var waDisabledPromptUriStr by rememberSaveable { mutableStateOf<String?>(null) }
    var waPassphraseNeededForSend by rememberSaveable { mutableStateOf(false) }
    var waToastMsg by remember { mutableStateOf<String?>(null) }
    var waToastErr by remember { mutableStateOf(false) }

    val pickWaFile = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
        if (uri != null) waImportUriStr = uri.toString()
    }

    LaunchedEffect(syncSession.syncMode, syncSession.profile?.userId) {
        val key = container.profileActivity.profileKeyFor(syncSession)
        val defaultMethod = when (syncSession.syncMode) {
            SyncMode.SUPABASE_SYNC -> LoginMethod.EMAIL_PASSWORD
            SyncMode.WHATSAPP_SYNC -> LoginMethod.WHATSAPP_SYNC
            SyncMode.OFFLINE_ONLY -> LoginMethod.OFFLINE_ONLY
        }
        withContext(Dispatchers.IO) {
            container.profileActivity.recordActiveToday(key, defaultMethod)
        }
    }

    LaunchedEffect(incomingSyncUri, syncSession.syncMode) {
        if (incomingSyncUri != null) {
            if (syncSession.isWhatsAppMode) {
                waImportUriStr = incomingSyncUri.toString()
            } else {
                waDisabledPromptUriStr = incomingSyncUri.toString()
            }
            onConsumeIncomingSyncUri()
        }
    }

    LaunchedEffect(unlockSession) {
        if (unlockSession > 0 && unlockSession != checkedSession) {
            checkedSession = unlockSession
            val s = container.autoBackup.state.value
            if (s.enabled && s.isConfigured) {
                if (s.isDue()) {
                    autoBackupFailed = false
                    autoBackupRunning = true
                    val ok = container.autoBackup.runBackupNow(postAlertNotification = true)
                    autoBackupRunning = false
                    if (!ok) autoBackupFailed = true
                } else {
                    container.autoBackup.postStatusNotification()
                }
            }
            withContext(Dispatchers.IO) { container.whatsAppSync.cleanupExportCache() }
            if (container.syncConfig.isConfigured && container.syncSession.state.value.isSupabaseActive) {
                scope.launch { container.syncManager.syncOnUnlockIfNeeded() }
            }
        }
    }

    fun setDrawer(open: Boolean) {
        drawerOpen = open
        val target = if (open) 1f else 0f
        scope.launch {
            when (motionLevel) {
                AnimationLevel.NONE -> progress.snapTo(target)
                AnimationLevel.MINIMAL -> progress.animateTo(target, IosMotion.MinimalDrawer)
                AnimationLevel.COMPLETE -> progress.animateTo(target, IosMotion.DrawerSpring)
            }
        }
    }
    fun go(target: String) {
        route = target
        setDrawer(false)
    }
    val openWomanFromHome: (Long) -> Unit = remember {
        { id ->
            pwReturnRoute = "home"
            pwInitialTab = 0
            route = "pw:$id"
        }
    }
    val openWomanTabFromNotifications: (Long, Int) -> Unit = remember {
        { id, targetTab ->
            pwReturnRoute = "notifications"
            pwInitialTab = targetTab
            route = "pw:$id"
        }
    }
    val jananiPendingCount = remember(dashboardSummaries) {
        dashboardSummaries.count {
            JananiEnrollment.isPendingForDashboard(it.woman.status, it.woman.previousComplicationsNotes)
        }
    }
    val hasDueAlertsToday = remember(dashboardSummaries, immStats) {
        immStats.dueCount > 0 || immStats.overdueCount > 0 ||
            dashboardSummaries.any { it.ancDue || it.ancMissed || it.deliveryDue || it.pncDue || it.hbncDueBabies > 0 }
    }
    val hasUnreadNotifications = NotificationFeedStore.shouldShowBellDot(
        unreadSyncCount = notifFeedState.unreadSyncCount,
        hasSyncError = syncSession.isSupabaseActive && (!syncSession.lastError.isNullOrBlank() || syncRunState is SyncRunState.Error),
        pendingSyncCount = if (syncSession.isSupabaseActive) pendingSyncCount else 0,
        hasDueAlertsToday = hasDueAlertsToday,
        lastSeenDueDate = notifFeedState.lastSeenDueDate,
        todayIso = dashboardToday.toString(),
    )
    BackHandler(route != "home" || drawerOpen) { if (drawerOpen) setDrawer(false) else if (route.startsWith("pw:")) go(pwReturnRoute) else go("home") }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Landscape tablets keep the sidebar on screen; smaller windows slide it over the content.
        val wide = maxWidth >= 840.dp
        val widthPx = with(LocalDensity.current) { DRAWER_WIDTH.toPx() }
        val drag = rememberDraggableState { delta ->
            scope.launch { progress.snapTo((progress.value + delta / widthPx).coerceIn(0f, 1f)) }
        }
        val drawerVisible by remember { derivedStateOf { progress.value > 0f } }
        LaunchedEffect(wide) {
            if (wide) {
                drawerOpen = false
                progress.snapTo(0f)
            }
        }

        Row(
            Modifier.fillMaxSize().draggable(
                state = drag,
                orientation = Orientation.Horizontal,
                enabled = !wide && (route == "home" || drawerVisible),
                onDragStopped = { velocity ->
                    setDrawer(if (velocity > 800f) true else if (velocity < -800f) false else progress.value > 0.5f)
                },
            ),
        ) {
            if (wide) Sidebar(
                container = container,
                route = route,
                areas = areas,
                perArea = perArea,
                syncSession = syncSession,
                profileActivity = profileActivity,
                modifier = Modifier.width(280.dp),
                onOpenStaffManage = {
                    setDrawer(false)
                    showStaffManageSheet = true
                },
                onGo = { go(it) },
            )
            val contentParallaxMod = Modifier.weight(1f).fillMaxHeight().then(
                if (!wide && drawerVisible) {
                    Modifier.iosDrawerBackdropLayer(
                        blurEnabled = blurEnabled,
                        parallaxEnabled = motionLevel == AnimationLevel.COMPLETE,
                        maxBlur = 16.dp,
                    ) { progress.value }
                } else {
                    Modifier
                },
            )

            AnimatedContent(
                targetState = route,
                modifier = contentParallaxMod,
                transitionSpec = {
                    when (motionLevel) {
                        AnimationLevel.NONE -> EnterTransition.None togetherWith ExitTransition.None
                        AnimationLevel.MINIMAL -> fadeIn(tween(110)) togetherWith fadeOut(tween(90))
                        AnimationLevel.COMPLETE -> {
                            val fromD = routeDepth(initialState)
                            val toD = routeDepth(targetState)
                            when {
                                toD > fromD ->
                                    (slideInHorizontally(IosMotion.FluidOffset) { it } + fadeIn(tween(180))) togetherWith
                                        (slideOutHorizontally(IosMotion.FluidOffset) { -it / 4 } + fadeOut(tween(180)))
                                toD < fromD ->
                                    (slideInHorizontally(IosMotion.FluidOffset) { -it / 4 } + fadeIn(tween(180))) togetherWith
                                        (slideOutHorizontally(IosMotion.FluidOffset) { it } + fadeOut(tween(180)))
                                else ->
                                    (slideInHorizontally(IosMotion.FluidOffset) { it / 3 } + fadeIn(tween(160))) togetherWith
                                        (slideOutHorizontally(IosMotion.FluidOffset) { -it / 3 } + fadeOut(tween(160)))
                            }
                        }
                    }
                },
                label = "iosRouteTransition",
            ) { activeRoute ->
                val activeKpi = if (activeRoute.startsWith("kpi:")) Kpi.valueOf(activeRoute.removePrefix("kpi:")) else null
                val activeAreaId = if (activeRoute.startsWith("area:")) activeRoute.removePrefix("area:").toLong() else null
                val activeExtraFilter = if (activeRoute.startsWith("extra:")) activeRoute.removePrefix("extra:") else null
                val activeTitle = when {
                    activeKpi != null -> stringResource(activeKpi.label())
                    activeAreaId != null -> displayName(areas.firstOrNull { it.id == activeAreaId }?.name.orEmpty())
                    activeExtraFilter != null -> extraFilterTitle(activeExtraFilter)
                    activeRoute == "new" -> stringResource(R.string.add_woman)
                    activeRoute == "areas" -> stringResource(R.string.areas_manage)
                    activeRoute == "settings" -> stringResource(R.string.settings)
                    activeRoute == "profile" -> stringResource(R.string.prof_title)
                    activeRoute == "notifications" -> stringResource(R.string.notif_title)
                    else -> stringResource(R.string.app_short_name)
                }

                Column(Modifier.fillMaxSize().background(Pink.colors.canvas)) {
                    val content = Modifier.fillMaxWidth().weight(1f)
                    if (activeRoute == "areas" || activeRoute == "settings" || activeRoute == "profile" || activeRoute == "notifications") {
                        CupertinoTopBar(
                            activeTitle, collapsed = true,
                            leading = {
                                CircleIconButton(
                                    R.drawable.ic_back,
                                    stringResource(R.string.back),
                                    { go("home") },
                                )
                            },
                            trailing = {
                                if (activeRoute == "notifications" && notifFeedState.unreadSyncCount > 0) {
                                    Box(
                                        Modifier.pressScaleClickable(role = Role.Button, shape = CircleShape) {
                                            container.notificationFeed.markAllRead(dashboardToday.toString())
                                        }
                                            .background(Pink.colors.accentSoft)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        PinkText(
                                            stringResource(R.string.notif_mark_read),
                                            style = PinkType.caption,
                                            color = Pink.colors.accentDeep,
                                        )
                                    }
                                }
                            },
                        )
                    }
                    val padded = content.navigationBarsPadding().imePadding()
                    when {
                        activeRoute == "new" -> WomanForm(container, null, content, onBack = { go("home") }) { go("home") }
                        activeRoute.startsWith("pw:") -> DetailScreen(
                            container = container,
                            pwId = activeRoute.removePrefix("pw:").toLong(),
                            modifier = content,
                            initialTab = pwInitialTab,
                            onBack = { go(pwReturnRoute) },
                        )
                        activeRoute == "areas" -> AreasScreen(
                            model = areaModel,
                            areas = areas,
                            modifier = padded,
                            canManage = !(syncSession.isSupabaseActive && syncSession.profile?.role == StaffRole.ASHA),
                            areaAshaMap = if (syncSession.isSupabaseActive) syncSession.areaAshaMap else emptyMap(),
                            showUnassignedHint = syncSession.isSupabaseActive && syncSession.profile?.role == StaffRole.ANM,
                            onShareArea = if (syncSession.isWhatsAppMode) {
                                { area ->
                                    waSendPreselectedAreaId = area.id
                                    if (syncSession.hasWaPassphrase) {
                                        showWaSendSheet = true
                                    } else {
                                        waPassphraseNeededForSend = true
                                    }
                                }
                            } else null,
                        )
                        activeRoute == "settings" -> SettingsScreen(container, areas, padded)
                        activeRoute == "profile" -> ProfileScreen(container = container, areas = areas, modifier = padded)
                        activeRoute == "notifications" -> NotificationsScreen(
                            container = container,
                            areas = areas,
                            syncSession = syncSession,
                            syncRunState = syncRunState,
                            pendingSyncCount = pendingSyncCount,
                            onSyncNow = { scope.launch { container.syncManager.syncNow() } },
                            onSendWhatsApp = {
                                waSendPreselectedAreaId = null
                                if (syncSession.hasWaPassphrase) {
                                    showWaSendSheet = true
                                } else {
                                    waPassphraseNeededForSend = true
                                }
                            },
                            onImportWhatsApp = { pickWaFile.launch(arrayOf("*/*")) },
                            onOpenSettings = { go("settings") },
                            onOpenWomanTab = openWomanTabFromNotifications,
                            modifier = content,
                        )
                        activeRoute == "janani:pending" -> JananiPendingListScreen(
                            container = container,
                            areas = areas,
                            summaries = dashboardSummaries,
                            onBack = { go("home") },
                            onWoman = { pwId ->
                                pwReturnRoute = "janani:pending"
                                pwInitialTab = 0
                                route = "pw:$pwId"
                            },
                            modifier = content,
                        )
                        activeRoute == "imm:due" || activeRoute == "imm:overdue" -> {
                            val overdueOnly = activeRoute == "imm:overdue"
                            ImmunizationListScreen(
                                items = if (overdueOnly) immStats.overdueItems else immStats.dueItems,
                                areas = areas,
                                overdueOnly = overdueOnly,
                                today = dashboardToday,
                                onBack = { go("home") },
                                onOpenChild = { pwId ->
                                    pwReturnRoute = activeRoute
                                    pwInitialTab = 3
                                    route = "pw:$pwId"
                                },
                                modifier = content,
                            )
                        }
                        activeKpi != null || activeAreaId != null || activeExtraFilter != null -> FilteredList(
                            container, areas, activeAreaId, activeKpi, activeTitle,
                            onBack = { go("home") },
                            onWoman = openWomanFromHome, modifier = content,
                            extraFilter = activeExtraFilter,
                        )
                        else -> Dashboard(
                            container, areas,
                            showMenu = !wide,
                            onMenu = { setDrawer(true) },
                            onNotifications = { go("notifications") },
                            hasUnreadNotifications = hasUnreadNotifications,
                            onSettings = { go("settings") },
                            onRegister = { go("new") },
                            onKpi = { go("kpi:${it.name}") },
                            onImmunizationDue = { go("imm:due") },
                            onImmunizationOverdue = { go("imm:overdue") },
                            immunizationDueCount = immStats.dueCount,
                            immunizationOverdueCount = immStats.overdueCount,
                            onJananiPending = { go("janani:pending") },
                            jananiPendingCount = jananiPendingCount,
                            onExtra = { go("extra:$it") },
                            onWoman = openWomanFromHome,
                            modifier = content,
                            autoBackupState = autoBackupState,
                            showBackupBanner = autoBackupState.enabled && autoBackupState.isConfigured &&
                                dismissedBannerSession != unlockSession,
                            backingUpNow = manualBannerBackupRunning || autoBackupRunning,
                            onBackupNow = {
                                if (!manualBannerBackupRunning && !autoBackupRunning) {
                                    manualBannerBackupRunning = true
                                    scope.launch {
                                        container.autoBackup.runBackupNow(postAlertNotification = true)
                                        manualBannerBackupRunning = false
                                    }
                                }
                            },
                            onDismissBackupBanner = { dismissedBannerSession = unlockSession },
                            syncSession = syncSession,
                            syncRunState = syncRunState,
                            pendingSyncCount = pendingSyncCount,
                            onSyncNow = { scope.launch { container.syncManager.syncNow() } },
                            onSendWhatsApp = {
                                waSendPreselectedAreaId = null
                                if (syncSession.hasWaPassphrase) {
                                    showWaSendSheet = true
                                } else {
                                    waPassphraseNeededForSend = true
                                }
                            },
                            onImportWhatsApp = { pickWaFile.launch(arrayOf("*/*")) },
                        )
                    }
                }
            }
        }

        if (!wide && drawerVisible) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { alpha = progress.value * (if (blurEnabled) 0.42f else 1f) }
                    .background(Pink.colors.scrim)
                    .pointerInput(Unit) { detectTapGestures { setDrawer(false) } }
                    .draggable(
                        state = drag,
                        orientation = Orientation.Horizontal,
                        onDragStopped = { velocity -> setDrawer(velocity > -800f && progress.value > 0.5f) },
                    ),
            )
            Sidebar(
                container = container,
                route = route,
                areas = areas,
                perArea = perArea,
                syncSession = syncSession,
                profileActivity = profileActivity,
                modifier = Modifier.width(DRAWER_WIDTH)
                    .offset { IntOffset(((progress.value - 1f) * widthPx).roundToInt(), 0) }
                    .draggable(
                        state = drag,
                        orientation = Orientation.Horizontal,
                        onDragStopped = { velocity -> setDrawer(velocity > -800f && progress.value > 0.5f) },
                    ),
                onOpenStaffManage = {
                    setDrawer(false)
                    showStaffManageSheet = true
                },
                onGo = { go(it) },
            )
        }
    }

    if (showStaffManageSheet && syncSession.isSupabaseActive && syncSession.profile?.role == StaffRole.ANM) {
        StaffManageSheet(
            container = container,
            areas = areas,
            onDismiss = { showStaffManageSheet = false },
        )
    }

    if (autoBackupRunning || autoBackupFailed) {
        AutoBackupPromptDialog(
            running = autoBackupRunning,
            folderLabel = autoBackupState.folderLabel,
            onRetry = {
                autoBackupFailed = false
                autoBackupRunning = true
                scope.launch {
                    val ok = container.autoBackup.runBackupNow(postAlertNotification = true)
                    autoBackupRunning = false
                    if (!ok) autoBackupFailed = true
                }
            },
            onOpenSettings = {
                autoBackupFailed = false
                go("settings")
            },
            onContinue = { autoBackupFailed = false },
        )
    }

    if (waPassphraseNeededForSend) {
        WhatsAppPassphraseSheet(
            container = container,
            onDismiss = { waPassphraseNeededForSend = false },
            onSaved = {
                waPassphraseNeededForSend = false
                showWaSendSheet = true
            },
        )
    }

    if (showWaSendSheet && syncSession.isWhatsAppMode) {
        WhatsAppSendSheet(
            container = container,
            areas = areas,
            preselectedAreaId = waSendPreselectedAreaId,
            onDismiss = {
                showWaSendSheet = false
                waSendPreselectedAreaId = null
            },
            onResult = { msg, isErr ->
                waToastMsg = msg
                waToastErr = isErr
            },
        )
    }

    waImportUriStr?.let { uriText ->
        if (syncSession.isWhatsAppMode) {
            WhatsAppImportSheet(
                container = container,
                uri = Uri.parse(uriText),
                onDismiss = { waImportUriStr = null },
                onResult = { msg, isErr ->
                    waImportUriStr = null
                    waToastMsg = msg
                    waToastErr = isErr
                },
            )
        } else {
            waImportUriStr = null
        }
    }

    waDisabledPromptUriStr?.let { uriText ->
        WhatsAppDisabledIncomingSheet(
            currentMode = syncSession.syncMode,
            onDismiss = { waDisabledPromptUriStr = null },
            onSwitchToWhatsApp = {
                container.switchSyncMode(SyncMode.WHATSAPP_SYNC)
                waDisabledPromptUriStr = null
                waImportUriStr = uriText
            },
        )
    }

    waToastMsg?.let { msg ->
        CupertinoSheet(
            visible = true,
            onDismiss = { waToastMsg = null },
            title = stringResource(R.string.wa_banner_title),
        ) {
            PinkText(
                msg,
                style = PinkType.footnote,
                color = if (waToastErr) Pink.colors.highRisk.ink else Pink.colors.textPrimary,
            )
            CupertinoButton(
                stringResource(R.string.done),
                { waToastMsg = null },
                Modifier.fillMaxWidth(),
                ButtonKind.PRIMARY,
            )
        }
    }
}

@Composable
private fun AutoBackupPromptDialog(
    running: Boolean,
    folderLabel: String,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onContinue: () -> Unit,
) {
    val c = Pink.colors
    val blurEnabled = LocalBlurEnabled.current
    Dialog(
        onDismissRequest = { if (!running) onContinue() },
        properties = DialogProperties(
            dismissOnBackPress = !running,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        DialogBackdropBlurEffect(radiusDp = 24.dp)
        val scrimCol = if (blurEnabled) c.scrim.copy(alpha = c.scrim.alpha * 0.72f) else c.scrim
        val cardBg = if (blurEnabled) c.surface.copy(alpha = if (c.isDark) 0.90f else 0.93f) else c.surface
        Box(
            Modifier.fillMaxSize().background(scrimCol).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 380.dp).fillMaxWidth()
                    .clip(DialogCardShape).background(cardBg)
                    .then(if (c.isDark || blurEnabled) Modifier.border(0.75.dp, c.hairline, DialogCardShape) else Modifier)
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconBadge(
                    icon = if (running) R.drawable.ic_lock else R.drawable.ic_warning,
                    tone = if (running) Tone(c.accentDeep, c.accentSoft) else c.highRisk,
                    size = 52.dp,
                )
                PinkText(
                    text = stringResource(
                        if (running) R.string.auto_backup_running_title else R.string.auto_backup_failed_title,
                    ),
                    style = PinkType.title,
                    textAlign = TextAlign.Center,
                )
                PinkText(
                    text = if (running) {
                        stringResource(R.string.auto_backup_running_body, folderLabel)
                    } else {
                        stringResource(R.string.auto_backup_failed_body)
                    },
                    style = PinkType.footnote,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                )
                if (running) {
                    Box(Modifier.padding(top = 6.dp, bottom = 2.dp)) {
                        CupertinoSpinner(size = 32.dp)
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CupertinoButton(
                            stringResource(R.string.auto_backup_retry),
                            onRetry,
                            Modifier.fillMaxWidth(),
                            ButtonKind.PRIMARY,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CupertinoButton(
                                stringResource(R.string.auto_backup_open_settings),
                                onOpenSettings,
                                Modifier.weight(1f),
                                ButtonKind.SOFT,
                            )
                            CupertinoButton(
                                stringResource(R.string.auto_backup_continue),
                                onContinue,
                                Modifier.weight(1f),
                                ButtonKind.SOFT,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Sidebar(
    container: AppContainer,
    route: String,
    areas: List<AreaEntity>,
    perArea: Map<Long, Int>,
    syncSession: SyncSessionState,
    profileActivity: ProfileActivityState,
    modifier: Modifier,
    onOpenStaffManage: () -> Unit,
    onGo: (String) -> Unit,
) {
    val colors = Pink.colors
    val profile = syncSession.profile
    val isSignedIn = syncSession.isSupabaseActive && profile != null
    val isSignedInAnm = isSignedIn && profile?.role == StaffRole.ANM

    val profileTitle = when {
        isSignedIn && profile != null -> "${profile.fullName.ifBlank { profile.email }} (${profile.role.name})"
        syncSession.waDisplayName.isNotBlank() -> "${syncSession.waDisplayName} (${syncSession.waRole.name})"
        else -> stringResource(R.string.prof_title)
    }
    val profileSub = when {
        isSignedIn && profile != null -> profile.teamName.ifBlank { stringResource(R.string.prof_sidebar_view_sub) }
        syncSession.isWhatsAppMode -> stringResource(R.string.prof_status_whatsapp)
        else -> stringResource(R.string.prof_sidebar_view_sub)
    }

    val blurEnabled = LocalBlurEnabled.current
    val sbBg = if (blurEnabled) colors.surface.copy(alpha = if (colors.isDark) 0.78f else 0.82f) else colors.surface
    val cardGlassBg = if (blurEnabled) colors.canvas.copy(alpha = if (colors.isDark) 0.68f else 0.76f) else colors.canvas
    Column(
        modifier.fillMaxHeight().shadow(if (colors.isDark) 0.dp else 10.dp, SidebarShape).clip(SidebarShape).background(sbBg)
            .then(
                if (colors.isDark || blurEnabled) {
                    Modifier.border(0.85.dp, colors.hairline.copy(alpha = if (blurEnabled) 0.9f else 1f), SidebarShape)
                } else Modifier,
            )
            // Taps on empty space must not reach the scrim behind.
            .pointerInput(Unit) { detectTapGestures { } }
            .statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp).clip(LogoShape)
                    .border(0.5.dp, colors.hairline, LogoShape),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PinkText(stringResource(R.string.app_short_name), style = PinkType.title)
                val badgeRes = when (syncSession.syncMode) {
                    SyncMode.OFFLINE_ONLY -> R.string.local_offline
                    SyncMode.WHATSAPP_SYNC -> R.string.wa_sidebar_pill
                    SyncMode.SUPABASE_SYNC -> when {
                        !syncSession.isSignedIn -> R.string.local_offline
                        syncSession.profile?.role == StaffRole.ANM -> R.string.sync_pill_role_anm
                        else -> R.string.sync_pill_role_asha
                    }
                }
                Pill(stringResource(badgeRes), Tone(colors.accentDeep, colors.accentSoft))
            }
        }

        // Quick-access ANM / ASHA Profile & Team Staff card (single swipe from Dashboard)
        Column(
            Modifier.fillMaxWidth()
                .clip(SidebarAreaShape)
                .background(cardGlassBg)
                .then(if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, SidebarAreaShape) else Modifier),
        ) {
            val profileSelected = route == "profile"
            Row(
                Modifier.fillMaxWidth()
                    .pressScaleClickable(role = Role.Tab, shape = SidebarAreaShape) { onGo("profile") }
                    .background(if (profileSelected) colors.accentSoft else colors.accentSoft.copy(alpha = 0f))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                StaffAvatar(
                    container = container,
                    avatarPath = profileActivity.avatarPhotoPath,
                    size = 42.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    PinkText(
                        profileTitle,
                        style = PinkType.headline,
                        color = if (profileSelected) colors.accentDeep else colors.textPrimary,
                        maxLines = 1,
                    )
                    PinkText(
                        profileSub,
                        style = PinkType.caption,
                        color = if (profileSelected) colors.accentDeep.copy(alpha = 0.85f) else colors.textSecondary,
                        maxLines = 1,
                    )
                }
                PinkIcon(R.drawable.ic_chevron_right, null, tint = colors.textTertiary, size = 15.dp)
            }
            if (isSignedInAnm) {
                Hairline(startInset = 54.dp)
                Row(
                    Modifier.fillMaxWidth()
                        .pressScaleClickable(role = Role.Button, shape = SidebarRowShape, onClick = onOpenStaffManage)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    IconBadge(R.drawable.ic_mother, colors.deliveryDue, size = 32.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        PinkText(
                            stringResource(R.string.prof_sidebar_manage_staff),
                            style = PinkType.subhead,
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                        PinkText(
                            stringResource(R.string.prof_sidebar_manage_staff_sub),
                            style = PinkType.caption,
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                    PinkIcon(R.drawable.ic_chevron_right, null, tint = colors.textTertiary, size = 15.dp)
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        SidebarRow(stringResource(R.string.dashboard_title), route == "home") { onGo("home") }
        PinkText(
            stringResource(R.string.areas_header).uppercase(),
            Modifier.padding(start = 12.dp, top = 10.dp),
            PinkType.caption, colors.textSecondary,
        )
        if (areas.isNotEmpty()) {
            val isSignedInAnm = syncSession.isSupabaseActive && syncSession.profile?.role == StaffRole.ANM
            val noAshaLabel = stringResource(R.string.sync_area_no_asha)
            Column(
                Modifier.fillMaxWidth().clip(SidebarAreaShape).background(cardGlassBg)
                    .then(if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, SidebarAreaShape) else Modifier),
            ) {
                areas.forEachIndexed { index, area ->
                    if (index > 0) Hairline(startInset = 50.dp)
                    val assignedAsha = if (syncSession.isSupabaseActive) syncSession.areaAshaMap[area.recordUuid] else null
                    val ashaSubtitle = assignedAsha ?: if (isSignedInAnm) noAshaLabel else null
                    SidebarRow(
                        label = displayName(area.name),
                        selected = route == "area:${area.id}",
                        icon = true,
                        count = perArea[area.id] ?: 0,
                        subtitle = ashaSubtitle,
                        subtitleMuted = assignedAsha == null,
                    ) { onGo("area:${area.id}") }
                }
            }
        }
        if (!(syncSession.isSupabaseActive && syncSession.profile?.role == StaffRole.ASHA)) {
            Hairline(Modifier.padding(vertical = 8.dp))
            CupertinoButton(
                stringResource(R.string.areas_manage), { onGo("areas") },
                Modifier.fillMaxWidth(), ButtonKind.SOFT,
            )
        }
    }
}

@Composable
private fun SidebarRow(
    label: String,
    selected: Boolean,
    icon: Boolean = false,
    count: Int? = null,
    subtitle: String? = null,
    subtitleMuted: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = Pink.colors
    Row(
        Modifier.fillMaxWidth()
            .pressScaleClickable(role = Role.Tab, shape = SidebarRowShape, onClick = onClick)
            .background(if (selected) colors.accentSoft else colors.accentSoft.copy(alpha = 0f))
            .heightIn(min = 46.dp).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon) IconBadge(R.drawable.ic_location, Tone(colors.accentDeep, colors.accentSoft), size = 28.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            PinkText(
                label,
                style = if (selected) PinkType.headline else PinkType.body,
                color = if (selected) colors.accentDeep else colors.textPrimary,
                maxLines = 1,
            )
            if (!subtitle.isNullOrBlank()) {
                PinkText(
                    subtitle,
                    style = PinkType.caption,
                    color = when {
                        selected -> colors.accentDeep.copy(alpha = 0.8f)
                        subtitleMuted -> colors.textTertiary
                        else -> colors.textSecondary
                    },
                    maxLines = 4,
                )
            }
        }
        if (count != null) PinkText(
            "$count",
            Modifier.clip(CircleShape).background(colors.muted).padding(horizontal = 8.dp, vertical = 2.dp),
            SidebarCountStyle, colors.textSecondary,
        )
    }
}

@Composable
private fun extraFilterTitle(filter: String): String {
    val fmt = remember { DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()) }
    return when {
        filter == "reg:all" -> stringResource(R.string.extras_total_registered)
        filter.startsWith("reg:month:") -> {
            val label = runCatching { YearMonth.parse(filter.removePrefix("reg:month:")).format(fmt) }
                .getOrDefault(filter.removePrefix("reg:month:"))
            stringResource(R.string.extras_registered_period, label)
        }
        filter.startsWith("reg:year:") ->
            stringResource(R.string.extras_registered_period, filter.removePrefix("reg:year:"))
        filter == "del:all" -> stringResource(R.string.extras_total_delivered)
        filter.startsWith("del:month:") -> {
            val label = runCatching { YearMonth.parse(filter.removePrefix("del:month:")).format(fmt) }
                .getOrDefault(filter.removePrefix("del:month:"))
            stringResource(R.string.extras_delivered_period, label)
        }
        filter.startsWith("del:year:") ->
            stringResource(R.string.extras_delivered_period, filter.removePrefix("del:year:"))
        else -> stringResource(R.string.extras_header)
    }
}
