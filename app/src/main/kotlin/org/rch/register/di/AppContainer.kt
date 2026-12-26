package org.rch.register.di

import android.content.Context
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

/** Everything database-backed is lazy, so it is created only when first used after unlock. */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    val crypto by lazy { KeystoreCrypto() }
    val pin by lazy { PinManager(app, crypto) }
    val rules = ClinicalRules()
    val photos by lazy { PhotoStore(app, crypto) }
    private val databaseLazy: Lazy<AppDatabase> = lazy { DatabaseProvider.open(app, crypto) }
    val database: AppDatabase get() = databaseLazy.value
    val repository by lazy { RegisterRepository(database, rules, crypto, photos) }
    val backup by lazy { BackupManager(app, database, crypto, photos) }
    val autoBackup by lazy { AutoBackupManager(app, backup, crypto) }
    val csv by lazy { CsvExporter(app, database, rules) }

    fun closeDatabaseIfOpen() {
        if (databaseLazy.isInitialized()) {
            runCatching { databaseLazy.value.close() }
        }
    }
}
