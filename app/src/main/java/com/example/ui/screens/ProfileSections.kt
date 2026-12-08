package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.auth.RememberedSessionState
import com.example.data.LocalEventsCatalog
import com.example.data.ProfilePreferences
import com.example.location.LocationTracker
import com.example.model.EventCategory
import com.example.ui.components.MorBilFilterPill
import com.example.ui.components.MorBilGlassCard
import com.example.ui.components.MorBilPrimaryButton
import com.example.ui.components.MorBilSecondaryButton
import com.example.ui.components.categoryIcon
import com.example.ui.components.morBilTextFieldColors
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlue
import com.example.ui.theme.MorBilBlueTint
import com.example.ui.theme.MorBilBorder
import com.example.ui.theme.MorBilBorderAccent
import com.example.ui.theme.MorBilCardBg
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilSurfaceElevated
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileEditContent(
    fullName: String,
    displayName: String,
    username: String,
    homeCity: String,
    bannerLocation: String,
    bio: String,
    selectedCategories: Set<EventCategory>,
    profilePreferences: ProfilePreferences,
    isSubmitting: Boolean,
    onFullNameChange: (String) -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onHomeCityChange: (String) -> Unit,
    onBannerLocationChange: (String) -> Unit,
    onSaveBannerLocationOnly: () -> Unit,
    onPickAvatarPhoto: () -> Unit,
    onRemoveAvatarPhoto: () -> Unit,
    onPickBannerPhoto: () -> Unit,
    onSelectBannerPreset: (String) -> Unit,
    onBioChange: (String) -> Unit,
    onToggleCategory: (EventCategory) -> Unit,
    onSaveAll: () -> Unit,
) {
    val fieldColors = morBilTextFieldColors()
    val hasCustomAvatar = profilePreferences.existingAvatarFile() != null
    val hasCustomBanner = profilePreferences.existingBannerFile() != null

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MorBilGlassCard {
            Text(
                text = "Photo, Banner & Location",
                style = MaterialTheme.typography.titleMedium,
                color = MorBilTextPrimary,
            )
            Text(
                text = "Customize your profile picture, banner scene or photo, and the location shown on your profile cover.",
                style = MaterialTheme.typography.bodySmall,
                color = MorBilTextSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MorBilSecondaryButton(
                    text = if (hasCustomAvatar) "Change Photo" else "Profile Photo",
                    leadingIcon = Icons.Rounded.AccountCircle,
                    onClick = onPickAvatarPhoto,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("profile_upload_avatar_button"),
                )
                if (hasCustomAvatar) {
                    MorBilSecondaryButton(
                        text = "Remove",
                        leadingIcon = Icons.Rounded.DeleteOutline,
                        onClick = onRemoveAvatarPhoto,
                        modifier = Modifier.testTag("profile_remove_avatar_button"),
                    )
                }
            }

            MorBilSecondaryButton(
                text = if (hasCustomBanner) "Change Banner Image" else "Upload Custom Banner",
                leadingIcon = Icons.Rounded.Image,
                onClick = onPickBannerPhoto,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_upload_banner_button"),
            )

            Text(
                text = "Banner scene",
                style = MaterialTheme.typography.labelLarge,
                color = MorBilTextPrimary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EventCategory.entries.forEach { cat ->
                    val selected = !hasCustomBanner && profilePreferences.bannerPreset.equals(cat.name, ignoreCase = true)
                    MorBilFilterPill(
                        label = cat.shortLabel,
                        selected = selected,
                        leadingIcon = categoryIcon(cat),
                        onClick = { onSelectBannerPreset(cat.name) },
                        modifier = Modifier.testTag("profile_banner_preset_${cat.name.lowercase()}"),
                    )
                }
            }

            Text(
                text = "Profile banner location",
                style = MaterialTheme.typography.labelLarge,
                color = MorBilTextPrimary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LocalEventsCatalog.cityHubs.forEach { hub ->
                    MorBilFilterPill(
                        label = hub.name,
                        selected = bannerLocation.equals(hub.name, ignoreCase = true),
                        accentDot = true,
                        onClick = { onBannerLocationChange(hub.name) },
                        modifier = Modifier.testTag("profile_banner_loc_chip_${hub.name.lowercase().replace(" ", "_")}"),
                    )
                }
            }

            OutlinedTextField(
                value = bannerLocation,
                onValueChange = onBannerLocationChange,
                label = { Text("Banner location badge") },
                placeholder = { Text("e.g., Westlands, Nairobi") },
                leadingIcon = { Icon(Icons.Rounded.LocationOn, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_banner_location_input"),
            )

            MorBilSecondaryButton(
                text = "Update Banner Location",
                leadingIcon = Icons.Rounded.LocationOn,
                onClick = onSaveBannerLocationOnly,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_save_banner_location_button"),
            )
        }

        MorBilGlassCard {
            Text(
                text = "Bio, Identity & IRL Interests",
                style = MaterialTheme.typography.titleMedium,
                color = MorBilTextPrimary,
            )

            OutlinedTextField(
                value = fullName,
                onValueChange = onFullNameChange,
                label = { Text("Full name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_fullname_input"),
            )

            OutlinedTextField(
                value = displayName,
                onValueChange = onDisplayNameChange,
                label = { Text("Display name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_name_input"),
            )

            OutlinedTextField(
                value = username,
                onValueChange = onUsernameChange,
                label = { Text("Username (@handle)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_username_input"),
            )

            OutlinedTextField(
                value = homeCity,
                onValueChange = onHomeCityChange,
                label = { Text("Home city") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_city_input"),
            )

            OutlinedTextField(
                value = bio,
                onValueChange = onBioChange,
                label = { Text("Bio") },
                placeholder = { Text("e.g., Afro-fusion nights, tech salons & Kilimani weekend swaps") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_bio_input"),
            )

            Text(
                text = "Favorite scenes & interests",
                style = MaterialTheme.typography.labelLarge,
                color = MorBilTextPrimary,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EventCategory.entries.forEach { cat ->
                    val isSelected = cat in selectedCategories
                    MorBilFilterPill(
                        label = cat.shortLabel,
                        selected = isSelected,
                        leadingIcon = categoryIcon(cat),
                        onClick = { onToggleCategory(cat) },
                        modifier = Modifier.testTag("profile_cat_${cat.name.lowercase()}"),
                    )
                }
            }

            MorBilPrimaryButton(
                text = "Save Profile",
                leadingIcon = Icons.Rounded.Save,
                isLoading = isSubmitting,
                onClick = onSaveAll,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_profile_button"),
            )
        }
    }
}

@Composable
internal fun ProfileSettingsContent(
    homeCity: String,
    profilePreferences: ProfilePreferences,
    rememberedSession: RememberedSessionState,
    usingGpsAnchor: Boolean,
    onUpdateNotifications: (eventReminders: Boolean?, communityUpdates: Boolean?, securityAlerts: Boolean?) -> Unit,
    onToggleNearbyGps: (Boolean) -> Unit,
    onRefreshLocation: () -> Unit,
    onToggleRememberEmail: (Boolean) -> Unit,
    onClearSavedEmail: () -> Unit,
    onOpenSecurityCenter: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    var notificationsAllowed by remember { mutableStateOf(hasNotificationPermission(context)) }
    var locationAllowed by remember { mutableStateOf(LocationTracker.hasLocationPermission(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = hasNotificationPermission(context)
                locationAllowed = LocationTracker.hasLocationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsAllowed = granted && hasNotificationPermission(context)
        if (notificationsAllowed) {
            onShowMessage("Notifications enabled")
        } else {
            val canAskAgain = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
            if (!canAskAgain) {
                openNotificationSettings(context)
            } else {
                onShowMessage("Notification permission not granted")
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        locationAllowed = granted
        if (granted) {
            onToggleNearbyGps(true)
            onRefreshLocation()
            onShowMessage("Location permission granted")
        } else {
            if (!LocationTracker.shouldShowRationale(activity)) {
                LocationTracker.openAppSettings(context)
            } else {
                onShowMessage("Location permission denied")
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Notifications Card
        MorBilGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (notificationsAllowed) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications,
                        contentDescription = null,
                        tint = MorBilSky,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Notifications",
                        style = MaterialTheme.typography.titleMedium,
                        color = MorBilTextPrimary,
                    )
                }
                StatusBadgePill(
                    text = if (notificationsAllowed) "Allowed" else "Off",
                    highlighted = notificationsAllowed,
                )
            }

            Text(
                text = "Control whether MorBil can notify you about upcoming events, host updates, and account security alerts.",
                style = MaterialTheme.typography.bodySmall,
                color = MorBilTextSecondary,
            )

            if (!notificationsAllowed) {
                MorBilPrimaryButton(
                    text = "Allow Notifications",
                    leadingIcon = Icons.Rounded.NotificationsActive,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openNotificationSettings(context)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_allow_notifications_button"),
                )
            } else {
                MorBilSecondaryButton(
                    text = "System Notification Settings",
                    leadingIcon = Icons.Rounded.Notifications,
                    onClick = { openNotificationSettings(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_manage_notifications_button"),
                )
            }

            SettingsSwitchRow(
                title = "Event & RSVP reminders",
                subtitle = "Reminders before events you mark Going or Interested",
                checked = profilePreferences.eventRemindersEnabled,
                onCheckedChange = { enabled -> onUpdateNotifications(enabled, null, null) },
                testTag = "settings_notif_events_switch",
            )

            SettingsSwitchRow(
                title = "Community & host updates",
                subtitle = "Announcements and notes from gatherings you join",
                checked = profilePreferences.communityUpdatesEnabled,
                onCheckedChange = { enabled -> onUpdateNotifications(null, enabled, null) },
                testTag = "settings_notif_community_switch",
            )

            SettingsSwitchRow(
                title = "Security & new device alerts",
                subtitle = "Sign-in notices and 2FA verification updates",
                checked = profilePreferences.securityAlertsEnabled,
                onCheckedChange = { enabled -> onUpdateNotifications(null, null, enabled) },
                testTag = "settings_notif_security_switch",
            )
        }

        // Location & Discovery Card
        MorBilGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = null,
                        tint = MorBilSky,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Location & Discovery",
                        style = MaterialTheme.typography.titleMedium,
                        color = MorBilTextPrimary,
                    )
                }
                StatusBadgePill(
                    text = if (locationAllowed && usingGpsAnchor) {
                        "GPS Active"
                    } else if (locationAllowed) {
                        "Allowed"
                    } else {
                        "Hub Only"
                    },
                    highlighted = locationAllowed,
                )
            }

            Text(
                text = "Use your device GPS for nearby distances or browse via your selected city hub (${homeCity.ifBlank { "Nairobi" }}).",
                style = MaterialTheme.typography.bodySmall,
                color = MorBilTextSecondary,
            )

            MorBilSecondaryButton(
                text = if (locationAllowed) "App Location Settings" else "Allow Location Access",
                leadingIcon = Icons.Rounded.LocationOn,
                onClick = {
                    if (locationAllowed) {
                        LocationTracker.openAppSettings(context)
                    } else {
                        locationPermissionLauncher.launch(LocationTracker.locationPermissions)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_location_permission_button"),
            )

            SettingsSwitchRow(
                title = "Nearby GPS event sorting",
                subtitle = "Rank Discover events from your live device coordinates",
                checked = profilePreferences.nearbyGpsEnabled,
                onCheckedChange = { enabled ->
                    onToggleNearbyGps(enabled)
                    if (enabled) {
                        if (locationAllowed) {
                            onRefreshLocation()
                        } else {
                            locationPermissionLauncher.launch(LocationTracker.locationPermissions)
                        }
                    }
                },
                testTag = "settings_nearby_gps_switch",
            )
        }

        // Login Auto-Fill & Session Card
        MorBilGlassCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MorBilSky,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Device Login Auto-Fill & Session",
                    style = MaterialTheme.typography.titleMedium,
                    color = MorBilTextPrimary,
                )
            }
            Text(
                text = "Your session stays signed in across restarts until you tap Log out. Enable email auto-fill to prefill your email on the login screen.",
                style = MaterialTheme.typography.bodySmall,
                color = MorBilTextSecondary,
            )
            SettingsSwitchRow(
                title = "Auto-fill login email",
                subtitle = if (rememberedSession.rememberedIdentifier.isNotBlank()) {
                    "Remembered on this device: ${rememberedSession.rememberedIdentifier}"
                } else {
                    "Automatically prefill your account email when logging in on this device"
                },
                checked = rememberedSession.rememberMeEnabled,
                onCheckedChange = onToggleRememberEmail,
                testTag = "profile_remember_me_switch",
            )
            if (rememberedSession.rememberedIdentifier.isNotBlank()) {
                MorBilSecondaryButton(
                    text = "Clear Saved Login Email",
                    onClick = onClearSavedEmail,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_clear_saved_login"),
                )
            }
        }

        // Security & 2FA Card
        MorBilGlassCard(borderColor = MorBilBorderAccent) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = MorBilSky,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Two-Factor Auth & Devices",
                    style = MaterialTheme.typography.titleMedium,
                    color = MorBilTextPrimary,
                )
            }
            Text(
                text = "Manage active devices, review login activity, regenerate single-use recovery codes, or sign out remotely from other sessions.",
                style = MaterialTheme.typography.bodySmall,
                color = MorBilTextSecondary,
            )
            MorBilSecondaryButton(
                text = "Open Security & Device Center",
                leadingIcon = Icons.Rounded.Devices,
                onClick = onOpenSecurityCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_security_center_button"),
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MorBilBgSecondary,
        border = BorderStroke(1.dp, MorBilBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MorBilTextPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MorBilTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MorBilTextPrimary,
                    checkedTrackColor = MorBilBlue,
                    uncheckedThumbColor = MorBilTextSecondary,
                    uncheckedTrackColor = MorBilCardBg,
                ),
                modifier = Modifier.testTag(testTag),
            )
        }
    }
}

@Composable
private fun StatusBadgePill(
    text: String,
    highlighted: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (highlighted) MorBilBlueTint else MorBilSurfaceElevated,
        border = BorderStroke(1.dp, if (highlighted) MorBilBorderAccent else MorBilBorder),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) MorBilSky else MorBilTextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

private fun hasNotificationPermission(context: Context): Boolean {
    val runtimeOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
    return runtimeOk && NotificationManagerCompat.from(context).areNotificationsEnabled()
}

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
    }.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

@Composable
internal fun rememberPhotoPicker(
    onImagePicked: (Uri) -> Unit,
) = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
) { uri ->
    if (uri != null) {
        onImagePicked(uri)
    }
}

internal fun requestImagePicker(
    launcher: androidx.activity.result.ActivityResultLauncher<PickVisualMediaRequest>,
) {
    launcher.launch(
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    )
}
