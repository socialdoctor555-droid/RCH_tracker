package org.rch.register.data.sync

import org.rch.register.domain.InputValidators

/**
 * Maps each area UUID to all allotted active ASHA names (up to 5 ASHAs per Area)
 * and provides pure-JVM capacity counters for Co-ANM (max 3) and Area ASHA (max 5) limits.
 */
object AreaAshaFormatter {
    private val LEADING_ASHA_PREFIX = Regex("""^(?i)asha\s+""")

    fun buildAreaAshaMap(staff: List<StaffProfile>): Map<String, String> {
        val grouped = LinkedHashMap<String, MutableList<String>>()
        for (member in staff) {
            if (member.role != StaffRole.ASHA || !member.isActive) continue
            val areaUuid = member.assignedAreaUuid?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val rawName = member.fullName.trim()
            val cleaned = when {
                rawName.equals("asha", ignoreCase = true) -> ""
                else -> rawName.replace(LEADING_ASHA_PREFIX, "").trim()
            }.ifEmpty {
                member.email.substringBefore("@").trim()
            }
            if (cleaned.isNotEmpty()) {
                grouped.getOrPut(areaUuid) { mutableListOf() }.add(cleaned)
            }
        }
        return grouped.mapValues { (_, names) ->
            "ASHA " + names
                .distinctBy { it.lowercase() }
                .take(InputValidators.MAX_ASHAS_PER_AREA)
                .joinToString(", ")
        }
    }

    fun countActiveAnms(staff: List<StaffProfile>, excludeUserId: String? = null): Int =
        staff.count {
            it.role == StaffRole.ANM &&
                it.isActive &&
                (excludeUserId == null || it.userId != excludeUserId)
        }

    fun countActiveAshasPerArea(
        staff: List<StaffProfile>,
        excludeUserId: String? = null,
    ): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        for (member in staff) {
            if (member.role != StaffRole.ASHA || !member.isActive) continue
            if (excludeUserId != null && member.userId == excludeUserId) continue
            val areaUuid = member.assignedAreaUuid?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            counts[areaUuid] = (counts[areaUuid] ?: 0) + 1
        }
        return counts
    }
}
