package org.rch.register.data.sync

/**
 * Formats and validates 8-character Sub-Centre invite codes (e.g. A1B2-C3D4).
 * Pure JVM helper so unit tests run without Android runtime dependencies.
 */
object InviteCodeHelper {
    private val VALID_FORMATTED = Regex("^[A-F0-9]{4}-[A-F0-9]{4}$")
    private val STRIP_REGEX = Regex("[^A-Z0-9]")

    fun normalize(raw: String): String {
        val cleaned = raw.uppercase().replace(STRIP_REGEX, "")
        return if (cleaned.length == 8) {
            "${cleaned.substring(0, 4)}-${cleaned.substring(4, 8)}"
        } else {
            raw.trim().uppercase()
        }
    }

    fun isValid(raw: String): Boolean = VALID_FORMATTED.matches(normalize(raw))
}
