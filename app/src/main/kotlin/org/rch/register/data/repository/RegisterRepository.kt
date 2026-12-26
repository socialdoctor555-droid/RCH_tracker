package org.rch.register.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import org.rch.register.data.db.*
import org.rch.register.data.photo.PhotoStore
import org.rch.register.domain.*
import org.rch.register.security.KeystoreCrypto
import android.graphics.Bitmap
import java.io.File
import java.time.LocalDate

enum class PhotoSlot { PROFILE, AADHAAR_FRONT, AADHAAR_BACK }

@OptIn(ExperimentalCoroutinesApi::class)
class RegisterRepository(
    private val db: AppDatabase, val rules: ClinicalRules,
    private val crypto: KeystoreCrypto, private val photos: PhotoStore,
) {
    private val women = db.pregnantWomanDao()
    private val followUps = db.followUpDao()

    /** Re-checks the date every minute so counts roll over at midnight. */
    private val today: Flow<LocalDate> = flow {
        while (true) { emit(LocalDate.now()); delay(60_000) }
    }.distinctUntilChanged()

    val summaries: Flow<List<PwSummary>> = today.flatMapLatest { date ->
        combine(
            women.observeAllWithVisits(),
            followUps.observePncDue(date),
            followUps.observeHbncDueMothers(date),
            db.deliveryDao().observeAllOutcomes(),
        ) { all, pnc, hbnc, deliveries ->
            val pncIds = pnc.map { it.id }.toSet()
            val babies = hbnc.groupingBy { it }.eachCount()
            val deliveryDates = deliveries.associate { it.pwId to it.deliveryDate }
            all.map { summarise(it, date, it.woman.id in pncIds, babies[it.woman.id] ?: 0, deliveryDates[it.woman.id]) }
        }
    }.flowOn(Dispatchers.Default)

    private fun summarise(
        record: PwWithVisits,
        date: LocalDate,
        pncDue: Boolean,
        hbncDue: Int,
        deliveryDate: LocalDate?,
    ): PwSummary {
        val w = record.woman
        val lmp = rules.effectiveLmp(w.lmpDate, w.eddOverrideDate)
        val active = w.status == PwStatus.ACTIVE_ANC
        val states = rules.ancStates(lmp, w.registrationDate, record.visits.map { it.visitDate }, date)
        // Only the latest closed window counts as missed, and not once the current one is done.
        val lastClosed = states.lastOrNull { it.end.isBefore(date) }
        val current = states.firstOrNull { !date.isBefore(it.start) && !date.isAfter(it.end) }
        val riskResult = rules.risk(w.riskProfile(), record.visits.map { it.reading() })
        return PwSummary(
            woman = w, weeks = rules.gestationalWeeks(lmp, date), edd = w.edd(rules),
            ancDue = active && states.any { it.state == DueState.DUE },
            ancMissed = active && lastClosed?.state == DueState.MISSED && current?.state != DueState.COMPLETED,
            deliveryDue = active && rules.isDeliveryDue(w.edd(rules), date),
            highRisk = riskResult.isHighRisk,
            pncDue = pncDue, hbncDueBabies = hbncDue,
            deliveryDate = deliveryDate,
            riskReasons = riskResult.reasons,
        )
    }

    fun search(query: String): Flow<List<PwSummary>> =
        if (query.isBlank()) flowOf(emptyList())
        else combine(women.search(query.trim()), summaries) { found, all ->
            val ids = found.map { it.id }.toSet()
            all.filter { it.woman.id in ids }
        }

    private fun delivery(pwId: Long): Flow<DeliveryRecord?> =
        db.deliveryDao().observeOutcome(pwId).flatMapLatest { outcome ->
            if (outcome == null) flowOf(null)
            else db.deliveryDao().observeNewborns(outcome.id).flatMapLatest { babies ->
                if (babies.isEmpty()) flowOf(DeliveryRecord(outcome, emptyList()))
                else combine(babies.map { baby ->
                    followUps.observeHbnc(baby.id).map { BabyRecord(baby, it) }
                }) { DeliveryRecord(outcome, it.toList()) }
            }
        }

    fun detail(pwId: Long): Flow<PwDetail?> = today.flatMapLatest { date ->
        combine(women.observe(pwId), db.ancVisitDao().observeFor(pwId), delivery(pwId), followUps.observePnc(pwId)) {
                w, visits, delivery, pnc ->
            if (w == null) return@combine null
            val lmp = rules.effectiveLmp(w.lmpDate, w.eddOverrideDate)
            val bmi = if (w.bookingWeightKg != null && w.heightCm != null)
                rules.bmi(w.bookingWeightKg, w.heightCm) else null
            val latestWeight = visits.lastOrNull { it.weightKg != null }?.weightKg
            val given = visits.filter { it.tdDoseGiven != TdDose.NONE }.associate { it.tdDoseGiven to (it.tdDate ?: it.visitDate) }
            PwDetail(
                woman = w, visits = visits, delivery = delivery, pnc = pnc,
                weeks = rules.gestationalWeeks(lmp, delivery?.outcome?.deliveryDate ?: date), edd = w.edd(rules),
                ancWindows = rules.ancStates(lmp, w.registrationDate, visits.map { it.visitDate }, date),
                risk = rules.risk(w.riskProfile(), visits.map { it.reading() }),
                td = rules.tdAdvice(w.priorTwoTdWithinThreeYears, given, date),
                bmi = bmi, recommendedGain = bmi?.let(rules::recommendedGain),
                weightGainKg = if (latestWeight != null && w.bookingWeightKg != null)
                    latestWeight - w.bookingWeightKg else null,
            )
        }
    }

    val areas: Flow<List<AreaEntity>> = db.areaDao().observeAll()

    suspend fun saveArea(area: AreaEntity) {
        require(area.name.isNotBlank())
        val clean = area.copy(name = area.name.trim())
        if (area.id == 0L) db.areaDao().insert(clean.copy(createdAt = System.currentTimeMillis()))
        else db.areaDao().update(clean)
    }

    suspend fun deleteArea(area: AreaEntity) = db.areaDao().delete(area)

    /** [aadhaar]: null keeps the stored number, blank clears it. */
    suspend fun saveWoman(
        woman: PregnantWomanEntity,
        aadhaar: String?,
        replacedPhotos: List<String> = emptyList(),
    ): Long {
        val encrypted = when {
            aadhaar == null -> woman.aadhaarEncrypted
            aadhaar.isBlank() -> null
            else -> withContext(Dispatchers.IO) { crypto.encryptText(aadhaar.trim()) }
        }
        val row = woman.copy(aadhaarEncrypted = encrypted, updatedAt = System.currentTimeMillis())
        val id = if (row.id == 0L) women.insert(row) else { women.update(row); row.id }
        val kept = setOfNotNull(row.profilePhotoPath, row.aadhaarFrontPhotoPath, row.aadhaarBackPhotoPath)
        replacedPhotos.distinct().filter { it !in kept }.forEach { oldName ->
            withContext(Dispatchers.IO) { runCatching { photos.delete(oldName) } }
        }
        return id
    }

    suspend fun revealAadhaar(woman: PregnantWomanEntity): String? =
        withContext(Dispatchers.IO) { woman.aadhaarEncrypted?.let(crypto::decryptText) }

    suspend fun changeStatus(
        woman: PregnantWomanEntity,
        status: PwStatus,
        notes: String,
        date: LocalDate = LocalDate.now(),
    ) = women.update(woman.copy(status = status, statusReasonNotes = notes,
            statusChangedDate = date, updatedAt = System.currentTimeMillis()))

    suspend fun saveVisit(woman: PregnantWomanEntity, visit: AncVisitEntity) = db.withTransaction {
        val lmp = rules.effectiveLmp(woman.lmpDate, woman.eddOverrideDate)
        val weeks = rules.gestationalWeeks(lmp, visit.visitDate)
        val dao = db.ancVisitDao()
        val row = visit.copy(pwId = woman.id, pogWeeksAtVisit = weeks, matchedWindowNumber = rules.windowFor(weeks))
        if (row.id == 0L) dao.insert(row.copy(visitNumber = dao.nextVisitNumber(woman.id))) else dao.update(row)
    }

    suspend fun recordDelivery(
        woman: PregnantWomanEntity, outcome: DeliveryOutcomeEntity, babies: List<NewbornEntity>,
    ) {
        check(woman.status == PwStatus.ACTIVE_ANC) { "Delivery already recorded or record closed" }
        db.deliveryDao().saveDelivery(outcome.copy(pwId = woman.id), babies, rules, System.currentTimeMillis())
    }

    suspend fun updatePnc(visit: PncVisitEntity) = followUps.updatePnc(visit)
    suspend fun updateHbnc(visit: HbncVisitEntity) = followUps.updateHbnc(visit)

    /** [temp] is a camera capture in cacheDir; PhotoStore deletes it. */
    suspend fun importPhoto(temp: File): String = withContext(Dispatchers.IO) { photos.import(temp) }
    suspend fun importPhoto(uri: android.net.Uri): String = withContext(Dispatchers.IO) { photos.import(uri) }
    suspend fun deletePhotoFile(name: String) = withContext(Dispatchers.IO) { runCatching { photos.delete(name) } }

    suspend fun attachPhoto(woman: PregnantWomanEntity, slot: PhotoSlot, temp: File) =
        setPhoto(woman, slot, importPhoto(temp))

    suspend fun attachPhoto(woman: PregnantWomanEntity, slot: PhotoSlot, uri: android.net.Uri) =
        setPhoto(woman, slot, importPhoto(uri))

    /** Passing null deletes the photo in [slot]. */
    suspend fun setPhoto(woman: PregnantWomanEntity, slot: PhotoSlot, name: String?) {
        val old = when (slot) {
            PhotoSlot.PROFILE -> woman.profilePhotoPath
            PhotoSlot.AADHAAR_FRONT -> woman.aadhaarFrontPhotoPath
            PhotoSlot.AADHAAR_BACK -> woman.aadhaarBackPhotoPath
        }
        val changed = when (slot) {
            PhotoSlot.PROFILE -> woman.copy(profilePhotoPath = name)
            PhotoSlot.AADHAAR_FRONT -> woman.copy(aadhaarFrontPhotoPath = name)
            PhotoSlot.AADHAAR_BACK -> woman.copy(aadhaarBackPhotoPath = name)
        }
        val aadhaarCapturedAt = if (slot == PhotoSlot.PROFILE) {
            changed.aadhaarPhotoCapturedAt
        } else if (name != null) {
            System.currentTimeMillis()
        } else {
            changed.aadhaarPhotoCapturedAt.takeIf {
                changed.aadhaarFrontPhotoPath != null || changed.aadhaarBackPhotoPath != null
            }
        }
        val updated = changed.copy(aadhaarPhotoCapturedAt = aadhaarCapturedAt, updatedAt = System.currentTimeMillis())
        women.update(updated)
        val kept = setOfNotNull(updated.profilePhotoPath, updated.aadhaarFrontPhotoPath, updated.aadhaarBackPhotoPath)
        if (old != null && old !in kept) {
            withContext(Dispatchers.IO) { runCatching { photos.delete(old) } }
        }
    }

    fun cachedThumbnail(name: String): Bitmap? = photos.cachedThumbnail(name)
    suspend fun loadThumbnail(name: String): Bitmap? = withContext(Dispatchers.IO) { photos.loadThumbnail(name) }
    suspend fun loadPhoto(name: String): Bitmap? = withContext(Dispatchers.IO) { photos.load(name) }
}
