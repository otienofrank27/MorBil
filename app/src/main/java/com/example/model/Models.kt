package com.example.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.ElectricCobalt
import com.example.ui.theme.PlumVibe
import com.example.ui.theme.TealPulse
import com.example.ui.theme.Vermilion
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class EventCategory(
    val displayName: String,
    val shortLabel: String,
    val accentColor: Color,
) {
    CONCERT("Concerts & Live", "Concerts", Vermilion),
    FESTIVAL("Festivals", "Festivals", PlumVibe),
    SOCIAL("Social Gatherings", "Social", ElectricCobalt),
    TALK("Talks & Culture", "Talks", TealPulse),
    MARKET("Markets & Swaps", "Swaps", AmberGlow);

    companion object {
        fun fromRaw(raw: String): EventCategory =
            enumValues<EventCategory>().firstOrNull { it.name == raw.uppercase() } ?: SOCIAL
    }
}

enum class RsvpStatus(val displayName: String) {
    GOING("Going"),
    SAVED("Interested");

    companion object {
        fun fromRaw(raw: String): RsvpStatus =
            enumValues<RsvpStatus>().firstOrNull { it.name == raw.uppercase() } ?: SAVED
    }
}

data class DiscoveryEvent(
    val id: String,
    val title: String,
    val category: EventCategory,
    val description: String,
    val venue: String,
    val neighborhood: String,
    val city: String,
    val dateLabel: String,
    val timeLabel: String,
    val priceLabel: String,
    val latitude: Double,
    val longitude: Double,
    val attendeeCount: Int,
    val hostName: String,
    val tags: List<String>,
    val highlightPrompt: String,
    val communityHosted: Boolean = false,
    val gatheringMemberUids: List<String> = emptyList(),
    val hostId: String = "",
    val status: String = "OPEN",
) {
    fun distanceKmFrom(userLat: Double, userLon: Double): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(latitude - userLat)
        val dLon = Math.toRadians(longitude - userLon)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(userLat)) * cos(Math.toRadians(latitude)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusKm * c
    }
}

data class UserProfile(
    val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val displayName: String = "",
    val username: String = "",
    val email: String = "",
    val homeCity: String = "Nairobi",
    val bio: String? = null,
    val favoriteCategories: List<String> = emptyList(),
    val createdAtIso: String? = null,
    val updatedAtIso: String? = null,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val bannerPreset: String = "FESTIVAL",
    val bannerLocation: String? = null,
    val eventRemindersEnabled: Boolean = true,
    val communityUpdatesEnabled: Boolean = true,
    val securityAlertsEnabled: Boolean = true,
    val nearbyGpsEnabled: Boolean = true,
)

data class EventRsvp(
    val id: String = "",
    val userId: String = "",
    val eventId: String = "",
    val eventTitle: String = "",
    val category: String = EventCategory.SOCIAL.name,
    val venue: String = "",
    val neighborhood: String = "",
    val dateLabel: String = "",
    val timeLabel: String = "",
    val status: String = RsvpStatus.GOING.name,
    val bringingNote: String? = null,
    val createdAtIso: String? = null,
    val updatedAtIso: String? = null,
)

data class Gathering(
    val id: String = "",
    val hostId: String = "",
    val hostName: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val category: String = EventCategory.SOCIAL.name,
    val description: String = "",
    val venue: String = "",
    val neighborhood: String = "",
    val city: String = "",
    val dateLabel: String = "",
    val timeLabel: String = "",
    val priceLabel: String = "Free",
    val latitude: Double = -1.2921,
    val longitude: Double = 36.8219,
    val capacity: Long = 30L,
    val tags: List<String> = emptyList(),
    val status: String = "OPEN",
    val createdAtIso: String? = null,
    val updatedAtIso: String? = null,
) {
    fun toDiscoveryEvent(): DiscoveryEvent = DiscoveryEvent(
        id = id,
        title = title,
        category = EventCategory.fromRaw(category),
        description = description,
        venue = venue,
        neighborhood = neighborhood,
        city = city,
        dateLabel = dateLabel,
        timeLabel = timeLabel,
        priceLabel = priceLabel,
        latitude = latitude,
        longitude = longitude,
        attendeeCount = memberUids.size.coerceAtLeast(1),
        hostName = hostName,
        tags = tags,
        highlightPrompt = "Hosted on MorBil • ${memberUids.size.coerceAtLeast(1)}/$capacity spots",
        communityHosted = true,
        gatheringMemberUids = memberUids,
        hostId = hostId,
        status = status,
    )
}

data class GatheringNote(
    val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val gatheringId: String = "",
    val memberUids: List<String> = emptyList(),
    val body: String = "",
    val createdAtIso: String? = null,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
