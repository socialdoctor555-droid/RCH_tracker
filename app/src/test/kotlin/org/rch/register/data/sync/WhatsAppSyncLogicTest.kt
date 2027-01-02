package org.rch.register.data.sync

import org.junit.Assert.*
import org.junit.Test
import org.rch.register.domain.InputValidators
import org.rch.register.domain.JananiEnrollment
import org.rch.register.domain.ObstetricHistory
import org.rch.register.domain.PwStatus
import org.rch.register.domain.PrevAbortionType
import org.rch.register.domain.PrevPregnancyOutcome
import org.rch.register.domain.PreviousDelivery
import org.rch.register.domain.PreviousPregnancyRecord
import org.rch.register.domain.SyncState
import org.rch.register.ui.cupertino.AnimationLevel
import org.rch.register.ui.cupertino.MotionStore
import java.time.LocalDate
import java.time.ZoneOffset
import org.rch.register.data.backup.GcmInputStream
import org.rch.register.data.backup.GcmOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.GeneralSecurityException

class WhatsAppSyncLogicTest {

    @Test
    fun resolveInitialSyncMode_preservesSignedInSupabase_andDefaultsFreshToOffline() {
        assertEquals(
            SyncMode.SUPABASE_SYNC,
            SyncSessionStore.resolveInitialSyncMode(null, hasSignedInSupabase = true),
        )
        assertEquals(
            SyncMode.OFFLINE_ONLY,
            SyncSessionStore.resolveInitialSyncMode(null, hasSignedInSupabase = false),
        )
        assertEquals(
            SyncMode.WHATSAPP_SYNC,
            SyncSessionStore.resolveInitialSyncMode(SyncMode.WHATSAPP_SYNC.name, hasSignedInSupabase = true),
        )
        assertEquals(
            SyncMode.OFFLINE_ONLY,
            SyncSessionStore.resolveInitialSyncMode("UNKNOWN_LEGACY", hasSignedInSupabase = false),
        )
    }

    @Test
    fun syncSessionState_modesAreStrictlyMutuallyExclusive() {
        val dummyProfile = StaffProfile(
            userId = "u1",
            email = "anm@maatrini.local",
            teamId = "t1",
            teamName = "Koduvai",
            fullName = "Anita",
            role = StaffRole.ANM,
            assignedAreaUuid = null,
            isActive = true,
        )

        val offline = SyncSessionState(syncMode = SyncMode.OFFLINE_ONLY, isSignedIn = true, profile = dummyProfile)
        assertTrue(offline.isOfflineOnlyMode)
        assertFalse(offline.isWhatsAppMode)
        assertFalse(offline.isSupabaseMode)
        assertFalse(offline.isSupabaseActive)

        val wa = SyncSessionState(syncMode = SyncMode.WHATSAPP_SYNC, isSignedIn = true, profile = dummyProfile)
        assertFalse(wa.isOfflineOnlyMode)
        assertTrue(wa.isWhatsAppMode)
        assertFalse(wa.isSupabaseMode)
        assertFalse(wa.isSupabaseActive)

        val supa = SyncSessionState(syncMode = SyncMode.SUPABASE_SYNC, isSignedIn = true, profile = dummyProfile)
        assertFalse(supa.isOfflineOnlyMode)
        assertFalse(supa.isWhatsAppMode)
        assertTrue(supa.isSupabaseMode)
        assertTrue(supa.isSupabaseActive)
    }

