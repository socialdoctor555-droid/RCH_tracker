package org.rch.register.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import org.rch.register.domain.ClinicalRules
import org.rch.register.domain.PwStatus
import org.rch.register.domain.SyncState
import java.time.LocalDate

data class PwWithVisits(
    @Embedded val woman: PregnantWomanEntity,
    @Relation(parentColumn = "id", entityColumn = "pwId") val visits: List<AncVisitEntity>,
)

data class DeliveryDateRow(
    val pwId: Long,
    val deliveryDate: LocalDate,
)

data class DuePncAlertRow(
    val pwId: Long,
    val areaId: Long,
    val motherName: String,
    val dayNumber: Int,
    val scheduledDate: LocalDate,
)

data class DueHbncAlertRow(
    val pwId: Long,
    val areaId: Long,
    val motherName: String,
    val babyLabel: String,
    val dayNumber: Int,
    val scheduledDate: LocalDate,
    val jointAnmCho: Boolean,
)

data class LiveNewbornAlertRow(
    val pwId: Long,
    val areaId: Long,
    val motherName: String,
    val babyLabel: String,
    val deliveryDate: LocalDate,
    val outcomeType: String,
    val notes: String,
)

@Dao
interface AreaDao {
    @Query("SELECT * FROM areas WHERE isDeleted = 0 ORDER BY name")
    fun observeAll(): Flow<List<AreaEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM areas WHERE isDeleted = 0 AND LOWER(TRIM(name)) = LOWER(TRIM(:name)) AND id != :excludeId)")
    suspend fun existsActiveWithName(name: String, excludeId: Long): Boolean

    @Insert suspend fun insert(area: AreaEntity): Long
    @Update suspend fun update(area: AreaEntity)
    @Delete suspend fun delete(area: AreaEntity)
}

@Dao
interface PregnantWomanDao {
    @Insert suspend fun insert(woman: PregnantWomanEntity): Long
    @Update suspend fun update(woman: PregnantWomanEntity)
    @Delete suspend fun delete(woman: PregnantWomanEntity)

    @Query("SELECT COUNT(*) FROM pregnant_women WHERE areaId = :areaId AND isDeleted = 0")
    suspend fun countActiveByArea(areaId: Long): Int

    @Transaction
    @Query("SELECT * FROM pregnant_women WHERE isDeleted = 0 ORDER BY name")
    fun observeAllWithVisits(): Flow<List<PwWithVisits>>

    @Query("SELECT * FROM pregnant_women WHERE id = :id AND isDeleted = 0")
    fun observe(id: Long): Flow<PregnantWomanEntity?>

    @Transaction
    @Query("SELECT * FROM pregnant_women WHERE areaId = :areaId AND isDeleted = 0 ORDER BY name")
    fun observeByArea(areaId: Long): Flow<List<PwWithVisits>>

    @Transaction
    @Query("SELECT * FROM pregnant_women WHERE status = :status AND isDeleted = 0 ORDER BY name")
    fun observeByStatus(status: PwStatus = PwStatus.ACTIVE_ANC): Flow<List<PwWithVisits>>

    @Query(
        """SELECT * FROM pregnant_women WHERE isDeleted = 0 AND (name LIKE '%' || :q || '%'
        OR husbandOrGuardianName LIKE '%' || :q || '%' OR mobileNumber LIKE '%' || :q || '%'
        OR rchMcpId LIKE '%' || :q || '%') ORDER BY name LIMIT 100"""
    )
    fun search(q: String): Flow<List<PregnantWomanEntity>>
}

@Dao
interface AncVisitDao {
    @Query("SELECT * FROM anc_visits WHERE pwId = :pwId AND isDeleted = 0 ORDER BY visitDate")
    fun observeFor(pwId: Long): Flow<List<AncVisitEntity>>

    @Query("SELECT * FROM anc_visits WHERE id = :id")
    suspend fun findById(id: Long): AncVisitEntity?

    @Query("SELECT COALESCE(MAX(visitNumber), 0) + 1 FROM anc_visits WHERE pwId = :pwId")
    suspend fun nextVisitNumber(pwId: Long): Int

    @Insert suspend fun insert(visit: AncVisitEntity): Long
    @Update suspend fun update(visit: AncVisitEntity)
    @Delete suspend fun delete(visit: AncVisitEntity)
}

