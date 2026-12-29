package org.rch.register.data.repository

import android.graphics.Bitmap
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import org.rch.register.data.db.*
import org.rch.register.data.photo.PhotoStore
import org.rch.register.domain.*
import org.rch.register.security.KeystoreCrypto
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

enum class PhotoSlot { PROFILE, AADHAAR_FRONT, AADHAAR_BACK }

@OptIn(ExperimentalCoroutinesApi::class)
class RegisterRepository(
    private val db: AppDatabase,
    val rules: ClinicalRules,
    private val crypto: KeystoreCrypto,
    private val photos: PhotoStore,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val actorNameProvider: () -> String = { "" },
    private val onLocalChange: () -> Unit = {},
    private val ensurePhotoLocal: suspend (String) -> Boolean = { false },
) {
    private val women = db.pregnantWomanDao()
    private val followUps = db.followUpDao()
    private val dateRefresh = MutableStateFlow(0L)

    /**
     * Sleeps once until exact local midnight while active, and stops completely 5 seconds after
     * UI unsubscribes (zero background wakeups). Call [refreshToday] on resume to reflect clock changes.
     */
    val today: StateFlow<LocalDate> = dateRefresh
        .flatMapLatest {
            flow {
                while (true) {
                    emit(LocalDate.now())
                    delay(millisUntilNextMidnight() + 50L)
                }
            }
        }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), LocalDate.now())

    fun refreshToday() {
        dateRefresh.value = System.currentTimeMillis()
    }

    private fun millisUntilNextMidnight(): Long {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(zone)
        return Duration.between(now, nextMidnight).toMillis().coerceIn(1_000L, 86_400_000L)
    }

    /** Single shared hot StateFlow across Dashboard, Drawer, Lists, and Search. */
    val summaries: StateFlow<List<PwSummary>> = today
        .flatMapLatest { date ->
            combine(
                women.observeAllWithVisits().distinctUntilChanged(),
                followUps.observePncDueIds(date).distinctUntilChanged(),
                followUps.observeHbncDueMothers(date).distinctUntilChanged(),
                db.deliveryDao().observeDeliveryDates().distinctUntilChanged(),
            ) { all, pncIdsList, hbnc, deliveries ->
                val pncIds = HashSet<Long>(pncIdsList.size * 2).apply { addAll(pncIdsList) }
                val babies = HashMap<Long, Int>(hbnc.size * 2).apply {
                    for (id in hbnc) put(id, (get(id) ?: 0) + 1)
                }
                val deliveryDates = HashMap<Long, LocalDate>(deliveries.size * 2).apply {
                    for (row in deliveries) put(row.pwId, row.deliveryDate)
                }
                all.map { record ->
                    val id = record.woman.id
                    summarise(record, date, id in pncIds, babies[id] ?: 0, deliveryDates[id])
                }
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun summarise(
        record: PwWithVisits,
        date: LocalDate,
        pncDue: Boolean,
        hbncDue: Int,
        deliveryDate: LocalDate?,
    ): PwSummary {
        val w = record.woman
        val edd = w.edd(rules)
        val lmp = rules.lmpFromEdd(edd)
        val active = w.status == PwStatus.ACTIVE_ANC
        val visits = record.visits.filter { !it.isDeleted }
        val visitDates = if (visits.isEmpty()) emptyList() else visits.map { it.visitDate }
        val readings = if (visits.isEmpty()) emptyList() else visits.map { it.reading() }
        val states = rules.ancStates(lmp, w.registrationDate, visitDates, date)
        // Only the latest closed window counts as missed, and not once the current one is done.
        val lastClosed = states.lastOrNull { it.end.isBefore(date) }
        val current = states.firstOrNull { !date.isBefore(it.start) && !date.isAfter(it.end) }
        val riskResult = rules.risk(w.riskProfile(), readings)
        return PwSummary(
            woman = w, weeks = rules.gestationalWeeks(lmp, date), edd = edd,
            ancDue = active && states.any { it.state == DueState.DUE },
            ancMissed = active && lastClosed?.state == DueState.MISSED && current?.state != DueState.COMPLETED,
            deliveryDue = active && rules.isDeliveryDue(edd, date),
            highRisk = riskResult.isHighRisk,
            pncDue = pncDue, hbncDueBabies = hbncDue,
            deliveryDate = deliveryDate,
            riskReasons = riskResult.reasons,
        )
    }

    /** Filters the already-hot [summaries] in RAM on Dispatchers.Default (zero SQLCipher I/O per keystroke). */
    fun search(query: String): Flow<List<PwSummary>> {
        val q = query.trim()
        if (q.isEmpty()) return flowOf(emptyList())
        return summaries
            .map { all ->
                val matches = ArrayList<PwSummary>(minOf(all.size, 32))
                for (item in all) {
                    val w = item.woman
                    if (w.name.contains(q, ignoreCase = true) ||
                        w.husbandOrGuardianName.contains(q, ignoreCase = true) ||
                        w.mobileNumber.contains(q) ||
                        (w.rchMcpId?.contains(q, ignoreCase = true) == true)
                    ) {
                        matches.add(item)
                        if (matches.size >= 100) break
                    }
                }
                matches
            }
            .flowOn(Dispatchers.Default)
    }

    private fun delivery(pwId: Long): Flow<DeliveryRecord?> =
        db.deliveryDao().observeOutcome(pwId).distinctUntilChanged().flatMapLatest { outcome ->
            if (outcome == null) flowOf(null)
            else db.deliveryDao().observeNewborns(outcome.id).distinctUntilChanged().flatMapLatest { babies ->
                if (babies.isEmpty()) flowOf(DeliveryRecord(outcome, emptyList()))
                else combine(babies.map { baby ->
                    followUps.observeHbnc(baby.id).distinctUntilChanged().map { BabyRecord(baby, it) }
                }) { DeliveryRecord(outcome, it.toList()) }
            }
        }

    fun detail(pwId: Long): Flow<PwDetail?> = today.flatMapLatest { date ->
        combine(
            women.observe(pwId).distinctUntilChanged(),
            db.ancVisitDao().observeFor(pwId).distinctUntilChanged(),
            delivery(pwId).distinctUntilChanged(),
            followUps.observePnc(pwId).distinctUntilChanged(),
        ) { w, visits, delivery, pnc ->
            if (w == null) return@combine null
            val edd = w.edd(rules)
            val lmp = rules.lmpFromEdd(edd)
            val bmi = if (w.bookingWeightKg != null && w.heightCm != null)
                rules.bmi(w.bookingWeightKg, w.heightCm) else null
            val latestWeight = visits.lastOrNull { it.weightKg != null }?.weightKg
            val given = visits.filter { it.tdDoseGiven != TdDose.NONE }
                .associate { it.tdDoseGiven to (it.tdDate ?: it.visitDate) }
            PwDetail(
                woman = w, visits = visits, delivery = delivery, pnc = pnc,
                weeks = rules.gestationalWeeks(lmp, delivery?.outcome?.deliveryDate ?: date), edd = edd,
                ancWindows = rules.ancStates(lmp, w.registrationDate, visits.map { it.visitDate }, date),
                risk = rules.risk(w.riskProfile(), visits.map { it.reading() }),
                td = rules.tdAdvice(w.priorTwoTdWithinThreeYears, given, date),
                bmi = bmi, recommendedGain = bmi?.let(rules::recommendedGain),
                weightGainKg = if (latestWeight != null && w.bookingWeightKg != null)
                    latestWeight - w.bookingWeightKg else null,
            )
        }
    }.flowOn(Dispatchers.Default)

    val areas: StateFlow<List<AreaEntity>> = db.areaDao()
        .observeAll()
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingSyncCount: Flow<Int> = db.syncDao()
        .observePendingCount()
        .distinctUntilChanged()

    private fun actorName(): String = actorNameProvider().trim()

    suspend fun saveArea(area: AreaEntity) {
        val trimmed = area.name.trim()
        require(trimmed.isNotBlank())
        val dao = db.areaDao()
        require(!dao.existsActiveWithName(trimmed, area.id)) { "Area name already exists" }
        val now = System.currentTimeMillis()
        val clean = area.copy(
            name = trimmed,
            updatedAt = now,
            updatedByName = actorName(),
            isDeleted = false,
            syncState = SyncState.PENDING_PUSH,
        )
        if (area.id == 0L) dao.insert(clean.copy(createdAt = now))
        else dao.update(clean)
        onLocalChange()
    }

    suspend fun deleteArea(area: AreaEntity) {
        check(women.countActiveByArea(area.id) == 0) { "Area still has registered mothers" }
        db.areaDao().update(
            area.copy(
                isDeleted = true,
                updatedAt = System.currentTimeMillis(),
                updatedByName = actorName(),
                syncState = SyncState.PENDING_PUSH,
            ),
        )
        onLocalChange()
    }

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
        val row = woman.copy(
            aadhaarEncrypted = encrypted,
            updatedAt = System.currentTimeMillis(),
            updatedByName = actorName(),
            syncState = SyncState.PENDING_PUSH,
        )
        val id = if (row.id == 0L) women.insert(row) else { women.update(row); row.id }
        val kept = setOfNotNull(row.profilePhotoPath, row.aadhaarFrontPhotoPath, row.aadhaarBackPhotoPath)
        replacedPhotos.distinct().filter { it !in kept }.forEach { oldName ->
            withContext(Dispatchers.IO) { runCatching { photos.delete(oldName) } }
        }
        onLocalChange()
        return id
    }

    suspend fun revealAadhaar(woman: PregnantWomanEntity): String? =
        withContext(Dispatchers.IO) { woman.aadhaarEncrypted?.let(crypto::decryptText) }

    suspend fun changeStatus(
        woman: PregnantWomanEntity,
        status: PwStatus,
        notes: String,
        date: LocalDate = LocalDate.now(),
    ) {
        women.update(
            woman.copy(
                status = status,
                statusReasonNotes = notes,
                statusChangedDate = date,
                updatedAt = System.currentTimeMillis(),
                updatedByName = actorName(),
                syncState = SyncState.PENDING_PUSH,
            ),
        )
        onLocalChange()
    }

    suspend fun saveVisit(
        woman: PregnantWomanEntity,
        visit: AncVisitEntity,
        replacedPhotos: List<String> = emptyList(),
    ) {
        db.withTransaction {
            val lmp = rules.effectiveLmp(woman.lmpDate, woman.eddOverrideDate)
            val weeks = rules.gestationalWeeks(lmp, visit.visitDate)
            val dao = db.ancVisitDao()
            val preservedUuid = if (visit.id != 0L) dao.findById(visit.id)?.recordUuid ?: visit.recordUuid else visit.recordUuid
            val row = visit.copy(
                pwId = woman.id,
                pogWeeksAtVisit = weeks,
                matchedWindowNumber = rules.windowFor(weeks),
                recordUuid = preservedUuid,
                updatedAt = System.currentTimeMillis(),
                updatedByName = actorName(),
                syncState = SyncState.PENDING_PUSH,
            )
            if (row.id == 0L) dao.insert(row.copy(visitNumber = dao.nextVisitNumber(woman.id))) else dao.update(row)
        }
        val kept = (listOfNotNull(visit.usgEncryptedPhotoPath) + visit.reportPhotoList()).toSet()
        replacedPhotos.distinct().filter { it !in kept }.forEach { oldName ->
            withContext(Dispatchers.IO) { runCatching { photos.delete(oldName) } }
        }
        onLocalChange()
    }

    suspend fun recordDelivery(
        woman: PregnantWomanEntity, outcome: DeliveryOutcomeEntity, babies: List<NewbornEntity>,
    ) {
        check(woman.status == PwStatus.ACTIVE_ANC) { "Delivery already recorded or record closed" }
        db.deliveryDao().saveDelivery(
            outcome.copy(pwId = woman.id),
            babies,
            rules,
            System.currentTimeMillis(),
            actorName(),
        )
        onLocalChange()
    }

    suspend fun updatePnc(visit: PncVisitEntity, replacedPhotos: List<String> = emptyList()) {
        followUps.updatePnc(
            visit.copy(
                updatedAt = System.currentTimeMillis(),
                updatedByName = actorName(),
                syncState = SyncState.PENDING_PUSH,
            ),
        )
        val kept = visit.reportPhotoList().toSet()
        replacedPhotos.distinct().filter { it !in kept }.forEach { oldName ->
            withContext(Dispatchers.IO) { runCatching { photos.delete(oldName) } }
        }
        onLocalChange()
    }

    suspend fun updateHbnc(visit: HbncVisitEntity, replacedPhotos: List<String> = emptyList()) {
        followUps.updateHbnc(
            visit.copy(
                updatedAt = System.currentTimeMillis(),
                updatedByName = actorName(),
                syncState = SyncState.PENDING_PUSH,
            ),
        )
        val kept = visit.reportPhotoList().toSet()
        replacedPhotos.distinct().filter { it !in kept }.forEach { oldName ->
            withContext(Dispatchers.IO) { runCatching { photos.delete(oldName) } }
        }
        onLocalChange()
    }

    /** [temp] is a camera capture in cacheDir; PhotoStore deletes it. */
    suspend fun importPhoto(temp: File): String = withContext(Dispatchers.IO) { photos.import(temp) }
    suspend fun importPhoto(uri: android.net.Uri): String = withContext(Dispatchers.IO) { photos.import(uri) }
    suspend fun importPhotos(uris: List<android.net.Uri>): List<String> = withContext(Dispatchers.IO) {
        uris.mapNotNull { uri -> runCatching { photos.import(uri) }.getOrNull() }
    }
    suspend fun deletePhotoFile(name: String) = withContext(Dispatchers.IO) { runCatching { photos.delete(name) } }
    suspend fun deletePhotoFiles(names: List<String>) = withContext(Dispatchers.IO) {
        names.distinct().forEach { runCatching { photos.delete(it) } }
    }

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
        val updated = changed.copy(
            aadhaarPhotoCapturedAt = aadhaarCapturedAt,
            updatedAt = System.currentTimeMillis(),
            updatedByName = actorName(),
            syncState = SyncState.PENDING_PUSH,
        )
        women.update(updated)
        val kept = setOfNotNull(updated.profilePhotoPath, updated.aadhaarFrontPhotoPath, updated.aadhaarBackPhotoPath)
        if (old != null && old !in kept) {
            withContext(Dispatchers.IO) { runCatching { photos.delete(old) } }
        }
        onLocalChange()
    }

    fun cachedThumbnail(name: String): Bitmap? = photos.cachedThumbnail(name)

    suspend fun loadThumbnail(name: String): Bitmap? {
        photos.cachedThumbnail(name)?.let { return it }
        return withContext(Dispatchers.IO) {
            if (!photos.exists(name) && !ensurePhotoLocal(name)) return@withContext null
            runCatching { photos.loadThumbnail(name) }.getOrNull()
        }
    }

    suspend fun loadPhoto(name: String): Bitmap? = withContext(Dispatchers.IO) {
        if (!photos.exists(name) && !ensurePhotoLocal(name)) return@withContext null
        runCatching { photos.load(name) }.getOrNull()
    }
}
