package org.rch.register.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AreaAshaFormatterTest {

    private fun staff(
        id: String,
        name: String,
        role: StaffRole,
        area: String?,
        active: Boolean = true,
        email: String = "$id@janani.local",
    ) = StaffProfile(
        userId = id,
        email = email,
        teamId = "team-1",
        teamName = "Sub-Centre",
        fullName = name,
        role = role,
        assignedAreaUuid = area,
        isActive = active,
    )

    @Test
    fun formatsActiveAshasWithoutDoublePrefixAndIgnoresRevokedOrAnm() {
        val list = listOf(
            staff("1", "Subarna", StaffRole.ANM, "area-1"),
            staff("2", "Meena", StaffRole.ASHA, "area-1"),
            staff("3", "ASHA Kavitha", StaffRole.ASHA, "area-2"),
            staff("4", "Revoked Asha", StaffRole.ASHA, "area-3", active = false),
            staff("5", "Priya", StaffRole.ASHA, "area-1"),
            staff("6", "Unassigned", StaffRole.ASHA, null),
        )
        val map = AreaAshaFormatter.buildAreaAshaMap(list)
        assertEquals("ASHA Meena, Priya", map["area-1"])
        assertEquals("ASHA Kavitha", map["area-2"])
        assertNull(map["area-3"])
        assertEquals(2, map.size)
    }
}