@Dao
abstract class DeliveryDao {
    @Query("SELECT * FROM delivery_outcomes WHERE pwId = :pwId AND isDeleted = 0")
    abstract fun observeOutcome(pwId: Long): Flow<DeliveryOutcomeEntity?>

    @Query("SELECT * FROM delivery_outcomes WHERE isDeleted = 0")
    abstract fun observeAllOutcomes(): Flow<List<DeliveryOutcomeEntity>>

    @Query("SELECT pwId, deliveryDate FROM delivery_outcomes WHERE isDeleted = 0")
    abstract fun observeDeliveryDates(): Flow<List<DeliveryDateRow>>

    @Query("SELECT * FROM newborns WHERE deliveryId = :deliveryId AND isDeleted = 0 ORDER BY babyIndex")
    abstract fun observeNewborns(deliveryId: Long): Flow<List<NewbornEntity>>

    @Insert protected abstract suspend fun insertOutcome(outcome: DeliveryOutcomeEntity): Long
    @Insert protected abstract suspend fun insertNewborn(newborn: NewbornEntity): Long
    @Insert protected abstract suspend fun insertPnc(visits: List<PncVisitEntity>)
    @Insert protected abstract suspend fun insertHbnc(visits: List<HbncVisitEntity>)

    @Query(
        """UPDATE pregnant_women
        SET status = :status, statusChangedDate = :date, updatedAt = :now,
            updatedByName = :actorName, syncState = 'PENDING_PUSH'
        WHERE id = :pwId"""
    )
    protected abstract suspend fun setStatus(
        pwId: Long,
        status: PwStatus,
        date: LocalDate,
        now: Long,
        actorName: String,
    )

    /** Saves outcome, babies, schedules and status atomically with sync metadata. */
    @Transaction
    open suspend fun saveDelivery(
        outcome: DeliveryOutcomeEntity,
        babies: List<NewbornEntity>,
        rules: ClinicalRules,
        now: Long,
        actorName: String = "",
    ) {
        require(babies.size == outcome.babyCount) { "Baby count mismatch" }
        val deliveryId = insertOutcome(
            outcome.copy(
                updatedAt = now,
                updatedByName = actorName,
                syncState = SyncState.PENDING_PUSH,
            ),
        )
        insertPnc(
            rules.pncSchedule(outcome.deliveryDate).map {
                PncVisitEntity(
                    pwId = outcome.pwId,
                    dayNumber = it.dayNumber,
                    scheduledDate = it.date,
                    updatedAt = now,
                    updatedByName = actorName,
                    syncState = SyncState.PENDING_PUSH,
                )
            },
        )
        for (baby in babies) {
            val babyId = insertNewborn(
                baby.copy(
                    deliveryId = deliveryId,
                    updatedAt = now,
                    updatedByName = actorName,
                    syncState = SyncState.PENDING_PUSH,
                ),
            )
            insertHbnc(
                rules.hbncSchedule(outcome.deliveryDate, outcome.deliveryPlace, baby.outcomeType).map {
                    HbncVisitEntity(
                        newbornId = babyId,
                        dayNumber = it.dayNumber,
                        scheduledDate = it.date,
                        jointAnmCho = it.joint,
                        updatedAt = now,
                        updatedByName = actorName,
                        syncState = SyncState.PENDING_PUSH,
                    )
                },
            )
        }
        setStatus(outcome.pwId, PwStatus.DELIVERED_PNC_HBNC, outcome.deliveryDate, now, actorName)
    }
}

@Dao
interface FollowUpDao {
    @Query("SELECT * FROM pnc_visits WHERE pwId = :pwId AND isDeleted = 0 ORDER BY dayNumber")
    fun observePnc(pwId: Long): Flow<List<PncVisitEntity>>

    @Query("SELECT * FROM hbnc_visits WHERE newbornId = :newbornId AND isDeleted = 0 ORDER BY dayNumber")
    fun observeHbnc(newbornId: Long): Flow<List<HbncVisitEntity>>

    @Update suspend fun updatePnc(visit: PncVisitEntity)
    @Update suspend fun updateHbnc(visit: HbncVisitEntity)