    @Test
    fun keyDerivation_andGcmStreamRoundTrip_workAndRejectWrongPassphrase() {
        val keyA = WhatsAppSyncCrypto.deriveMasterKey("SubCentre#2026".toCharArray())
        val keyB = WhatsAppSyncCrypto.deriveMasterKey("SubCentre#2026".toCharArray())
        val keyWrong = WhatsAppSyncCrypto.deriveMasterKey("WrongPass#2026".toCharArray())

        assertEquals(32, keyA.size)
        assertEquals(WhatsAppSyncCrypto.keyFingerprint(keyA), WhatsAppSyncCrypto.keyFingerprint(keyB))
        assertNotEquals(WhatsAppSyncCrypto.keyFingerprint(keyA), WhatsAppSyncCrypto.keyFingerprint(keyWrong))

        val salt1 = ByteArray(16) { it.toByte() }
        val salt2 = ByteArray(16) { (it + 1).toByte() }
        val fileKey1 = WhatsAppSyncCrypto.deriveFileKey(keyA, salt1)
        val fileKey2 = WhatsAppSyncCrypto.deriveFileKey(keyA, salt2)
        assertFalse(fileKey1.contentEquals(fileKey2))

        val payload = "encrypted-area-sync-payload-12345".toByteArray(Charsets.UTF_8)
        val encryptedBuf = ByteArrayOutputStream()
        DataOutputStream(encryptedBuf).use { out ->
            GcmOutputStream(out, fileKey1).use { gcm -> gcm.write(payload) }
        }
        val cipherBytes = encryptedBuf.toByteArray()

        val decrypted = DataInputStream(ByteArrayInputStream(cipherBytes)).use { inp ->
            GcmInputStream(inp, WhatsAppSyncCrypto.deriveFileKey(keyB, salt1)).use { it.readBytes() }
        }
        assertArrayEquals(payload, decrypted)

        var threw = false
        try {
            DataInputStream(ByteArrayInputStream(cipherBytes)).use { inp ->
                GcmInputStream(inp, WhatsAppSyncCrypto.deriveFileKey(keyWrong, salt1)).use { it.readBytes() }
            }
        } catch (_: GeneralSecurityException) {
            threw = true
        }
        assertTrue("Wrong passphrase must fail GCM authentication", threw)
    }

    @Test
    fun mergeConflictRule_isIdempotentAndAcceptsStrictlyNewer() {
        assertTrue(WhatsAppSyncCrypto.shouldAcceptIncoming(localUpdatedAt = 1000L, incomingUpdatedAt = 2000L))
        assertFalse(WhatsAppSyncCrypto.shouldAcceptIncoming(localUpdatedAt = 2000L, incomingUpdatedAt = 2000L))
        assertFalse(WhatsAppSyncCrypto.shouldAcceptIncoming(localUpdatedAt = 3000L, incomingUpdatedAt = 2000L))
    }

    @Test
    fun sanitizeAreaSlug_stripsUnsafeCharactersAndHandlesBlanks() {
        assertEquals("Lokpada_North", WhatsAppSyncCrypto.sanitizeAreaSlug("  Lokpada / North! "))
        assertEquals("Area", WhatsAppSyncCrypto.sanitizeAreaSlug("   ###  "))
    }

    @Test
    fun syncManager_shouldApplyRemote_skipsIdenticalSyncedRows_andRespectsNewerPendingEdits() {
        // Identical SYNCED row is skipped (prevents redundant SQLite writes & KPI recomputes)
        assertFalse(
            SyncManager.shouldApplyRemote(
                localSyncState = SyncState.SYNCED,
                localUpdatedAt = 5000L,
                localDeleted = false,
                remoteUpdatedAt = 5000L,
                remoteDeleted = false,
            ),
        )
        // Remote tombstone with same timestamp still applies
        assertTrue(
            SyncManager.shouldApplyRemote(
                localSyncState = SyncState.SYNCED,
                localUpdatedAt = 5000L,
                localDeleted = false,
                remoteUpdatedAt = 5000L,
                remoteDeleted = true,
            ),
        )
        // Newer local PENDING_PUSH wins over older remote
        assertFalse(
            SyncManager.shouldApplyRemote(
                localSyncState = SyncState.PENDING_PUSH,
                localUpdatedAt = 6000L,
                localDeleted = false,
                remoteUpdatedAt = 5000L,
                remoteDeleted = false,
            ),
        )
        // Newer remote wins over older PENDING_PUSH
        assertTrue(
            SyncManager.shouldApplyRemote(
                localSyncState = SyncState.PENDING_PUSH,
                localUpdatedAt = 5000L,
                localDeleted = false,
                remoteUpdatedAt = 6000L,
                remoteDeleted = false,
            ),
        )
    }

    @Test
    fun profileActivity_helpers_parseIso_computeInclusiveDays_andDetectLocalIds() {
        val ms = ProfileActivityStore.parseIsoToEpochMillis("2026-12-20T10:30:00Z")
        assertTrue(ms != null && ms > 0L)
        val days = ProfileActivityStore.inclusiveDaysSince(
            registeredAtMs = ms!!,
            today = LocalDate.of(2026, 12, 31),
            zone = ZoneOffset.UTC,
        )
        assertEquals(12, days)
        assertEquals(
            1,
            ProfileActivityStore.inclusiveDaysSince(
                registeredAtMs = ms,
                today = LocalDate.of(2026, 12, 20),
                zone = ZoneOffset.UTC,
            ),
        )
        assertTrue(ProfileActivityStore.isLocalOnlyLoginId("anm1@maatrini.local"))
        assertTrue(ProfileActivityStore.isLocalOnlyLoginId("anm1@emaatrini.local"))
        assertTrue(ProfileActivityStore.isLocalOnlyLoginId("asha@janani.local"))
        assertFalse(ProfileActivityStore.isLocalOnlyLoginId("nurse@gmail.com"))
    }

