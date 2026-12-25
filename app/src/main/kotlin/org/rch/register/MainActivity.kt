package org.rch.register

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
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
                            false -> Box(Modifier.safeDrawingPadding().padding(24.dp), Alignment.Center) {
                                Text(stringResource(R.string.db_error))
                            }
                            null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                        }
                    }
                }
            }
        }
    }
}
