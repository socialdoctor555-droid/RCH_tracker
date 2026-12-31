package org.rch.register.data.sync

import org.junit.Assert.*
import org.junit.Test
import org.rch.register.domain.SyncState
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
            email = "anm@emaatrini.local",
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
}