    @Test
    fun notificationFeed_uipImmunization_andBellDotRules_workAccurately() {
        val dob = LocalDate.of(2026, 11, 19)
        // Day 42 (6 weeks) -> Due today
        val at6Weeks = NotificationFeedStore.computeNewbornImmunizationDue(dob, dob.plusDays(42))
        assertEquals("6 Weeks", at6Weeks?.milestoneLabel)
        assertEquals(ImmunizationUrgency.DUE_TODAY, at6Weeks?.urgency)

        // Day 37 (5 days before 6 weeks) -> Upcoming
        val upcoming = NotificationFeedStore.computeNewbornImmunizationDue(dob, dob.plusDays(37))
        assertEquals("6 Weeks", upcoming?.milestoneLabel)
        assertEquals(ImmunizationUrgency.UPCOMING, upcoming?.urgency)

        // Day 47 (5 days past 6 weeks) -> Overdue
        val overdue = NotificationFeedStore.computeNewbornImmunizationDue(dob, dob.plusDays(47))
        assertEquals("6 Weeks", overdue?.milestoneLabel)
        assertEquals(ImmunizationUrgency.OVERDUE, overdue?.urgency)

        // Bell dot rules
        assertFalse(
            NotificationFeedStore.shouldShowBellDot(
                unreadSyncCount = 0,
                hasSyncError = false,
                pendingSyncCount = 0,
                hasDueAlertsToday = true,
                lastSeenDueDate = "2026-12-31",
                todayIso = "2026-12-31",
            ),
        )
        assertTrue(
            NotificationFeedStore.shouldShowBellDot(
                unreadSyncCount = 1,
                hasSyncError = false,
                pendingSyncCount = 0,
                hasDueAlertsToday = false,
                lastSeenDueDate = "2026-12-31",
                todayIso = "2026-12-31",
            ),
        )
        assertTrue(
            NotificationFeedStore.shouldShowBellDot(
                unreadSyncCount = 0,
                hasSyncError = false,
                pendingSyncCount = 0,
                hasDueAlertsToday = true,
                lastSeenDueDate = "2026-12-30",
                todayIso = "2026-12-31",
            ),
        )
    }

    @Test
    fun childHealth_nisRules_3DayUpcoming_unboundedOverdue_andLatestMissedAnc() {
        val dob = LocalDate.of(2026, 10, 1)
        val today = LocalDate.of(2026, 12, 31) // 91 days old

        val eval = ChildHealth.evaluateSchedule(
            deliveryDate = dob,
            today = today,
            recordedDoses = mapOf("BCG" to VaccineDoseRecord(status = "GIVEN", date = "2026-10-01")),
            jeEndemicDistrict = false,
        )
        // BCG is GIVEN; OPV-0, Hep-B Birth, 6w, and 10w remain OVERDUE even >60 days later!
        val overdueIds = eval.filter { it.status == DoseStatus.OVERDUE }.map { it.def.id }
        assertFalse("BCG" in overdueIds)
        assertTrue("OPV_0" in overdueIds)
        assertTrue("HEPB_0" in overdueIds)
        assertTrue("PENTA_1" in overdueIds)
        assertTrue("PENTA_2" in overdueIds)

        // 14w (day 98) is 7 days away -> MUST NOT be in 3-day notification list
        val notifiable = ChildHealth.filterNotifiableVaccines(eval, ChildHealth.UPCOMING_NOTIFY_DAYS)
        assertFalse(notifiable.any { it.def.id == "PENTA_3" })
        // 4 days before 14w is still excluded; 3 days before 14w IS included
        val at95 = ChildHealth.evaluateSchedule(dob, dob.plusDays(95), emptyMap(), false)
        assertTrue(ChildHealth.filterNotifiableVaccines(at95, 3L).any { it.def.id == "PENTA_3" })

        // JE-1 is NOT_APPLICABLE when jeEndemicDistrict = false
        assertEquals(DoseStatus.NOT_APPLICABLE, eval.first { it.def.id == "JE_1" }.status)

        // Missed ANC 1, 2, 3 -> notify ONLY 3
        assertEquals(3, ChildHealth.latestMissedAncWindow(listOf(1, 2, 3)))
        assertEquals(null, ChildHealth.latestMissedAncWindow(emptyList()))

        // Birth weight classification
        assertEquals("LBW (<2.5 kg)", ChildHealth.birthWeightTag(2.1))
        assertEquals("VLBW (<1.5 kg)", ChildHealth.birthWeightTag(1.3))
        assertEquals("Normal (≥2.5 kg)", ChildHealth.birthWeightTag(3.0))
    }

