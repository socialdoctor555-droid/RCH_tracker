package org.rch.register

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import android.net.Uri
import android.content.ComponentCallbacks2
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.rch.register.di.AppContainer
import java.io.File

class RchApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(Log.ERROR)
            .build()

    @Volatile
    private var _container: AppContainer? = null
    val container: AppContainer
        get() = _container ?: synchronized(this) {
            _container ?: AppContainer(this).also { _container = it }
        }
    val pin get() = container.pin
    val database get() = container.database
    var unlocked by mutableStateOf(false)
    var unlockSession by mutableIntStateOf(0)
    var dataEpoch by mutableIntStateOf(0)
    var backgroundedAt = 0L
    var pendingSyncUri by mutableStateOf<Uri?>(null)

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        ) {
            _container?.trimMemory()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        _container?.trimMemory()
    }

    /**
     * Permanently erases local patient database, DB key, private photos, and PIN lock
     * when a user without a recovery question chooses to reset after forgetting their PIN.
     * Call from an IO background thread.
     */
    fun eraseAllLocalData() {
        val old = synchronized(this) { _container }
        old?.closeDatabaseIfOpen()
        old?.pin?.clearPin()
        deleteDatabase("rch.db")
        File(filesDir, "db.key").delete()
        File(filesDir, "private_docs").deleteRecursively()
        cacheDir.listFiles()?.filter { it.name.startsWith("capture_") }?.forEach { it.delete() }
        File(cacheDir, "sync_exports").deleteRecursively()
        File(cacheDir, "sync_import_tmp").deleteRecursively()
        pendingSyncUri = null
        getSharedPreferences("lock", MODE_PRIVATE).edit().clear().commit()
        getSharedPreferences("onboarding", MODE_PRIVATE).edit().clear().commit()
        getSharedPreferences("sync_session", MODE_PRIVATE).edit().clear().commit()
        getSharedPreferences("profile_meta", MODE_PRIVATE).edit().clear().commit()
        getSharedPreferences("notif_feed", MODE_PRIVATE).edit().clear().commit()
        getSharedPreferences("motion", MODE_PRIVATE).edit().clear().commit()
        synchronized(this) {
            _container = AppContainer(this)
        }
    }
}