    /** Women with a PNC visit due or missed. Pass today's date. */
    @Query(
        """SELECT DISTINCT p.* FROM pregnant_women p JOIN pnc_visits v ON v.pwId = p.id
        WHERE p.isDeleted = 0 AND v.isDeleted = 0
        AND p.status = 'DELIVERED_PNC_HBNC' AND v.status = 'PENDING' AND v.scheduledDate <= :today"""
    )
    fun observePncDue(today: LocalDate): Flow<List<PregnantWomanEntity>>

    /** Lightweight projection: only mother IDs with a PNC visit due or missed. */
    @Query(
        """SELECT DISTINCT v.pwId FROM pnc_visits v JOIN pregnant_women p ON p.id = v.pwId
        WHERE p.isDeleted = 0 AND v.isDeleted = 0
        AND v.status = 'PENDING' AND v.scheduledDate <= :today AND p.status = 'DELIVERED_PNC_HBNC'"""
    )
    fun observePncDueIds(today: LocalDate): Flow<List<Long>>

    /** One row (the mother's id) for each baby with an HBNC visit due or missed. */
    @Query(
        """SELECT d.pwId FROM hbnc_visits v JOIN newborns n ON n.id = v.newbornId
        JOIN delivery_outcomes d ON d.id = n.deliveryId JOIN pregnant_women p ON p.id = d.pwId
        WHERE v.isDeleted = 0 AND n.isDeleted = 0 AND d.isDeleted = 0 AND p.isDeleted = 0
        AND v.status = 'PENDING' AND v.scheduledDate <= :today AND p.status = 'DELIVERED_PNC_HBNC'
        GROUP BY n.id"""
    )
    fun observeHbncDueMothers(today: LocalDate): Flow<List<Long>>

    /** Babies with an HBNC visit due or missed. */
    @Query(
        """SELECT DISTINCT n.* FROM hbnc_visits v JOIN newborns n ON n.id = v.newbornId
        JOIN delivery_outcomes d ON d.id = n.deliveryId JOIN pregnant_women p ON p.id = d.pwId
        WHERE v.isDeleted = 0 AND n.isDeleted = 0 AND d.isDeleted = 0 AND p.isDeleted = 0
        AND v.status = 'PENDING' AND v.scheduledDate <= :today AND p.status = 'DELIVERED_PNC_HBNC'"""
    )
    fun observeHbncDue(today: LocalDate): Flow<List<NewbornEntity>>
}

