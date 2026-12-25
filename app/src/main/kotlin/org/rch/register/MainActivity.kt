package org.rch.register

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.rch.register.ui.lock.LockScreen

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
                    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(24.dp), Alignment.Center) {
                        if (!app.unlocked) {
                            LockScreen(this@MainActivity, app.pin) { app.unlocked = true }
                        } else {
                            var message by remember { mutableStateOf<Int?>(null) }
                            LaunchedEffect(Unit) {
                                message = withContext(Dispatchers.IO) {
                                    runCatching { app.database.openHelper.writableDatabase }
                                        .fold({ R.string.unlocked_message }, { R.string.db_error })
                                }
                            }
                            message?.let { Text(stringResource(it)) }
                        }
                    }
                }
            }
        }
    }
}
