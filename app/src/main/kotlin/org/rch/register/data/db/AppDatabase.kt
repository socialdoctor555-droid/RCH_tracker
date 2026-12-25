package org.rch.register.data.db

import androidx.room.*
import java.time.LocalDate

class Converters {
    @TypeConverter fun fromDate(date: LocalDate?): Long? = date?.toEpochDay()
    @TypeConverter fun toDate(day: Long?): LocalDate? = day?.let(LocalDate::ofEpochDay)
}

/** Built in Phase 3 with the SQLCipher open helper. */
@Database(
    entities = [AreaEntity::class, PregnantWomanEntity::class, AncVisitEntity::class,
        DeliveryOutcomeEntity::class, NewbornEntity::class, PncVisitEntity::class, HbncVisitEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun areaDao(): AreaDao
    abstract fun pregnantWomanDao(): PregnantWomanDao
    abstract fun ancVisitDao(): AncVisitDao
    abstract fun deliveryDao(): DeliveryDao
    abstract fun followUpDao(): FollowUpDao
}
