package org.rch.register.data.sync

import org.json.JSONObject
import org.rch.register.data.db.*
import org.rch.register.domain.*
import java.time.LocalDate

/**
 * Explicit, reflection-free JSON mapping between local Room v6 entities and
 * Supabase sync_* tables. Safe under R8 Full Mode obfuscation.
 */
object SyncPayloadMapper {

    // ---------- Helpers ----------
    private fun JSONObject.putOptValue(key: String, value: Any?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.optStr(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (isNull(key) || !has(key)) null else optInt(key)

    private fun JSONObject.optLongOrNull(key: String): Long? =
        if (isNull(key) || !has(key)) null else optLong(key)

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (isNull(key) || !has(key)) null else optDouble(key).takeIf { !it.isNaN() }

    private fun JSONObject.optBoolOrNull(key: String): Boolean? =
        if (isNull(key) || !has(key)) null else optBoolean(key)

    private fun JSONObject.optDate(key: String): LocalDate? =
        optStr(key)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private inline fun <reified T : Enum<T>> JSONObject.optEnum(key: String, default: T): T {
        val raw = optStr(key) ?: return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: default
    }

    private inline fun <reified T : Enum<T>> JSONObject.optEnumOrNull(key: String): T? {
        val raw = optStr(key) ?: return null
        return enumValues<T>().firstOrNull { it.name == raw }
    }

    private fun baseRow(
        uuid: String,
        teamId: String,
        userId: String,
        updatedAt: Long,
        updatedByName: String,
        isDeleted: Boolean,
        payload: JSONObject,
    ): JSONObject = JSONObject()
        .put("uuid", uuid)
        .put("team_id", teamId)
        .put("payload", payload)
        .put("client_updated_at", updatedAt)
        .put("updated_by", userId)
        .put("updated_by_name", updatedByName)
        .put("is_deleted", isDeleted)

    // ---------- 1. Areas ----------
    fun areaToRemote(area: AreaEntity, teamId: String, userId: String): JSONObject {
        val payload = JSONObject()
            .put("name", area.name)
            .put("subCentreNotes", area.subCentreNotes)
            .put("isActive", area.isActive)
            .put("createdAt", area.createdAt)
        return baseRow(area.recordUuid, teamId, userId, area.updatedAt, area.updatedByName, area.isDeleted, payload)
    }

    fun areaFromRemote(row: JSONObject, existingId: Long): AreaEntity {
        val p = row.optJSONObject("payload") ?: JSONObject()
        return AreaEntity(
            id = existingId,
            name = p.optString("name", "Area"),
            subCentreNotes = p.optString("subCentreNotes", ""),
            isActive = p.optBoolean("isActive", true),
            createdAt = p.optLong("createdAt", row.optLong("client_updated_at", 0L)),
            recordUuid = row.getString("uuid"),
            updatedAt = row.optLong("client_updated_at", 0L),
            updatedByName = row.optString("updated_by_name", ""),
            isDeleted = row.optBoolean("is_deleted", false),
            syncState = SyncState.SYNCED,
        )
    }

    // ---------- 2. Pregnant Women ----------
    fun womanToRemote(
        w: PregnantWomanEntity,
        areaUuid: String,
        teamId: String,
        userId: String,
        aadhaarE2ee: String?,
    ): JSONObject {
        val payload = JSONObject().apply {
            put("name", w.name)
            put("husbandOrGuardianName", w.husbandOrGuardianName)
            put("ageYears", w.ageYears)
            putOptValue("dateOfBirth", w.dateOfBirth?.toString())
            put("caste", w.caste)
            put("mobileNumber", w.mobileNumber)
            putOptValue("rchMcpId", w.rchMcpId)
            putOptValue("profilePhotoPath", w.profilePhotoPath)
            putOptValue("aadhaarE2ee", aadhaarE2ee)
            putOptValue("aadhaarFrontPhotoPath", w.aadhaarFrontPhotoPath)
            putOptValue("aadhaarBackPhotoPath", w.aadhaarBackPhotoPath)
            put("aadhaarConsentRecorded", w.aadhaarConsentRecorded)
            putOptValue("aadhaarPhotoCapturedAt", w.aadhaarPhotoCapturedAt)
            putOptValue("heightCm", w.heightCm)
            putOptValue("bookingWeightKg", w.bookingWeightKg)
            put("registrationDate", w.registrationDate.toString())
            put("lmpDate", w.lmpDate.toString())
            putOptValue("eddOverrideDate", w.eddOverrideDate?.toString())
            putOptValue("eddOverrideReason", w.eddOverrideReason)
            put("gravida", w.gravida)
            put("para", w.para)
            put("livingChildren", w.livingChildren)
            put("abortions", w.abortions)
            putOptValue("lastDeliveryDate", w.lastDeliveryDate?.toString())
            put("priorTwoTdWithinThreeYears", w.priorTwoTdWithinThreeYears)
            put("previousDeliveryMode", w.previousDeliveryMode.name)
            put("previousStillbirth", w.previousStillbirth)
            put("previousPreEclampsia", w.previousPreEclampsia)
            put("previousComplicationsNotes", w.previousComplicationsNotes)
            putOptValue("bloodGroup", w.bloodGroup)
            put("hbsAgStatus", w.hbsAgStatus.name)
            put("malariaStatus", w.malariaStatus.name)
            put("hivStatus", w.hivStatus.name)
            put("syphilisVdrlStatus", w.syphilisVdrlStatus.name)
            putOptValue("tshNotes", w.tshNotes)
            put("diabetes", w.diabetes)
            put("hypertension", w.hypertension)
            put("tuberculosis", w.tuberculosis)
            put("thyroid", w.thyroid)
            put("cardiac", w.cardiac)
            put("multiplePregnancy", w.multiplePregnancy)
            put("medicalHistoryNotes", w.medicalHistoryNotes)
            put("manualHighRiskOverride", w.manualHighRiskOverride)
            put("manualHighRiskNotes", w.manualHighRiskNotes)
            put("pmsmaCompleted", w.pmsmaCompleted)
            putOptValue("pmsmaDate", w.pmsmaDate?.toString())
            put("status", w.status.name)
            putOptValue("statusChangedDate", w.statusChangedDate?.toString())
            put("statusReasonNotes", w.statusReasonNotes)
        }
        return baseRow(w.recordUuid, teamId, userId, w.updatedAt, w.updatedByName, w.isDeleted, payload)
            .put("area_uuid", areaUuid)
    }

    fun womanFromRemote(
        row: JSONObject,
        existingId: Long,
        localAreaId: Long,
        localAadhaarEncrypted: String?,
    ): PregnantWomanEntity {
        val p = row.optJSONObject("payload") ?: JSONObject()
        val fallbackDate = LocalDate.now()
        return PregnantWomanEntity(
            id = existingId,
            recordUuid = row.getString("uuid"),
            areaId = localAreaId,
            name = p.optString("name", ""),
            husbandOrGuardianName = p.optString("husbandOrGuardianName", ""),
            ageYears = p.optInt("ageYears", 0),
            dateOfBirth = p.optDate("dateOfBirth"),
            caste = p.optString("caste", ""),
            mobileNumber = p.optString("mobileNumber", ""),
            rchMcpId = p.optStr("rchMcpId"),
            profilePhotoPath = p.optStr("profilePhotoPath"),
            aadhaarEncrypted = localAadhaarEncrypted,
            aadhaarFrontPhotoPath = p.optStr("aadhaarFrontPhotoPath"),
            aadhaarBackPhotoPath = p.optStr("aadhaarBackPhotoPath"),
            aadhaarConsentRecorded = p.optBoolean("aadhaarConsentRecorded", false),
            aadhaarPhotoCapturedAt = p.optLongOrNull("aadhaarPhotoCapturedAt"),
            heightCm = p.optDoubleOrNull("heightCm"),
            bookingWeightKg = p.optDoubleOrNull("bookingWeightKg"),
            registrationDate = p.optDate("registrationDate") ?: fallbackDate,
            lmpDate = p.optDate("lmpDate") ?: fallbackDate,
            eddOverrideDate = p.optDate("eddOverrideDate"),
            eddOverrideReason = p.optStr("eddOverrideReason"),
            gravida = p.optInt("gravida", 1),
            para = p.optInt("para", 0),
            livingChildren = p.optInt("livingChildren", 0),
            abortions = p.optInt("abortions", 0),
            lastDeliveryDate = p.optDate("lastDeliveryDate"),
            priorTwoTdWithinThreeYears = p.optBoolean("priorTwoTdWithinThreeYears", false),
            previousDeliveryMode = p.optEnum("previousDeliveryMode", PreviousDelivery.NONE),
            previousStillbirth = p.optBoolean("previousStillbirth", false),
            previousPreEclampsia = p.optBoolean("previousPreEclampsia", false),
            previousComplicationsNotes = p.optString("previousComplicationsNotes", ""),
            bloodGroup = p.optStr("bloodGroup"),
            hbsAgStatus = p.optEnum("hbsAgStatus", TestResult.NOT_DONE),
            malariaStatus = p.optEnum("malariaStatus", TestResult.NOT_DONE),
            hivStatus = p.optEnum("hivStatus", TestResult.NOT_DONE),
            syphilisVdrlStatus = p.optEnum("syphilisVdrlStatus", TestResult.NOT_DONE),
            tshNotes = p.optStr("tshNotes"),
            diabetes = p.optBoolean("diabetes", false),
            hypertension = p.optBoolean("hypertension", false),
            tuberculosis = p.optBoolean("tuberculosis", false),
            thyroid = p.optBoolean("thyroid", false),
            cardiac = p.optBoolean("cardiac", false),
            multiplePregnancy = p.optBoolean("multiplePregnancy", false),
            medicalHistoryNotes = p.optString("medicalHistoryNotes", ""),
            manualHighRiskOverride = p.optBoolean("manualHighRiskOverride", false),
            manualHighRiskNotes = p.optString("manualHighRiskNotes", ""),
            pmsmaCompleted = p.optBoolean("pmsmaCompleted", false),
            pmsmaDate = p.optDate("pmsmaDate"),
            status = p.optEnum("status", PwStatus.ACTIVE_ANC),
            statusChangedDate = p.optDate("statusChangedDate"),
            statusReasonNotes = p.optString("statusReasonNotes", ""),
            updatedAt = row.optLong("client_updated_at", 0L),
            updatedByName = row.optString("updated_by_name", ""),
            isDeleted = row.optBoolean("is_deleted", false),
            syncState = SyncState.SYNCED,
        )
    }

    // ---------- 3. ANC Visits ----------
    fun ancToRemote(
        v: AncVisitEntity,
        areaUuid: String,
        pwUuid: String,
        teamId: String,
        userId: String,
    ): JSONObject {
        val payload = JSONObject().apply {
            put("visitNumber", v.visitNumber)
            putOptValue("matchedWindowNumber", v.matchedWindowNumber)
            put("visitDate", v.visitDate.toString())
            put("pogWeeksAtVisit", v.pogWeeksAtVisit)
            putOptValue("weightKg", v.weightKg)
            putOptValue("bpSystolic", v.bpSystolic)
            putOptValue("bpDiastolic", v.bpDiastolic)
            putOptValue("pulseBpm", v.pulseBpm)
            putOptValue("hbGramsPerDl", v.hbGramsPerDl)
            put("bloodSugarTestType", v.bloodSugarTestType.name)
            putOptValue("bloodSugarMgDl", v.bloodSugarMgDl)
            put("urineAlbumin", v.urineAlbumin.name)
            put("urineSugar", v.urineSugar.name)
            put("pallorPresent", v.pallorPresent)
            put("jaundicePresent", v.jaundicePresent)
            put("pedalEdemaPresent", v.pedalEdemaPresent)
            putOptValue("fundalHeightCm", v.fundalHeightCm)
            putOptValue("abdominalGirthCm", v.abdominalGirthCm)
            putOptValue("fhsPresent", v.fhsPresent)
            putOptValue("fhsRateBpm", v.fhsRateBpm)
            putOptValue("fetalPresentation", v.fetalPresentation)
            putOptValue("fetalMovementsNormal", v.fetalMovementsNormal)
            put("tdDoseGiven", v.tdDoseGiven.name)
            putOptValue("tdDate", v.tdDate?.toString())
            put("ifaTabletsDispensed", v.ifaTabletsDispensed)
            put("calciumTabletsDispensed", v.calciumTabletsDispensed)
            put("albendazole400mgGiven", v.albendazole400mgGiven)
            put("counselledBirthPreparedness", v.counselledBirthPreparedness)
            put("usgDone", v.usgDone)
            putOptValue("usgDate", v.usgDate?.toString())
            putOptValue("usgType", v.usgType?.name)
            put("usgSummary", v.usgSummary)
            putOptValue("usgEncryptedPhotoPath", v.usgEncryptedPhotoPath)
            put("reportPhotoPaths", v.reportPhotoPaths)
            put("dangerSignsNotes", v.dangerSignsNotes)
            putOptValue("referredToFacility", v.referredToFacility)
            putOptValue("nextVisitDueDate", v.nextVisitDueDate?.toString())
            put("remarks", v.remarks)
        }
        return baseRow(v.recordUuid, teamId, userId, v.updatedAt, v.updatedByName, v.isDeleted, payload)
            .put("area_uuid", areaUuid)
            .put("pw_uuid", pwUuid)
    }

    fun ancFromRemote(
        row: JSONObject,
        existingId: Long,
        localPwId: Long,
        visitNumberOverride: Int? = null,
    ): AncVisitEntity {
        val p = row.optJSONObject("payload") ?: JSONObject()
        return AncVisitEntity(
            id = existingId,
            pwId = localPwId,
            visitNumber = visitNumberOverride ?: p.optInt("visitNumber", 1),
            matchedWindowNumber = p.optIntOrNull("matchedWindowNumber"),
            visitDate = p.optDate("visitDate") ?: LocalDate.now(),
            pogWeeksAtVisit = p.optInt("pogWeeksAtVisit", 0),
            weightKg = p.optDoubleOrNull("weightKg"),
            bpSystolic = p.optIntOrNull("bpSystolic"),
            bpDiastolic = p.optIntOrNull("bpDiastolic"),
            pulseBpm = p.optIntOrNull("pulseBpm"),
            hbGramsPerDl = p.optDoubleOrNull("hbGramsPerDl"),
            bloodSugarTestType = p.optEnum("bloodSugarTestType", SugarTest.NONE),
            bloodSugarMgDl = p.optIntOrNull("bloodSugarMgDl"),
            urineAlbumin = p.optEnum("urineAlbumin", UrineLevel.NOT_DONE),
            urineSugar = p.optEnum("urineSugar", UrineLevel.NOT_DONE),
            pallorPresent = p.optBoolean("pallorPresent", false),
            jaundicePresent = p.optBoolean("jaundicePresent", false),
            pedalEdemaPresent = p.optBoolean("pedalEdemaPresent", false),
            fundalHeightCm = p.optDoubleOrNull("fundalHeightCm"),
            abdominalGirthCm = p.optDoubleOrNull("abdominalGirthCm"),
            fhsPresent = p.optBoolOrNull("fhsPresent"),
            fhsRateBpm = p.optIntOrNull("fhsRateBpm"),
            fetalPresentation = p.optStr("fetalPresentation"),
            fetalMovementsNormal = p.optBoolOrNull("fetalMovementsNormal"),
            tdDoseGiven = p.optEnum("tdDoseGiven", TdDose.NONE),
            tdDate = p.optDate("tdDate"),
            ifaTabletsDispensed = p.optInt("ifaTabletsDispensed", 0),
            calciumTabletsDispensed = p.optInt("calciumTabletsDispensed", 0),
            albendazole400mgGiven = p.optBoolean("albendazole400mgGiven", false),
            counselledBirthPreparedness = p.optBoolean("counselledBirthPreparedness", false),
            usgDone = p.optBoolean("usgDone", false),
            usgDate = p.optDate("usgDate"),
            usgType = p.optEnumOrNull("usgType"),
            usgSummary = p.optString("usgSummary", ""),
            usgEncryptedPhotoPath = p.optStr("usgEncryptedPhotoPath"),
            reportPhotoPaths = p.optString("reportPhotoPaths", ""),
            dangerSignsNotes = p.optString("dangerSignsNotes", ""),
            referredToFacility = p.optStr("referredToFacility"),
            nextVisitDueDate = p.optDate("nextVisitDueDate"),
            remarks = p.optString("remarks", ""),
            recordUuid = row.getString("uuid"),
            updatedAt = row.optLong("client_updated_at", 0L),
            updatedByName = row.optString("updated_by_name", ""),
            isDeleted = row.optBoolean("is_deleted", false),
            syncState = SyncState.SYNCED,
        )
    }

    // ---------- 4. Delivery Outcomes ----------
    fun deliveryToRemote(
        d: DeliveryOutcomeEntity,
        areaUuid: String,
        pwUuid: String,
        teamId: String,
        userId: String,
    ): JSONObject {
        val payload = JSONObject().apply {
            put("deliveryDate", d.deliveryDate.toString())
            put("deliveryPlace", d.deliveryPlace.name)
            put("deliveryMode", d.deliveryMode.name)
            put("outcomeType", d.outcomeType.name)
            put("babyCount", d.babyCount)
            putOptValue("pncHbGramsPerDl", d.pncHbGramsPerDl)
            put("motherComplicationsNotes", d.motherComplicationsNotes)
        }
        return baseRow(d.recordUuid, teamId, userId, d.updatedAt, d.updatedByName, d.isDeleted, payload)
            .put("area_uuid", areaUuid)
            .put("pw_uuid", pwUuid)
    }

    fun deliveryFromRemote(row: JSONObject, existingId: Long, localPwId: Long): DeliveryOutcomeEntity {
        val p = row.optJSONObject("payload") ?: JSONObject()
        return DeliveryOutcomeEntity(
            id = existingId,
            pwId = localPwId,
            deliveryDate = p.optDate("deliveryDate") ?: LocalDate.now(),
            deliveryPlace = p.optEnum("deliveryPlace", DeliveryPlace.PHC),
            deliveryMode = p.optEnum("deliveryMode", DeliveryMode.NORMAL),
            outcomeType = p.optEnum("outcomeType", OutcomeType.LIVE_BIRTH),
            babyCount = p.optInt("babyCount", 1),
            pncHbGramsPerDl = p.optDoubleOrNull("pncHbGramsPerDl"),
            motherComplicationsNotes = p.optString("motherComplicationsNotes", ""),
            recordUuid = row.getString("uuid"),
            updatedAt = row.optLong("client_updated_at", 0L),
            updatedByName = row.optString("updated_by_name", ""),
            isDeleted = row.optBoolean("is_deleted", false),
            syncState = SyncState.SYNCED,
        )
    }

    // ---------- 5. Newborns ----------
    fun newbornToRemote(
        n: NewbornEntity,
        deliveryUuid: String,
        areaUuid: String,
        pwUuid: String,
        teamId: String,
        userId: String,
    ): JSONObject {
        val payload = JSONObject().apply {
            put("deliveryUuid", deliveryUuid)
            put("babyIndex", n.babyIndex)
            put("label", n.label)
            put("sex", n.sex.name)
            putOptValue("birthWeightKg", n.birthWeightKg)
            put("outcomeType", n.outcomeType.name)
            put("sncuAdmission", n.sncuAdmission)
            put("notes", n.notes)
        }
        return baseRow(n.recordUuid, teamId, userId, n.updatedAt, n.updatedByName, n.isDeleted, payload)
            .put("area_uuid", areaUuid)
            .put("pw_uuid", pwUuid)
    }

    fun newbornFromRemote(row: JSONObject, existingId: Long, localDeliveryId: Long): NewbornEntity {
        val p = row.optJSONObject("payload") ?: JSONObject()
        return NewbornEntity(
            id = existingId,
            deliveryId = localDeliveryId,
            babyIndex = p.optInt("babyIndex", 1),
            label = p.optString("label", "Baby 1"),
            sex = p.optEnum("sex", Sex.UNDETERMINED),
            birthWeightKg = p.optDoubleOrNull("birthWeightKg"),
            outcomeType = p.optEnum("outcomeType", OutcomeType.LIVE_BIRTH),
            sncuAdmission = p.optBoolean("sncuAdmission", false),
            notes = p.optString("notes", ""),
            recordUuid = row.getString("uuid"),
            updatedAt = row.optLong("client_updated_at", 0L),
            updatedByName = row.optString("updated_by_name", ""),
            isDeleted = row.optBoolean("is_deleted", false),
            syncState = SyncState.SYNCED,
        )
    }

    // ---------- 6. PNC Visits ----------
    fun pncToRemote(
        v: PncVisitEntity,
        areaUuid: String,
        pwUuid: String,
        teamId: String,
        userId: String,
    ): JSONObject {
        val payload = JSONObject().apply {
            put("dayNumber", v.dayNumber)
            put("scheduledDate", v.scheduledDate.toString())
            put("status", v.status.name)
            putOptValue("actualVisitDate", v.actualVisitDate?.toString())
            putOptValue("bpSystolic", v.bpSystolic)
            putOptValue("bpDiastolic", v.bpDiastolic)
            putOptValue("pulseBpm", v.pulseBpm)
            putOptValue("temperatureC", v.temperatureC)
            putOptValue("lochiaNormal", v.lochiaNormal)
            putOptValue("breastfeedingOk", v.breastfeedingOk)
            putOptValue("csectionWoundOk", v.csectionWoundOk)
            putOptValue("ifaCalciumContinued", v.ifaCalciumContinued)
            put("familyPlanningCounselled", v.familyPlanningCounselled)
            put("dangerSigns", v.dangerSigns)
            put("referralNotes", v.referralNotes)
            put("reportPhotoPaths", v.reportPhotoPaths)
        }
        return baseRow(v.recordUuid, teamId, userId, v.updatedAt, v.updatedByName, v.isDeleted, payload)
            .put("area_uuid", areaUuid)
            .put("pw_uuid", pwUuid)
    }

    fun pncFromRemote(row: JSONObject, existingId: Long, localPwId: Long): PncVisitEntity {
        val p = row.optJSONObject("payload") ?: JSONObject()
        return PncVisitEntity(
            id = existingId,
            pwId = localPwId,
            dayNumber = p.optInt("dayNumber", 1),
            scheduledDate = p.optDate("scheduledDate") ?: LocalDate.now(),
            status = p.optEnum("status", FollowUpStatus.PENDING),
            actualVisitDate = p.optDate("actualVisitDate"),
            bpSystolic = p.optIntOrNull("bpSystolic"),
            bpDiastolic = p.optIntOrNull("bpDiastolic"),
            pulseBpm = p.optIntOrNull("pulseBpm"),
            temperatureC = p.optDoubleOrNull("temperatureC"),
            lochiaNormal = p.optBoolOrNull("lochiaNormal"),
            breastfeedingOk = p.optBoolOrNull("breastfeedingOk"),
            csectionWoundOk = p.optBoolOrNull("csectionWoundOk"),
            ifaCalciumContinued = p.optBoolOrNull("ifaCalciumContinued"),
            familyPlanningCounselled = p.optBoolean("familyPlanningCounselled", false),
            dangerSigns = p.optString("dangerSigns", ""),
            referralNotes = p.optString("referralNotes", ""),
            reportPhotoPaths = p.optString("reportPhotoPaths", ""),
            recordUuid = row.getString("uuid"),
            updatedAt = row.optLong("client_updated_at", 0L),
            updatedByName = row.optString("updated_by_name", ""),
            isDeleted = row.optBoolean("is_deleted", false),
            syncState = SyncState.SYNCED,
        )
    }

    // ---------- 7. HBNC Visits ----------
    fun hbncToRemote(
        v: HbncVisitEntity,
        newbornUuid: String,
        areaUuid: String,
        pwUuid: String,
        teamId: String,
        userId: String,
    ): JSONObject {
        val payload = JSONObject().apply {
            put("newbornUuid", newbornUuid)
            put("dayNumber", v.dayNumber)
            put("scheduledDate", v.scheduledDate.toString())
            put("jointAnmCho", v.jointAnmCho)
            put("status", v.status.name)
            putOptValue("actualVisitDate", v.actualVisitDate?.toString())
            putOptValue("babyWeightKg", v.babyWeightKg)
            putOptValue("temperatureC", v.temperatureC)
            put("cordStatus", v.cordStatus)
            put("feedingStatus", v.feedingStatus)
            put("lethargy", v.lethargy)
            put("poorSucking", v.poorSucking)
            put("fastBreathing", v.fastBreathing)
            put("jaundice", v.jaundice)
            put("feverOrHypothermia", v.feverOrHypothermia)
            put("skinPustulesOrSepsis", v.skinPustulesOrSepsis)
            put("referralNotes", v.referralNotes)
            put("reportPhotoPaths", v.reportPhotoPaths)
        }
        return baseRow(v.recordUuid, teamId, userId, v.updatedAt, v.updatedByName, v.isDeleted, payload)
            .put("area_uuid", areaUuid)
            .put("pw_uuid", pwUuid)
    }

    fun hbncFromRemote(row: JSONObject, existingId: Long, localNewbornId: Long): HbncVisitEntity {
        val p = row.optJSONObject("payload") ?: JSONObject()
        return HbncVisitEntity(
            id = existingId,
            newbornId = localNewbornId,
            dayNumber = p.optInt("dayNumber", 1),
            scheduledDate = p.optDate("scheduledDate") ?: LocalDate.now(),
            jointAnmCho = p.optBoolean("jointAnmCho", false),
            status = p.optEnum("status", FollowUpStatus.PENDING),
            actualVisitDate = p.optDate("actualVisitDate"),
            babyWeightKg = p.optDoubleOrNull("babyWeightKg"),
            temperatureC = p.optDoubleOrNull("temperatureC"),
            cordStatus = p.optString("cordStatus", ""),
            feedingStatus = p.optString("feedingStatus", ""),
            lethargy = p.optBoolean("lethargy", false),
            poorSucking = p.optBoolean("poorSucking", false),
            fastBreathing = p.optBoolean("fastBreathing", false),
            jaundice = p.optBoolean("jaundice", false),
            feverOrHypothermia = p.optBoolean("feverOrHypothermia", false),
            skinPustulesOrSepsis = p.optBoolean("skinPustulesOrSepsis", false),
            referralNotes = p.optString("referralNotes", ""),
            reportPhotoPaths = p.optString("reportPhotoPaths", ""),
            recordUuid = row.getString("uuid"),
            updatedAt = row.optLong("client_updated_at", 0L),
            updatedByName = row.optString("updated_by_name", ""),
            isDeleted = row.optBoolean("is_deleted", false),
            syncState = SyncState.SYNCED,
        )
    }
}
