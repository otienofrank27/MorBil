package com.example.data

import android.os.Build
import android.util.Base64
import com.example.auth.RememberedCredentialStore
import com.example.auth.SupabaseSession
import com.example.model.LoginActivityEntry
import com.example.model.SecurityDetails
import com.example.model.SecurityInputValidator
import com.example.model.SecurityStatus
import com.example.model.TotpEnrollmentChallenge
import com.example.model.TotpEnrollmentConfirmation
import com.example.model.TrackedSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

data class OtpDispatchInfo(
    val expiresInSeconds: Int,
    val cooldownSeconds: Int,
    val alreadyDispatched: Boolean = false,
)

sealed interface RegisterWithOtpResult {
    data class EmailOtpSent(
        val email: String,
        val dispatch: OtpDispatchInfo,
        val sentByServerFunction: Boolean,
    ) : RegisterWithOtpResult

    data class Authenticated(val session: SupabaseSession) : RegisterWithOtpResult
}

sealed interface PasswordRecoveryDispatchResult {
    data class RecoveryOtpSent(
        val email: String,
        val expiresInSeconds: Int,
        val cooldownSeconds: Int,
    ) : PasswordRecoveryDispatchResult

    data class FallbackResetLinkSent(
        val email: String,
    ) : PasswordRecoveryDispatchResult
}

internal class OtpDispatchCoordinator(
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private data class RecentDispatch(
        val expiresInSeconds: Int,
        val cooldownSeconds: Int,
        val dispatchedAtMs: Long,
    )

    private val mutex = Mutex()
    private val inFlight = mutableMapOf<String, Deferred<Result<OtpDispatchInfo>>>()
    private val recent = mutableMapOf<String, RecentDispatch>()

    private fun normalize(email: String?): String = email.orEmpty().trim().lowercase()

    suspend fun getOrStart(
        email: String?,
        forceResend: Boolean,
        scope: CoroutineScope,
        block: suspend () -> Result<OtpDispatchInfo>,
    ): Result<OtpDispatchInfo> {
        val key = normalize(email)
        val deferred: Deferred<Result<OtpDispatchInfo>> = mutex.withLock {
            if (!forceResend && key.isNotEmpty()) {
                val cached = recent[key]
                if (cached != null) {
                    val elapsedSec = ((nowMs() - cached.dispatchedAtMs).coerceAtLeast(0L) / 1000L).toInt()
                    val remainingCooldown = cached.cooldownSeconds - elapsedSec
                    val remainingExpiry = cached.expiresInSeconds - elapsedSec
                    if (remainingCooldown > 0 && remainingExpiry > 0) {
                        return Result.success(
                            OtpDispatchInfo(
                                expiresInSeconds = remainingExpiry,
                                cooldownSeconds = remainingCooldown,
                                alreadyDispatched = true,
                            )
                        )
                    } else {
                        recent.remove(key)
                    }
                }
                val existing = inFlight[key]
                if (existing != null && existing.isActive) {
                    return@withLock existing
                }
            }

            var selfRef: Deferred<Result<OtpDispatchInfo>>? = null
            val created = scope.async(start = CoroutineStart.LAZY) {
                try {
                    val result = block()
                    if (key.isNotEmpty()) {
                        withContext(NonCancellable) {
                            mutex.withLock {
                                if (inFlight[key] === selfRef) {
                                    inFlight.remove(key)
                                }
                                result.getOrNull()?.let { info ->
                                    recent[key] = RecentDispatch(
                                        expiresInSeconds = info.expiresInSeconds,
                                        cooldownSeconds = info.cooldownSeconds,
                                        dispatchedAtMs = nowMs(),
                                    )
                                }
                            }
                        }
                    }
                    result
                } catch (t: Throwable) {
                    if (key.isNotEmpty()) {
                        withContext(NonCancellable) {
                            mutex.withLock {
                                if (inFlight[key] === selfRef) {
                                    inFlight.remove(key)
                                }
                            }
                        }
                    }
                    throw t
                }
            }
            selfRef = created
            if (key.isNotEmpty()) {
                inFlight[key] = created
            }
            created.start()
            created
        }

        return deferred.await()
    }

    suspend fun recordDispatched(email: String?, info: OtpDispatchInfo) {
        val key = normalize(email)
        if (key.isEmpty()) return
        mutex.withLock {
            recent[key] = RecentDispatch(
                expiresInSeconds = info.expiresInSeconds,
                cooldownSeconds = info.cooldownSeconds,
                dispatchedAtMs = nowMs(),
            )
        }
    }

    suspend fun clearForEmail(email: String?) {
        val key = normalize(email)
        if (key.isEmpty()) return
        mutex.withLock {
            recent.remove(key)
        }
    }

    suspend fun clearAll() {
        mutex.withLock {
            recent.clear()
        }
    }
}

