package com.example.data

import com.example.auth.RememberedCredentialStore
import com.example.model.EventCategory
import com.example.model.EventRsvp
import com.example.model.Gathering
import com.example.model.GatheringNote
import com.example.model.RsvpStatus
import com.example.model.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

object AuthInputValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun validateLogIn(email: String, password: String): String? {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || !EMAIL_REGEX.matches(cleanEmail)) {
            return "Enter a valid email address."
        }
        if (password.isEmpty()) {
            return "Enter your password."
        }
        return null
    }

    fun validateResetEmail(email: String): String? {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || !EMAIL_REGEX.matches(cleanEmail)) {
            return "Enter the email address associated with your account."
        }
        return null
    }

    fun validatePasswordRecoveryCompletion(
        email: String,
        otp: String,
        newPassword: String,
        confirmNewPassword: String,
    ): String? {
        validateResetEmail(email)?.let { return it }
        if (!Regex("^\\d{6}$").matches(otp.trim())) {
            return "Enter the 6-digit password recovery code from your email."
        }
        if (newPassword.length < 8) {
            return "New password must be at least 8 characters long."
        }
        if (newPassword.length > 128) {
            return "New password must be 128 characters or fewer."
        }
        if (newPassword != confirmNewPassword) {
            return "Passwords do not match."
        }
        return null
    }

    fun validateSignUp(
        fullName: String,
        username: String,
        email: String,
        password: String,
        confirmPassword: String,
        homeCity: String,
        bio: String?,
        interests: List<EventCategory>,
    ): String? {
        val profileError = ProfileValidator.validateRegistration(
            fullName = fullName,
            username = username,
            email = email,
            homeCity = homeCity,
            bio = bio,
            interests = interests,
        )
        if (profileError != null) return profileError

        if (password.length < 8) {
            return "Password must be at least 8 characters long."
        }
        if (password.length > 128) {
            return "Password must be 128 characters or fewer."
        }
        if (password != confirmPassword) {
            return "Passwords do not match."
        }
        return null
    }
}

object ProfileValidator {
    private val USERNAME_REGEX = Regex("^[a-zA-Z0-9_.]{3,30}$")
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun suggestUsername(fullName: String, email: String?): String {
        val baseFromEmail = email?.substringBefore("@")?.lowercase()
            ?.replace(Regex("[^a-z0-9_.]"), "")
            .orEmpty()
        val baseFromName = fullName.lowercase()
            .replace(Regex("\\s+"), ".")
            .replace(Regex("[^a-z0-9_.]"), "")
        val candidate = (baseFromName.ifBlank { baseFromEmail }).ifBlank { "morbil.user" }
        return candidate.take(24).padEnd(3, '1')
    }

    fun validateRegistration(
        fullName: String,
        username: String,
        email: String,
        homeCity: String,
        bio: String?,
        interests: List<EventCategory>,
    ): String? {
        val cleanName = fullName.trim()
        if (cleanName.length < 2 || cleanName.length > 60) {
            return "Enter your full name (2 to 60 characters)."
        }
        val cleanUsername = username.trim().removePrefix("@")
        if (!USERNAME_REGEX.matches(cleanUsername)) {
            return "Username must be 3–30 characters using letters, numbers, dots, or underscores."
        }
        val cleanEmail = email.trim()
        if (cleanEmail.length < 3 || cleanEmail.length > 120 || !EMAIL_REGEX.matches(cleanEmail)) {
            return "Enter a valid email address."
        }
        val cleanCity = homeCity.trim()
        if (cleanCity.isEmpty() || cleanCity.length > 60) {
            return "Select or enter your city or hub (1 to 60 characters)."
        }
        if (bio != null && bio.trim().length > 200) {
            return "Bio must be 200 characters or fewer."
        }
        if (interests.isEmpty()) {
            return "Select at least one interest so MorBil can personalize your feed."
        }
        if (interests.size > 6) {
            return "Select up to 6 interests."
        }
        return null
    }

    fun validateProfileUpdate(
        fullName: String,
        displayName: String,
        username: String,
        homeCity: String,
        bio: String?,
        interests: List<EventCategory>,
    ): String? {
        val cleanFull = fullName.trim()
        if (cleanFull.length < 2 || cleanFull.length > 60) {
            return "Full name must be 2 to 60 characters."
        }
        val cleanDisplay = displayName.trim()
        if (cleanDisplay.isEmpty() || cleanDisplay.length > 60) {
            return "Display name must be 1 to 60 characters."
        }
        val cleanUsername = username.trim().removePrefix("@")
        if (!USERNAME_REGEX.matches(cleanUsername)) {
            return "Username must be 3–30 characters (letters, numbers, dots, underscores)."
        }
        val cleanCity = homeCity.trim()
        if (cleanCity.isEmpty() || cleanCity.length > 60) {
            return "Home city must be 1 to 60 characters."
        }
        if (bio != null && bio.trim().length > 200) {
            return "Bio must be 200 characters or fewer."
        }
        if (interests.size > 6) {
            return "Select up to 6 interests."
        }
        return null
    }
}

