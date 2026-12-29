package org.rch.register.data.db

import androidx.room.*
import org.rch.register.domain.*
import java.time.LocalDate
import java.util.UUID

@Entity(
    tableName = "areas",
    indices = [
        Index("name"),
        Index("recordUuid", unique = true),
        Index("syncState"),
    ],
)
data class AreaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val subCentreNotes: String = "",
    val isActive: Boolean = true,
    val createdAt: Long,
    val recordUuid: String = UUID.randomUUID().toString(),
    val updatedAt: Long = 0L,
    val updatedByName: String = "",
    val isDeleted: Boolean = false,
    val syncState: SyncState = SyncState.PENDING_PUSH,
)

@Entity(
    tableName = "pregnant_women",
    foreignKeys = [ForeignKey(AreaEntity::class, ["id"], ["areaId"], onDelete = ForeignKey.RESTRICT)],
    indices = [
        Index("areaId"),
        Index("recordUuid", unique = true),
        Index("status"),
        Index("syncState"),
    ],
)
data class PregnantWomanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordUuid: String, val areaId: Long, val name: String, val husbandOrGuardianName: String,
    val ageYears: Int, val dateOfBirth: LocalDate? = null, val caste: String = "", val mobileNumber: String = "", val rchMcpId: String? = null,
    val profilePhotoPath: String? = null,
    val aadhaarEncrypted: String? = null, val aadhaarFrontPhotoPath: String? = null,
    val aadhaarBackPhotoPath: String? = null, val aadhaarConsentRecorded: Boolean = false,
    val aadhaarPhotoCapturedAt: Long? = null,
    val heightCm: Double? = null, val bookingWeightKg: Double? = null,
    val registrationDate: LocalDate, val lmpDate: LocalDate,
    val eddOverrideDate: LocalDate? = null, val eddOverrideReason: String? = null,
    val gravida: Int = 1, val para: Int = 0, val livingChildren: Int = 0, val abortions: Int = 0,
    val lastDeliveryDate: LocalDate? = null, val priorTwoTdWithinThreeYears: Boolean = false,
    val previousDeliveryMode: PreviousDelivery = PreviousDelivery.NONE,
    val previousStillbirth: Boolean = false, val previousPreEclampsia: Boolean = false,
    val previousComplicationsNotes: String = "",
    val bloodGroup: String? = null,
    val hbsAgStatus: TestResult = TestResult.NOT_DONE, val malariaStatus: TestResult = TestResult.NOT_DONE,
    val hivStatus: TestResult = TestResult.NOT_DONE, val syphilisVdrlStatus: TestResult = TestResult.NOT_DONE,
    val tshNotes: String? = null,
    val diabetes: Boolean = false, val hypertension: Boolean = false, val tuberculosis: Boolean = false,
    val thyroid: Boolean = false, val cardiac: Boolean = false, val multiplePregnancy: Boolean = false,
    val medicalHistoryNotes: String = "",
    val manualHighRiskOverride: Boolean = false, val manualHighRiskNotes: String = "",
    val pmsmaCompleted: Boolean = false, val pmsmaDate: LocalDate? = null,
    val status: PwStatus = PwStatus.ACTIVE_ANC, val statusChangedDate: LocalDate? = null,
    val statusReasonNotes: String = "", val updatedAt: Long,
    val updatedByName: String = "",
    val isDeleted: Boolean = false,
    val syncState: SyncState = SyncState.PENDING_PUSH,
)