    @Test
    fun childHealth_evaluateChildAlerts_separatesDueWithin3Days_andOverdueUnbounded() {
        val dob = LocalDate.of(2026, 11, 19)
        // Day 40 (2 days before 6-week vaccines): birth doses overdue, 6-week doses due soon (in 2 days)
        val (dueAlert, overdueAlert) = ChildHealth.evaluateChildAlerts(
            pwId = 10L,
            areaId = 1L,
            motherName = "Meena",
            babyLabel = "Baby 1",
            deliveryDate = dob,
            outcomeType = "LIVE_BIRTH",
            rawNotes = "",
            today = dob.plusDays(40),
        )
        assertTrue(dueAlert != null && dueAlert.doses.any { it.def.id == "PENTA_1" })
        assertEquals(2L, dueAlert?.earliestDaysFromToday)
        assertTrue(overdueAlert != null && overdueAlert.doses.any { it.def.id == "BCG" })

        // Stillbirth produces neither alert
        val (sbDue, sbOverdue) = ChildHealth.evaluateChildAlerts(
            pwId = 11L,
            areaId = 1L,
            motherName = "Sita",
            babyLabel = "Baby 1",
            deliveryDate = dob,
            outcomeType = "STILLBIRTH",
            rawNotes = "",
            today = dob.plusDays(40),
        )
        assertEquals(null, sbDue)
        assertEquals(null, sbOverdue)
    }

    @Test
    fun motionStore_andDailyDismissedNotifications_parseAndRollOverCleanly() {
        assertEquals(AnimationLevel.NONE, MotionStore.parseLevel("NONE"))
        assertEquals(AnimationLevel.MINIMAL, MotionStore.parseLevel("minimal"))
        assertEquals(AnimationLevel.COMPLETE, MotionStore.parseLevel("COMPLETE"))
        assertEquals(AnimationLevel.COMPLETE, MotionStore.parseLevel(null))
        assertEquals(AnimationLevel.COMPLETE, MotionStore.parseLevel("unknown"))

        val dismissed = setOf("due_10", "vac_12")
        assertEquals(
            dismissed,
            NotificationFeedStore.effectiveDismissedForDay("2026-12-31", dismissed, "2026-12-31"),
        )
        assertEquals(
            emptySet<String>(),
            NotificationFeedStore.effectiveDismissedForDay("2026-12-31", dismissed, "2027-01-01"),
        )
    }

    @Test
    fun motionStore_swipeExitDuration_isSnappyWithoutLag_andBlurDefaultsOn() {
        assertTrue(MotionStore.DEFAULT_BLUR_ENABLED)
        val slowRemaining = MotionStore.swipeExitDurationMs(remainingPx = 700f, widthPx = 1000f, velocityPxPerSec = 0f)
        val fastFling = MotionStore.swipeExitDurationMs(remainingPx = 700f, widthPx = 1000f, velocityPxPerSec = -2500f)
        val nearlyOff = MotionStore.swipeExitDurationMs(remainingPx = 100f, widthPx = 1000f, velocityPxPerSec = -400f)
        assertTrue(slowRemaining in 75..135)
        assertTrue(fastFling in 75..135 && fastFling <= slowRemaining)
        assertEquals(75, nearlyOff)
    }