class MorBilSecurityService(
    private val sessionStore: RememberedCredentialStore,
    private val authService: SupabaseAuthService = SupabaseAuthService(sessionStore),
    private val config: SupabaseConfig = SupabaseConfig(),
    private val httpClient: OkHttpClient = SupabaseAuthService.sharedSupabaseHttpClient,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private data class CachedLoginStatus(
        val userId: String,
        val status: SecurityStatus,
        val cachedAtMs: Long,
    )

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val otpCoordinator = OtpDispatchCoordinator(nowMs = nowMs)
    private val loginStatusLock = Mutex()
    private val nativeSignupEmailsSentMs = mutableMapOf<String, Long>()
    private var cachedLoginStatus: CachedLoginStatus? = null
    @Volatile
    private var edgeFunctionUnavailable: Boolean = false
    @Volatile
    private var pendingNativeFactorId: String? = null

    fun markNativeSignupEmailDispatched(email: String) {
        val normalized = email.trim().lowercase()
        if (normalized.isEmpty()) return
        synchronized(nativeSignupEmailsSentMs) {
            nativeSignupEmailsSentMs[normalized] = nowMs()
        }
    }

    suspend fun fetchSecurityStatus(): Result<SecurityStatus> = runSecurityCall {
        val status = if (edgeFunctionUnavailable) {
            fetchNativeSecurityStatus()
        } else {
            try {
                val raw = invokeAuthenticatedAction(
                    payload = JSONObject().put("action", "get_security_status"),
                )
                parseSecurityStatus(JSONObject(raw))
            } catch (e: SupabaseApiException) {
                if (!isMissingEdgeFunction(e)) throw e
                edgeFunctionUnavailable = true
                fetchNativeSecurityStatus()
            }
        }
        sessionStore.updateSecuritySessionBinding(
            securitySessionId = status.sessionId,
            securitySessionToken = null,
            twoFaVerifiedLocally = status.sessionTwoFaVerified && !status.sessionRevoked,
        )
        status
    }

    suspend fun clearSessionCaches() {
        otpCoordinator.clearAll()
        loginStatusLock.withLock { cachedLoginStatus = null }
        pendingNativeFactorId = null
        synchronized(nativeSignupEmailsSentMs) { nativeSignupEmailsSentMs.clear() }
    }

    suspend fun consumeRecentLoginStatus(userId: String): SecurityStatus? = loginStatusLock.withLock {
        val snapshot = cachedLoginStatus ?: return@withLock null
        cachedLoginStatus = null
        val ageMs = nowMs() - snapshot.cachedAtMs
        if (snapshot.userId == userId && ageMs in 0..20_000L) snapshot.status else null
    }

    suspend fun registerLoginSession(): Result<SecurityStatus> = runSecurityCall {
        val status: SecurityStatus
        val newToken: String?
        if (edgeFunctionUnavailable) {
            status = fetchNativeSecurityStatus()
            newToken = null
        } else {
            val deviceId = sessionStore.getOrCreateDeviceId()
            val payload = JSONObject().apply {
                put("action", "register_login_session")
                put("device_id", deviceId)
                put("device_name", buildDeviceName())
                put("os_version", "Android ${Build.VERSION.RELEASE ?: ""}".trim())
                put("app_version", "1.0")
            }
            var resolvedToken: String? = null
            status = try {
                val raw = invokeAuthenticatedAction(payload)
                val obj = JSONObject(raw)
                resolvedToken = obj.optString("session_token").takeIf { it.isNotBlank() }
                parseSecurityStatus(obj)
            } catch (e: SupabaseApiException) {
                if (!isMissingEdgeFunction(e)) throw e
                edgeFunctionUnavailable = true
                fetchNativeSecurityStatus()
            }
            newToken = resolvedToken
        }
        sessionStore.updateSecuritySessionBinding(
            securitySessionId = status.sessionId,
            securitySessionToken = newToken,
            twoFaVerifiedLocally = status.sessionTwoFaVerified && !status.sessionRevoked,
        )
        val currentUid = sessionStore.currentSession()?.userId
        if (!currentUid.isNullOrBlank()) {
            loginStatusLock.withLock {
                cachedLoginStatus = CachedLoginStatus(
                    userId = currentUid,
                    status = status,
                    cachedAtMs = nowMs(),
                )
            }
        }
        status
    }

    suspend fun registerAccountAndSendOtp(
        email: String,
        password: String,
        fullName: String,
        username: String,
        homeCity: String,
        bio: String?,
        interests: List<com.example.model.EventCategory>,
        rememberMe: Boolean,
    ): Result<RegisterWithOtpResult> {
        val cleanEmail = email.trim().lowercase()
        if (!edgeFunctionUnavailable) {
            try {
                val payload = JSONObject().apply {
                    put("action", "register_and_send_otp")
                    put("email", cleanEmail)
                    put("password", password)
                    put("full_name", fullName.trim().take(60))
                    put("username", username.trim().removePrefix("@").lowercase().take(30))
                    put("home_city", homeCity.trim().take(60))
                    if (!bio.isNullOrBlank()) put("bio", bio.trim().take(200))
                    put("favorite_categories", JSONArray(interests.map { it.name }))
                }
                val raw = invokeUnauthenticatedAction(payload)
                val obj = JSONObject(raw)
                val info = OtpDispatchInfo(
                    expiresInSeconds = obj.optInt("expires_in_seconds", 600),
                    cooldownSeconds = obj.optInt("cooldown_seconds", 60),
                    alreadyDispatched = false,
                )
                sessionStore.setRememberMeEnabled(rememberMe)
                if (rememberMe) {
                    sessionStore.saveRememberedIdentifier(cleanEmail)
                }
                otpCoordinator.recordDispatched(cleanEmail, info)
                return Result.success(
                    RegisterWithOtpResult.EmailOtpSent(
                        email = cleanEmail,
                        dispatch = info,
                        sentByServerFunction = true,
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: SupabaseApiException) {
                if (!isMissingEdgeFunction(e)) {
                    return Result.failure(e)
                }
                edgeFunctionUnavailable = true
            } catch (e: Exception) {
                return Result.failure(e)
            }
        }

        return authService.signUp(
            email = cleanEmail,
            password = password,
            fullName = fullName,
            username = username,
            homeCity = homeCity,
            bio = bio,
            interests = interests,
            rememberMe = rememberMe,
        ).map { outcome ->
            when (outcome) {
                is SignUpResult.Authenticated -> {
                    RegisterWithOtpResult.Authenticated(outcome.session)
                }
                is SignUpResult.EmailConfirmationRequired -> {
                    markNativeSignupEmailDispatched(outcome.email)
                    val info = OtpDispatchInfo(
                        expiresInSeconds = 3600,
                        cooldownSeconds = 60,
                        alreadyDispatched = true,
                    )
                    otpCoordinator.recordDispatched(outcome.email, info)
                    RegisterWithOtpResult.EmailOtpSent(
                        email = outcome.email,
                        dispatch = info,
                        sentByServerFunction = false,
                    )
                }
            }
        }
    }

    fun triggerImmediateEmailOtp(email: String) {
        val trimmed = email.trim()
        if (trimmed.isBlank()) return
        serviceScope.launch {
            sendEmailOtp(pendingEmail = trimmed, forceResend = false)
        }
    }

    suspend fun sendEmailOtp(
        pendingEmail: String? = null,
        forceResend: Boolean = false,
    ): Result<OtpDispatchInfo> {
        val effectiveEmail = pendingEmail?.trim()?.takeIf { it.isNotBlank() }
            ?: sessionStore.currentSession()?.email?.trim()
        return otpCoordinator.getOrStart(
            email = effectiveEmail,
            forceResend = forceResend,
            scope = serviceScope,
        ) {
            runSecurityCall {
                if (edgeFunctionUnavailable) {
                    sendNativeSupabaseEmailOtp(
                        email = effectiveEmail,
                        forceResend = forceResend,
                    )
                } else {
                    try {
                        val payload = JSONObject().apply {
                            put("action", "send_email_otp")
                            if (!effectiveEmail.isNullOrBlank()) {
                                put("email", effectiveEmail)
                            }
                        }
                        val raw = if (sessionStore.currentSession() != null) {
                            invokeAuthenticatedAction(payload)
                        } else {
                            invokeUnauthenticatedAction(payload)
                        }
                        val obj = JSONObject(raw)
                        OtpDispatchInfo(
                            expiresInSeconds = obj.optInt("expires_in_seconds", 600),
                            cooldownSeconds = obj.optInt("cooldown_seconds", 60),
                            alreadyDispatched = false,
                        )
                    } catch (e: SupabaseApiException) {
                        if (!isMissingEdgeFunction(e)) throw e
                        edgeFunctionUnavailable = true
                        sendNativeSupabaseEmailOtp(
                            email = effectiveEmail,
                            forceResend = forceResend,
                        )
                    }
                }
            }
        }
    }

    suspend fun verifyEmailOtp(otp: String, pendingEmail: String? = null): Result<Unit> = runSecurityCall {
        val cleanOtp = SecurityInputValidator.normalizeOtpDigits(otp)
        val err = SecurityInputValidator.validateSixDigitCode(cleanOtp, "email verification code")
        if (err != null) throw IllegalArgumentException(err)

        val resolvedEmail = pendingEmail?.trim()?.takeIf { it.isNotBlank() }
            ?: sessionStore.currentSession()?.email?.trim()

        if (edgeFunctionUnavailable) {
            verifyNativeSupabaseEmailOtp(cleanOtp, resolvedEmail)
        } else {
            val payload = JSONObject().apply {
                put("action", "verify_email_otp")
                put("otp", cleanOtp)
                if (!resolvedEmail.isNullOrBlank()) {
                    put("email", resolvedEmail)
                }
            }
            try {
                if (sessionStore.currentSession() != null) {
                    invokeAuthenticatedAction(payload)
                } else {
                    invokeUnauthenticatedAction(payload)
                }
            } catch (e: SupabaseApiException) {
                if (!isMissingEdgeFunction(e)) throw e
                edgeFunctionUnavailable = true
                verifyNativeSupabaseEmailOtp(cleanOtp, resolvedEmail)
            }
        }
        otpCoordinator.clearForEmail(resolvedEmail)
        loginStatusLock.withLock { cachedLoginStatus = null }
    }

    suspend fun startTotpEnrollment(): Result<TotpEnrollmentChallenge> = runSecurityCall {
        if (edgeFunctionUnavailable) {
            return@runSecurityCall startNativeTotpEnrollment()
        }
        try {
            val raw = invokeAuthenticatedAction(
                JSONObject().put("action", "totp_enroll_start")
            )
            val obj = JSONObject(raw)
            TotpEnrollmentChallenge(
                otpauthUri = obj.getString("otpauth_uri"),
                manualSecret = obj.getString("manual_secret"),
                issuer = obj.optString("issuer", "MorBil"),
                account = obj.optString("account", ""),
            )
        } catch (e: SupabaseApiException) {
            if (!isMissingEdgeFunction(e)) throw e
            edgeFunctionUnavailable = true
            startNativeTotpEnrollment()
        }
    }

    suspend fun confirmTotpEnrollment(code: String): Result<TotpEnrollmentConfirmation> = runSecurityCall {
        val cleanCode = SecurityInputValidator.normalizeOtpDigits(code)
        val err = SecurityInputValidator.validateSixDigitCode(cleanCode, "authenticator code")
        if (err != null) throw IllegalArgumentException(err)

        if (edgeFunctionUnavailable) {
            return@runSecurityCall confirmNativeTotpEnrollment(cleanCode)
        }
        try {
            val deviceId = sessionStore.getOrCreateDeviceId()
            val payload = JSONObject().apply {
                put("action", "totp_enroll_confirm")
                put("code", cleanCode)
                put("device_id", deviceId)
                put("device_name", buildDeviceName())
                put("os_version", "Android ${Build.VERSION.RELEASE ?: ""}".trim())
                put("app_version", "1.0")
            }
            val raw = invokeAuthenticatedAction(payload)
            val obj = JSONObject(raw)
            val codesArr = obj.optJSONArray("recovery_codes") ?: JSONArray()
            val recoveryCodes = buildList(codesArr.length()) {
                for (i in 0 until codesArr.length()) {
                    val c = codesArr.optString(i)
                    if (c.isNotBlank()) add(c)
                }
            }
            val sessionId = obj.optString("session_id").takeIf { it.isNotBlank() }
            val sessionToken = obj.optString("session_token").takeIf { it.isNotBlank() }
            sessionStore.updateSecuritySessionBinding(
                securitySessionId = sessionId,
                securitySessionToken = sessionToken,
                twoFaVerifiedLocally = true,
            )
            TotpEnrollmentConfirmation(
                recoveryCodes = recoveryCodes,
                sessionId = sessionId,
                sessionToken = sessionToken,
            )
        } catch (e: SupabaseApiException) {
            if (!isMissingEdgeFunction(e)) throw e
            edgeFunctionUnavailable = true
            confirmNativeTotpEnrollment(cleanCode)
        }
    }

    suspend fun verifyTotpLogin(code: String): Result<Unit> = runSecurityCall {
        val cleanCode = SecurityInputValidator.normalizeOtpDigits(code)
        val err = SecurityInputValidator.validateSixDigitCode(cleanCode, "authenticator code")
        if (err != null) throw IllegalArgumentException(err)

        if (edgeFunctionUnavailable) {
            verifyNativeTotpLogin(cleanCode)
            return@runSecurityCall
        }
        try {
            val payload = JSONObject().apply {
                put("action", "verify_totp_login")
                put("code", cleanCode)
            }
            val raw = invokeAuthenticatedAction(payload)
            val obj = JSONObject(raw)
            sessionStore.updateSecuritySessionBinding(
                securitySessionId = obj.optString("session_id").takeIf { it.isNotBlank() },
                securitySessionToken = null,
                twoFaVerifiedLocally = true,
            )
        } catch (e: SupabaseApiException) {
            if (!isMissingEdgeFunction(e)) throw e
            edgeFunctionUnavailable = true
            verifyNativeTotpLogin(cleanCode)
        }
    }

    suspend fun verifyRecoveryCode(recoveryCode: String): Result<Int> = runSecurityCall {
        val err = SecurityInputValidator.validateRecoveryCode(recoveryCode)
        if (err != null) throw IllegalArgumentException(err)
        if (edgeFunctionUnavailable) {
            throw SupabaseApiException(
                400,
                "Recovery codes require the morbil-security Edge Function. Use your 6-digit authenticator code instead.",
            )
        }
        try {
            val payload = JSONObject().apply {
                put("action", "verify_recovery_code")
                put("recovery_code", recoveryCode.trim())
            }
            val raw = invokeAuthenticatedAction(payload)
            val obj = JSONObject(raw)
            sessionStore.updateSecuritySessionBinding(
                securitySessionId = obj.optString("session_id").takeIf { it.isNotBlank() },
                securitySessionToken = null,
                twoFaVerifiedLocally = true,
            )
            obj.optInt("recovery_codes_remaining", 0)
        } catch (e: SupabaseApiException) {
            if (!isMissingEdgeFunction(e)) throw e
            edgeFunctionUnavailable = true
            throw SupabaseApiException(
                400,
                "Recovery codes require the morbil-security Edge Function. Use your 6-digit authenticator code instead.",
            )
        }
    }

    suspend fun regenerateRecoveryCodes(currentTotpCode: String): Result<List<String>> = runSecurityCall {
        val cleanCode = SecurityInputValidator.normalizeOtpDigits(currentTotpCode)
        val err = SecurityInputValidator.validateSixDigitCode(cleanCode, "authenticator code")
        if (err != null) throw IllegalArgumentException(err)
        if (edgeFunctionUnavailable) {
            throw SupabaseApiException(
                400,
                "Recovery code generation requires deploying morbil-security in Supabase.",
            )
        }

        val payload = JSONObject().apply {
            put("action", "regenerate_recovery_codes")
            put("code", cleanCode)
        }
        val raw = invokeAuthenticatedAction(payload)
        val obj = JSONObject(raw)
        val arr = obj.optJSONArray("recovery_codes") ?: JSONArray()
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val c = arr.optString(i)
                if (c.isNotBlank()) add(c)
            }
        }
    }

    suspend fun fetchSecurityDetails(): Result<SecurityDetails> = runSecurityCall {
        if (edgeFunctionUnavailable) {
            return@runSecurityCall fetchNativeSecurityDetails()
        }
        try {
            val raw = invokeAuthenticatedAction(
                JSONObject().put("action", "list_security_details")
            )
            val obj = JSONObject(raw)
            val status = SecurityStatus(
                email = obj.optString("email"),
                emailVerified = obj.optBoolean("email_verified", false),
                totpEnrolled = obj.optBoolean("totp_enrolled", false),
                recoveryCodesRemaining = obj.optInt("recovery_codes_remaining", 0),
                sessionId = obj.optString("current_session_id").takeIf { it.isNotBlank() },
                sessionTwoFaVerified = true,
                sessionRevoked = false,
                suspiciousAlertActive = obj.optBoolean("suspicious_alert_active", false),
                suspiciousAlertMessage = obj.optString("suspicious_alert_message").takeIf { it.isNotBlank() && !obj.isNull("suspicious_alert_message") },
            )
            val sessArr = obj.optJSONArray("sessions") ?: JSONArray()
            val sessions = buildList(sessArr.length()) {
                for (i in 0 until sessArr.length()) {
                    val s = sessArr.getJSONObject(i)
                    add(
                        TrackedSession(
                            id = s.optString("id"),
                            deviceId = s.optString("device_id"),
                            deviceName = s.optString("device_name", "Android Device"),
                            platform = s.optString("platform", "Android"),
                            osVersion = s.optString("os_version"),
                            appVersion = s.optString("app_version"),
                            ipPrefix = s.optString("ip_prefix").takeIf { it.isNotBlank() && !s.isNull("ip_prefix") },
                            twoFaVerified = s.optBoolean("twofa_verified", false),
                            suspicious = s.optBoolean("suspicious", false),
                            createdAtIso = s.optString("created_at").takeIf { it.isNotBlank() && !s.isNull("created_at") },
                            lastActiveAtIso = s.optString("last_active_at").takeIf { it.isNotBlank() && !s.isNull("last_active_at") },
                            revokedAtIso = s.optString("revoked_at").takeIf { it.isNotBlank() && !s.isNull("revoked_at") },
                            isCurrent = s.optBoolean("is_current", false),
                        )
                    )
                }
            }
            val actArr = obj.optJSONArray("activities") ?: JSONArray()
            val activities = buildList(actArr.length()) {
                for (i in 0 until actArr.length()) {
                    val a = actArr.getJSONObject(i)
                    add(
                        LoginActivityEntry(
                            id = a.optString("id"),
                            eventType = a.optString("event_type"),
                            deviceName = a.optString("device_name"),
                            summary = a.optString("summary"),
                            suspicious = a.optBoolean("suspicious", false),
                            createdAtIso = a.optString("created_at").takeIf { it.isNotBlank() && !a.isNull("created_at") },
                        )
                    )
                }
            }
            SecurityDetails(status = status, sessions = sessions, activities = activities)
        } catch (e: SupabaseApiException) {
            if (!isMissingEdgeFunction(e)) throw e
            edgeFunctionUnavailable = true
            fetchNativeSecurityDetails()
        }
    }

    suspend fun revokeSession(targetSessionId: String): Result<Boolean> = runSecurityCall {
        if (edgeFunctionUnavailable) {
            authService.signOut()
            return@runSecurityCall true
        }
        try {
            val raw = invokeAuthenticatedAction(
                JSONObject().apply {
                    put("action", "revoke_session")
                    put("target_session_id", targetSessionId)
                }
            )
            val revokedCurrent = JSONObject(raw).optBoolean("revoked_current", false)
            if (revokedCurrent) {
                authService.signOut()
            }
            revokedCurrent
        } catch (e: SupabaseApiException) {
            if (!isMissingEdgeFunction(e)) throw e
            edgeFunctionUnavailable = true
            authService.signOut()
            true
        }
    }

    suspend fun revokeAllSessions(includeCurrent: Boolean): Result<Boolean> = runSecurityCall {
        if (edgeFunctionUnavailable) {
            if (includeCurrent) {
                authService.signOut()
            }
            return@runSecurityCall includeCurrent
        }
        try {
            val raw = invokeAuthenticatedAction(
                JSONObject().apply {
                    put("action", "revoke_all_sessions")
                    put("include_current", includeCurrent)
                }
            )
            val signedOutCurrent = JSONObject(raw).optBoolean("signed_out_current", includeCurrent)
            if (signedOutCurrent) {
                authService.signOut()
            }
            signedOutCurrent
        } catch (e: SupabaseApiException) {
            if (!isMissingEdgeFunction(e)) throw e
            edgeFunctionUnavailable = true
            if (includeCurrent) authService.signOut()
            includeCurrent
        }
    }

    suspend fun dismissSuspiciousAlert(): Result<Unit> = runSecurityCall {
        if (edgeFunctionUnavailable) return@runSecurityCall
        try {
            invokeAuthenticatedAction(JSONObject().put("action", "dismiss_suspicious_alert"))
        } catch (e: SupabaseApiException) {
            if (!isMissingEdgeFunction(e)) throw e
            edgeFunctionUnavailable = true
        }
        return@runSecurityCall
    }

    suspend fun requestPasswordRecovery(email: String): Result<PasswordRecoveryDispatchResult> = runSecurityCall {
        val cleanEmail = email.trim()
        AuthInputValidator.validateResetEmail(cleanEmail)?.let {
            throw SupabaseApiException(400, it)
        }

        if (edgeFunctionUnavailable) {
            authService.recoverPassword(cleanEmail).getOrThrow()
            return@runSecurityCall PasswordRecoveryDispatchResult.FallbackResetLinkSent(cleanEmail)
        }

        try {
            val raw = invokeUnauthenticatedAction(
                JSONObject().apply {
                    put("action", "request_password_recovery")
                    put("email", cleanEmail)
                }
            )
            val obj = JSONObject(raw)
            PasswordRecoveryDispatchResult.RecoveryOtpSent(
                email = cleanEmail,
                expiresInSeconds = obj.optInt("expires_in_seconds", 600),
                cooldownSeconds = obj.optInt("cooldown_seconds", 60),
            )
        } catch (e: SupabaseApiException) {
            if (!isMissingEdgeFunction(e)) throw e
            edgeFunctionUnavailable = true
            authService.recoverPassword(cleanEmail).getOrThrow()
            PasswordRecoveryDispatchResult.FallbackResetLinkSent(cleanEmail)
        }
    }

    suspend fun completePasswordRecovery(
        email: String,
        otp: String,
        newPassword: String,
    ): Result<Unit> = runSecurityCall {
        val cleanEmail = email.trim()
        AuthInputValidator.validateResetEmail(cleanEmail)?.let {
            throw SupabaseApiException(400, it)
        }
        val cleanOtp = SecurityInputValidator.normalizeOtpDigits(otp)
        SecurityInputValidator.validateSixDigitCode(cleanOtp, "recovery code")?.let {
            throw SupabaseApiException(400, it)
        }
        if (newPassword.length !in 8..128) {
            throw SupabaseApiException(400, "New password must be between 8 and 128 characters.")
        }

        try {
            invokeUnauthenticatedAction(
                JSONObject().apply {
                    put("action", "complete_password_recovery")
                    put("email", cleanEmail)
                    put("otp", cleanOtp)
                    put("new_password", newPassword)
                }
            )
            return@runSecurityCall
        } catch (e: SupabaseApiException) {
            if (isMissingEdgeFunction(e)) {
                edgeFunctionUnavailable = true
                throw SupabaseApiException(
                    statusCode = 404,
                    message = "6-digit password recovery requires deploying the morbil-security Edge Function. Use the email reset link sent earlier in development mode.",
                )
            }
            throw e
        }
    }

    private fun isMissingEdgeFunction(e: SupabaseApiException): Boolean {
        val lower = e.message.lowercase()
        return e.statusCode == 404 ||
            "requested function was not found" in lower ||
            "not_found" in lower
    }

    private suspend fun sendNativeSupabaseEmailOtp(
        email: String?,
        forceResend: Boolean,
    ): OtpDispatchInfo = withContext(Dispatchers.IO) {
        val cleanEmail = email?.trim().orEmpty()
        if (cleanEmail.isBlank()) {
            throw SupabaseApiException(400, "Valid email address is required.")
        }

        if (!forceResend) {
            val key = cleanEmail.lowercase()
            val sentAt = synchronized(nativeSignupEmailsSentMs) { nativeSignupEmailsSentMs[key] }
            if (sentAt != null) {
                val elapsedSec = ((nowMs() - sentAt).coerceAtLeast(0L) / 1000L).toInt()
                if (elapsedSec in 0..55) {
                    return@withContext OtpDispatchInfo(
                        expiresInSeconds = 3600 - elapsedSec,
                        cooldownSeconds = (60 - elapsedSec).coerceAtLeast(1),
                        alreadyDispatched = true,
                    )
                }
            }
        }

        val resendUrl = config.requireBaseHttpUrl().newBuilder()
            .addPathSegments("auth/v1/resend")
            .build()
        val resendPayload = JSONObject().apply {
            put("type", "signup")
            put("email", cleanEmail)
        }.toString()
        val resendResp = executeCall(resendUrl, resendPayload, bearerToken = null, securitySessionToken = null)
        if (resendResp.isSuccessful) {
            return@withContext OtpDispatchInfo(expiresInSeconds = 3600, cooldownSeconds = 60, alreadyDispatched = false)
        }

        val resendErr = parseNativeAuthError(resendResp)
        if (resendResp.code == 429) {
            throw resendErr
        }

        val otpUrl = config.requireBaseHttpUrl().newBuilder()
            .addPathSegments("auth/v1/otp")
            .build()
        val otpPayload = JSONObject().apply {
            put("email", cleanEmail)
            put("create_user", false)
        }.toString()
        val otpResp = executeCall(otpUrl, otpPayload, bearerToken = null, securitySessionToken = null)
        if (otpResp.isSuccessful) {
            return@withContext OtpDispatchInfo(expiresInSeconds = 3600, cooldownSeconds = 60, alreadyDispatched = false)
        }

        val otpErr = parseNativeAuthError(otpResp)
        if (otpResp.code == 429) throw otpErr
        throw if (resendErr.message.isNotBlank()) resendErr else otpErr
    }

    private suspend fun verifyNativeSupabaseEmailOtp(
        cleanOtp: String,
        email: String?,
    ) = withContext(Dispatchers.IO) {
        val cleanEmail = email?.trim().orEmpty()
        if (cleanEmail.isBlank()) {
            throw SupabaseApiException(400, "Email address is missing for verification.")
        }
        val verifyUrl = config.requireBaseHttpUrl().newBuilder()
            .addPathSegments("auth/v1/verify")
            .build()

        val signupPayload = JSONObject().apply {
            put("type", "signup")
            put("email", cleanEmail)
            put("token", cleanOtp)
        }.toString()
        var resp = executeCall(verifyUrl, signupPayload, bearerToken = null, securitySessionToken = null)

        if (!resp.isSuccessful && resp.code in listOf(400, 401, 403, 422)) {
            val emailPayload = JSONObject().apply {
                put("type", "email")
                put("email", cleanEmail)
                put("token", cleanOtp)
            }.toString()
            val retryResp = executeCall(verifyUrl, emailPayload, bearerToken = null, securitySessionToken = null)
            if (retryResp.isSuccessful) {
                resp = retryResp
            }
        }

        if (!resp.isSuccessful) {
            throw parseNativeAuthError(resp)
        }

        val parsed = runCatching {
            val json = JSONObject(resp.body.ifBlank { "{}" })
            val accessToken = json.optString("access_token")
            val refreshToken = json.optString("refresh_token")
            val expiresIn = json.optLong("expires_in", 3600L)
            val userObj = json.optJSONObject("user")
            val userId = userObj?.optString("id").orEmpty()
            val userEmail = userObj?.optString("email").orEmpty().ifBlank { cleanEmail }
            if (accessToken.isNotBlank() && refreshToken.isNotBlank() && userId.isNotBlank()) {
                SupabaseSession(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    userId = userId,
                    email = userEmail,
                    expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + expiresIn,
                )
            } else {
                null
            }
        }.getOrNull()

        if (parsed != null) {
            sessionStore.saveSession(
                session = parsed,
                rememberMe = true,
                identifierHint = parsed.email,
            )
        }
    }

    private suspend fun fetchNativeUserJson(): Pair<JSONObject, String> = withContext(Dispatchers.IO) {
        val url = config.requireBaseHttpUrl().newBuilder()
            .addPathSegments("auth/v1/user")
            .build()
        var token = authService.getValidAccessToken(forceRefresh = false)
        var resp = executeGet(url, token)
        if (resp.code == 401) {
            token = authService.getValidAccessToken(forceRefresh = true)
            resp = executeGet(url, token)
        }
        if (!resp.isSuccessful) {
            throw parseNativeAuthError(resp)
        }
        JSONObject(resp.body.ifBlank { "{}" }) to token
    }

    private suspend fun fetchNativeSecurityStatus(): SecurityStatus {
        val (userObj, token) = fetchNativeUserJson()
        val email = userObj.optString("email")
        val emailConfirmed = userObj.optString("email_confirmed_at").isNotBlank() &&
            !userObj.isNull("email_confirmed_at") ||
            (userObj.optString("confirmed_at").isNotBlank() && !userObj.isNull("confirmed_at"))
        val verifiedFactors = extractTotpFactors(userObj, verifiedOnly = true)
        val totpEnrolled = verifiedFactors.isNotEmpty()
        val jwtAal = extractJwtAal(token)
        val sessionVerified = !totpEnrolled || jwtAal == "aal2"
        return SecurityStatus(
            email = email,
            emailVerified = emailConfirmed,
            totpEnrolled = totpEnrolled,
            recoveryCodesRemaining = 0,
            sessionId = verifiedFactors.firstOrNull(),
            sessionTwoFaVerified = sessionVerified,
            sessionRevoked = false,
        )
    }

    private suspend fun startNativeTotpEnrollment(): TotpEnrollmentChallenge = withContext(Dispatchers.IO) {
        val (userObj, token) = fetchNativeUserJson()
        val unverifiedFactors = extractTotpFactors(userObj, verifiedOnly = false)
            .filterNot { it in extractTotpFactors(userObj, verifiedOnly = true) }

        unverifiedFactors.forEach { oldId ->
            val delUrl = config.requireBaseHttpUrl().newBuilder()
                .addPathSegments("auth/v1/factors/$oldId")
                .build()
            executeDelete(delUrl, token)
        }

        val url = config.requireBaseHttpUrl().newBuilder()
            .addPathSegments("auth/v1/factors")
            .build()
        val body = JSONObject().apply {
            put("factor_type", "totp")
            put("friendly_name", "MorBil Authenticator")
        }.toString()
        val resp = executeCall(url, body, bearerToken = token, securitySessionToken = null)
        if (!resp.isSuccessful) {
            throw parseNativeAuthError(resp)
        }
        val obj = JSONObject(resp.body)
        val factorId = obj.getString("id")
        pendingNativeFactorId = factorId
        val totpObj = obj.getJSONObject("totp")
        TotpEnrollmentChallenge(
            otpauthUri = totpObj.getString("uri"),
            manualSecret = totpObj.getString("secret"),
            issuer = "MorBil",
            account = userObj.optString("email"),
        )
    }

    private suspend fun confirmNativeTotpEnrollment(cleanCode: String): TotpEnrollmentConfirmation {
        val (userObj, _) = fetchNativeUserJson()
        val verifiedIds = extractTotpFactors(userObj, verifiedOnly = true).toSet()
        val allIds = extractTotpFactors(userObj, verifiedOnly = false)
        val factorId = pendingNativeFactorId?.takeIf { it in allIds }
            ?: allIds.firstOrNull { it !in verifiedIds }
            ?: throw SupabaseApiException(400, "2FA setup has not started yet. Retry setup.")

        verifyNativeTotpFactor(factorId, cleanCode)
        pendingNativeFactorId = null
        return TotpEnrollmentConfirmation(
            recoveryCodes = emptyList(),
            sessionId = factorId,
            sessionToken = null,
        )
    }

    private suspend fun verifyNativeTotpLogin(cleanCode: String) {
        val (userObj, _) = fetchNativeUserJson()
        val factorId = extractTotpFactors(userObj, verifiedOnly = true).firstOrNull()
            ?: throw SupabaseApiException(400, "No verified authenticator factor found on this account.")
        verifyNativeTotpFactor(factorId, cleanCode)
    }

    private suspend fun verifyNativeTotpFactor(factorId: String, cleanCode: String) = withContext(Dispatchers.IO) {
        val token = authService.getValidAccessToken(forceRefresh = false)
        val challengeUrl = config.requireBaseHttpUrl().newBuilder()
            .addPathSegments("auth/v1/factors/$factorId/challenge")
            .build()
        val challengeResp = executeCall(challengeUrl, "{}", bearerToken = token, securitySessionToken = null)
        if (!challengeResp.isSuccessful) {
            throw parseNativeAuthError(challengeResp)
        }
        val challengeId = JSONObject(challengeResp.body).getString("id")

        val verifyUrl = config.requireBaseHttpUrl().newBuilder()
            .addPathSegments("auth/v1/factors/$factorId/verify")
            .build()
        val verifyBody = JSONObject().apply {
            put("challenge_id", challengeId)
            put("code", cleanCode)
        }.toString()
        val verifyResp = executeCall(verifyUrl, verifyBody, bearerToken = token, securitySessionToken = null)
        if (!verifyResp.isSuccessful) {
            throw parseNativeAuthError(verifyResp)
        }

        val json = JSONObject(verifyResp.body.ifBlank { "{}" })
        val newAccess = json.optString("access_token")
        val newRefresh = json.optString("refresh_token")
        val expiresIn = json.optLong("expires_in", 3600L)
        val existing = sessionStore.currentSession()
        val userObj = json.optJSONObject("user")
        val uid = userObj?.optString("id").orEmpty().ifBlank { existing?.userId.orEmpty() }
        val userEmail = userObj?.optString("email").orEmpty().ifBlank { existing?.email.orEmpty() }
        if (newAccess.isNotBlank() && newRefresh.isNotBlank() && uid.isNotBlank()) {
            sessionStore.saveSession(
                session = SupabaseSession(
                    accessToken = newAccess,
                    refreshToken = newRefresh,
                    userId = uid,
                    email = userEmail,
                    expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + expiresIn,
                ),
            )
        }
        sessionStore.updateSecuritySessionBinding(
            securitySessionId = factorId,
            securitySessionToken = null,
            twoFaVerifiedLocally = true,
        )
    }

    private suspend fun fetchNativeSecurityDetails(): SecurityDetails {
        val status = fetchNativeSecurityStatus()
        val currentSession = TrackedSession(
            id = status.sessionId ?: "current-device",
            deviceId = sessionStore.getOrCreateDeviceId(),
            deviceName = buildDeviceName(),
            platform = "Android",
            osVersion = "Android ${Build.VERSION.RELEASE ?: ""}".trim(),
            appVersion = "1.0",
            ipPrefix = null,
            twoFaVerified = status.sessionTwoFaVerified,
            suspicious = false,
            createdAtIso = null,
            lastActiveAtIso = null,
            revokedAtIso = null,
            isCurrent = true,
        )
        return SecurityDetails(
            status = status,
            sessions = listOf(currentSession),
            activities = emptyList(),
        )
    }

    private fun extractTotpFactors(userObj: JSONObject, verifiedOnly: Boolean): List<String> {
        val arr = userObj.optJSONArray("factors") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                if (f.optString("factor_type") == "totp" &&
                    (!verifiedOnly || f.optString("status") == "verified")
                ) {
                    val id = f.optString("id")
                    if (id.isNotBlank()) add(id)
                }
            }
        }
    }

    private fun extractJwtAal(jwt: String): String {
        return runCatching {
            val parts = jwt.split(".")
            if (parts.size < 2) return ""
            val decoded = String(
                Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),
                Charsets.UTF_8,
            )
            JSONObject(decoded).optString("aal")
        }.getOrDefault("")
    }

    private fun executeGet(url: HttpUrl, bearerToken: String): CallResult {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("apikey", config.anonKey)
            .header("Authorization", "Bearer $bearerToken")
            .build()
        return try {
            httpClient.newCall(request).execute().use { resp ->
                CallResult(resp.code, resp.body?.string().orEmpty(), resp.isSuccessful)
            }
        } catch (io: IOException) {
            throw IOException("Network unavailable. Check your internet connection and try again.", io)
        }
    }

    private fun executeDelete(url: HttpUrl, bearerToken: String): CallResult {
        val request = Request.Builder()
            .url(url)
            .delete()
            .header("apikey", config.anonKey)
            .header("Authorization", "Bearer $bearerToken")
            .build()
        return try {
            httpClient.newCall(request).execute().use { resp ->
                CallResult(resp.code, resp.body?.string().orEmpty(), resp.isSuccessful)
            }
        } catch (io: IOException) {
            throw IOException("Network unavailable. Check your internet connection and try again.", io)
        }
    }

    private fun parseNativeAuthError(result: CallResult): SupabaseApiException {
        var msg = ""
        try {
            val obj = JSONObject(result.body)
            msg = obj.optString("msg")
                .ifBlank { obj.optString("error_description") }
                .ifBlank { obj.optString("message") }
                .ifBlank { obj.optString("error") }
        } catch (_: Exception) {
                     
        }
        val retryAfter = Regex("after (\\d+) second", RegexOption.IGNORE_CASE)
            .find(msg)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
        val cleanMsg = when {
            result.code == 429 && retryAfter != null ->
                "Please wait ${retryAfter}s before requesting another verification email."
            msg.isNotBlank() -> msg
            else -> "Verification request failed (${result.code}). Please try again."
        }
        return SupabaseApiException(
            statusCode = result.code,
            message = cleanMsg,
            isAuthInvalid = result.code == 401,
            retryAfterSeconds = retryAfter,
        )
    }

    private fun functionUrl(): HttpUrl = config.requireBaseHttpUrl().newBuilder()
        .addPathSegments("functions/v1/morbil-security")
        .build()

    private suspend fun invokeAuthenticatedAction(payload: JSONObject): String = withContext(Dispatchers.IO) {
        val url = functionUrl()
        val token = authService.getValidAccessToken(forceRefresh = false)
        val secToken = sessionStore.currentSecuritySessionToken()
        val first = executeCall(url, payload.toString(), bearerToken = token, securitySessionToken = secToken)
        if (first.code == 401) {
            val refreshed = authService.getValidAccessToken(forceRefresh = true)
            val retry = executeCall(url, payload.toString(), bearerToken = refreshed, securitySessionToken = secToken)
            return@withContext unwrapResponse(retry)
        }
        unwrapResponse(first)
    }

    private suspend fun invokeUnauthenticatedAction(payload: JSONObject): String = withContext(Dispatchers.IO) {
        val url = functionUrl()
        val resp = executeCall(url, payload.toString(), bearerToken = null, securitySessionToken = null)
        unwrapResponse(resp)
    }

    private fun executeCall(
        url: HttpUrl,
        bodyJson: String,
        bearerToken: String?,
        securitySessionToken: String?,
    ): CallResult {
        val builder = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody(SupabaseAuthService.JSON_MEDIA_TYPE))
            .header("apikey", config.anonKey)
            .header("Content-Type", "application/json")
        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        if (!securitySessionToken.isNullOrBlank()) {
            builder.header("X-MorBil-Session", securitySessionToken)
        }
        return try {
            httpClient.newCall(builder.build()).execute().use { resp ->
                CallResult(resp.code, resp.body?.string().orEmpty(), resp.isSuccessful)
            }
        } catch (io: IOException) {
            throw IOException("Network unavailable. Check your internet connection and try again.", io)
        }
    }

    private fun unwrapResponse(result: CallResult): String {
        if (result.isSuccessful) return result.body
        var retryAfterSeconds: Int? = null
        val msg = try {
            val obj = JSONObject(result.body)
            if (obj.has("retry_after_seconds") && !obj.isNull("retry_after_seconds")) {
                retryAfterSeconds = obj.optInt("retry_after_seconds").takeIf { it > 0 }
            }
            obj.optString("error").ifBlank { obj.optString("message") }
        } catch (_: Exception) {
            ""
        }
        val cleanMsg = when {
            result.code == 404 && msg.isBlank() ->
                "Security Edge Function (morbil-security) is not deployed yet on Supabase."
            msg.isNotBlank() -> msg
            else -> "Security request failed (${result.code}). Please try again."
        }
        throw SupabaseApiException(
            statusCode = result.code,
            message = cleanMsg,
            isAuthInvalid = result.code == 401,
            retryAfterSeconds = retryAfterSeconds,
        )
    }

    private fun parseSecurityStatus(obj: JSONObject): SecurityStatus = SecurityStatus(
        email = obj.optString("email"),
        emailVerified = obj.optBoolean("email_verified", false),
        totpEnrolled = obj.optBoolean("totp_enrolled", false),
        recoveryCodesRemaining = obj.optInt("recovery_codes_remaining", 0),
        sessionId = obj.optString("session_id").takeIf { it.isNotBlank() && !obj.isNull("session_id") },
        sessionTwoFaVerified = obj.optBoolean("session_twofa_verified", false),
        sessionRevoked = obj.optBoolean("session_revoked", false),
        suspiciousAlertActive = obj.optBoolean("suspicious_alert_active", false),
        suspiciousAlertMessage = obj.optString("suspicious_alert_message").takeIf { it.isNotBlank() && !obj.isNull("suspicious_alert_message") },
        otpLockedUntilIso = obj.optString("otp_locked_until").takeIf { it.isNotBlank() && !obj.isNull("otp_locked_until") },
        twoFaLockedUntilIso = obj.optString("twofa_locked_until").takeIf { it.isNotBlank() && !obj.isNull("twofa_locked_until") },
    )

    private inline fun <T> runSecurityCall(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun buildDeviceName(): String {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val combined = if (model.startsWith(mfg, ignoreCase = true)) model else "$mfg $model"
        return combined.trim().ifBlank { "Android Device" }.take(120)
    }

    private data class CallResult(
        val code: Int,
        val body: String,
        val isSuccessful: Boolean,
    )
}
