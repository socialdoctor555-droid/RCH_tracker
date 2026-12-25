package org.rch.register

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.lock.LockScreen
import org.rch.register.ui.main.MainScreen

private const val RELOCK_AFTER_MS = 60_000L

class MainActivity : FragmentActivity() {
    private val app get() = application as RchApplication

    override fun onStart() {
        super.onStart()
        // A short grace period keeps the session open while the camera or a file picker is used.
        if (SystemClock.elapsedRealtime() - app.backgroundedAt > RELOCK_AFTER_MS) app.unlocked = false
    }

    override fun onStop() {
        app.backgroundedAt = SystemClock.elapsedRealtime()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Patient data must not appear in screenshots, screen recordings or the recent apps preview.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val themeStore = ThemeStore(applicationContext)
        setContent {
            PinkTheme(themeStore) {
                val colors = Pink.colors
                LaunchedEffect(colors.isDark) {
                    val bars = if (colors.isDark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                }
                LegacyMaterialBridge {
                    // Keeps the current screen and any pending file pick across a re-lock.
                    val holder = rememberSaveableStateHolder()
                    if (!app.unlocked) {
                        Box(Modifier.safeDrawingPadding().imePadding().padding(24.dp), Alignment.Center) {
                            LockScreen(this@MainActivity, app.pin) { app.unlocked = true }
                        }
                    } else {
                        var opened by remember { mutableStateOf<Boolean?>(null) }
                        LaunchedEffect(Unit) {
                            opened = withContext(Dispatchers.IO) {
                                runCatching { app.database.openHelper.writableDatabase }.isSuccess
                            }
                        }
                        when (opened) {
                            true -> holder.SaveableStateProvider("main") { MainScreen(app.container) }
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

/** Temporary: tints the screens not yet rebuilt (batches 2 and 3). Remove with the last batch. */
@Composable
private fun LegacyMaterialBridge(content: @Composable () -> Unit) {
    val c = Pink.colors
    val base = if (c.isDark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.accentDeep, onPrimary = c.onAccent,
        primaryContainer = c.accentSoft, onPrimaryContainer = c.accentDeep,
        secondaryContainer = c.accentSoft, onSecondaryContainer = c.accentDeep,
        background = c.canvas, onBackground = c.textPrimary,
        surface = c.canvas, onSurface = c.textPrimary,
        surfaceVariant = c.muted, onSurfaceVariant = c.textSecondary,
        surfaceContainerLow = c.surface, surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface,
        outline = c.textTertiary, outlineVariant = c.hairline,
    )
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize().background(c.canvas), color = c.canvas, content = content)
    }
}
