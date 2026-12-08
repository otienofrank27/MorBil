package com.example.data

import com.example.BuildConfig
import com.example.auth.RememberedCredentialStore
import com.example.auth.SupabaseSession
import com.example.model.EventCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class SupabaseConfig(
    val url: String = BuildConfig.SUPABASE_URL.trim().trimEnd('/'),
    val anonKey: String = BuildConfig.SUPABASE_ANON_KEY.trim(),
) {
    fun isConfigured(): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (parsed.scheme != "https") return false
        if (url.contains("your-project-id", ignoreCase = true)) return false
        if (anonKey.isBlank() || anonKey.contains("your-supabase-anon-key", ignoreCase = true)) return false
        return true
    }

    fun requireBaseHttpUrl(): HttpUrl {
        if (!isConfigured()) {
            throw IllegalStateException(
                "Supabase credentials are not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets."
            )
        }
        return url.toHttpUrlOrNull()
            ?: throw IllegalStateException("Invalid SUPABASE_URL configuration.")
    }
}

class SupabaseApiException(
    val statusCode: Int,
    override val message: String,
    val isAuthInvalid: Boolean = statusCode == 401 || statusCode == 403,
    val retryAfterSeconds: Int? = null,
) : Exception(message)

sealed interface SignUpResult {
    data class Authenticated(val session: SupabaseSession) : SignUpResult
    data class EmailConfirmationRequired(val email: String) : SignUpResult
}

sealed interface SessionRestoreResult {
    data class Authenticated(val session: SupabaseSession) : SessionRestoreResult
    data class Unauthenticated(val notice: String? = null) : SessionRestoreResult
}

