package org.rch.register.di

import android.content.Context
import androidx.work.WorkManager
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
import org.rch.register.data.sync.NotificationFeedStore
import org.rch.register.data.sync.ProfileActivityStore
import org.rch.register.data.sync.SupabaseClient
import org.rch.register.data.sync.SyncConfig
import org.rch.register.data.sync.SyncManager
import org.rch.register.data.sync.SyncMode
import org.rch.register.data.sync.SyncSessionStore
import org.rch.register.data.sync.SyncWorker
import org.rch.register.data.sync.WhatsAppSyncManager
import org.rch.register.domain.ClinicalRules
import org.rch.register.security.KeystoreCrypto
import org.rch.register.security.PinManager
import org.rch.register.ui.cupertino.MotionStore
import org.rch.register.ui.cupertino.ThemeStore

/** Everything database- and network-backed is lazy, so cold startup stays fast on 4 GB devices. */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val themeStore by lazy { ThemeStore(app) }
    val motionStore by lazy { MotionStore(app) }
    val crypto by lazy { KeystoreCrypto() }
    val pin by lazy { PinManager(app, crypto) }
    val rules = ClinicalRules()
    private val photosLazy: Lazy<PhotoStore> = lazy { PhotoStore(app, crypto) }
    val photos: PhotoStore get() = photosLazy.value
    private val databaseLazy: Lazy<AppDatabase> = lazy { DatabaseProvider.open(app, crypto) }
    val database: AppDatabase get() = databaseLazy.value
    @Volatile var dbOpened: Boolean = false

    val syncConfig: SyncConfig by lazy { SyncConfig.fromBuildConfig() }
    val syncSession: SyncSessionStore by lazy { SyncSessionStore(app, crypto) }
    val profileActivity: ProfileActivityStore by lazy { ProfileActivityStore(app, crypto) }
    val notificationFeed: NotificationFeedStore by lazy { NotificationFeedStore(app) }
    private val supabaseClientLazy: Lazy<SupabaseClient> = lazy { SupabaseClient(syncConfig) }
    val supabaseClient: SupabaseClient get() = supabaseClientLazy.value
    private val syncManagerLazy: Lazy<SyncManager> = lazy {
        SyncManager(
            context = app,
            config = syncConfig,
            session = syncSession,
            client = supabaseClient,
            dbProvider = { database },
            crypto = crypto,
            photos = photos,
            profileActivity = profileActivity,
            notificationFeed = notificationFeed,
        )
    }
    val syncManager: SyncManager get() = syncManagerLazy.value

    val whatsAppSync: WhatsAppSyncManager by lazy {
        WhatsAppSyncManager(
            context = app,
            session = syncSession,
            dbProvider = { database },
            crypto = crypto,
            photos = photos,
            notificationFeed = notificationFeed,
        )
    }

    private val repositoryLazy: Lazy<RegisterRepository> = lazy {
        RegisterRepository(
            db = database,
            rules = rules,
            crypto = crypto,
            photos = photos,
            scope = repoScope,
            actorNameProvider = { syncSession.actorDisplayName() },
            onLocalChange = {
                if (syncSession.state.value.isSupabaseActive) {
                    syncManager.onLocalDataChanged()
                }
            },
            ensurePhotoLocal = { name ->
                if (syncSession.state.value.isSupabaseActive) {
                    syncManager.ensurePhotoLocal(name)
                } else false
            },
        )
    }
    val repository: RegisterRepository get() = repositoryLazy.value
    val backup by lazy { BackupManager(app, database, crypto, photos) }
    val autoBackup by lazy { AutoBackupManager(app, backup, crypto) }
    val csv by lazy { CsvExporter(app, database, rules) }

    /**
     * Switches between the 3 mutually exclusive sync modes without waking Supabase/OkHttp
     * when transitioning between Complete Offline and WhatsApp Sync.
     */
    fun switchSyncMode(newMode: SyncMode) {
        val wasSupabase = syncSession.state.value.isSupabaseMode
        if (newMode != SyncMode.SUPABASE_SYNC) {
            if (syncManagerLazy.isInitialized()) {
                syncManagerLazy.value.switchSyncMode(newMode)
                return
            } else if (wasSupabase) {
                runCatching { WorkManager.getInstance(app).cancelUniqueWork(SyncWorker.UNIQUE_WORK_NAME) }
            }
        }
        syncSession.setSyncMode(newMode)
    }

    fun refreshTodayIfInitialized() {
        if (repositoryLazy.isInitialized()) {
            repositoryLazy.value.refreshToday()
        }
    }

    fun trimMemory() {
        if (photosLazy.isInitialized()) {
            photosLazy.value.trimMemory()
        }
        if (supabaseClientLazy.isInitialized()) {
            supabaseClientLazy.value.evictIdleConnections()
        }
    }

    /**
     * Releases transient RAM, idle TLS sockets, and checkpoints WAL passively after a background
     * sync or when leaving the app so Android can freeze/reclaim the process cleanly.
     */
    fun releaseBackgroundResources() {
        trimMemory()
        if (databaseLazy.isInitialized() && dbOpened) {
            runCatching {
                databaseLazy.value.openHelper.writableDatabase
                    .query("PRAGMA wal_checkpoint(PASSIVE)")
                    .use { it.moveToFirst() }
            }
        }
    }

    /**
     * Called when the user backgrounds the app: cancels any redundant background sync job if
     * nothing is pending locally and trims memory/sockets immediately.
     */
    suspend fun onAppBackgrounded() {
        if (databaseLazy.isInitialized() && dbOpened) {
            val pending = runCatching { databaseLazy.value.syncDao().pendingTotalCount() }.getOrDefault(0)
            if (pending == 0) {
                if (syncManagerLazy.isInitialized()) {
                    syncManagerLazy.value.cancelScheduledSync()
                } else {
                    runCatching { WorkManager.getInstance(app).cancelUniqueWork(SyncWorker.UNIQUE_WORK_NAME) }
                }
            }
        }
        releaseBackgroundResources()
    }

    fun closeDatabaseIfOpen() {
        dbOpened = false
        repoScope.cancel()
        if (syncManagerLazy.isInitialized()) {
            syncManagerLazy.value.cancelScheduledSync()
        }
        trimMemory()
        if (databaseLazy.isInitialized()) {
            runCatching { databaseLazy.value.close() }
        }
    }
}
