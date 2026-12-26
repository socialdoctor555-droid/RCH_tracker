package org.rch.register.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import org.rch.register.domain.ClinicalRules
import org.rch.register.domain.PwStatus
import java.time.LocalDate

data class PwWithVisits(
    @Embedded val woman: PregnantWomanEntity,
    @Relation(parentColumn = "id", entityColumn = "pwId") val visits: List<AncVisitEntity>,
)

data class DeliveryDateRow(
    val pwId: Long,
    val deliveryDate: LocalDate,
)

@Dao
interface AreaDao {
    @Query("SELECT * FROM areas ORDER BY name") fun observeAll(): Flow<List<AreaEntity>>
    @Insert suspend fun insert(area: AreaEntity): Long
    @Update suspend fun update(area: AreaEntity)
    @Delete suspend fun delete(area: AreaEntity)
}

@Dao
interface PregnantWomanDao {
    @Insert suspend fun insert(woman: PregnantWomanEntity): Long
    @Update suspend fun update(woman: PregnantWomanEntity)
    @Delete suspend fun delete(woman: PregnantWomanEntity)
    @Transaction
    @Query("SELECT * FROM pregnant_women ORDER BY name")
    fun observeAllWithVisits(): Flow<List<PwWithVisits>>

    @Query("SELECT * FROM pregnant_women WHERE id = :id") fun observe(id: Long): Flow<PregnantWomanEntity?>

    @Transaction
    @Query("SELECT * FROM pregnant_women WHERE areaId = :areaId ORDER BY name")
    fun observeByArea(areaId: Long): Flow<List<PwWithVisits>>

    @Transaction
    @Query("SELECT * FROM pregnant_women WHERE status = :status ORDER BY name")
    fun observeByStatus(status: PwStatus = PwStatus.ACTIVE_ANC): Flow<List<PwWithVisits>>

    @Query(
        """SELECT * FROM pregnant_women WHERE name LIKE '%' || :q || '%'
        OR husbandOrGuardianName LIKE '%' || :q || '%' OR mobileNumber LIKE '%' || :q || '%'
        OR rchMcpId LIKE '%' || :q || '%' ORDER BY name LIMIT 100"""
    )
    fun search(q: String): Flow<List<PregnantWomanEntity>>
}

@Dao
interface AncVisitDao {
    @Query("SELECT * FROM anc_visits WHERE pwId = :pwId ORDER BY visitDate")
    fun observeFor(pwId: Long): Flow<List<AncVisitEntity>>
    @Query("SELECT COALESCE(MAX(visitNumber), 0) + 1 FROM anc_visits WHERE pwId = :pwId")
    suspend fun nextVisitNumber(pwId: Long): Int
    @Insert suspend fun insert(visit: AncVisitEntity): Long
    @Update suspend fun update(visit: AncVisitEntity)
    @Delete suspend fun delete(visit: AncVisitEntity)
}

@Dao
abstract class DeliveryDao {
    @Query("SELECT * FROM delivery_outcomes WHERE pwId = :pwId")
    abstract fun observeOutcome(pwId: Long): Flow<DeliveryOutcomeEntity?>
    @Query("SELECT * FROM delivery_outcomes")
    abstract fun observeAllOutcomes(): Flow<List<DeliveryOutcomeEntity>>
    @Query("SELECT pwId, deliveryDate FROM delivery_outcomes")
    abstract fun observeDeliveryDates(): Flow<List<DeliveryDateRow>>
    @Query("SELECT * FROM newborns WHERE deliveryId = :deliveryId ORDER BY babyIndex")
    abstract fun observeNewborns(deliveryId: Long): Flow<List<NewbornEntity>>
    @Insert protected abstract suspend fun insertOutcome(outcome: DeliveryOutcomeEntity): Long
    @Insert protected abstract suspend fun insertNewborn(newborn: NewbornEntity): Long
    @Insert protected abstract suspend fun insertPnc(visits: List<PncVisitEntity>)
    @Insert protected abstract suspend fun insertHbnc(visits: List<HbncVisitEntity>)
    @Query("UPDATE pregnant_women SET status = :status, statusChangedDate = :date, updatedAt = :now WHERE id = :pwId")
    protected abstract suspend fun setStatus(pwId: Long, status: PwStatus, date: LocalDate, now: Long)