class MorBilRepository(
    private val sessionStore: RememberedCredentialStore,
    private val authService: SupabaseAuthService = SupabaseAuthService(sessionStore),
    private val config: SupabaseConfig = SupabaseConfig(),
    private val httpClient: OkHttpClient = SupabaseAuthService.sharedSupabaseHttpClient,
) {
    private val profileFlow = MutableStateFlow<UserProfile?>(null)
    private val rsvpsFlow = MutableStateFlow<List<EventRsvp>>(emptyList())
    private val gatheringsFlow = MutableStateFlow<List<Gathering>>(emptyList())
    private val notesFlow = MutableStateFlow<List<GatheringNote>>(emptyList())

    private suspend fun requireSessionUid(): String {
        val session = sessionStore.currentSession()
            ?: throw IllegalStateException("You must be logged in to access MorBil data.")
        if (session.userId.isBlank()) {
            throw IllegalStateException("Authenticated user ID is missing.")
        }
        return session.userId
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        if (userId.isBlank()) {
            emit(null)
            return@flow
        }
        val profile = fetchUserProfile(userId)
        profileFlow.value = profile
        emitAll(profileFlow)
    }

    suspend fun fetchUserProfile(userId: String): UserProfile? = withContext(Dispatchers.IO) {
        try {
            val url = restUrl("profiles") {
                addQueryParameter("id", "eq.$userId")
                addQueryParameter("select", "*")
                addQueryParameter("limit", "1")
            }
            val raw = executeRest(url = url, method = "GET")
            val arr = JSONArray(raw.ifBlank { "[]" })
            if (arr.length() == 0) null else parseUserProfile(arr.getJSONObject(0))
        } catch (e: SupabaseApiException) {
            if (!isMissingTableError(e)) throw e
            fetchProfileFromAuthMetadata(userId)
        }
    }

    suspend fun registerUserProfile(
        fullName: String,
        username: String,
        email: String,
        homeCity: String,
        bio: String?,
        interests: List<EventCategory>,
    ): Result<UserProfile> {
        return try {
            val uid = requireSessionUid()
            val sessionEmail = sessionStore.currentSession()?.email.orEmpty()
            val resolvedEmail = sessionEmail.ifBlank { email }.trim()
            val cleanFullName = fullName.trim().take(60)
            val cleanUsername = username.trim().removePrefix("@").lowercase().take(30)
            val cleanCity = homeCity.trim().take(60)
            val cleanBio = bio?.trim()?.take(200)?.takeIf { it.isNotEmpty() }
            val cleanInterests = interests.distinct().take(6)

            val validationError = ProfileValidator.validateRegistration(
                fullName = cleanFullName,
                username = cleanUsername,
                email = resolvedEmail,
                homeCity = cleanCity,
                bio = cleanBio,
                interests = cleanInterests,
            )
            if (validationError != null) {
                return Result.failure(IllegalArgumentException(validationError))
            }

            val payload = JSONObject().apply {
                put("id", uid)
                put("user_id", uid)
                put("full_name", cleanFullName)
                put("display_name", cleanFullName)
                put("username", cleanUsername)
                put("email", resolvedEmail)
                put("home_city", cleanCity)
                if (cleanBio != null) put("bio", cleanBio) else put("bio", JSONObject.NULL)
                put("favorite_categories", JSONArray(cleanInterests.map { it.name }))
            }.toString()

            val saved = try {
                val url = restUrl("profiles") {
                    addQueryParameter("on_conflict", "id")
                }
                val raw = executeRest(
                    url = url,
                    method = "POST",
                    bodyJson = payload,
                    prefer = "resolution=merge-duplicates,return=representation",
                )
                val arr = JSONArray(raw.ifBlank { "[]" })
                if (arr.length() > 0) {
                    parseUserProfile(arr.getJSONObject(0))
                } else {
                    fetchUserProfile(uid)
                }
            } catch (e: SupabaseApiException) {
                if (!isMissingTableError(e)) throw e
                saveProfileToAuthMetadata(
                    userId = uid,
                    fullName = cleanFullName,
                    displayName = cleanFullName,
                    username = cleanUsername,
                    email = resolvedEmail,
                    homeCity = cleanCity,
                    bio = cleanBio,
                    interests = cleanInterests,
                )
            } ?: return Result.failure(
                IllegalStateException("User profile was not confirmed in Supabase.")
            )

            profileFlow.value = saved
            Result.success(saved)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveUserProfile(
        userId: String,
        fullName: String,
        displayName: String,
        username: String,
        homeCity: String,
        bio: String?,
        favoriteCategories: List<EventCategory>,
    ): Result<Unit> {
        return try {
            val uid = requireSessionUid()
            check(uid == userId) { "Signed-in user changed; refusing cross-user profile write." }

            val cleanFull = fullName.trim().take(60)
            val cleanDisplay = displayName.trim().take(60)
            val cleanUsername = username.trim().removePrefix("@").lowercase().take(30)
            val cleanCity = homeCity.trim().take(60)
            val cleanBio = bio?.trim()?.take(200)
            val cleanCategories = favoriteCategories.distinct().take(6)

            val validationError = ProfileValidator.validateProfileUpdate(
                fullName = cleanFull,
                displayName = cleanDisplay,
                username = cleanUsername,
                homeCity = cleanCity,
                bio = cleanBio,
                interests = cleanCategories,
            )
            if (validationError != null) {
                return Result.failure(IllegalArgumentException(validationError))
            }

            val payload = JSONObject().apply {
                put("full_name", cleanFull)
                put("display_name", cleanDisplay)
                put("username", cleanUsername)
                put("home_city", cleanCity)
                if (cleanBio.isNullOrEmpty()) put("bio", JSONObject.NULL) else put("bio", cleanBio)
                put("favorite_categories", JSONArray(cleanCategories.map { it.name }))
                put("updated_at", nowIsoString())
            }.toString()

            profileFlow.value = try {
                val url = restUrl("profiles") {
                    addQueryParameter("id", "eq.$uid")
                }
                val raw = executeRest(
                    url = url,
                    method = "PATCH",
                    bodyJson = payload,
                    prefer = "return=representation",
                )
                val arr = JSONArray(raw.ifBlank { "[]" })
                if (arr.length() > 0) {
                    parseUserProfile(arr.getJSONObject(0))
                } else {
                    fetchUserProfile(uid)
                }
            } catch (e: SupabaseApiException) {
                if (!isMissingTableError(e)) throw e
                saveProfileToAuthMetadata(
                    userId = uid,
                    fullName = cleanFull,
                    displayName = cleanDisplay,
                    username = cleanUsername,
                    email = sessionStore.currentSession()?.email.orEmpty(),
                    homeCity = cleanCity,
                    bio = cleanBio?.takeIf { it.isNotEmpty() },
                    interests = cleanCategories,
                )
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncProfilePreferences(
        userId: String,
        bannerPreset: String? = null,
        bannerLocation: String? = null,
        eventRemindersEnabled: Boolean? = null,
        communityUpdatesEnabled: Boolean? = null,
        securityAlertsEnabled: Boolean? = null,
        nearbyGpsEnabled: Boolean? = null,
    ): Result<Unit> {
        return try {
            val uid = sessionStore.currentSession()?.userId ?: return Result.success(Unit)
            if (uid != userId) return Result.success(Unit)

            val payloadObj = JSONObject()
            if (bannerPreset != null) {
                payloadObj.put("banner_preset", bannerPreset.trim().take(32).ifEmpty { "FESTIVAL" })
            }
            if (bannerLocation != null) {
                val cleanedLoc = bannerLocation.trim().take(80)
                if (cleanedLoc.isEmpty()) payloadObj.put("banner_location", JSONObject.NULL)
                else payloadObj.put("banner_location", cleanedLoc)
            }
            if (eventRemindersEnabled != null) payloadObj.put("event_reminders_enabled", eventRemindersEnabled)
            if (communityUpdatesEnabled != null) payloadObj.put("community_updates_enabled", communityUpdatesEnabled)
            if (securityAlertsEnabled != null) payloadObj.put("security_alerts_enabled", securityAlertsEnabled)
            if (nearbyGpsEnabled != null) payloadObj.put("nearby_gps_enabled", nearbyGpsEnabled)
            if (payloadObj.length() == 0) return Result.success(Unit)
            payloadObj.put("updated_at", nowIsoString())

            try {
                val url = restUrl("profiles") {
                    addQueryParameter("id", "eq.$uid")
                }
                val raw = executeRest(
                    url = url,
                    method = "PATCH",
                    bodyJson = payloadObj.toString(),
                    prefer = "return=representation",
                )
                val arr = JSONArray(raw.ifBlank { "[]" })
                if (arr.length() > 0) {
                    profileFlow.value = parseUserProfile(arr.getJSONObject(0))
                }
            } catch (e: SupabaseApiException) {
                if (!isMissingSchemaOrColumnError(e)) throw e
                                                                                   
                val metaBody = JSONObject().put("data", payloadObj).toString()
                runCatching { executeAuthUserCall(method = "PUT", bodyJson = metaBody) }
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
                                                                                         
            Result.success(Unit)
        }
    }

    fun observeRsvps(userId: String): Flow<List<EventRsvp>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        rsvpsFlow.value = fetchRsvps(userId)
        emitAll(rsvpsFlow)
    }

    private suspend fun fetchRsvps(userId: String): List<EventRsvp> = withContext(Dispatchers.IO) {
        try {
            val url = restUrl("event_rsvps") {
                addQueryParameter("user_id", "eq.$userId")
                addQueryParameter("select", "*")
                addQueryParameter("order", "created_at.desc")
            }
            val raw = executeRest(url = url, method = "GET")
            val arr = JSONArray(raw.ifBlank { "[]" })
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    add(parseEventRsvp(arr.getJSONObject(i)))
                }
            }
        } catch (e: SupabaseApiException) {
            if (isMissingTableError(e)) emptyList() else throw e
        }
    }

    suspend fun upsertRsvp(
        userId: String,
        eventId: String,
        eventTitle: String,
        category: EventCategory,
        venue: String,
        neighborhood: String,
        dateLabel: String,
        timeLabel: String,
        status: RsvpStatus,
        bringingNote: String?,
    ): Result<Unit> {
        return try {
            val uid = requireSessionUid()
            check(uid == userId) { "Signed-in user changed; refusing cross-user RSVP write." }
            val safeEventId = eventId.trim().take(128)
            require(safeEventId.isNotBlank() && Regex("^[a-zA-Z0-9_\\-]+$").matches(safeEventId)) {
                "Invalid event identifier"
            }

            val cleanTitle = eventTitle.trim().take(120).ifEmpty { "IRL Event" }
            val cleanVenue = venue.trim().take(100).ifEmpty { "TBA" }
            val cleanNeighborhood = neighborhood.trim().take(80).ifEmpty { "Local" }
            val cleanDate = dateLabel.trim().take(50).ifEmpty { "Upcoming" }
            val cleanTime = timeLabel.trim().take(40).ifEmpty { "Evening" }
            val cleanNote = bringingNote?.trim()?.take(240)?.takeIf { it.isNotEmpty() }

            val payload = JSONObject().apply {
                put("user_id", uid)
                put("event_id", safeEventId)
                put("event_title", cleanTitle)
                put("category", category.name)
                put("venue", cleanVenue)
                put("neighborhood", cleanNeighborhood)
                put("date_label", cleanDate)
                put("time_label", cleanTime)
                put("status", status.name)
                if (cleanNote != null) put("bringing_note", cleanNote) else put("bringing_note", JSONObject.NULL)
                put("updated_at", nowIsoString())
            }.toString()

            val url = restUrl("event_rsvps") {
                addQueryParameter("on_conflict", "user_id,event_id")
            }
            executeRest(
                url = url,
                method = "POST",
                bodyJson = payload,
                prefer = "resolution=merge-duplicates,return=representation",
            )
            rsvpsFlow.value = fetchRsvps(uid)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteRsvp(userId: String, eventId: String): Result<Unit> {
        return try {
            val uid = requireSessionUid()
            check(uid == userId) { "Signed-in user changed; refusing cross-user RSVP delete." }
            val cleanKey = eventId.trim()
            require(cleanKey.isNotBlank()) { "Event ID cannot be blank" }

            val url = restUrl("event_rsvps") {
                addQueryParameter("user_id", "eq.$uid")
                if (UUID_REGEX.matches(cleanKey)) {
                    addQueryParameter("id", "eq.$cleanKey")
                } else {
                    addQueryParameter("event_id", "eq.$cleanKey")
                }
            }
            executeRest(url = url, method = "DELETE")
            rsvpsFlow.value = fetchRsvps(uid)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeGatherings(userId: String): Flow<List<Gathering>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        gatheringsFlow.value = fetchGatherings(userId)
        emitAll(gatheringsFlow)
    }

    private suspend fun fetchGatherings(userId: String): List<Gathering> = withContext(Dispatchers.IO) {
        try {
            val url = restUrl("gatherings") {
                addQueryParameter("member_uids", "cs.{$userId}")
                addQueryParameter("select", "*")
                addQueryParameter("order", "created_at.desc")
            }
            val raw = executeRest(url = url, method = "GET")
            val arr = JSONArray(raw.ifBlank { "[]" })
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    add(parseGathering(arr.getJSONObject(i)))
                }
            }
        } catch (e: SupabaseApiException) {
            if (isMissingTableError(e)) emptyList() else throw e
        }
    }

    suspend fun createGathering(
        hostId: String,
        hostName: String,
        title: String,
        category: EventCategory,
        description: String,
        venue: String,
        neighborhood: String,
        city: String,
        dateLabel: String,
        timeLabel: String,
        priceLabel: String,
        latitude: Double,
        longitude: Double,
        capacity: Long,
        tags: List<String>,
    ): Result<String> {
        return try {
            val uid = requireSessionUid()
            check(uid == hostId) { "Signed-in user changed; refusing spoofed hostId." }

            val cleanTitle = title.trim().take(120)
            require(cleanTitle.length >= 2) { "Title must be at least 2 characters" }
            val cleanDesc = description.trim().take(600)
            require(cleanDesc.isNotEmpty()) { "Description cannot be empty" }
            val cleanVenue = venue.trim().take(100)
            require(cleanVenue.isNotEmpty()) { "Venue cannot be empty" }

            val cleanTags = tags.map { it.trim().take(24) }.filter { it.isNotEmpty() }.take(5)
            val payload = JSONObject().apply {
                put("host_id", uid)
                put("host_name", hostName.trim().take(60).ifEmpty { "MorBil Host" })
                put("member_uids", JSONArray(listOf(uid)))
                put("title", cleanTitle)
                put("category", category.name)
                put("description", cleanDesc)
                put("venue", cleanVenue)
                put("neighborhood", neighborhood.trim().take(80).ifEmpty { "Central" })
                put("city", city.trim().take(60).ifEmpty { "Nairobi" })
                put("date_label", dateLabel.trim().take(50).ifEmpty { "This Weekend" })
                put("time_label", timeLabel.trim().take(40).ifEmpty { "7:00 PM" })
                put("price_label", priceLabel.trim().take(30).ifEmpty { "Free" })
                put("latitude", latitude.coerceIn(-90.0, 90.0))
                put("longitude", longitude.coerceIn(-180.0, 180.0))
                put("capacity", capacity.coerceIn(2L, 5000L))
                put("tags", JSONArray(cleanTags))
                put("status", "OPEN")
            }.toString()

            val url = restUrl("gatherings")
            val raw = executeRest(
                url = url,
                method = "POST",
                bodyJson = payload,
                prefer = "return=representation",
            )
            val arr = JSONArray(raw.ifBlank { "[]" })
            val createdId = if (arr.length() > 0) arr.getJSONObject(0).optString("id") else ""
            gatheringsFlow.value = fetchGatherings(uid)
            Result.success(createdId)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cancelGathering(gatheringId: String, hostId: String): Result<Unit> {
        return try {
            val uid = requireSessionUid()
            check(uid == hostId) { "Signed-in user changed; refusing unauthorized cancel." }
            require(gatheringId.isNotBlank()) { "Gathering ID cannot be blank" }

            val payload = JSONObject().apply {
                put("status", "CANCELLED")
                put("updated_at", nowIsoString())
            }.toString()
            val url = restUrl("gatherings") {
                addQueryParameter("id", "eq.$gatheringId")
                addQueryParameter("host_id", "eq.$uid")
            }
            executeRest(url = url, method = "PATCH", bodyJson = payload)
            gatheringsFlow.value = fetchGatherings(uid)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeGatheringNotes(gatheringId: String, userId: String): Flow<List<GatheringNote>> = flow {
        if (gatheringId.isBlank() || userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        notesFlow.value = fetchGatheringNotes(gatheringId, userId)
        emitAll(notesFlow)
    }

    private suspend fun fetchGatheringNotes(gatheringId: String, userId: String): List<GatheringNote> =
        withContext(Dispatchers.IO) {
            try {
                val url = restUrl("gathering_notes") {
                    addQueryParameter("gathering_id", "eq.$gatheringId")
                    addQueryParameter("member_uids", "cs.{$userId}")
                    addQueryParameter("select", "*")
                    addQueryParameter("order", "created_at.asc")
                }
                val raw = executeRest(url = url, method = "GET")
                val arr = JSONArray(raw.ifBlank { "[]" })
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        add(parseGatheringNote(arr.getJSONObject(i)))
                    }
                }
            } catch (e: SupabaseApiException) {
                if (isMissingTableError(e)) emptyList() else throw e
            }
        }

    suspend fun addGatheringNote(
        gatheringId: String,
        authorId: String,
        authorName: String,
        memberUids: List<String>,
        body: String,
    ): Result<Unit> {
        return try {
            val uid = requireSessionUid()
            check(uid == authorId) { "Signed-in user changed; refusing spoofed authorId." }
            require(gatheringId.isNotBlank()) { "Gathering ID cannot be blank" }
            val cleanBody = body.trim().take(280)
            require(cleanBody.isNotEmpty()) { "Note cannot be empty" }

            val safeMembers = (memberUids + uid).distinct().take(50)
            val payload = JSONObject().apply {
                put("author_id", uid)
                put("author_name", authorName.trim().take(60).ifEmpty { "Guest" })
                put("gathering_id", gatheringId)
                put("member_uids", JSONArray(safeMembers))
                put("body", cleanBody)
            }.toString()

            val url = restUrl("gathering_notes")
            executeRest(
                url = url,
                method = "POST",
                bodyJson = payload,
                prefer = "return=representation",
            )
            notesFlow.value = fetchGatheringNotes(gatheringId, uid)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun restUrl(
        table: String,
        configure: HttpUrl.Builder.() -> Unit = {},
    ): HttpUrl {
        val builder = config.requireBaseHttpUrl().newBuilder()
            .addPathSegment("rest")
            .addPathSegment("v1")
            .addPathSegment(table)
        builder.configure()
        return builder.build()
    }

    private suspend fun executeRest(
        url: HttpUrl,
        method: String,
        bodyJson: String? = null,
        prefer: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val token = authService.getValidAccessToken(forceRefresh = false)
        val securitySessionToken = sessionStore.currentSecuritySessionToken()
        val firstAttempt = performRestCall(url, method, token, securitySessionToken, bodyJson, prefer)
        if (firstAttempt.code == 401) {
            val refreshedToken = authService.getValidAccessToken(forceRefresh = true)
            val retryAttempt = performRestCall(url, method, refreshedToken, securitySessionToken, bodyJson, prefer)
            return@withContext unwrapRestAttempt(retryAttempt)
        }
        unwrapRestAttempt(firstAttempt)
    }

    private fun performRestCall(
        url: HttpUrl,
        method: String,
        accessToken: String,
        securitySessionToken: String?,
        bodyJson: String?,
        prefer: String?,
    ): RestResponse {
        val builder = Request.Builder()
            .url(url)
            .header("apikey", config.anonKey)
            .header("Authorization", "Bearer $accessToken")
        if (!securitySessionToken.isNullOrBlank()) {
            builder.header("X-MorBil-Session", securitySessionToken)
        }
        if (prefer != null) {
            builder.header("Prefer", prefer)
        }
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            "POST" -> {
                builder.header("Content-Type", "application/json")
                builder.post((bodyJson ?: "{}").toRequestBody(SupabaseAuthService.JSON_MEDIA_TYPE))
            }
            "PATCH" -> {
                builder.header("Content-Type", "application/json")
                builder.patch((bodyJson ?: "{}").toRequestBody(SupabaseAuthService.JSON_MEDIA_TYPE))
            }
            else -> throw IllegalArgumentException("Unsupported method $method")
        }
        return try {
            httpClient.newCall(builder.build()).execute().use { resp ->
                RestResponse(resp.code, resp.body?.string().orEmpty(), resp.isSuccessful)
            }
        } catch (io: IOException) {
            throw IOException("Network unavailable. Check your internet connection and try again.", io)
        }
    }

    private fun unwrapRestAttempt(resp: RestResponse): String {
        if (resp.isSuccessful) return resp.body
        val msg = parsePostgrestError(resp.body, resp.code)
        throw SupabaseApiException(resp.code, msg)
    }

    private fun isMissingTableError(e: SupabaseApiException): Boolean {
        val lower = e.message.lowercase()
        return e.statusCode == 404 ||
            "pgrst205" in lower ||
            "could not find the table" in lower ||
            "database tables are not set up yet" in lower
    }

    private fun isMissingSchemaOrColumnError(e: SupabaseApiException): Boolean {
        val lower = e.message.lowercase()
        return isMissingTableError(e) ||
            "pgrst204" in lower ||
            "could not find the" in lower
    }

    private suspend fun fetchProfileFromAuthMetadata(userId: String): UserProfile? {
        val raw = executeAuthUserCall(method = "GET")
        val obj = JSONObject(raw.ifBlank { "{}" })
        val fallbackEmail = sessionStore.currentSession()?.email.orEmpty()
        return parseProfileFromAuthUserJson(obj, fallbackUserId = userId, fallbackEmail = fallbackEmail)
    }

    private suspend fun saveProfileToAuthMetadata(
        userId: String,
        fullName: String,
        displayName: String,
        username: String,
        email: String,
        homeCity: String,
        bio: String?,
        interests: List<EventCategory>,
    ): UserProfile {
        val meta = JSONObject().apply {
            put("full_name", fullName)
            put("display_name", displayName)
            put("username", username)
            put("home_city", homeCity)
            if (bio.isNullOrBlank()) put("bio", JSONObject.NULL) else put("bio", bio)
            put("favorite_categories", JSONArray(interests.map { it.name }))
        }
        val body = JSONObject().put("data", meta).toString()
        val raw = executeAuthUserCall(method = "PUT", bodyJson = body)
        val parsed = parseProfileFromAuthUserJson(
            userObj = JSONObject(raw.ifBlank { "{}" }),
            fallbackUserId = userId,
            fallbackEmail = email,
        )
        return parsed ?: UserProfile(
            id = userId,
            userId = userId,
            fullName = fullName,
            displayName = displayName,
            username = username,
            email = email,
            homeCity = homeCity,
            bio = bio,
            favoriteCategories = interests.map { it.name },
        )
    }

    private fun parseProfileFromAuthUserJson(
        userObj: JSONObject,
        fallbackUserId: String,
        fallbackEmail: String,
    ): UserProfile? {
        val meta = userObj.optJSONObject("user_metadata") ?: JSONObject()
        val uid = userObj.optString("id").ifBlank { fallbackUserId }
        val email = userObj.optString("email").ifBlank { fallbackEmail }
        val fullName = meta.optString("full_name")
        val displayName = meta.optString("display_name").ifBlank { fullName }
        val username = meta.optString("username")
        if (fullName.isBlank() || username.isBlank() || email.isBlank()) {
            return null
        }
        return UserProfile(
            id = uid,
            userId = uid,
            fullName = fullName,
            displayName = displayName,
            username = username,
            email = email,
            homeCity = meta.optString("home_city").ifBlank { "Nairobi" },
            bio = meta.optString("bio").takeIf { it.isNotBlank() && !meta.isNull("bio") },
            favoriteCategories = parseStringArray(meta.optJSONArray("favorite_categories")),
            createdAtIso = userObj.optString("created_at").takeIf { it.isNotBlank() && !userObj.isNull("created_at") },
            updatedAtIso = userObj.optString("updated_at").takeIf { it.isNotBlank() && !userObj.isNull("updated_at") },
            avatarUrl = meta.optString("avatar_url").takeIf { it.isNotBlank() && !meta.isNull("avatar_url") },
            bannerUrl = meta.optString("banner_url").takeIf { it.isNotBlank() && !meta.isNull("banner_url") },
            bannerPreset = meta.optString("banner_preset").ifBlank { "FESTIVAL" },
            bannerLocation = meta.optString("banner_location").takeIf { it.isNotBlank() && !meta.isNull("banner_location") },
            eventRemindersEnabled = meta.optBoolean("event_reminders_enabled", true),
            communityUpdatesEnabled = meta.optBoolean("community_updates_enabled", true),
            securityAlertsEnabled = meta.optBoolean("security_alerts_enabled", true),
            nearbyGpsEnabled = meta.optBoolean("nearby_gps_enabled", true),
        )
    }

    private suspend fun executeAuthUserCall(
        method: String,
        bodyJson: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val url = config.requireBaseHttpUrl().newBuilder()
            .addPathSegments("auth/v1/user")
            .build()
        val token = authService.getValidAccessToken(forceRefresh = false)
        val first = performAuthUserCall(url, method, token, bodyJson)
        if (first.code == 401) {
            val refreshed = authService.getValidAccessToken(forceRefresh = true)
            val retry = performAuthUserCall(url, method, refreshed, bodyJson)
            return@withContext unwrapRestAttempt(retry)
        }
        unwrapRestAttempt(first)
    }

    private fun performAuthUserCall(
        url: HttpUrl,
        method: String,
        accessToken: String,
        bodyJson: String?,
    ): RestResponse {
        val builder = Request.Builder()
            .url(url)
            .header("apikey", config.anonKey)
            .header("Authorization", "Bearer $accessToken")
        when (method) {
            "GET" -> builder.get()
            "PUT" -> {
                builder.header("Content-Type", "application/json")
                builder.put((bodyJson ?: "{}").toRequestBody(SupabaseAuthService.JSON_MEDIA_TYPE))
            }
            else -> throw IllegalArgumentException("Unsupported auth user method $method")
        }
        return try {
            httpClient.newCall(builder.build()).execute().use { resp ->
                RestResponse(resp.code, resp.body?.string().orEmpty(), resp.isSuccessful)
            }
        } catch (io: IOException) {
            throw IOException("Network unavailable. Check your internet connection and try again.", io)
        }
    }

    private fun parsePostgrestError(raw: String, code: Int): String {
        val message = try {
            val obj = JSONObject(raw)
            obj.optString("message").ifBlank { obj.optString("hint") }.ifBlank { obj.optString("details") }
        } catch (_: Exception) {
            ""
        }
        val lower = message.lowercase()
        return when {
            code == 409 || "duplicate key" in lower || "profiles_username_key" in lower ->
                "That username is already taken. Try a different @username."
            code == 401 -> "Your session has expired. Please log in again."
            "pgrst205" in lower || "could not find the table" in lower || code == 404 ->
                "Database tables are not set up yet on Supabase. Run supabase/schema.sql in your Supabase SQL Editor."
            message.isNotBlank() -> message
            else -> "Supabase database error ($code)."
        }
    }

    private fun parseUserProfile(obj: JSONObject): UserProfile = UserProfile(
        id = obj.optString("id"),
        userId = obj.optString("user_id").ifBlank { obj.optString("id") },
        fullName = obj.optString("full_name"),
        displayName = obj.optString("display_name"),
        username = obj.optString("username"),
        email = obj.optString("email"),
        homeCity = obj.optString("home_city").ifBlank { "Nairobi" },
        bio = obj.optString("bio").takeIf { it.isNotBlank() && !obj.isNull("bio") },
        favoriteCategories = parseStringArray(obj.optJSONArray("favorite_categories")),
        createdAtIso = obj.optString("created_at").takeIf { it.isNotBlank() && !obj.isNull("created_at") },
        updatedAtIso = obj.optString("updated_at").takeIf { it.isNotBlank() && !obj.isNull("updated_at") },
        avatarUrl = obj.optString("avatar_url").takeIf { it.isNotBlank() && !obj.isNull("avatar_url") },
        bannerUrl = obj.optString("banner_url").takeIf { it.isNotBlank() && !obj.isNull("banner_url") },
        bannerPreset = obj.optString("banner_preset").ifBlank { "FESTIVAL" },
        bannerLocation = obj.optString("banner_location").takeIf { it.isNotBlank() && !obj.isNull("banner_location") },
        eventRemindersEnabled = obj.optBoolean("event_reminders_enabled", true),
        communityUpdatesEnabled = obj.optBoolean("community_updates_enabled", true),
        securityAlertsEnabled = obj.optBoolean("security_alerts_enabled", true),
        nearbyGpsEnabled = obj.optBoolean("nearby_gps_enabled", true),
    )

    private fun parseEventRsvp(obj: JSONObject): EventRsvp = EventRsvp(
        id = obj.optString("id"),
        userId = obj.optString("user_id"),
        eventId = obj.optString("event_id"),
        eventTitle = obj.optString("event_title"),
        category = obj.optString("category").ifBlank { EventCategory.SOCIAL.name },
        venue = obj.optString("venue"),
        neighborhood = obj.optString("neighborhood"),
        dateLabel = obj.optString("date_label"),
        timeLabel = obj.optString("time_label"),
        status = obj.optString("status").ifBlank { RsvpStatus.GOING.name },
        bringingNote = obj.optString("bringing_note").takeIf { it.isNotBlank() && !obj.isNull("bringing_note") },
        createdAtIso = obj.optString("created_at").takeIf { it.isNotBlank() && !obj.isNull("created_at") },
        updatedAtIso = obj.optString("updated_at").takeIf { it.isNotBlank() && !obj.isNull("updated_at") },
    )

    private fun parseGathering(obj: JSONObject): Gathering = Gathering(
        id = obj.optString("id"),
        hostId = obj.optString("host_id"),
        hostName = obj.optString("host_name"),
        memberUids = parseStringArray(obj.optJSONArray("member_uids")),
        title = obj.optString("title"),
        category = obj.optString("category").ifBlank { EventCategory.SOCIAL.name },
        description = obj.optString("description"),
        venue = obj.optString("venue"),
        neighborhood = obj.optString("neighborhood"),
        city = obj.optString("city"),
        dateLabel = obj.optString("date_label"),
        timeLabel = obj.optString("time_label"),
        priceLabel = obj.optString("price_label").ifBlank { "Free" },
        latitude = obj.optDouble("latitude", -1.2921),
        longitude = obj.optDouble("longitude", 36.8219),
        capacity = obj.optLong("capacity", 30L),
        tags = parseStringArray(obj.optJSONArray("tags")),
        status = obj.optString("status").ifBlank { "OPEN" },
        createdAtIso = obj.optString("created_at").takeIf { it.isNotBlank() && !obj.isNull("created_at") },
        updatedAtIso = obj.optString("updated_at").takeIf { it.isNotBlank() && !obj.isNull("updated_at") },
    )

    private fun parseGatheringNote(obj: JSONObject): GatheringNote = GatheringNote(
        id = obj.optString("id"),
        authorId = obj.optString("author_id"),
        authorName = obj.optString("author_name"),
        gatheringId = obj.optString("gathering_id"),
        memberUids = parseStringArray(obj.optJSONArray("member_uids")),
        body = obj.optString("body"),
        createdAtIso = obj.optString("created_at").takeIf { it.isNotBlank() && !obj.isNull("created_at") },
    )

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i)
                if (value.isNotBlank()) add(value)
            }
        }
    }

    private fun nowIsoString(): String {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        return fmt.format(java.util.Date())
    }

    private data class RestResponse(
        val code: Int,
        val body: String,
        val isSuccessful: Boolean,
    )

    private companion object {
        val UUID_REGEX = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    }
}
