package org.rch.register.data.db

import android.content.Context
import android.util.AtomicFile
import androidx.room.Room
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
            out.write(crypto.encrypt(fresh))
            atomic.finishWrite(out)
            fresh
        }
        return Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
            .build()
    }
}
