package com.example.model

data class SecurityStatus(
    val email: String = "",
    val emailVerified: Boolean = false,
    val totpEnrolled: Boolean = false,
    val recoveryCodesRemaining: Int = 0,
    val sessionId: String? = null,
    val sessionTwoFaVerified: Boolean = false,
    val sessionRevoked: Boolean = false,
    val suspiciousAlertActive: Boolean = false,
    val suspiciousAlertMessage: String? = null,
    val otpLockedUntilIso: String? = null,
    val twoFaLockedUntilIso: String? = null,
) {
    val isFullyAuthorized: Boolean
        get() = emailVerified && totpEnrolled && sessionTwoFaVerified && !sessionRevoked
}

data class TotpEnrollmentChallenge(
    val otpauthUri: String,
    val manualSecret: String,
    val issuer: String,
    val account: String,
)

data class TotpEnrollmentConfirmation(
    val recoveryCodes: List<String>,
    val sessionId: String?,
    val sessionToken: String?,
)

data class TrackedSession(
    val id: String,
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val osVersion: String,
    val appVersion: String,
    val ipPrefix: String?,
    val twoFaVerified: Boolean,
    val suspicious: Boolean,
    val createdAtIso: String?,
    val lastActiveAtIso: String?,
    val revokedAtIso: String?,
    val isCurrent: Boolean,
) {
    val isActive: Boolean get() = revokedAtIso.isNullOrBlank()
}

data class LoginActivityEntry(
    val id: String,
    val eventType: String,
    val deviceName: String,
    val summary: String,
    val suspicious: Boolean,
    val createdAtIso: String?,
)

data class SecurityDetails(
    val status: SecurityStatus,
    val sessions: List<TrackedSession>,
    val activities: List<LoginActivityEntry>,
)

object SecurityInputValidator {
    private val SIX_DIGIT_REGEX = Regex("^\\d{6}$")

    fun normalizeOtpDigits(raw: String): String =
        raw.filter { it.isDigit() }.take(6)

    fun validateSixDigitCode(code: String, label: String = "verification code"): String? {
        val clean = code.trim()
        if (!SIX_DIGIT_REGEX.matches(clean)) {
            return "Enter a valid 6-digit $label."
        }
        return null
    }

    fun normalizeRecoveryCode(raw: String): String =
        raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(12)

    fun formatRecoveryCodeInput(raw: String): String {
        val clean = normalizeRecoveryCode(raw).take(8)
        return if (clean.length > 4) "${clean.substring(0, 4)}-${clean.substring(4)}" else clean
    }

    fun validateRecoveryCode(raw: String): String? {
        val clean = normalizeRecoveryCode(raw)
        if (clean.length < 8) {
            return "Enter your full 8-character recovery code (e.g., ABCD-EFGH)."
        }
        return null
    }

    fun formatManualSecret(secret: String): String =
        secret.trim().uppercase().chunked(4).joinToString(" ")
}