    /** Saves outcome, babies, schedules and status atomically. */
    @Transaction
    open suspend fun saveDelivery(
        outcome: DeliveryOutcomeEntity, babies: List<NewbornEntity>, rules: ClinicalRules, now: Long,
    ) {
        require(babies.size == outcome.babyCount) { "Baby count mismatch" }
        val deliveryId = insertOutcome(outcome)
        insertPnc(rules.pncSchedule(outcome.deliveryDate).map {
            PncVisitEntity(pwId = outcome.pwId, dayNumber = it.dayNumber, scheduledDate = it.date)
        })
        for (baby in babies) {
            val babyId = insertNewborn(baby.copy(deliveryId = deliveryId))
            insertHbnc(rules.hbncSchedule(outcome.deliveryDate, outcome.deliveryPlace, baby.outcomeType).map {
                HbncVisitEntity(newbornId = babyId, dayNumber = it.dayNumber, scheduledDate = it.date, jointAnmCho = it.joint)
            })
        }
        setStatus(outcome.pwId, PwStatus.DELIVERED_PNC_HBNC, outcome.deliveryDate, now)
    }
}

@Dao
interface FollowUpDao {
    @Query("SELECT * FROM pnc_visits WHERE pwId = :pwId ORDER BY dayNumber")
    fun observePnc(pwId: Long): Flow<List<PncVisitEntity>>
    @Query("SELECT * FROM hbnc_visits WHERE newbornId = :newbornId ORDER BY dayNumber")
    fun observeHbnc(newbornId: Long): Flow<List<HbncVisitEntity>>
    @Update suspend fun updatePnc(visit: PncVisitEntity)
    @Update suspend fun updateHbnc(visit: HbncVisitEntity)

    /** Women with a PNC visit due or missed. Pass today's date. */
    @Query(
        """SELECT DISTINCT p.* FROM pregnant_women p JOIN pnc_visits v ON v.pwId = p.id
        WHERE p.status = 'DELIVERED_PNC_HBNC' AND v.status = 'PENDING' AND v.scheduledDate <= :today"""
    )
    fun observePncDue(today: LocalDate): Flow<List<PregnantWomanEntity>>

    /** Lightweight projection: only mother IDs with a PNC visit due or missed. */
    @Query(
        """SELECT DISTINCT v.pwId FROM pnc_visits v JOIN pregnant_women p ON p.id = v.pwId
        WHERE v.status = 'PENDING' AND v.scheduledDate <= :today AND p.status = 'DELIVERED_PNC_HBNC'"""
    )
    fun observePncDueIds(today: LocalDate): Flow<List<Long>>

    /** One row (the mother's id) for each baby with an HBNC visit due or missed. */
    @Query(
        """SELECT d.pwId FROM hbnc_visits v JOIN newborns n ON n.id = v.newbornId
        JOIN delivery_outcomes d ON d.id = n.deliveryId JOIN pregnant_women p ON p.id = d.pwId
        WHERE v.status = 'PENDING' AND v.scheduledDate <= :today AND p.status = 'DELIVERED_PNC_HBNC'
        GROUP BY n.id"""
    )
    fun observeHbncDueMothers(today: LocalDate): Flow<List<Long>>

    /** Babies with an HBNC visit due or missed. */
    @Query(
        """SELECT DISTINCT n.* FROM hbnc_visits v JOIN newborns n ON n.id = v.newbornId
        JOIN delivery_outcomes d ON d.id = n.deliveryId JOIN pregnant_women p ON p.id = d.pwId
        WHERE v.status = 'PENDING' AND v.scheduledDate <= :today AND p.status = 'DELIVERED_PNC_HBNC'"""
    )
    fun observeHbncDue(today: LocalDate): Flow<List<NewbornEntity>>
}