@Entity(
    tableName = "anc_visits",
    foreignKeys = [ForeignKey(PregnantWomanEntity::class, ["id"], ["pwId"], onDelete = ForeignKey.CASCADE)],
    indices = [
        Index("pwId", "visitNumber", unique = true),
        Index(value = ["pwId", "visitDate"], name = "index_anc_visits_pwId_visitDate"),
        Index("recordUuid", unique = true),
        Index("syncState"),
    ],
)
data class AncVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pwId: Long, val visitNumber: Int, val matchedWindowNumber: Int? = null,
    val visitDate: LocalDate, val pogWeeksAtVisit: Int,
    val weightKg: Double? = null, val bpSystolic: Int? = null, val bpDiastolic: Int? = null,
    val pulseBpm: Int? = null, val hbGramsPerDl: Double? = null,
    val bloodSugarTestType: SugarTest = SugarTest.NONE, val bloodSugarMgDl: Int? = null,
    val urineAlbumin: UrineLevel = UrineLevel.NOT_DONE, val urineSugar: UrineLevel = UrineLevel.NOT_DONE,
    val pallorPresent: Boolean = false, val jaundicePresent: Boolean = false, val pedalEdemaPresent: Boolean = false,
    val fundalHeightCm: Double? = null, val abdominalGirthCm: Double? = null,
    val fhsPresent: Boolean? = null, val fhsRateBpm: Int? = null,
    val fetalPresentation: String? = null, val fetalMovementsNormal: Boolean? = null,
    val tdDoseGiven: TdDose = TdDose.NONE, val tdDate: LocalDate? = null, val ifaTabletsDispensed: Int = 0,
    val calciumTabletsDispensed: Int = 0, val albendazole400mgGiven: Boolean = false,
    val counselledBirthPreparedness: Boolean = false,
    val usgDone: Boolean = false, val usgDate: LocalDate? = null, val usgType: UsgType? = null,
    val usgSummary: String = "", val usgEncryptedPhotoPath: String? = null,
    @ColumnInfo(defaultValue = "") val reportPhotoPaths: String = "",
    val dangerSignsNotes: String = "", val referredToFacility: String? = null,
    val nextVisitDueDate: LocalDate? = null, val remarks: String = "",
    val recordUuid: String = UUID.randomUUID().toString(),
    val updatedAt: Long = 0L,
    val updatedByName: String = "",
    val isDeleted: Boolean = false,
    val syncState: SyncState = SyncState.PENDING_PUSH,
)

@Entity(
    tableName = "delivery_outcomes",
    foreignKeys = [ForeignKey(PregnantWomanEntity::class, ["id"], ["pwId"], onDelete = ForeignKey.CASCADE)],
    indices = [
        Index("pwId", unique = true),
        Index("recordUuid", unique = true),
        Index("syncState"),
    ],
)
data class DeliveryOutcomeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pwId: Long, val deliveryDate: LocalDate, val deliveryPlace: DeliveryPlace,
    val deliveryMode: DeliveryMode, val outcomeType: OutcomeType, val babyCount: Int,
    val pncHbGramsPerDl: Double? = null, val motherComplicationsNotes: String = "",
    val recordUuid: String = UUID.randomUUID().toString(),
    val updatedAt: Long = 0L,
    val updatedByName: String = "",
    val isDeleted: Boolean = false,
    val syncState: SyncState = SyncState.PENDING_PUSH,
)

@Entity(
    tableName = "newborns",
    foreignKeys = [ForeignKey(DeliveryOutcomeEntity::class, ["id"], ["deliveryId"], onDelete = ForeignKey.CASCADE)],
    indices = [
        Index("deliveryId", "babyIndex", unique = true),
        Index("recordUuid", unique = true),
        Index("syncState"),
    ],
)
data class NewbornEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deliveryId: Long = 0, val babyIndex: Int, val label: String, val sex: Sex,
    val birthWeightKg: Double? = null, val outcomeType: OutcomeType,
    val sncuAdmission: Boolean = false, val notes: String = "",
    val recordUuid: String = UUID.randomUUID().toString(),
    val updatedAt: Long = 0L,
    val updatedByName: String = "",
    val isDeleted: Boolean = false,
    val syncState: SyncState = SyncState.PENDING_PUSH,
)

@Entity(
    tableName = "pnc_visits",
    foreignKeys = [ForeignKey(PregnantWomanEntity::class, ["id"], ["pwId"], onDelete = ForeignKey.CASCADE)],
    indices = [
        Index("pwId", "dayNumber", unique = true),
        Index(value = ["status", "scheduledDate"], name = "index_pnc_visits_status_scheduledDate"),
        Index("recordUuid", unique = true),
        Index("syncState"),
    ],
)
data class PncVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pwId: Long, val dayNumber: Int, val scheduledDate: LocalDate,
    val status: FollowUpStatus = FollowUpStatus.PENDING, val actualVisitDate: LocalDate? = null,
    val bpSystolic: Int? = null, val bpDiastolic: Int? = null, val pulseBpm: Int? = null,
    val temperatureC: Double? = null, val lochiaNormal: Boolean? = null, val breastfeedingOk: Boolean? = null,
    val csectionWoundOk: Boolean? = null, val ifaCalciumContinued: Boolean? = null,
    val familyPlanningCounselled: Boolean = false, val dangerSigns: String = "", val referralNotes: String = "",
    @ColumnInfo(defaultValue = "") val reportPhotoPaths: String = "",
    val recordUuid: String = UUID.randomUUID().toString(),
    val updatedAt: Long = 0L,
    val updatedByName: String = "",
    val isDeleted: Boolean = false,
    val syncState: SyncState = SyncState.PENDING_PUSH,
)

