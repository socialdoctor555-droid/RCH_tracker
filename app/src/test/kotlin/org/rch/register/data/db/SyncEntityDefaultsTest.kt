package org.rch.register.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rch.register.domain.DeliveryMode
import org.rch.register.domain.DeliveryPlace
import org.rch.register.domain.OutcomeType
import org.rch.register.domain.Sex
import org.rch.register.domain.SyncState
import java.time.LocalDate
import java.util.UUID

class SyncEntityDefaultsTest {

    @Test
    fun entitiesGenerateUniqueUuidsAndDefaultToPendingPush() {
        val today = LocalDate.of(2026, 12, 28)
        val area1 = AreaEntity(name = "Village A", createdAt = 1L)
        val area2 = AreaEntity(name = "Village B", createdAt = 2L)
        assertNotEquals(area1.recordUuid, area2.recordUuid)
        assertEquals(UUID.fromString(area1.recordUuid).toString(), area1.recordUuid)
        assertEquals(SyncState.PENDING_PUSH, area1.syncState)
        assertFalse(area1.isDeleted)

        val anc = AncVisitEntity(pwId = 1L, visitNumber = 1, visitDate = today, pogWeeksAtVisit = 12)
        val delivery = DeliveryOutcomeEntity(
            pwId = 1L,
            deliveryDate = today,
            deliveryPlace = DeliveryPlace.PHC,
            deliveryMode = DeliveryMode.NORMAL,
            outcomeType = OutcomeType.LIVE_BIRTH,
            babyCount = 1,
        )
        val baby = NewbornEntity(babyIndex = 1, label = "Baby 1", sex = Sex.FEMALE, outcomeType = OutcomeType.LIVE_BIRTH)
        val pnc = PncVisitEntity(pwId = 1L, dayNumber = 3, scheduledDate = today)
        val hbnc = HbncVisitEntity(newbornId = 1L, dayNumber = 3, scheduledDate = today, jointAnmCho = true)

        val uuids = setOf(area1.recordUuid, anc.recordUuid, delivery.recordUuid, baby.recordUuid, pnc.recordUuid, hbnc.recordUuid)
        assertEquals(6, uuids.size)
        assertTrue(uuids.all { UUID.fromString(it).toString() == it })
        assertEquals(SyncState.PENDING_PUSH, anc.syncState)
        assertEquals(SyncState.PENDING_PUSH, delivery.syncState)
        assertEquals(SyncState.PENDING_PUSH, baby.syncState)
        assertEquals(SyncState.PENDING_PUSH, pnc.syncState)
        assertEquals(SyncState.PENDING_PUSH, hbnc.syncState)
    }

    @Test
    fun syncStateNamesMatchSqlLiterals() {
        assertEquals("PENDING_PUSH", SyncState.PENDING_PUSH.name)
        assertEquals("SYNCED", SyncState.SYNCED.name)
    }
}