    @Test
    fun syncManager_canDeleteMother_allowsOnlyAnm_andStrictlyBlocksAsha() {
        val anmProfile = StaffProfile(
            userId = "u1", email = "anm@maatrini.local", teamId = "t1",
            teamName = "SC", fullName = "Meena", role = StaffRole.ANM,
            assignedAreaUuid = null, isActive = true,
        )
        val ashaProfile = anmProfile.copy(userId = "u2", email = "asha@maatrini.local", role = StaffRole.ASHA)

        // Supabase Cloud Sync mode: ANM allowed, ASHA and signed-out strictly blocked
        assertTrue(
            SyncManager.canDeleteMother(
                SyncSessionState(syncMode = SyncMode.SUPABASE_SYNC, isSignedIn = true, profile = anmProfile),
            ),
        )
        assertFalse(
            SyncManager.canDeleteMother(
                SyncSessionState(syncMode = SyncMode.SUPABASE_SYNC, isSignedIn = true, profile = ashaProfile),
            ),
        )
        assertFalse(
            SyncManager.canDeleteMother(
                SyncSessionState(syncMode = SyncMode.SUPABASE_SYNC, isSignedIn = false, profile = null),
            ),
        )

        // WhatsApp Sync mode: ANM allowed, ASHA strictly blocked
        assertTrue(
            SyncManager.canDeleteMother(
                SyncSessionState(syncMode = SyncMode.WHATSAPP_SYNC, waRole = StaffRole.ANM),
            ),
        )
        assertFalse(
            SyncManager.canDeleteMother(
                SyncSessionState(syncMode = SyncMode.WHATSAPP_SYNC, waRole = StaffRole.ASHA),
            ),
        )

        // Complete Offline mode: solo default allowed, explicitly configured ASHA blocked
        assertTrue(
            SyncManager.canDeleteMother(
                SyncSessionState(syncMode = SyncMode.OFFLINE_ONLY, waRole = StaffRole.ASHA, waDisplayName = ""),
            ),
        )
        assertFalse(
            SyncManager.canDeleteMother(
                SyncSessionState(syncMode = SyncMode.OFFLINE_ONLY, waRole = StaffRole.ASHA, waDisplayName = "Asha"),
            ),
        )
    }

    @Test
    fun syncManager_shouldDeleteCloudAfterLocalBackup_protectsSenderAndRequiresLocalCopy() {
        // Receiver (ANM or ASHA) backed up locally -> delete temporary cloud copy
        assertTrue(
            SyncManager.shouldDeleteCloudAfterLocalBackup(
                autoCleanEnabled = true,
                uploadedByThisDevice = false,
                savedLocally = true,
            ),
        )
        // Original uploader must NOT delete its own upload before peer downloads it
        assertFalse(
            SyncManager.shouldDeleteCloudAfterLocalBackup(
                autoCleanEnabled = true,
                uploadedByThisDevice = true,
                savedLocally = true,
            ),
        )
        // Never delete from cloud if local backup write failed
        assertFalse(
            SyncManager.shouldDeleteCloudAfterLocalBackup(
                autoCleanEnabled = true,
                uploadedByThisDevice = false,
                savedLocally = false,
            ),
        )
        // Respects autoCleanEnabled = false
        assertFalse(
            SyncManager.shouldDeleteCloudAfterLocalBackup(
                autoCleanEnabled = false,
                uploadedByThisDevice = false,
                savedLocally = true,
            ),
        )
    }