class SupabaseAuthService(
    private val sessionStore: RememberedCredentialStore,
    private val config: SupabaseConfig = SupabaseConfig(),
    private val httpClient: OkHttpClient = sharedSupabaseHttpClient,
) {
    private val refreshMutex = Mutex()

    suspend fun restoreAndValidateSession(): SessionRestoreResult {
        val existing = sessionStore.currentSession()
            ?: return SessionRestoreResult.Unauthenticated()

        if (!config.isConfigured()) {
                                                                                             
            return SessionRestoreResult.Authenticated(existing)
        }

        return withContext(Dispatchers.IO) {
            if (existing.isExpiringSoon()) {
                val refreshed = refreshSession(existing.refreshToken)
                refreshed.fold(
                    onSuccess = { SessionRestoreResult.Authenticated(it) },
                    onFailure = { err ->
                        if (err is SupabaseApiException && (err.statusCode == 400 || err.isAuthInvalid)) {
                            sessionStore.clearSessionOnly()
                            SessionRestoreResult.Unauthenticated(
                                "Your previous session expired or was revoked. Please log in again."
                            )
                        } else {
                                                                                
                            SessionRestoreResult.Authenticated(existing)
                        }
                    },
                )
            } else {
                try {
                    val url = config.requireBaseHttpUrl().newBuilder()
                        .addPathSegments("auth/v1/user")
                        .build()
                    val request = Request.Builder()
                        .url(url)
                        .get()
                        .header("apikey", config.anonKey)
                        .header("Authorization", "Bearer ${existing.accessToken}")
                        .build()
                    httpClient.newCall(request).execute().use { response ->
                        when {
                            response.isSuccessful -> SessionRestoreResult.Authenticated(existing)
                            response.code == 401 || response.code == 403 -> {
                                val refreshed = refreshSession(existing.refreshToken)
                                refreshed.fold(
                                    onSuccess = { SessionRestoreResult.Authenticated(it) },
                                    onFailure = {
                                        sessionStore.clearSessionOnly()
                                        SessionRestoreResult.Unauthenticated(
                                            "Your previous session expired or was revoked. Please log in again."
                                        )
                                    },
                                )
                            }
                            else -> SessionRestoreResult.Authenticated(existing)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: IOException) {
                                                                     
                    SessionRestoreResult.Authenticated(existing)
                }
            }
        }
    }

    suspend fun getValidAccessToken(forceRefresh: Boolean = false): String {
        val current = sessionStore.currentSession()
            ?: throw SupabaseApiException(401, "You must be logged in to continue.", isAuthInvalid = true)
        if (!forceRefresh && !current.isExpiringSoon()) {
            return current.accessToken
        }
        return refreshMutex.withLock {
            val latest = sessionStore.currentSession() ?: current
            if (!forceRefresh && !latest.isExpiringSoon()) {
                return@withLock latest.accessToken
            }
            val refreshed = refreshSession(latest.refreshToken).getOrElse { err ->
                if (err is SupabaseApiException && (err.statusCode == 400 || err.isAuthInvalid)) {
                    sessionStore.clearSessionOnly()
                }
                throw err
            }
            refreshed.accessToken
        }
    }

    suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
        username: String,
        homeCity: String,
        bio: String?,
        interests: List<EventCategory>,
        rememberMe: Boolean,
    ): Result<SignUpResult> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = config.requireBaseHttpUrl()
            val url = baseUrl.newBuilder()
                .addPathSegments("auth/v1/signup")
                .build()

            val metadata = JSONObject().apply {
                put("full_name", fullName.trim().take(60))
                put("username", username.trim().removePrefix("@").lowercase().take(30))
                put("home_city", homeCity.trim().take(60))
                if (!bio.isNullOrBlank()) put("bio", bio.trim().take(200))
                put("favorite_categories", JSONArray(interests.map { it.name }))
            }
            val bodyJson = JSONObject().apply {
                put("email", email.trim())
                put("password", password)
                put("data", metadata)
            }.toString()

            val request = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("apikey", config.anonKey)
                .header("Content-Type", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        SupabaseApiException(response.code, parseAuthError(raw, response.code, isSignUp = true))
                    )
                }
                val json = JSONObject(raw.ifBlank { "{}" })
                val accessToken = json.optString("access_token")
                val refreshToken = json.optString("refresh_token")
                val userObj = json.optJSONObject("user") ?: json
                val userId = userObj.optString("id")
                val userEmail = userObj.optString("email").ifBlank { email.trim() }

                if (accessToken.isNotBlank() && refreshToken.isNotBlank() && userId.isNotBlank()) {
                    val expiresIn = json.optLong("expires_in", 3600L)
                    val expiresAt = (System.currentTimeMillis() / 1000L) + expiresIn
                    val session = SupabaseSession(
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        userId = userId,
                        email = userEmail,
                        expiresAtEpochSec = expiresAt,
                    )
                    sessionStore.saveSession(
                        session = session,
                        rememberMe = rememberMe,
                        identifierHint = userEmail,
                    )
                    Result.success(SignUpResult.Authenticated(session))
                } else {
                    sessionStore.setRememberMeEnabled(rememberMe)
                    if (rememberMe) {
                        sessionStore.saveRememberedIdentifier(userEmail)
                    }
                    Result.success(SignUpResult.EmailConfirmationRequired(userEmail))
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(mapNetworkOrApiException(e))
        }
    }

    suspend fun signInWithPassword(
        email: String,
        password: String,
        rememberMe: Boolean,
    ): Result<SupabaseSession> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = config.requireBaseHttpUrl()
            val url = baseUrl.newBuilder()
                .addPathSegments("auth/v1/token")
                .addQueryParameter("grant_type", "password")
                .build()

            val bodyJson = JSONObject().apply {
                put("email", email.trim())
                put("password", password)
            }.toString()

            val request = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("apikey", config.anonKey)
                .header("Content-Type", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        SupabaseApiException(response.code, parseAuthError(raw, response.code, isSignUp = false))
                    )
                }
                val session = parseSessionFromTokenResponse(raw, fallbackEmail = email.trim())
                sessionStore.saveSession(
                    session = session,
                    rememberMe = rememberMe,
                    identifierHint = session.email,
                )
                Result.success(session)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(mapNetworkOrApiException(e))
        }
    }

    suspend fun refreshSession(refreshToken: String): Result<SupabaseSession> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = config.requireBaseHttpUrl()
            val url = baseUrl.newBuilder()
                .addPathSegments("auth/v1/token")
                .addQueryParameter("grant_type", "refresh_token")
                .build()

            val bodyJson = JSONObject().apply {
                put("refresh_token", refreshToken)
            }.toString()

            val request = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("apikey", config.anonKey)
                .header("Content-Type", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        SupabaseApiException(response.code, parseAuthError(raw, response.code, isSignUp = false))
                    )
                }
                val session = parseSessionFromTokenResponse(raw, fallbackEmail = "")
                sessionStore.saveSession(session = session)
                Result.success(session)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(mapNetworkOrApiException(e))
        }
    }

    suspend fun recoverPassword(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = config.requireBaseHttpUrl()
            val url = baseUrl.newBuilder()
                .addPathSegments("auth/v1/recover")
                .build()

            val bodyJson = JSONObject().apply {
                put("email", email.trim())
            }.toString()

            val request = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("apikey", config.anonKey)
                .header("Content-Type", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        SupabaseApiException(response.code, parseAuthError(raw, response.code, isSignUp = false))
                    )
                }
                Result.success(Unit)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(mapNetworkOrApiException(e))
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable + Dispatchers.IO) {
            val current = sessionStore.currentSession()
            if (current != null && config.isConfigured()) {
                if (!current.securitySessionId.isNullOrBlank() && !current.securitySessionToken.isNullOrBlank()) {
                    try {
                        val secUrl = config.requireBaseHttpUrl().newBuilder()
                            .addPathSegments("functions/v1/morbil-security")
                            .build()
                        val secBody = JSONObject().apply {
                            put("action", "revoke_session")
                            put("target_session_id", current.securitySessionId)
                        }.toString()
                        val secReq = Request.Builder()
                            .url(secUrl)
                            .post(secBody.toRequestBody(JSON_MEDIA_TYPE))
                            .header("apikey", config.anonKey)
                            .header("Authorization", "Bearer ${current.accessToken}")
                            .header("X-MorBil-Session", current.securitySessionToken)
                            .header("Content-Type", "application/json")
                            .build()
                        httpClient.newCall(secReq).execute().close()
                    } catch (_: Exception) {
                                                                
                    }
                }
                try {
                    val url = config.requireBaseHttpUrl().newBuilder()
                        .addPathSegments("auth/v1/logout")
                        .build()
                    val request = Request.Builder()
                        .url(url)
                        .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                        .header("apikey", config.anonKey)
                        .header("Authorization", "Bearer ${current.accessToken}")
                        .build()
                    httpClient.newCall(request).execute().close()
                } catch (_: Exception) {
                                                                                     
                }
            }
            sessionStore.clearSessionOnly()
        }
    }

    private fun parseSessionFromTokenResponse(raw: String, fallbackEmail: String): SupabaseSession {
        val json = JSONObject(raw)
        val accessToken = json.optString("access_token")
        val refreshToken = json.optString("refresh_token")
        val expiresIn = json.optLong("expires_in", 3600L)
        val user = json.optJSONObject("user")
        val userId = user?.optString("id").orEmpty()
        val email = user?.optString("email").orEmpty().ifBlank { fallbackEmail }
        if (accessToken.isBlank() || refreshToken.isBlank() || userId.isBlank()) {
            throw SupabaseApiException(500, "Incomplete session returned by Supabase Auth.")
        }
        return SupabaseSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            userId = userId,
            email = email,
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + expiresIn,
        )
    }

    private fun parseAuthError(raw: String, statusCode: Int, isSignUp: Boolean): String {
        val parsedMsg = try {
            val obj = JSONObject(raw)
            obj.optString("msg")
                .ifBlank { obj.optString("error_description") }
                .ifBlank { obj.optString("message") }
        } catch (_: Exception) {
            ""
        }
        val lower = parsedMsg.lowercase()
        return when {
            "already registered" in lower || "already exists" in lower ->
                "An account with this email already exists. Try logging in instead."
            "invalid login credentials" in lower ->
                "Invalid email or password."
            "email not confirmed" in lower ->
                "Please confirm your email via the verification link we sent before logging in."
            "password should be at least" in lower ->
                "Password must be at least 8 characters long."
            isSignUp && statusCode == 422 && parsedMsg.isBlank() ->
                "Unable to create account with those details. Please check your inputs."
            parsedMsg.isNotBlank() -> parsedMsg
            statusCode == 429 -> "Too many attempts right now. Please wait a moment and try again."
            else -> "Authentication error ($statusCode). Please try again."
        }
    }

    private fun mapNetworkOrApiException(e: Exception): Exception = when (e) {
        is SupabaseApiException, is IllegalStateException -> e
        is IOException -> IOException("Network unavailable. Check your internet connection and try again.", e)
        else -> e
    }

    companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val sharedSupabaseHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
