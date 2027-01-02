package org.rch.register.domain

/**
 * Tracks whether a pregnant woman's profile has been enrolled in the official JANANI app.
 * Stored as a clean marker inside `previousComplicationsNotes` with zero Room or Supabase
 * schema changes, so enrollment status syncs seamlessly across ANM & ASHA devices and backups.
 */
object JananiEnrollment {
    private const val MARKER_ENROLLED = "[MAATRINI_JANANI:1]"
    private const val MARKER_PREFIX = "[MAATRINI_JANANI:"
    private const val MARKER_SUFFIX = "]"

    fun isEnrolled(rawNotes: String?): Boolean {
        if (rawNotes.isNullOrEmpty()) return false
        return MARKER_ENROLLED in rawNotes
    }

    fun stripMarker(rawNotes: String): String {
        val start = rawNotes.indexOf(MARKER_PREFIX)
        if (start < 0) return rawNotes.trim()
        val end = rawNotes.indexOf(MARKER_SUFFIX, start + MARKER_PREFIX.length)
        return if (end > start) {
            (rawNotes.substring(0, start) + rawNotes.substring(end + 1)).trim()
        } else {
            rawNotes.substring(0, start).trim()
        }
    }

    fun withEnrolled(rawNotes: String, enrolled: Boolean): String {
        val cleaned = stripMarker(rawNotes)
        if (!enrolled) return cleaned
        return if (cleaned.isEmpty()) MARKER_ENROLLED else "$cleaned\n$MARKER_ENROLLED"
    }

    /**
     * Mothers who are Active ANC or Delivered (PNC/HBNC) and not yet marked enrolled in Janani
     * appear under the Dashboard's "Janani Pending" card and area-wise list.
     */
    fun isPendingForDashboard(status: PwStatus, rawNotes: String?): Boolean =
        (status == PwStatus.ACTIVE_ANC || status == PwStatus.DELIVERED_PNC_HBNC) &&
            !isEnrolled(rawNotes)
}
