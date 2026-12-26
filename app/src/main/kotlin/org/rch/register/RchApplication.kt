package org.rch.register

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.rch.register.di.AppContainer
import java.io.File

class RchApplication : Application() {
    private var _container: AppContainer? = null
    val container: AppContainer
        get() = _container ?: AppContainer(this).also { _container = it }
    val pin get() = container.pin
    val database get() = container.database
    var unlocked by mutableStateOf(false)
    var unlockSession by mutableIntStateOf(0)
    var dataEpoch by mutableIntStateOf(0)
    var backgroundedAt = 0L

    /**
     * Permanently erases local patient database, DB key, private photos, and PIN lock
     * when a user without a recovery question chooses to reset after forgetting their PIN.
     * Call from an IO background thread.
     */
    fun eraseAllLocalData() {
        _container?.closeDatabaseIfOpen()
        _container?.pin?.clearPin()
        deleteDatabase("rch.db")
        File(filesDir, "db.key").delete()
        File(filesDir, "private_docs").deleteRecursively()
        cacheDir.listFiles()?.filter { it.name.startsWith("capture_") }?.forEach { it.delete() }
        getSharedPreferences("lock", MODE_PRIVATE).edit().clear().commit()
        getSharedPreferences("onboarding", MODE_PRIVATE).edit().clear().commit()
        _container = AppContainer(this)
    }
}