/** Sync engine queries, UUID lookups, safe non-cascading writes, and cursor management. */
@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_cursors WHERE tableName = :tableName")
    suspend fun getCursor(tableName: String): SyncCursorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCursor(cursor: SyncCursorEntity)

    @Query("DELETE FROM sync_cursors")
    suspend fun clearCursors()

    @Query(
        """SELECT
            (SELECT COUNT(*) FROM areas WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM pregnant_women WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM anc_visits WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM delivery_outcomes WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM newborns WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM pnc_visits WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM hbnc_visits WHERE syncState = 'PENDING_PUSH')"""
    )
    fun observePendingCount(): Flow<Int>

    @Query(
        """SELECT
            (SELECT COUNT(*) FROM areas WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM pregnant_women WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM anc_visits WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM delivery_outcomes WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM newborns WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM pnc_visits WHERE syncState = 'PENDING_PUSH') +
            (SELECT COUNT(*) FROM hbnc_visits WHERE syncState = 'PENDING_PUSH')"""
    )
    suspend fun pendingTotalCount(): Int

    // --- Lifetime profile statistics (read-only, zero schema change) ---
    @Query("SELECT COUNT(*) FROM pregnant_women WHERE isDeleted = 0")
    suspend fun countAllWomen(): Int

    @Query("SELECT COUNT(*) FROM pregnant_women WHERE isDeleted = 0 AND status = 'ACTIVE_ANC'")
    suspend fun countActiveWomen(): Int

    @Query("SELECT COUNT(*) FROM pregnant_women WHERE isDeleted = 0 AND status IN ('DELIVERED_PNC_HBNC', 'CLOSED')")
    suspend fun countDeliveredOrClosedWomen(): Int

    @Query("SELECT COUNT(*) FROM pregnant_women WHERE isDeleted = 0 AND LOWER(TRIM(updatedByName)) = LOWER(TRIM(:actor))")
    suspend fun countWomenByActor(actor: String): Int

    @Query("SELECT COUNT(*) FROM anc_visits WHERE isDeleted = 0")
    suspend fun countAllAncVisits(): Int

    @Query("SELECT COUNT(*) FROM anc_visits WHERE isDeleted = 0 AND LOWER(TRIM(updatedByName)) = LOWER(TRIM(:actor))")
    suspend fun countAncByActor(actor: String): Int

    @Query("SELECT COUNT(*) FROM delivery_outcomes WHERE isDeleted = 0")
    suspend fun countAllDeliveries(): Int

    @Query("SELECT COUNT(*) FROM pnc_visits WHERE isDeleted = 0 AND status IN ('DONE', 'COMPLETED')")
    suspend fun countCompletedPnc(): Int

    @Query("SELECT COUNT(*) FROM hbnc_visits WHERE isDeleted = 0 AND status IN ('DONE', 'COMPLETED')")
    suspend fun countCompletedHbnc(): Int

    @Query("SELECT reportPhotoPaths FROM anc_visits WHERE isDeleted = 0 AND reportPhotoPaths != ''")
    suspend fun ancReportPhotoStrings(): List<String>

    @Query("SELECT reportPhotoPaths FROM pnc_visits WHERE isDeleted = 0 AND reportPhotoPaths != ''")
    suspend fun pncReportPhotoStrings(): List<String>

    @Query("SELECT reportPhotoPaths FROM hbnc_visits WHERE isDeleted = 0 AND reportPhotoPaths != ''")
    suspend fun hbncReportPhotoStrings(): List<String>

    @Query("SELECT MIN(registrationDate) FROM pregnant_women WHERE isDeleted = 0")
    suspend fun earliestRegistrationDate(): LocalDate?

    // --- On-demand Notification Center due alerts (queried only when Notifications opens) ---
    @Query(
        """SELECT p.id AS pwId, p.areaId AS areaId, p.name AS motherName,
        v.dayNumber AS dayNumber, v.scheduledDate AS scheduledDate
        FROM pnc_visits v
        JOIN pregnant_women p ON p.id = v.pwId
        WHERE p.isDeleted = 0 AND v.isDeleted = 0
        AND p.status = 'DELIVERED_PNC_HBNC'
        AND v.status = 'PENDING'
        AND v.scheduledDate <= :untilDate
        ORDER BY v.scheduledDate ASC, p.name ASC
        LIMIT 150"""
    )
    suspend fun duePncAlerts(untilDate: LocalDate): List<DuePncAlertRow>

    @Query(
        """SELECT p.id AS pwId, p.areaId AS areaId, p.name AS motherName,
        n.label AS babyLabel, v.dayNumber AS dayNumber,
        v.scheduledDate AS scheduledDate, v.jointAnmCho AS jointAnmCho
        FROM hbnc_visits v
        JOIN newborns n ON n.id = v.newbornId
        JOIN delivery_outcomes d ON d.id = n.deliveryId
        JOIN pregnant_women p ON p.id = d.pwId
        WHERE v.isDeleted = 0 AND n.isDeleted = 0 AND d.isDeleted = 0 AND p.isDeleted = 0
        AND p.status = 'DELIVERED_PNC_HBNC'
        AND v.status = 'PENDING'
        AND v.scheduledDate <= :untilDate
        ORDER BY v.scheduledDate ASC, p.name ASC
        LIMIT 150"""
    )
    suspend fun dueHbncAlerts(untilDate: LocalDate): List<DueHbncAlertRow>

    @Query(
        """SELECT p.id AS pwId, p.areaId AS areaId, p.name AS motherName,
        n.label AS babyLabel, d.deliveryDate AS deliveryDate, n.outcomeType AS outcomeType,
        n.notes AS notes
        FROM newborns n
        JOIN delivery_outcomes d ON d.id = n.deliveryId
        JOIN pregnant_women p ON p.id = d.pwId
        WHERE n.isDeleted = 0 AND d.isDeleted = 0 AND p.isDeleted = 0
        AND p.status IN ('DELIVERED_PNC_HBNC', 'ACTIVE_ANC')
        ORDER BY d.deliveryDate DESC, p.name ASC
        LIMIT 300"""
    )
    suspend fun allActiveNewbornAlerts(): List<LiveNewbornAlertRow>

    @Query(
        """SELECT p.id AS pwId, p.areaId AS areaId, p.name AS motherName,
        n.label AS babyLabel, d.deliveryDate AS deliveryDate, n.outcomeType AS outcomeType,
        n.notes AS notes
        FROM newborns n
        JOIN delivery_outcomes d ON d.id = n.deliveryId
        JOIN pregnant_women p ON p.id = d.pwId
        WHERE n.isDeleted = 0 AND d.isDeleted = 0 AND p.isDeleted = 0
        AND p.status IN ('DELIVERED_PNC_HBNC', 'ACTIVE_ANC')
        ORDER BY d.deliveryDate DESC, p.name ASC
        LIMIT 300"""
    )
    fun observeActiveNewbornAlerts(): Flow<List<LiveNewbornAlertRow>>

    // --- Area-scoped export queries for WhatsApp .rchsync (read-only, zero schema change) ---
    @Query("SELECT * FROM areas")
    suspend fun allAreas(): List<AreaEntity>

    @Query("SELECT * FROM pregnant_women")
    suspend fun allWomen(): List<PregnantWomanEntity>

    @Query("SELECT * FROM pregnant_women WHERE areaId = :areaId")
    suspend fun womenByArea(areaId: Long): List<PregnantWomanEntity>

    @Query("SELECT * FROM anc_visits WHERE pwId IN (:pwIds)")
    suspend fun ancByPwIds(pwIds: List<Long>): List<AncVisitEntity>

    @Query("SELECT * FROM delivery_outcomes WHERE pwId IN (:pwIds)")
    suspend fun deliveriesByPwIds(pwIds: List<Long>): List<DeliveryOutcomeEntity>

    @Query("SELECT * FROM newborns WHERE deliveryId IN (:deliveryIds)")
    suspend fun newbornsByDeliveryIds(deliveryIds: List<Long>): List<NewbornEntity>

    @Query("SELECT * FROM pnc_visits WHERE pwId IN (:pwIds)")
    suspend fun pncByPwIds(pwIds: List<Long>): List<PncVisitEntity>

    @Query("SELECT * FROM hbnc_visits WHERE newbornId IN (:newbornIds)")
    suspend fun hbncByNewbornIds(newbornIds: List<Long>): List<HbncVisitEntity>

    // --- Pending push queries (parents before children) ---
    @Query("SELECT * FROM areas WHERE syncState = 'PENDING_PUSH'")
    suspend fun pendingAreas(): List<AreaEntity>

    @Query("SELECT * FROM pregnant_women WHERE syncState = 'PENDING_PUSH'")
    suspend fun pendingWomen(): List<PregnantWomanEntity>

    @Query("SELECT * FROM anc_visits WHERE syncState = 'PENDING_PUSH'")
    suspend fun pendingAncVisits(): List<AncVisitEntity>

    @Query("SELECT * FROM delivery_outcomes WHERE syncState = 'PENDING_PUSH'")
    suspend fun pendingDeliveries(): List<DeliveryOutcomeEntity>

    @Query("SELECT * FROM newborns WHERE syncState = 'PENDING_PUSH'")
    suspend fun pendingNewborns(): List<NewbornEntity>

    @Query("SELECT * FROM pnc_visits WHERE syncState = 'PENDING_PUSH'")
    suspend fun pendingPncVisits(): List<PncVisitEntity>

    @Query("SELECT * FROM hbnc_visits WHERE syncState = 'PENDING_PUSH'")
    suspend fun pendingHbncVisits(): List<HbncVisitEntity>

    // --- ID & UUID lookups for parent resolution and conflict checking ---
    @Query("SELECT * FROM areas WHERE id = :id") suspend fun findAreaById(id: Long): AreaEntity?
    @Query("SELECT * FROM areas WHERE recordUuid = :uuid") suspend fun findAreaByUuid(uuid: String): AreaEntity?

    @Query("SELECT * FROM pregnant_women WHERE id = :id") suspend fun findWomanById(id: Long): PregnantWomanEntity?
    @Query("SELECT * FROM pregnant_women WHERE recordUuid = :uuid") suspend fun findWomanByUuid(uuid: String): PregnantWomanEntity?
    @Query(
        """SELECT * FROM pregnant_women
        WHERE profilePhotoPath = :name OR aadhaarFrontPhotoPath = :name OR aadhaarBackPhotoPath = :name
        LIMIT 1"""
    )
    suspend fun findWomanByPhotoName(name: String): PregnantWomanEntity?
    @Query("SELECT * FROM anc_visits WHERE usgEncryptedPhotoPath = :name OR reportPhotoPaths LIKE '%' || :name || '%' LIMIT 1")
    suspend fun findAncByPhotoName(name: String): AncVisitEntity?
    @Query("SELECT * FROM pnc_visits WHERE reportPhotoPaths LIKE '%' || :name || '%' LIMIT 1")
    suspend fun findPncByPhotoName(name: String): PncVisitEntity?
    @Query("SELECT * FROM hbnc_visits WHERE reportPhotoPaths LIKE '%' || :name || '%' LIMIT 1")
    suspend fun findHbncByPhotoName(name: String): HbncVisitEntity?

    @Query("SELECT * FROM anc_visits WHERE recordUuid = :uuid") suspend fun findAncByUuid(uuid: String): AncVisitEntity?
    @Query("SELECT * FROM anc_visits WHERE pwId = :pwId AND visitNumber = :visitNumber")
    suspend fun findAncByNaturalKey(pwId: Long, visitNumber: Int): AncVisitEntity?

    @Query("SELECT * FROM delivery_outcomes WHERE id = :id") suspend fun findDeliveryById(id: Long): DeliveryOutcomeEntity?
    @Query("SELECT * FROM delivery_outcomes WHERE recordUuid = :uuid") suspend fun findDeliveryByUuid(uuid: String): DeliveryOutcomeEntity?
    @Query("SELECT * FROM delivery_outcomes WHERE pwId = :pwId") suspend fun findDeliveryByPwId(pwId: Long): DeliveryOutcomeEntity?

    @Query("SELECT * FROM newborns WHERE id = :id") suspend fun findNewbornById(id: Long): NewbornEntity?
    @Query("SELECT * FROM newborns WHERE recordUuid = :uuid") suspend fun findNewbornByUuid(uuid: String): NewbornEntity?
    @Query("SELECT * FROM newborns WHERE deliveryId = :deliveryId AND babyIndex = :babyIndex")
    suspend fun findNewbornByNaturalKey(deliveryId: Long, babyIndex: Int): NewbornEntity?

    @Query("SELECT * FROM pnc_visits WHERE recordUuid = :uuid") suspend fun findPncByUuid(uuid: String): PncVisitEntity?
    @Query("SELECT * FROM pnc_visits WHERE pwId = :pwId AND dayNumber = :dayNumber")
    suspend fun findPncByNaturalKey(pwId: Long, dayNumber: Int): PncVisitEntity?

    @Query("SELECT * FROM hbnc_visits WHERE recordUuid = :uuid") suspend fun findHbncByUuid(uuid: String): HbncVisitEntity?
    @Query("SELECT * FROM hbnc_visits WHERE newbornId = :newbornId AND dayNumber = :dayNumber")
    suspend fun findHbncByNaturalKey(newbornId: Long, dayNumber: Int): HbncVisitEntity?

    // --- Safe non-cascading insert/update primitives (never uses REPLACE on FK parents) ---
    @Insert suspend fun insertArea(entity: AreaEntity): Long
    @Update suspend fun updateArea(entity: AreaEntity)

    @Insert suspend fun insertWoman(entity: PregnantWomanEntity): Long
    @Update suspend fun updateWoman(entity: PregnantWomanEntity)

    @Insert suspend fun insertAnc(entity: AncVisitEntity): Long
    @Update suspend fun updateAnc(entity: AncVisitEntity)

    @Insert suspend fun insertDelivery(entity: DeliveryOutcomeEntity): Long
    @Update suspend fun updateDelivery(entity: DeliveryOutcomeEntity)

    @Insert suspend fun insertNewborn(entity: NewbornEntity): Long
    @Update suspend fun updateNewborn(entity: NewbornEntity)

    @Insert suspend fun insertPnc(entity: PncVisitEntity): Long
    @Update suspend fun updatePnc(entity: PncVisitEntity)

    @Insert suspend fun insertHbnc(entity: HbncVisitEntity): Long
    @Update suspend fun updateHbnc(entity: HbncVisitEntity)

    // --- Race-safe SYNCED markers (only flip if record was not edited again mid-push) ---
    @Query("UPDATE areas SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :expectedUpdatedAt")
    suspend fun markAreaSynced(id: Long, expectedUpdatedAt: Long)

    @Query("UPDATE pregnant_women SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :expectedUpdatedAt")
    suspend fun markWomanSynced(id: Long, expectedUpdatedAt: Long)

    @Query("UPDATE anc_visits SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :expectedUpdatedAt")
    suspend fun markAncSynced(id: Long, expectedUpdatedAt: Long)

    @Query("UPDATE delivery_outcomes SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :expectedUpdatedAt")
    suspend fun markDeliverySynced(id: Long, expectedUpdatedAt: Long)

    @Query("UPDATE newborns SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :expectedUpdatedAt")
    suspend fun markNewbornSynced(id: Long, expectedUpdatedAt: Long)

    @Query("UPDATE pnc_visits SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :expectedUpdatedAt")
    suspend fun markPncSynced(id: Long, expectedUpdatedAt: Long)

    @Query("UPDATE hbnc_visits SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :expectedUpdatedAt")
    suspend fun markHbncSynced(id: Long, expectedUpdatedAt: Long)

    // --- ANM-only soft-delete cascade (preserves sync tombstones across Supabase & WhatsApp) ---
    @Query(
        """UPDATE hbnc_visits
        SET isDeleted = 1, syncState = 'PENDING_PUSH', updatedAt = :now, updatedByName = :actorName
        WHERE newbornId IN (
            SELECT n.id FROM newborns n
            JOIN delivery_outcomes d ON d.id = n.deliveryId
            WHERE d.pwId = :pwId
        )"""
    )
    suspend fun softDeleteHbncByPw(pwId: Long, now: Long, actorName: String)

    @Query(
        """UPDATE pnc_visits
        SET isDeleted = 1, syncState = 'PENDING_PUSH', updatedAt = :now, updatedByName = :actorName
        WHERE pwId = :pwId"""
    )
    suspend fun softDeletePncByPw(pwId: Long, now: Long, actorName: String)

    @Query(
        """UPDATE newborns
        SET isDeleted = 1, syncState = 'PENDING_PUSH', updatedAt = :now, updatedByName = :actorName
        WHERE deliveryId IN (SELECT id FROM delivery_outcomes WHERE pwId = :pwId)"""
    )
    suspend fun softDeleteNewbornsByPw(pwId: Long, now: Long, actorName: String)

    @Query(
        """UPDATE delivery_outcomes
        SET isDeleted = 1, syncState = 'PENDING_PUSH', updatedAt = :now, updatedByName = :actorName
        WHERE pwId = :pwId"""
    )
    suspend fun softDeleteDeliveriesByPw(pwId: Long, now: Long, actorName: String)

    @Query(
        """UPDATE anc_visits
        SET isDeleted = 1, syncState = 'PENDING_PUSH', updatedAt = :now, updatedByName = :actorName
        WHERE pwId = :pwId"""
    )
    suspend fun softDeleteAncByPw(pwId: Long, now: Long, actorName: String)

    @Query(
        """UPDATE pregnant_women
        SET isDeleted = 1, syncState = 'PENDING_PUSH', updatedAt = :now, updatedByName = :actorName
        WHERE id = :pwId"""
    )
    suspend fun softDeleteWomanById(pwId: Long, now: Long, actorName: String)

    @Transaction
    suspend fun softDeleteWomanCascade(pwId: Long, now: Long, actorName: String) {
        softDeleteHbncByPw(pwId, now, actorName)
        softDeletePncByPw(pwId, now, actorName)
        softDeleteNewbornsByPw(pwId, now, actorName)
        softDeleteDeliveriesByPw(pwId, now, actorName)
        softDeleteAncByPw(pwId, now, actorName)
        softDeleteWomanById(pwId, now, actorName)
    }
}
