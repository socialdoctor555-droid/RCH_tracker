package org.rch.register.data.db

import android.content.Context
import android.util.AtomicFile
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.rch.register.security.KeystoreCrypto
import java.io.File
import java.security.SecureRandom

object DatabaseProvider {
    private const val NAME = "rch.db"

    fun open(context: Context, crypto: KeystoreCrypto): AppDatabase {
        System.loadLibrary("sqlcipher")
        val keyFile = File(context.filesDir, "db.key")
        val passphrase = if (keyFile.exists()) crypto.decrypt(keyFile.readBytes()) else {
            check(!context.getDatabasePath(NAME).exists()) { "Database key is missing" }
            val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val atomic = AtomicFile(keyFile)
            val out = atomic.startWrite()
            try {
                out.write(crypto.encrypt(fresh))
                atomic.finishWrite(out)
            } catch (t: Throwable) {
                atomic.failWrite(out)
                fresh.fill(0)
                throw t
            }
            fresh
        }
        // SupportOpenHelperFactory clears passphrase automatically after lazy open (clearPassphrase = true).
        return Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
            )
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    db.execPragma("PRAGMA synchronous = NORMAL")
                    db.execPragma("PRAGMA cache_size = -3000")
                    db.execPragma("PRAGMA temp_store = MEMORY")
                    db.execPragma("PRAGMA busy_timeout = 5000")
                }
            })
            .build()
    }

    private fun SupportSQLiteDatabase.execPragma(sql: String) {
        runCatching { query(sql).use { it.moveToFirst() } }
    }
}
