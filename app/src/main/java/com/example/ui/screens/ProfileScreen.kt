package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.RememberedCredentialStore
import com.example.auth.RememberedSessionState
import com.example.data.LocalEventsCatalog
import com.example.data.ProfilePreferences
import com.example.data.ProfileSettingsStore
import com.example.model.DiscoveryEvent
import com.example.model.EventCategory
import com.example.model.EventRsvp
import com.example.model.Gathering
import com.example.model.RsvpStatus
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.components.MorBilEmptyStateCard
import com.example.ui.components.MorBilGlassCard
import com.example.ui.components.MorBilSecondaryButton
import com.example.ui.components.MorBilUserAvatar
import com.example.ui.components.categoryArtworkRes
import com.example.ui.theme.MorBilBgPrimary
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlue
import com.example.ui.theme.MorBilBlueTint
import com.example.ui.theme.MorBilBorder
import com.example.ui.theme.MorBilBorderAccent
import com.example.ui.theme.MorBilCardBg
import com.example.ui.theme.MorBilGlassBg
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilSurfaceElevated
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary
import kotlinx.coroutines.launch

private enum class ProfileSectionTab(val label: String) {
    PROFILE("Profile"),
    SETTINGS("Settings"),
    MY_EVENTS("My Events"),
    HOSTED("Hosted"),
}

