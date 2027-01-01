package org.rch.register

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.lock.LockScreen
import org.rch.register.ui.main.MainScreen
import org.rch.register.ui.main.OnboardingFlow
import org.rch.register.ui.main.OnboardingStore

private const val RELOCK_AFTER_MS = 60_000L

class MainActivity : FragmentActivity() {
    private val app get() = application as RchApplication

    override fun onStart() {
        super.onStart()
        app.container.refreshTodayIfInitialized()
        if (!app.pin.isEnabled) {
            app.unlocked = true
            if (app.unlockSession == 0 ||
                (app.backgroundedAt > 0L && SystemClock.elapsedRealtime() - app.backgroundedAt > RELOCK_AFTER_MS)
            ) {
                app.unlockSession++
            }
            return
        }
        // A short grace period keeps the session open while the camera or a file picker is used.
        if (app.backgroundedAt > 0L && SystemClock.elapsedRealtime() - app.backgroundedAt > RELOCK_AFTER_MS) {
            app.unlocked = false
        }
    }

    override fun onStop() {
        app.backgroundedAt = SystemClock.elapsedRealtime()
        if (!isChangingConfigurations) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { app.container.onAppBackgrounded() }
            }
        }
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureSyncIntent(intent)
    }

    private fun captureSyncIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val data: Uri? = intent.data
            if (data != null) {
                app.pendingSyncUri = data
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureSyncIntent(intent)
        val themeStore = app.container.themeStore
        setContent {
            PinkTheme(themeStore) {
                val motionStore = app.container.motionStore
                CompositionLocalProvider(
                    LocalMotionLevel provides motionStore.level,
                    LocalBlurEnabled provides motionStore.blurEnabled,
                ) {
                val colors = Pink.colors
                LaunchedEffect(colors.isDark) {
                    val bars = if (colors.isDark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                }
                key(app.dataEpoch) {
                    val onboardingStore = remember(app.dataEpoch) { OnboardingStore(applicationContext) }
                    val pinState by app.pin.state.collectAsStateWithLifecycle()
                    val needsLock = pinState.enabled && !app.unlocked
                    Box(Modifier.fillMaxSize().background(colors.canvas)) {
                        // Keeps the current screen and any pending file pick across a re-lock.
                        val holder = rememberSaveableStateHolder()
                        if (!onboardingStore.completed) {
                            OnboardingFlow(motionStore = motionStore, onFinished = { onboardingStore.markCompleted() })
                        } else if (needsLock) {
                            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(24.dp), Alignment.Center) {
                                LockScreen(
                                    activity = this@MainActivity,
                                    manager = app.pin,
                                    onEraseAllData = {
                                        withContext(Dispatchers.IO) { app.eraseAllLocalData() }
                                        app.unlocked = true
                                        app.dataEpoch++
                                        app.unlockSession++
                                    },
                                ) {
                                    app.unlocked = true
                                    app.unlockSession++
                                }
                            }
                        } else {
                            var opened by remember(app.dataEpoch) {
                                mutableStateOf<Boolean?>(if (app.container.dbOpened) true else null)
                            }
                            LaunchedEffect(app.dataEpoch, opened) {
                                if (opened == null) {
                                    val ok = withContext(Dispatchers.IO) {
                                        runCatching { app.database.openHelper.writableDatabase }.isSuccess
                                    }
                                    if (ok) app.container.dbOpened = true
                                    opened = ok
                                }
                            }
                            when (opened) {
                                true -> holder.SaveableStateProvider("main") {
                                    MainScreen(
                                        container = app.container,
                                        unlockSession = app.unlockSession,
                                        incomingSyncUri = app.pendingSyncUri,
                                        onConsumeIncomingSyncUri = { app.pendingSyncUri = null },
                                    )
                                }
                                false -> Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), Alignment.Center) {
                                    PinkText(stringResource(R.string.db_error), textAlign = TextAlign.Center)
                                }
                                null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CupertinoSpinner() }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}
