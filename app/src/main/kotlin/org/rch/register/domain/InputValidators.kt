package org.rch.register.domain

/**
 * Centralized input sanitization and Indian NHM / NHA / UIDAI field limits
 * enforced across every form in Maatrini v5.0.
 * Pure Kotlin (zero Android dependencies) for direct JVM unit testing.
 */
object InputValidators {
    const val MOBILE_DIGITS = 10
    const val ABHA_DIGITS = 14
    const val AADHAAR_DIGITS = 12
    const val UWIN_RCH_DIGITS = 14
    const val MAX_CO_ANMS = 3
    const val MAX_ASHAS_PER_AREA = 5
    const val MAX_DEVICES_PER_ACCOUNT = 3
    const val MAX_OBSTETRIC_VALUE = 9
    const val PASSWORD_MIN_LENGTH = 6
    const val PASSWORD_MAX_LENGTH = 12

    /**
     * Person name / caste / descriptive label without digits:
     * Rejects ALL Unicode digits (ASCII 0-9 and regional Indian script digits) so ASHAs
     * cannot mistype numbers into Mother, Husband/Guardian, Child, or Staff names.
     */
    fun filterPersonName(raw: String, maxLen: Int = 60): String {
        val sb = StringBuilder(raw.length.coerceAtMost(maxLen))
        for (ch in raw) {
            if (sb.length >= maxLen) break
            if (ch.isDigit() || ch.isISOControl()) continue
            if (ch == ' ' && sb.isEmpty()) continue
            sb.append(ch)
        }
        return sb.toString()
    }

    /** Strictly ASCII digits 0-9, hard-capped at [maxDigits]. */
    fun filterDigits(raw: String, maxDigits: Int): String {
        if (maxDigits <= 0) return ""
        val sb = StringBuilder(maxDigits)
        for (ch in raw) {
            if (ch in '0'..'9') {
                sb.append(ch)
                if (sb.length >= maxDigits) break
            }
        }
        return sb.toString()
    }

    /**
     * Decimal measurement filter: caps integer digits at [maxIntDigits] and fractional
     * digits at [maxDecDigits] (single decimal point, ASCII digits only).
     * Example: filterDecimal("158.567", 3, 1) -> "158.5", filterDecimal("55888", 3, 1) -> "558".
     */
    fun filterDecimal(raw: String, maxIntDigits: Int, maxDecDigits: Int): String {
        if (maxDecDigits <= 0) return filterDigits(raw, maxIntDigits)
        val sb = StringBuilder(maxIntDigits + maxDecDigits + 1)
        var intCount = 0
        var decCount = 0
        var seenDot = false
        for (ch in raw) {
            when {
                ch in '0'..'9' -> {
                    if (!seenDot) {
                        if (intCount < maxIntDigits) {
                            sb.append(ch)
                            intCount++
                        }
                    } else if (decCount < maxDecDigits) {
                        sb.append(ch)
                        decCount++
                    }
                }
                ch == '.' && !seenDot -> {
                    if (intCount == 0) {
                        sb.append('0')
                        intCount = 1
                    }
                    sb.append('.')
                    seenDot = true
                }
            }
        }
        return sb.toString()
    }

    /** Filters blood group text to valid ABO/Rh characters (e.g., A+, AB-, O+). */
    fun filterBloodGroup(raw: String): String {
        val sb = StringBuilder(3)
        for (ch in raw.uppercase()) {
            if (ch in "ABO+-") {
                sb.append(ch)
                if (sb.length >= 3) break
            }
        }
        return sb.toString()
    }

    fun containsDigits(raw: String): Boolean = raw.any { it.isDigit() }

    /** Account login passwords must be between 6 and 12 characters. */
    fun isValidPasswordLength(raw: String): Boolean =
        raw.length in PASSWORD_MIN_LENGTH..PASSWORD_MAX_LENGTH

    fun isValidMobileOptional(raw: String): Boolean {
        val clean = raw.trim()
        return clean.isEmpty() || (clean.length == MOBILE_DIGITS && clean.all { it in '0'..'9' })
    }

    fun isValidAbhaOptional(raw: String): Boolean {
        val clean = raw.trim()
        return clean.isEmpty() || (clean.length == ABHA_DIGITS && clean.all { it in '0'..'9' })
    }

    fun isValidAadhaarOptional(raw: String): Boolean {
        val clean = raw.trim()
        return clean.isEmpty() || (clean.length == AADHAAR_DIGITS && clean.all { it in '0'..'9' })
    }

    fun isValidHeightCm(v: Double?): Boolean = v == null || v in 50.0..250.0
    fun isValidAdultWeightKg(v: Double?): Boolean = v == null || v in 20.0..250.0
    fun isValidBabyWeightKg(v: Double?): Boolean = v == null || v in 0.3..8.0
    fun isValidBpSystolic(v: Int?): Boolean = v == null || v in 40..300
    fun isValidBpDiastolic(v: Int?): Boolean = v == null || v in 20..200
    fun isValidPulse(v: Int?): Boolean = v == null || v in 30..250
    fun isValidHb(v: Double?): Boolean = v == null || v in 1.0..25.0
    fun isValidBloodSugar(v: Int?): Boolean = v == null || v in 20..999
    fun isValidFundalHeight(v: Double?): Boolean = v == null || v in 5.0..60.0
    fun isValidAbdominalGirth(v: Double?): Boolean = v == null || v in 30.0..200.0
    fun isValidFhs(v: Int?): Boolean = v == null || v in 60..240
    fun isValidTempC(v: Double?): Boolean = v == null || v in 30.0..45.0
}