@Composable
fun ProfileScreen(
    email: String?,
    fallbackName: String,
    profileState: UiState<UserProfile?>,
    rsvpsState: UiState<List<EventRsvp>>,
    gatheringsState: UiState<List<Gathering>>,
    currentUserId: String,
    isSubmitting: Boolean,
    profilePreferences: ProfilePreferences = ProfilePreferences(),
    settingsStore: ProfileSettingsStore? = null,
    usingGpsAnchor: Boolean = false,
    credentialStore: RememberedCredentialStore? = null,
    onOpenSecurityCenter: () -> Unit = {},
    onRefreshLocation: () -> Unit = {},
    onDisableGpsSorting: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onSaveProfile: (String, String, String, String, String, List<EventCategory>) -> Unit,
    onSyncProfilePreferences: (
        bannerPreset: String?,
        bannerLocation: String?,
        eventRemindersEnabled: Boolean?,
        communityUpdatesEnabled: Boolean?,
        securityAlertsEnabled: Boolean?,
        nearbyGpsEnabled: Boolean?,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onOpenEvent: (DiscoveryEvent) -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resolvedCredentialStore = remember(context, credentialStore) {
        credentialStore ?: RememberedCredentialStore(context.applicationContext)
    }
    val resolvedSettingsStore = remember(context, settingsStore) {
        settingsStore ?: ProfileSettingsStore(context.applicationContext)
    }
    val rememberedSession by resolvedCredentialStore.stateFlow.collectAsStateWithLifecycle(
        initialValue = RememberedSessionState()
    )

    val loadedProfile = (profileState as? UiState.Success)?.data
    var fullName by remember(loadedProfile?.fullName, fallbackName) {
        mutableStateOf(loadedProfile?.fullName?.ifBlank { fallbackName } ?: fallbackName.ifBlank { "MorBil Explorer" })
    }
    var displayName by remember(loadedProfile?.displayName, fallbackName) {
        mutableStateOf(loadedProfile?.displayName?.ifBlank { fallbackName } ?: fallbackName.ifBlank { "MorBil Explorer" })
    }
    var username by remember(loadedProfile?.username) {
        mutableStateOf(loadedProfile?.username.orEmpty())
    }
    var homeCity by remember(loadedProfile?.homeCity) {
        mutableStateOf(loadedProfile?.homeCity ?: "Nairobi")
    }
    var bannerLocation by remember(profilePreferences.bannerLocation, loadedProfile?.homeCity) {
        mutableStateOf(
            profilePreferences.bannerLocation.ifBlank {
                loadedProfile?.homeCity ?: "Nairobi"
            }
        )
    }
    var bio by remember(loadedProfile?.bio) {
        mutableStateOf(loadedProfile?.bio.orEmpty())
    }
    var selectedCategories by remember(loadedProfile?.favoriteCategories) {
        mutableStateOf(
            loadedProfile?.favoriteCategories
                ?.map { EventCategory.fromRaw(it) }
                ?.toSet()
                ?: setOf(EventCategory.CONCERT, EventCategory.SOCIAL)
        )
    }
    var activeTab by remember { mutableStateOf(ProfileSectionTab.PROFILE) }

    val avatarPickerLauncher = rememberPhotoPicker { uri ->
        scope.launch {
            resolvedSettingsStore.savePickedProfilePhoto(currentUserId, uri)
                .onSuccess { onShowMessage("Profile picture updated") }
                .onFailure { err -> onShowMessage(err.localizedMessage ?: "Couldn't update profile picture") }
        }
    }

    val bannerPickerLauncher = rememberPhotoPicker { uri ->
        scope.launch {
            resolvedSettingsStore.savePickedBannerPhoto(currentUserId, uri)
                .onSuccess { onShowMessage("Profile banner updated") }
                .onFailure { err -> onShowMessage(err.localizedMessage ?: "Couldn't update profile banner") }
        }
    }

    val rsvps = (rsvpsState as? UiState.Success)?.data.orEmpty()
    val goingCount = rsvps.count { RsvpStatus.fromRaw(it.status) == RsvpStatus.GOING }
    val savedCount = rsvps.count { RsvpStatus.fromRaw(it.status) == RsvpStatus.SAVED }
    val hostedGatherings = (gatheringsState as? UiState.Success)?.data
        .orEmpty()
        .filter { it.hostId == currentUserId && it.status != "CANCELLED" }

    val customBannerFile = profilePreferences.existingBannerFile()
    val bannerPresetCategory = EventCategory.fromRaw(profilePreferences.bannerPreset)
    val coverLocationLabel = bannerLocation.ifBlank { homeCity.ifBlank { "Nairobi" } }

    val joinedLabel = remember(loadedProfile?.createdAtIso) {
        val rawIso = loadedProfile?.createdAtIso?.take(19)
        if (!rawIso.isNullOrBlank()) {
            runCatching {
                val parser = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                parser.timeZone = java.util.TimeZone.getTimeZone("UTC")
                val date = parser.parse(rawIso)
                if (date != null) {
                    val fmt = java.text.SimpleDateFormat("MMM yyyy", java.util.Locale.US)
                    "Member since ${fmt.format(date)}"
                } else {
                    "Synced via Supabase"
                }
            }.getOrElse { "Synced via Supabase" }
        } else {
            "Synced via Supabase"
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MorBilBgPrimary),
    ) {
        val maxContentWidth = if (maxWidth >= 780.dp) 960.dp else 680.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .widthIn(max = maxContentWidth)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
                                                   
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MorBilCardBg,
                border = BorderStroke(1.dp, MorBilBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(168.dp),
                    ) {
                        if (customBannerFile != null) {
                            AsyncImage(
                                model = customBannerFile,
                                contentDescription = "Custom profile banner",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Image(
                                painter = painterResource(id = categoryArtworkRes(bannerPresetCategory)),
                                contentDescription = "Profile cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            MorBilBgPrimary.copy(alpha = 0.25f),
                                            MorBilCardBg.copy(alpha = 0.72f),
                                            MorBilCardBg,
                                        )
                                    )
                                )
                        )

                                                    
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MorBilGlassBg,
                            border = BorderStroke(1.dp, MorBilBorder),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { requestImagePicker(bannerPickerLauncher) }
                                .testTag("profile_cover_edit_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoCamera,
                                    contentDescription = "Edit banner image",
                                    tint = MorBilSky,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Edit Banner",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MorBilTextPrimary,
                                )
                            }
                        }

                                                         
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MorBilGlassBg,
                            border = BorderStroke(1.dp, MorBilBorder),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { activeTab = ProfileSectionTab.PROFILE }
                                .testTag("profile_cover_location_pill"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = "Banner location",
                                    tint = MorBilSky,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = coverLocationLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MorBilTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 160.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { requestImagePicker(avatarPickerLauncher) }
                                    .testTag("profile_avatar_pick_button"),
                            ) {
                                MorBilUserAvatar(
                                    name = displayName.ifBlank { "MorBil Explorer" },
                                    size = 68.dp,
                                    highlightBorder = true,
                                    avatarModel = profilePreferences.existingAvatarFile(),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(MorBilBlue)
                                        .border(1.5.dp, MorBilCardBg, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhotoCamera,
                                        contentDescription = "Change profile photo",
                                        tint = MorBilTextPrimary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = displayName.ifBlank { "MorBil Explorer" },
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MorBilTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subtitleText = buildString {
                                    if (username.isNotBlank()) append("@${username.trim()}")
                                    val resolvedEmail = loadedProfile?.email?.ifBlank { email.orEmpty() } ?: email.orEmpty()
                                    if (resolvedEmail.isNotBlank()) {
                                        if (isNotEmpty()) append(" · ")
                                        append(resolvedEmail)
                                    }
                                }
                                if (subtitleText.isNotBlank()) {
                                    Text(
                                        text = subtitleText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MorBilSky,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = joinedLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MorBilTextSecondary,
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (bio.isNotBlank()) {
                            Text(
                                text = bio,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MorBilTextPrimary,
                            )
                        } else {
                            Text(
                                text = "Add your bio, profile photo, and banner location below.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MorBilTextSecondary,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ProfileStatPill(
                                value = goingCount,
                                label = "Going",
                                modifier = Modifier.weight(1f),
                            )
                            ProfileStatPill(
                                value = savedCount,
                                label = "Interested",
                                modifier = Modifier.weight(1f),
                            )
                            ProfileStatPill(
                                value = hostedGatherings.size,
                                label = "Hosted IRL",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

                                                                         
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MorBilBgSecondary,
                border = BorderStroke(1.dp, MorBilBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ProfileSectionTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        val bg by animateColorAsState(
                            targetValue = if (selected) MorBilBlue else Color.Transparent,
                            animationSpec = tween(160),
                            label = "profileTabBg",
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = bg,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { activeTab = tab }
                                .testTag("profile_tab_${tab.name.lowercase()}"),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MorBilTextPrimary else MorBilTextSecondary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            when (activeTab) {
                ProfileSectionTab.PROFILE -> {
                    ProfileEditContent(
                        fullName = fullName,
                        displayName = displayName,
                        username = username,
                        homeCity = homeCity,
                        bannerLocation = bannerLocation,
                        bio = bio,
                        selectedCategories = selectedCategories,
                        profilePreferences = profilePreferences,
                        isSubmitting = isSubmitting,
                        onFullNameChange = { if (it.length <= 60) fullName = it },
                        onDisplayNameChange = { if (it.length <= 60) displayName = it },
                        onUsernameChange = { input ->
                            val filtered = input.filter { it.isLetterOrDigit() || it == '_' || it == '.' }
                            if (filtered.length <= 30) username = filtered.lowercase()
                        },
                        onHomeCityChange = { if (it.length <= 60) homeCity = it },
                        onBannerLocationChange = { if (it.length <= 80) bannerLocation = it },
                        onSaveBannerLocationOnly = {
                            scope.launch {
                                resolvedSettingsStore.saveBannerLocation(currentUserId, bannerLocation)
                                onSyncProfilePreferences(null, bannerLocation, null, null, null, null)
                                onShowMessage("Banner location updated")
                            }
                        },
                        onPickAvatarPhoto = { requestImagePicker(avatarPickerLauncher) },
                        onRemoveAvatarPhoto = {
                            scope.launch {
                                resolvedSettingsStore.clearProfilePhoto(currentUserId)
                                onShowMessage("Profile picture removed")
                            }
                        },
                        onPickBannerPhoto = { requestImagePicker(bannerPickerLauncher) },
                        onSelectBannerPreset = { presetKey ->
                            scope.launch {
                                resolvedSettingsStore.selectBannerPreset(currentUserId, presetKey)
                                onSyncProfilePreferences(presetKey, null, null, null, null, null)
                                onShowMessage("Banner theme updated")
                            }
                        },
                        onBioChange = { if (it.length <= 200) bio = it },
                        onToggleCategory = { cat ->
                            selectedCategories = if (cat in selectedCategories) {
                                selectedCategories - cat
                            } else {
                                selectedCategories + cat
                            }
                        },
                        onSaveAll = {
                            scope.launch {
                                resolvedSettingsStore.saveBannerLocation(currentUserId, bannerLocation)
                            }
                            onSaveProfile(
                                fullName,
                                displayName,
                                username,
                                homeCity,
                                bio,
                                selectedCategories.toList(),
                            )
                            onSyncProfilePreferences(
                                profilePreferences.bannerPreset,
                                bannerLocation,
                                null,
                                null,
                                null,
                                null,
                            )
                        },
                    )
                }

                ProfileSectionTab.SETTINGS -> {
                    ProfileSettingsContent(
                        homeCity = homeCity,
                        profilePreferences = profilePreferences,
                        rememberedSession = rememberedSession,
                        usingGpsAnchor = usingGpsAnchor,
                        onUpdateNotifications = { events, community, security ->
                            scope.launch {
                                resolvedSettingsStore.updateNotificationSettings(
                                    userId = currentUserId,
                                    eventReminders = events,
                                    communityUpdates = community,
                                    securityAlerts = security,
                                )
                                onSyncProfilePreferences(null, null, events, community, security, null)
                            }
                        },
                        onToggleNearbyGps = { enabled ->
                            scope.launch {
                                resolvedSettingsStore.updateNotificationSettings(
                                    userId = currentUserId,
                                    nearbyGps = enabled,
                                )
                                onSyncProfilePreferences(null, null, null, null, null, enabled)
                            }
                            if (!enabled) {
                                onDisableGpsSorting()
                            }
                        },
                        onRefreshLocation = onRefreshLocation,
                        onToggleRememberEmail = { next ->
                            scope.launch {
                                resolvedCredentialStore.setRememberMeEnabled(next)
                                if (next) {
                                    val hint = loadedProfile?.email?.ifBlank { email.orEmpty() }
                                        ?: email.orEmpty()
                                    if (hint.isNotBlank()) {
                                        resolvedCredentialStore.saveRememberedIdentifier(hint)
                                    }
                                }
                            }
                        },
                        onClearSavedEmail = {
                            scope.launch {
                                resolvedCredentialStore.clearSavedIdentifier()
                                onShowMessage("Cleared saved login email")
                            }
                        },
                        onOpenSecurityCenter = onOpenSecurityCenter,
                        onShowMessage = onShowMessage,
                    )
                }

                ProfileSectionTab.MY_EVENTS -> {
                    if (rsvps.isEmpty()) {
                        MorBilEmptyStateCard(
                            icon = Icons.Rounded.EventAvailable,
                            title = "No saved events yet",
                            description = "Events you mark as Going or Interested appear right on your profile.",
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            rsvps.forEach { rsvp ->
                                val eventMatch = LocalEventsCatalog.curatedEvents.firstOrNull { it.id == rsvp.eventId }
                                val statusIsGoing = RsvpStatus.fromRaw(rsvp.status) == RsvpStatus.GOING
                                MorBilGlassCard(
                                    onClick = eventMatch?.let { { onOpenEvent(it) } },
                                    contentPadding = PaddingValues(14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Text(
                                                text = rsvp.eventTitle,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MorBilTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${rsvp.dateLabel} · ${rsvp.venue}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MorBilTextSecondary,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (statusIsGoing) MorBilBlue else MorBilSurfaceElevated,
                                            border = BorderStroke(1.dp, if (statusIsGoing) MorBilSky else MorBilBorder),
                                        ) {
                                            Text(
                                                text = if (statusIsGoing) "Going" else "Saved",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MorBilTextPrimary,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ProfileSectionTab.HOSTED -> {
                    if (hostedGatherings.isEmpty()) {
                        MorBilEmptyStateCard(
                            icon = Icons.Rounded.Bookmark,
                            title = "You haven't hosted yet",
                            description = "Use the Host tab to publish your own concert, swap, talk, or hangout on MorBil.",
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            hostedGatherings.forEach { gathering ->
                                val event = gathering.toDiscoveryEvent()
                                MorBilGlassCard(
                                    onClick = { onOpenEvent(event) },
                                    contentPadding = PaddingValues(14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Text(
                                                text = gathering.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MorBilTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${gathering.dateLabel} · ${gathering.venue}, ${gathering.city}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MorBilTextSecondary,
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MorBilBlueTint,
                                            border = BorderStroke(1.dp, MorBilBorderAccent),
                                        ) {
                                            Text(
                                                text = "${gathering.memberUids.size}/${gathering.capacity}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MorBilSky,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            MorBilSecondaryButton(
                text = stringResource(R.string.sign_out),
                leadingIcon = Icons.AutoMirrored.Rounded.Logout,
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sign_out_button"),
            )

            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun ProfileStatPill(
    value: Int,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MorBilBgSecondary,
        border = BorderStroke(1.dp, MorBilBorder),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = MorBilSky,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MorBilTextSecondary,
            )
        }
    }
}
