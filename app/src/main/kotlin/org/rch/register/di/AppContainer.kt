package org.rch.register.di

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.rch.register.data.backup.AutoBackupManager
import org.rch.register.data.backup.BackupManager
import org.rch.register.data.backup.CsvExporter
import org.rch.register.data.db.AppDatabase
import org.rch.register.data.db.DatabaseProvider
import org.rch.register.data.photo.PhotoStore
import org.rch.register.data.repository.RegisterRepository
import org.rch.register.domain.ClinicalRules
import org.rch.register.security.KeystoreCrypto
import org.rch.register.security.PinManager
import org.rch.register.ui.cupertino.ThemeStore

/** Everything database-backed is lazy, so it is created only when first used after unlock. */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val themeStore by lazy { ThemeStore(app) }
    val crypto by lazy { KeystoreCrypto() }
    val pin by lazy { PinManager(app, crypto) }
    val rules = ClinicalRules()
    private val photosLazy: Lazy<PhotoStore> = lazy { PhotoStore(app, crypto) }
    val photos: PhotoStore get() = photosLazy.value
    private val databaseLazy: Lazy<AppDatabase> = lazy { DatabaseProvider.open(app, crypto) }
    val database: AppDatabase get() = databaseLazy.value
    @Volatile var dbOpened: Boolean = false
    private val repositoryLazy: Lazy<RegisterRepository> = lazy {
        RegisterRepository(database, rules, crypto, photos, repoScope)
    }
    val repository: RegisterRepository get() = repositoryLazy.value
    val backup by lazy { BackupManager(app, database, crypto, photos) }
    val autoBackup by lazy { AutoBackupManager(app, backup, crypto) }
    val csv by lazy { CsvExporter(app, database, rules) }

    fun refreshTodayIfInitialized() {
        if (repositoryLazy.isInitialized()) {
            repositoryLazy.value.refreshToday()
        }
    }

    fun trimMemory() {
        if (photosLazy.isInitialized()) {
            photosLazy.value.trimMemory()
        }
    }

    fun closeDatabaseIfOpen() {
        dbOpened = false
        repoScope.cancel()
        trimMemory()
        if (databaseLazy.isInitialized()) {
            runCatching { databaseLazy.value.close() }
        }
    }
}
