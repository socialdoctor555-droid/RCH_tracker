package org.rch.register.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InviteCodeHelperTest {

    @Test
    fun normalizesAndValidatesEightHexCharacters() {
        assertEquals("A1B2-C3D4", InviteCodeHelper.normalize("a1b2c3d4"))
        assertEquals("A1B2-C3D4", InviteCodeHelper.normalize("  a1b2 - c3d4  "))
        assertTrue(InviteCodeHelper.isValid("a1b2c3d4"))
        assertTrue(InviteCodeHelper.isValid("A1B2-C3D4"))
        assertFalse(InviteCodeHelper.isValid("A1B2-C3D"))
        assertFalse(InviteCodeHelper.isValid("ZZZZ-1234"))
        assertFalse(InviteCodeHelper.isValid(""))
    }
}
