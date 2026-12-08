package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CityHub
import com.example.data.LocalEventsCatalog
import com.example.data.MorBilRepository
import com.example.location.DeviceCoordinates
import com.example.model.DiscoveryEvent
import com.example.model.EventCategory
import com.example.model.EventRsvp
import com.example.model.Gathering
import com.example.model.GatheringNote
import com.example.model.RsvpStatus
import com.example.model.UiState
import com.example.model.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LocationUiState {
    data object Idle : LocationUiState
    data object Fetching : LocationUiState
    data class Active(val coordinates: DeviceCoordinates) : LocationUiState
    data class Denied(val permanentlyDenied: Boolean) : LocationUiState
    data object Unavailable : LocationUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class MorBilViewModel(
    private val repository: MorBilRepository,
    val currentUserId: String,
    val initialDisplayName: String,
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .toUiStateFlow("observeUserProfile")

    val rsvpsState: StateFlow<UiState<List<EventRsvp>>> =
        repository.observeRsvps(currentUserId)
            .toUiStateFlow("observeRsvps")

    val gatheringsState: StateFlow<UiState<List<Gathering>>> =
        repository.observeGatherings(currentUserId)
            .toUiStateFlow("observeGatherings")

    private val _selectedGatheringId = MutableStateFlow<String?>(null)
    val selectedGatheringNotesState: StateFlow<UiState<List<GatheringNote>>> =
        _selectedGatheringId.flatMapLatest { gatheringId ->
            if (gatheringId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeGatheringNotes(gatheringId, currentUserId)
                    .map<List<GatheringNote>, UiState<List<GatheringNote>>> { UiState.Success(it) }
                    .catch { error -> emit(unwrapDataError(error, "observeGatheringNotes")) }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Success(emptyList()),
        )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<EventCategory?>(null)
    val selectedCategory: StateFlow<EventCategory?> = _selectedCategory.asStateFlow()

    private val _selectedCityHub = MutableStateFlow(LocalEventsCatalog.cityHubs.first())
    val selectedCityHub: StateFlow<CityHub> = _selectedCityHub.asStateFlow()

    private val _deviceCoordinates = MutableStateFlow<DeviceCoordinates?>(null)
    val deviceCoordinates: StateFlow<DeviceCoordinates?> = _deviceCoordinates.asStateFlow()

    private val _usingGpsAnchor = MutableStateFlow(false)
    val usingGpsAnchor: StateFlow<Boolean> = _usingGpsAnchor.asStateFlow()

    private val _locationUiState = MutableStateFlow<LocationUiState>(LocationUiState.Idle)
    val locationUiState: StateFlow<LocationUiState> = _locationUiState.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: EventCategory?) {
        _selectedCategory.value = category
    }

    fun selectCityHub(hub: CityHub) {
        _selectedCityHub.value = hub
        _usingGpsAnchor.value = false
    }

    fun startFetchingLocation() {
        _locationUiState.value = LocationUiState.Fetching
    }

    fun applyDeviceCoordinates(coords: DeviceCoordinates) {
        _deviceCoordinates.value = coords
        _usingGpsAnchor.value = true
        _locationUiState.value = LocationUiState.Active(coords)
        _selectedCityHub.value = LocalEventsCatalog.nearestCityHub(coords.latitude, coords.longitude)
    }

    fun markLocationDenied(permanentlyDenied: Boolean) {
        _usingGpsAnchor.value = false
        _locationUiState.value = LocationUiState.Denied(permanentlyDenied)
    }

    fun markLocationUnavailable() {
        _usingGpsAnchor.value = false
        _locationUiState.value = LocationUiState.Unavailable
        _feedbackMessage.value = "Couldn't get a GPS fix right now. Showing events for ${selectedCityHub.value.name}."
    }

    fun disableGpsSorting() {
        _usingGpsAnchor.value = false
    }

    fun showMessage(message: String) {
        _feedbackMessage.value = message
    }

    fun selectGatheringForNotes(gatheringId: String?) {
        _selectedGatheringId.value = gatheringId
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun toggleRsvp(
        event: DiscoveryEvent,
        targetStatus: RsvpStatus,
        currentRsvp: EventRsvp?,
    ) {
        viewModelScope.launch {
            if (currentRsvp != null && RsvpStatus.fromRaw(currentRsvp.status) == targetStatus) {
                val result = repository.deleteRsvp(
                    userId = currentUserId,
                    eventId = currentRsvp.id.ifBlank { event.id },
                )
                _feedbackMessage.value = if (result.isSuccess) {
                    "Removed from your plans"
                } else {
                    result.exceptionOrNull()?.localizedMessage ?: "Couldn't update RSVP"
                }
            } else {
                val result = repository.upsertRsvp(
                    userId = currentUserId,
                    eventId = event.id,
                    eventTitle = event.title,
                    category = event.category,
                    venue = event.venue,
                    neighborhood = event.neighborhood,
                    dateLabel = event.dateLabel,
                    timeLabel = event.timeLabel,
                    status = targetStatus,
                    bringingNote = currentRsvp?.bringingNote,
                )
                _feedbackMessage.value = if (result.isSuccess) {
                    if (targetStatus == RsvpStatus.GOING) "You're going to ${event.title}!" else "Saved ${event.title}"
                } else {
                    result.exceptionOrNull()?.localizedMessage ?: "Couldn't save RSVP"
                }
            }
        }
    }

    fun saveBringingNote(
        event: DiscoveryEvent,
        currentStatus: RsvpStatus,
        note: String,
    ) {
        viewModelScope.launch {
            val result = repository.upsertRsvp(
                userId = currentUserId,
                eventId = event.id,
                eventTitle = event.title,
                category = event.category,
                venue = event.venue,
                neighborhood = event.neighborhood,
                dateLabel = event.dateLabel,
                timeLabel = event.timeLabel,
                status = currentStatus,
                bringingNote = note,
            )
            _feedbackMessage.value = if (result.isSuccess) {
                "Note saved to your plan"
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Couldn't save note"
            }
        }
    }

    fun removeRsvp(rsvpId: String) {
        viewModelScope.launch {
            val result = repository.deleteRsvp(userId = currentUserId, eventId = rsvpId)
            _feedbackMessage.value = if (result.isSuccess) {
                "Removed from My Plans"
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Couldn't remove plan"
            }
        }
    }

    fun createGathering(
        title: String,
        category: EventCategory,
        description: String,
        venue: String,
        neighborhood: String,
        city: String,
        dateLabel: String,
        timeLabel: String,
        priceLabel: String,
        capacity: Long,
        tagsRaw: String,
        onCreated: (String) -> Unit,
    ) {
        val trimmedTitle = title.trim()
        val trimmedDesc = description.trim()
        val trimmedVenue = venue.trim()
        if (trimmedTitle.length < 2) {
            _feedbackMessage.value = "Give your gathering a title (at least 2 characters)."
            return
        }
        if (trimmedDesc.isEmpty()) {
            _feedbackMessage.value = "Add a short description so people know what to expect."
            return
        }
        if (trimmedVenue.isEmpty()) {
            _feedbackMessage.value = "Enter a venue or meeting spot."
            return
        }

        val hub = LocalEventsCatalog.cityHubs.firstOrNull {
            it.name.equals(city.trim(), ignoreCase = true)
        } ?: _selectedCityHub.value
        val coords = _deviceCoordinates.value
        val lat = if (_usingGpsAnchor.value && coords != null) coords.latitude else hub.latitude
        val lon = if (_usingGpsAnchor.value && coords != null) coords.longitude else hub.longitude
        val tags = tagsRaw.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.take(5)

        val profileName = (profileState.value as? UiState.Success)?.data?.displayName
            ?.takeIf { it.isNotBlank() } ?: initialDisplayName.ifBlank { "MorBil Host" }

        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.createGathering(
                hostId = currentUserId,
                hostName = profileName,
                title = trimmedTitle,
                category = category,
                description = trimmedDesc,
                venue = trimmedVenue,
                neighborhood = neighborhood.ifBlank { "Central" },
                city = city.ifBlank { hub.name },
                dateLabel = dateLabel.ifBlank { "This Weekend" },
                timeLabel = timeLabel.ifBlank { "7:00 PM" },
                priceLabel = priceLabel.ifBlank { "Free" },
                latitude = lat,
                longitude = lon,
                capacity = capacity,
                tags = tags,
            )
            _isSubmitting.value = false
            if (result.isSuccess) {
                val createdId = result.getOrThrow()
                _feedbackMessage.value = "Published \"$trimmedTitle\"!"
                onCreated(createdId)
            } else {
                _feedbackMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Couldn't publish gathering"
            }
        }
    }

    fun cancelGathering(gatheringId: String) {
        viewModelScope.launch {
            val result = repository.cancelGathering(gatheringId = gatheringId, hostId = currentUserId)
            _feedbackMessage.value = if (result.isSuccess) {
                "Gathering cancelled"
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Couldn't cancel gathering"
            }
        }
    }

    fun postGatheringNote(
        gatheringId: String,
        memberUids: List<String>,
        body: String,
    ) {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return
        val authorName = (profileState.value as? UiState.Success)?.data?.displayName
            ?.takeIf { it.isNotBlank() } ?: initialDisplayName.ifBlank { "Guest" }
        viewModelScope.launch {
            val result = repository.addGatheringNote(
                gatheringId = gatheringId,
                authorId = currentUserId,
                authorName = authorName,
                memberUids = memberUids,
                body = trimmed,
            )
            if (result.isFailure) {
                _feedbackMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Couldn't post note"
            }
        }
    }

    fun saveProfile(
        fullName: String,
        displayName: String,
        username: String,
        homeCity: String,
        bio: String,
        favoriteCategories: List<EventCategory>,
    ) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.saveUserProfile(
                userId = currentUserId,
                fullName = fullName,
                displayName = displayName,
                username = username,
                homeCity = homeCity.ifBlank { "Nairobi" },
                bio = bio,
                favoriteCategories = favoriteCategories,
            )
            _isSubmitting.value = false
            _feedbackMessage.value = if (result.isSuccess) {
                "Profile synced to Supabase"
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Couldn't save profile"
            }
        }
    }

    fun syncProfilePreferences(
        bannerPreset: String? = null,
        bannerLocation: String? = null,
        eventRemindersEnabled: Boolean? = null,
        communityUpdatesEnabled: Boolean? = null,
        securityAlertsEnabled: Boolean? = null,
        nearbyGpsEnabled: Boolean? = null,
    ) {
        viewModelScope.launch {
            val result = repository.syncProfilePreferences(
                userId = currentUserId,
                bannerPreset = bannerPreset,
                bannerLocation = bannerLocation,
                eventRemindersEnabled = eventRemindersEnabled,
                communityUpdatesEnabled = communityUpdatesEnabled,
                securityAlertsEnabled = securityAlertsEnabled,
                nearbyGpsEnabled = nearbyGpsEnabled,
            )
            if (result.isFailure) {
                Log.w(
                    TAG,
                    "Background profile preference sync skipped: ${result.exceptionOrNull()?.message}",
                )
            }
        }
    }

    private fun <T> Flow<T>.toUiStateFlow(opName: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error -> emit(unwrapDataError(error, opName)) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    private fun unwrapDataError(error: Throwable, opName: String): UiState.Error {
        if (error is CancellationException) throw error
        Log.w(TAG, "Error in $opName", error)
        return UiState.Error(error.localizedMessage ?: "Unable to load MorBil data")
    }

    private companion object {
        const val TAG = "MorBilVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