    @Test
    fun v5InputValidators_enforceNameNoDigits_idDigitCaps_vitals_andMultiAshaFormatting() {
        assertEquals("Priya Devi", InputValidators.filterPersonName("Priya123 Devi45"))
        assertEquals("மீனா", InputValidators.filterPersonName("மீனா987"))
        assertTrue(InputValidators.containsDigits("Meena2"))
        assertFalse(InputValidators.containsDigits("Meena Devi"))

        assertEquals("9876543210", InputValidators.filterDigits("98765432109999", InputValidators.MOBILE_DIGITS))
        assertEquals("12345678901234", InputValidators.filterDigits("ab1234567890123499", InputValidators.ABHA_DIGITS))
        assertEquals("123456789012", InputValidators.filterDigits("123456789012345", InputValidators.AADHAAR_DIGITS))
        assertTrue(InputValidators.isValidMobileOptional(""))
        assertTrue(InputValidators.isValidMobileOptional("9876543210"))
        assertFalse(InputValidators.isValidMobileOptional("98765"))
        assertTrue(InputValidators.isValidAbhaOptional("12345678901234"))
        assertFalse(InputValidators.isValidAbhaOptional("123456"))

        assertEquals("158.5", InputValidators.filterDecimal("158.567", 3, 1))
        assertEquals("558", InputValidators.filterDecimal("55888855228", 3, 1))
        assertEquals("2.85", InputValidators.filterDecimal("2.859", 1, 2))
        assertTrue(InputValidators.isValidHeightCm(155.5))
        assertFalse(InputValidators.isValidHeightCm(558.0))
        assertTrue(InputValidators.isValidAdultWeightKg(62.5))
        assertFalse(InputValidators.isValidAdultWeightKg(558.0))

        val staff = listOf(
            StaffProfile("anm1", "a1@x", "t", "SC", "Kavita", StaffRole.ANM, null, true),
            StaffProfile("anm2", "a2@x", "t", "SC", "Meera", StaffRole.ANM, null, true),
            StaffProfile("u1", "s1@x", "t", "SC", "Asha One", StaffRole.ASHA, "area-1", true),
            StaffProfile("u2", "s2@x", "t", "SC", "Radha", StaffRole.ASHA, "area-1", true),
            StaffProfile("u3", "s3@x", "t", "SC", "Sita", StaffRole.ASHA, "area-1", true),
            StaffProfile("u4", "s4@x", "t", "SC", "Geeta", StaffRole.ASHA, "area-1", true),
            StaffProfile("u5", "s5@x", "t", "SC", "Lata", StaffRole.ASHA, "area-1", true),
        )
        assertEquals(2, AreaAshaFormatter.countActiveAnms(staff))
        assertEquals(5, AreaAshaFormatter.countActiveAshasPerArea(staff)["area-1"])
        assertEquals(
            "ASHA One, Radha, Sita, Geeta, Lata",
            AreaAshaFormatter.buildAreaAshaMap(staff)["area-1"],
        )
    }

    @Test
    fun motionStore_recommendLowEndMode_detectsRamAndAndroidVersion() {
        // <= 4 GB RAM -> Low-End Mode recommended
        assertTrue(MotionStore.recommendLowEndMode(totalRamBytes = 4_000_000_000L, isLowRamDevice = false, sdkInt = 34))
        assertTrue(MotionStore.recommendLowEndMode(totalRamBytes = 3_000_000_000L, isLowRamDevice = true, sdkInt = 33))
        // Android 11 (SDK 30) -> Low-End Mode recommended even on 6 GB (no native RenderEffect blur)
        assertTrue(MotionStore.recommendLowEndMode(totalRamBytes = 6_000_000_000L, isLowRamDevice = false, sdkInt = 30))
        // 6 GB+ / 12 GB on Android 12+ -> Full Animations & Blur recommended
        assertFalse(MotionStore.recommendLowEndMode(totalRamBytes = 6_000_000_000L, isLowRamDevice = false, sdkInt = 31))
        assertFalse(MotionStore.recommendLowEndMode(totalRamBytes = 12_000_000_000L, isLowRamDevice = false, sdkInt = 37))
    }

    @Test
    fun obstetricHistory_conditionalFlow_calculatesGplaAndEncodesCleanly() {
        // 1st pregnancy (Primigravida): empty previous records -> G1 P0 L0 A0
        val primi = ObstetricHistory.summarize(emptyList())
        assertEquals(1, primi.gravida)
        assertEquals(0, primi.para)
        assertEquals(0, primi.livingChildren)
        assertEquals(0, primi.abortions)
        assertEquals(PreviousDelivery.NONE, primi.previousDeliveryMode)
        assertTrue(primi.riskAlerts.isEmpty())

        // 3rd pregnancy (G3): Pregnancy 1 = Live Birth LSCS + Pre-eclampsia, Pregnancy 2 = Spontaneous Abortion
        val prev2 = listOf(
            PreviousPregnancyRecord(
                index = 1,
                outcome = PrevPregnancyOutcome.LIVE_BIRTH,
                deliveryMode = PreviousDelivery.LSCS,
                deliveryDateIso = "2026-01-10",
                birthWeightKg = "2.9",
                complications = setOf(ObstetricHistory.COMP_PREECLAMPSIA),
            ),
            PreviousPregnancyRecord(
                index = 2,
                outcome = PrevPregnancyOutcome.ABORTION,
                abortionType = PrevAbortionType.SPONTANEOUS,
                deliveryDateIso = "2026-08-01",
            ),
        )
        val sum = ObstetricHistory.summarize(prev2, currentLmp = LocalDate.of(2026, 12, 1))
        assertEquals(3, sum.gravida)
        assertEquals(1, sum.para)
        assertEquals(1, sum.livingChildren)
        assertEquals(1, sum.abortions)
        assertEquals(PreviousDelivery.LSCS, sum.previousDeliveryMode)
        assertTrue(sum.previousPreEclampsia)
        assertFalse(sum.previousStillbirth)
        assertEquals(LocalDate.of(2026, 1, 10), sum.latestDeliveryDate)
        assertTrue(sum.riskAlerts.any { it.contains("LSCS") })
        assertTrue(sum.riskAlerts.any { it.contains("pre-eclampsia", ignoreCase = true) })
        assertTrue(sum.riskAlerts.any { it.contains("spacing", ignoreCase = true) })

        // Round-trip encode/decode preserves plain notes + structured records cleanly
        val encoded = ObstetricHistory.encode("Managed at PHC", prev2)
        assertEquals("Managed at PHC", ObstetricHistory.extractPlainNotes(encoded))
        val decoded = ObstetricHistory.parseRecords(encoded)
        assertEquals(2, decoded.size)
        assertEquals(PreviousDelivery.LSCS, decoded[0].deliveryMode)
        assertEquals(PrevPregnancyOutcome.ABORTION, decoded[1].outcome)
    }

