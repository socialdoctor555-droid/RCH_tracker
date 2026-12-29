package org.rch.register.data.db

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate
import java.util.UUID

class Converters {
    @TypeConverter fun fromDate(date: LocalDate?): Long? = date?.toEpochDay()
    @TypeConverter fun toDate(day: Long?): LocalDate? = day?.let(LocalDate::ofEpochDay)
}

/** Built with the SQLCipher open helper. */
@Database(
    entities = [
        AreaEntity::class,
        PregnantWomanEntity::class,
        AncVisitEntity::class,
        DeliveryOutcomeEntity::class,
        NewbornEntity::class,
        PncVisitEntity::class,
        HbncVisitEntity::class,
        SyncCursorEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun areaDao(): AreaDao
    abstract fun pregnantWomanDao(): PregnantWomanDao
    abstract fun ancVisitDao(): AncVisitDao
    abstract fun deliveryDao(): DeliveryDao
    abstract fun followUpDao(): FollowUpDao
    abstract fun syncDao(): SyncDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pregnant_women ADD COLUMN dateOfBirth INTEGER")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pregnant_women ADD COLUMN profilePhotoPath TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE anc_visits ADD COLUMN tdDate INTEGER")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_anc_visits_pwId_visitDate` ON `anc_visits` (`pwId`, `visitDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pnc_visits_status_scheduledDate` ON `pnc_visits` (`status`, `scheduledDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_hbnc_visits_status_scheduledDate` ON `hbnc_visits` (`status`, `scheduledDate`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val now = System.currentTimeMillis()
                val tablesNeedingUuidAndUpdatedAt = listOf(
                    "areas",
                    "anc_visits",
                    "delivery_outcomes",
                    "newborns",
                    "pnc_visits",
                    "hbnc_visits",
                )
                for (table in tablesNeedingUuidAndUpdatedAt) {
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `recordUuid` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `updatedByName` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `syncState` TEXT NOT NULL DEFAULT 'PENDING_PUSH'")

                    // Backfill unique UUIDs and timestamps for any pre-existing rows before adding UNIQUE index.
                    val ids = mutableListOf<Long>()
                    db.query("SELECT id FROM `$table`").use { cursor ->
                        while (cursor.moveToNext()) ids.add(cursor.getLong(0))
                    }
                    for (id in ids) {
                        db.execSQL(
                            "UPDATE `$table` SET `recordUuid` = ?, `updatedAt` = ? WHERE `id` = ?",
                            arrayOf<Any>(UUID.randomUUID().toString(), now, id),
                        )
                    }
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_${table}_recordUuid` ON `$table` (`recordUuid`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_${table}_syncState` ON `$table` (`syncState`)")
                }

                // Relax UNIQUE constraint on areas.name so soft-deleted areas never block active names.
                db.execSQL("DROP INDEX IF EXISTS `index_areas_name`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_areas_name` ON `areas` (`name`)")

                // pregnant_women already has recordUuid and updatedAt.
                db.execSQL("ALTER TABLE `pregnant_women` ADD COLUMN `updatedByName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `pregnant_women` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `pregnant_women` ADD COLUMN `syncState` TEXT NOT NULL DEFAULT 'PENDING_PUSH'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pregnant_women_syncState` ON `pregnant_women` (`syncState`)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `sync_cursors` (
                        `tableName` TEXT NOT NULL,
                        `lastServerUpdatedAt` TEXT NOT NULL,
                        `lastSyncedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tableName`)
                    )""".trimIndent(),
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `anc_visits` ADD COLUMN `reportPhotoPaths` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `pnc_visits` ADD COLUMN `reportPhotoPaths` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `hbnc_visits` ADD COLUMN `reportPhotoPaths` TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