@Entity(
    tableName = "hbnc_visits",
    foreignKeys = [ForeignKey(NewbornEntity::class, ["id"], ["newbornId"], onDelete = ForeignKey.CASCADE)],
    indices = [
        Index("newbornId", "dayNumber", unique = true),
        Index(value = ["status", "scheduledDate"], name = "index_hbnc_visits_status_scheduledDate"),
        Index("recordUuid", unique = true),
        Index("syncState"),
    ],
)
data class HbncVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val newbornId: Long = 0, val dayNumber: Int, val scheduledDate: LocalDate, val jointAnmCho: Boolean,
    val status: FollowUpStatus = FollowUpStatus.PENDING, val actualVisitDate: LocalDate? = null,
    val babyWeightKg: Double? = null, val temperatureC: Double? = null,
    val cordStatus: String = "", val feedingStatus: String = "",
    val lethargy: Boolean = false, val poorSucking: Boolean = false, val fastBreathing: Boolean = false,
    val jaundice: Boolean = false, val feverOrHypothermia: Boolean = false,
    val skinPustulesOrSepsis: Boolean = false, val referralNotes: String = "",
    @ColumnInfo(defaultValue = "") val reportPhotoPaths: String = "",
    val recordUuid: String = UUID.randomUUID().toString(),
    val updatedAt: Long = 0L,
    val updatedByName: String = "",
    val isDeleted: Boolean = false,
    val syncState: SyncState = SyncState.PENDING_PUSH,
)

/** Per-table server_updated_at pull cursor stored atomically inside the encrypted DB. */
@Entity(tableName = "sync_cursors")
data class SyncCursorEntity(
    @PrimaryKey val tableName: String,
    val lastServerUpdatedAt: String,
    val lastSyncedAt: Long,
)

/** Pure-Kotlin encoder/parser for multi-page encrypted visit lab report & document filenames. */
object VisitPhotoPaths {
    private val VALID_NAME = Regex("""[A-Za-z0-9-]+\.enc""")

    fun parse(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<String>()
        val seen = HashSet<String>()
        for (part in raw.split(',')) {
            val trimmed = part.trim()
            if (trimmed.isNotEmpty() && VALID_NAME.matches(trimmed) && seen.add(trimmed)) {
                out.add(trimmed)
            }
        }
        return out
    }

    /** Zero-allocation count for list badges (avoids creating lists/sets on recomposition). */
    fun count(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        var n = 0
        var start = 0
        val len = raw.length
        while (start < len) {
            val comma = raw.indexOf(',', start).let { if (it == -1) len else it }
            var s = start
            var e = comma
            while (s < e && raw[s].isWhitespace()) s++
            while (e > s && raw[e - 1].isWhitespace()) e--
            if (e - s >= 5) n++
            start = comma + 1
        }
        return n
    }

    fun encode(paths: List<String>): String {
        if (paths.isEmpty()) return ""
        val seen = LinkedHashSet<String>()
        for (p in paths) {
            val trimmed = p.trim()
            if (trimmed.isNotEmpty() && VALID_NAME.matches(trimmed)) {
                seen.add(trimmed)
            }
        }
        return seen.joinToString(",")
    }
}

fun AncVisitEntity.reportPhotoList(): List<String> = VisitPhotoPaths.parse(reportPhotoPaths)
fun PncVisitEntity.reportPhotoList(): List<String> = VisitPhotoPaths.parse(reportPhotoPaths)
fun HbncVisitEntity.reportPhotoList(): List<String> = VisitPhotoPaths.parse(reportPhotoPaths)
