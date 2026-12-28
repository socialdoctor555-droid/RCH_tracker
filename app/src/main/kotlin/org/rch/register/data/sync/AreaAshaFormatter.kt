package org.rch.register.data.sync

/**
 * Maps each area UUID to its allotted active ASHA display label (e.g. "ASHA Meena").
 * Pure JVM helper so unit tests run without Android runtime dependencies.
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
            "ASHA " + names.distinctBy { it.lowercase() }.joinToString(", ")
        }
    }
}
