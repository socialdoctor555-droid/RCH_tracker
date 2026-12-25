package org.rch.register.data.db

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate

class Converters {
    @TypeConverter fun fromDate(date: LocalDate?): Long? = date?.toEpochDay()
    @TypeConverter fun toDate(day: Long?): LocalDate? = day?.let(LocalDate::ofEpochDay)
}

/** Built in Phase 3 with the SQLCipher open helper. */
@Database(
    entities = [AreaEntity::class, PregnantWomanEntity::class, AncVisitEntity::class,
        DeliveryOutcomeEntity::class, NewbornEntity::class, PncVisitEntity::class, HbncVisitEntity::class],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun areaDao(): AreaDao
    abstract fun pregnantWomanDao(): PregnantWomanDao
    abstract fun ancVisitDao(): AncVisitDao
    abstract fun deliveryDao(): DeliveryDao
    abstract fun followUpDao(): FollowUpDao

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
    }
}