    @Test
    fun v503_deviceLimitAndPasswordLengthPolicy() {
        assertEquals(3, InputValidators.MAX_DEVICES_PER_ACCOUNT)
        assertEquals(6, InputValidators.PASSWORD_MIN_LENGTH)
        assertEquals(12, InputValidators.PASSWORD_MAX_LENGTH)
        assertFalse(InputValidators.isValidPasswordLength(""))
        assertFalse(InputValidators.isValidPasswordLength("12345"))
        assertTrue(InputValidators.isValidPasswordLength("123456"))
        assertTrue(InputValidators.isValidPasswordLength("maatrini1234"))
        assertFalse(InputValidators.isValidPasswordLength("1234567890123"))
    }

    @Test
    fun v504_jananiEnrollment_tracksPendingAndPreservesObstetricNotes() {
        // Default: not enrolled -> pending for ACTIVE_ANC & DELIVERED_PNC_HBNC, not for MIGRATED_OUT/CLOSED
        assertFalse(JananiEnrollment.isEnrolled(""))
        assertTrue(JananiEnrollment.isPendingForDashboard(PwStatus.ACTIVE_ANC, ""))
        assertTrue(JananiEnrollment.isPendingForDashboard(PwStatus.DELIVERED_PNC_HBNC, ""))
        assertFalse(JananiEnrollment.isPendingForDashboard(PwStatus.MIGRATED_OUT, ""))
        assertFalse(JananiEnrollment.isPendingForDashboard(PwStatus.CLOSED, ""))

        // Mark enrolled on Primigravida (empty notes) -> cleared from pending, plain notes stay empty
        val primiEnrolled = JananiEnrollment.withEnrolled("", true)
        assertTrue(JananiEnrollment.isEnrolled(primiEnrolled))
        assertFalse(JananiEnrollment.isPendingForDashboard(PwStatus.ACTIVE_ANC, primiEnrolled))
        assertEquals("", ObstetricHistory.extractPlainNotes(primiEnrolled))
        assertTrue(ObstetricHistory.parseRecords(primiEnrolled).isEmpty())

        // Mark enrolled alongside ObstetricHistory records -> preserves both cleanly
        val prev = listOf(PreviousPregnancyRecord(index = 1, outcome = PrevPregnancyOutcome.LIVE_BIRTH))
        val obEncoded = ObstetricHistory.encode("Managed at PHC", prev)
        val combined = JananiEnrollment.withEnrolled(obEncoded, true)
        assertTrue(JananiEnrollment.isEnrolled(combined))
        assertEquals("Managed at PHC", ObstetricHistory.extractPlainNotes(combined))
        assertEquals(1, ObstetricHistory.parseRecords(combined).size)

        // Toggle back OFF -> returns to Janani Pending while keeping OBH data intact
        val toggledOff = JananiEnrollment.withEnrolled(combined, false)
        assertFalse(JananiEnrollment.isEnrolled(toggledOff))
        assertTrue(JananiEnrollment.isPendingForDashboard(PwStatus.ACTIVE_ANC, toggledOff))
        assertEquals("Managed at PHC", ObstetricHistory.extractPlainNotes(toggledOff))
        assertEquals(1, ObstetricHistory.parseRecords(toggledOff).size)
    }
}
