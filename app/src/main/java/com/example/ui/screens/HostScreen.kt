package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.LocalEventsCatalog
import com.example.location.DeviceCoordinates
import com.example.model.EventCategory
import com.example.ui.components.MorBilFilterPill
import com.example.ui.components.MorBilGlassCard
import com.example.ui.components.MorBilPrimaryButton
import com.example.ui.components.categoryArtworkRes
import com.example.ui.components.categoryIcon
import com.example.ui.components.morBilTextFieldColors
import com.example.ui.theme.MorBilBgPrimary
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlue
import com.example.ui.theme.MorBilBlueTint
import com.example.ui.theme.MorBilBorder
import com.example.ui.theme.MorBilBorderAccent
import com.example.ui.theme.MorBilCardBg
import com.example.ui.theme.MorBilGlassBg
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary

@Composable
fun HostScreen(
    defaultCity: String,
    usingGpsAnchor: Boolean,
    deviceCoordinates: DeviceCoordinates?,
    isSubmitting: Boolean,
    onCreateGathering: (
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
        onSuccess: () -> Unit,
    ) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(EventCategory.CONCERT) }
    var description by remember { mutableStateOf("") }
    var venue by remember { mutableStateOf("") }
    var neighborhood by remember { mutableStateOf("") }
    var city by remember(defaultCity) { mutableStateOf(defaultCity) }
    var dateLabel by remember { mutableStateOf("This Sat") }
    var timeLabel by remember { mutableStateOf("7:00 PM") }
    var priceLabel by remember { mutableStateOf("Free") }
    var capacityText by remember { mutableStateOf("50") }
    var tagsRaw by remember { mutableStateOf("irl, local, hangout") }
    var validationTriggered by remember { mutableStateOf(false) }

    val datePresets = listOf("Tonight", "Tomorrow", "This Sat", "This Sun")
    val timePresets = listOf("2:00 PM", "5:30 PM", "7:00 PM", "8:30 PM")
    val pricePresets = listOf("Free", "KES 500", "KES 1,000", "KES 2,000")
    val fieldColors = morBilTextFieldColors()

    fun submitGathering() {
        validationTriggered = true
        val parsedCap = (capacityText.toLongOrNull() ?: 50L).coerceIn(2L, 5000L)
        onCreateGathering(
            title,
            category,
            description,
            venue,
            neighborhood,
            city,
            dateLabel,
            timeLabel,
            priceLabel,
            parsedCap,
            tagsRaw,
        ) {
            validationTriggered = false
            title = ""
            description = ""
            venue = ""
            neighborhood = ""
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MorBilBgPrimary),
    ) {
        val isWide = maxWidth >= 820.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .widthIn(max = if (isWide) 1040.dp else 680.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
                                      
            MorBilGlassCard(
                containerColor = MorBilCardBg,
                borderColor = MorBilBorder,
                contentPadding = PaddingValues(20.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MorBilBlueTint,
                    border = BorderStroke(1.dp, MorBilBorderAccent),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MorBilSky,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "HOST STUDIO · KE & AFRICA",
                            style = MaterialTheme.typography.labelSmall,
                            color = MorBilSky,
                        )
                    }
                }
                Text(
                    text = "Host an IRL Event",
                    style = MaterialTheme.typography.displaySmall,
                    color = MorBilTextPrimary,
                )
                Text(
                    text = "Publish your concert, market, salon, or local meetup live on MorBil with GPS & city hub discovery.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MorBilTextSecondary,
                )
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1.25f),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        HostFormSections(
                            title = title,
                            category = category,
                            description = description,
                            venue = venue,
                            neighborhood = neighborhood,
                            city = city,
                            defaultCity = defaultCity,
                            usingGpsAnchor = usingGpsAnchor,
                            deviceCoordinates = deviceCoordinates,
                            dateLabel = dateLabel,
                            timeLabel = timeLabel,
                            priceLabel = priceLabel,
                            capacityText = capacityText,
                            tagsRaw = tagsRaw,
                            validationTriggered = validationTriggered,
                            datePresets = datePresets,
                            timePresets = timePresets,
                            pricePresets = pricePresets,
                            fieldColors = fieldColors,
                            onCategoryChange = { category = it },
                            onTitleChange = { if (it.length <= 120) title = it },
                            onDescriptionChange = { if (it.length <= 600) description = it },
                            onVenueChange = { if (it.length <= 100) venue = it },
                            onNeighborhoodChange = { if (it.length <= 80) neighborhood = it },
                            onCityChange = { if (it.length <= 60) city = it },
                            onDateChange = { if (it.length <= 50) dateLabel = it },
                            onTimeChange = { if (it.length <= 40) timeLabel = it },
                            onPriceChange = { if (it.length <= 30) priceLabel = it },
                            onCapacityChange = { input -> capacityText = input.filter { it.isDigit() }.take(4) },
                            onTagsChange = { if (it.length <= 120) tagsRaw = it },
                        )
                    }
                    Column(
                        modifier = Modifier.weight(0.95f),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        LivePosterPreviewCard(
                            title = title,
                            category = category,
                            venue = venue,
                            city = city.ifBlank { defaultCity },
                            dateLabel = dateLabel,
                            timeLabel = timeLabel,
                            priceLabel = priceLabel,
                        )
                        MorBilPrimaryButton(
                            text = "Publish IRL Event",
                            leadingIcon = Icons.Rounded.AddCircleOutline,
                            isLoading = isSubmitting,
                            onClick = ::submitGathering,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("publish_gathering_button"),
                        )
                    }
                }
            } else {
                HostFormSections(
                    title = title,
                    category = category,
                    description = description,
                    venue = venue,
                    neighborhood = neighborhood,
                    city = city,
                    defaultCity = defaultCity,
                    usingGpsAnchor = usingGpsAnchor,
                    deviceCoordinates = deviceCoordinates,
                    dateLabel = dateLabel,
                    timeLabel = timeLabel,
                    priceLabel = priceLabel,
                    capacityText = capacityText,
                    tagsRaw = tagsRaw,
                    validationTriggered = validationTriggered,
                    datePresets = datePresets,
                    timePresets = timePresets,
                    pricePresets = pricePresets,
                    fieldColors = fieldColors,
                    onCategoryChange = { category = it },
                    onTitleChange = { if (it.length <= 120) title = it },
                    onDescriptionChange = { if (it.length <= 600) description = it },
                    onVenueChange = { if (it.length <= 100) venue = it },
                    onNeighborhoodChange = { if (it.length <= 80) neighborhood = it },
                    onCityChange = { if (it.length <= 60) city = it },
                    onDateChange = { if (it.length <= 50) dateLabel = it },
                    onTimeChange = { if (it.length <= 40) timeLabel = it },
                    onPriceChange = { if (it.length <= 30) priceLabel = it },
                    onCapacityChange = { input -> capacityText = input.filter { it.isDigit() }.take(4) },
                    onTagsChange = { if (it.length <= 120) tagsRaw = it },
                )

                LivePosterPreviewCard(
                    title = title,
                    category = category,
                    venue = venue,
                    city = city.ifBlank { defaultCity },
                    dateLabel = dateLabel,
                    timeLabel = timeLabel,
                    priceLabel = priceLabel,
                )

                MorBilPrimaryButton(
                    text = "Publish IRL Event",
                    leadingIcon = Icons.Rounded.AddCircleOutline,
                    isLoading = isSubmitting,
                    onClick = ::submitGathering,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("publish_gathering_button"),
                )
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun HostFormSections(
    title: String,
    category: EventCategory,
    description: String,
    venue: String,
    neighborhood: String,
    city: String,
    defaultCity: String,
    usingGpsAnchor: Boolean,
    deviceCoordinates: DeviceCoordinates?,
    dateLabel: String,
    timeLabel: String,
    priceLabel: String,
    capacityText: String,
    tagsRaw: String,
    validationTriggered: Boolean,
    datePresets: List<String>,
    timePresets: List<String>,
    pricePresets: List<String>,
    fieldColors: androidx.compose.material3.TextFieldColors,
    onCategoryChange: (EventCategory) -> Unit,
    onTitleChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onVenueChange: (String) -> Unit,
    onNeighborhoodChange: (String) -> Unit,
    onCityChange: (String) -> Unit,
    onDateChange: (String) -> Unit,
    onTimeChange: (String) -> Unit,
    onPriceChange: (String) -> Unit,
    onCapacityChange: (String) -> Unit,
    onTagsChange: (String) -> Unit,
) {
                              
    MorBilGlassCard {
        Text(
            text = "1. Pick a Vibe & Story",
            style = MaterialTheme.typography.titleMedium,
            color = MorBilTextPrimary,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EventCategory.entries.forEach { item ->
                MorBilFilterPill(
                    label = item.shortLabel,
                    selected = category == item,
                    leadingIcon = categoryIcon(item),
                    onClick = { onCategoryChange(item) },
                    modifier = Modifier.testTag("host_category_${item.name.lowercase()}"),
                )
            }
        }

        val titleError = validationTriggered && title.trim().length < 2
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text("Event title *") },
            placeholder = { Text("e.g., Westlands Afro-Fusion & Vinyl Swap") },
            isError = titleError,
            supportingText = if (titleError) {
                { Text("Enter at least 2 characters for the event title.") }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("host_title_input"),
        )

        val descError = validationTriggered && description.trim().isEmpty()
        OutlinedTextField(
            value = description,
            onValueChange = onDescriptionChange,
            label = { Text("What's happening? *") },
            placeholder = { Text("Live DJ sets, specialty coffee, or open courtyard mixer...") },
            isError = descError,
            supportingText = if (descError) {
                { Text("Add a short description so guests know what to expect.") }
            } else null,
            minLines = 3,
            maxLines = 5,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("host_description_input"),
        )
    }

                                
    MorBilGlassCard {
        Text(
            text = "2. Where You're Meeting",
            style = MaterialTheme.typography.titleMedium,
            color = MorBilTextPrimary,
        )

        val venueError = validationTriggered && venue.trim().isEmpty()
        OutlinedTextField(
            value = venue,
            onValueChange = onVenueChange,
            label = { Text("Venue or meeting spot *") },
            placeholder = { Text("e.g., Uhuru Gardens or Alchemist Courtyard") },
            isError = venueError,
            supportingText = if (venueError) {
                { Text("Enter a venue or landmark.") }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("host_venue_input"),
        )

        Text(
            text = "Quick City Hub",
            style = MaterialTheme.typography.labelMedium,
            color = MorBilTextSecondary,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LocalEventsCatalog.cityHubs.forEach { hub ->
                MorBilFilterPill(
                    label = "${hub.name} • ${hub.country}",
                    selected = city.equals(hub.name, ignoreCase = true),
                    accentDot = true,
                    onClick = { onCityChange(hub.name) },
                    modifier = Modifier.testTag("host_city_chip_${hub.name.lowercase().replace(" ", "_")}"),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = neighborhood,
                onValueChange = onNeighborhoodChange,
                label = { Text("Neighborhood") },
                placeholder = { Text("Westlands / Kilimani") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .weight(1f)
                    .testTag("host_neighborhood_input"),
            )
            OutlinedTextField(
                value = city,
                onValueChange = onCityChange,
                label = { Text("City") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .weight(1f)
                    .testTag("host_city_input"),
            )
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MorBilBgSecondary,
            border = BorderStroke(1.dp, MorBilBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (usingGpsAnchor && deviceCoordinates != null) {
                        Icons.Rounded.MyLocation
                    } else {
                        Icons.Rounded.LocationOn
                    },
                    contentDescription = null,
                    tint = MorBilSky,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (usingGpsAnchor && deviceCoordinates != null) {
                        "Pinning to your live GPS coordinates for accurate nearby discovery."
                    } else {
                        "Pinning around ${city.ifBlank { defaultCity }} hub coordinates."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MorBilTextSecondary,
                )
            }
        }
    }

                                            
    MorBilGlassCard {
        Text(
            text = "3. Schedule, Entry & Spots",
            style = MaterialTheme.typography.titleMedium,
            color = MorBilTextPrimary,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            datePresets.forEach { preset ->
                MorBilFilterPill(
                    label = preset,
                    selected = dateLabel == preset,
                    onClick = { onDateChange(preset) },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            timePresets.forEach { preset ->
                MorBilFilterPill(
                    label = preset,
                    selected = timeLabel == preset,
                    onClick = { onTimeChange(preset) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = dateLabel,
                onValueChange = onDateChange,
                label = { Text("Date") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .weight(1f)
                    .testTag("host_date_input"),
            )
            OutlinedTextField(
                value = timeLabel,
                onValueChange = onTimeChange,
                label = { Text("Time") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .weight(1f)
                    .testTag("host_time_input"),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            pricePresets.forEach { preset ->
                MorBilFilterPill(
                    label = preset,
                    selected = priceLabel == preset,
                    onClick = { onPriceChange(preset) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = priceLabel,
                onValueChange = onPriceChange,
                label = { Text("Entry") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .weight(1f)
                    .testTag("host_price_input"),
            )
            OutlinedTextField(
                value = capacityText,
                onValueChange = onCapacityChange,
                label = { Text("Capacity") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .weight(1f)
                    .testTag("host_capacity_input"),
            )
        }

        OutlinedTextField(
            value = tagsRaw,
            onValueChange = onTagsChange,
            label = { Text("Tags (comma separated)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("host_tags_input"),
        )
    }
}

@Composable
private fun LivePosterPreviewCard(
    title: String,
    category: EventCategory,
    venue: String,
    city: String,
    dateLabel: String,
    timeLabel: String,
    priceLabel: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Live Poster Preview",
            style = MaterialTheme.typography.titleMedium,
            color = MorBilTextPrimary,
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MorBilCardBg,
            border = BorderStroke(1.dp, MorBilBorderAccent),
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(),
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                ) {
                    Image(
                        painter = painterResource(id = categoryArtworkRes(category)),
                        contentDescription = category.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MorBilBgPrimary.copy(alpha = 0.42f),
                                        Color.Transparent,
                                        MorBilCardBg,
                                    )
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MorBilBlue,
                        ) {
                            Text(
                                text = "${category.shortLabel.uppercase()} · HOSTED IRL",
                                style = MaterialTheme.typography.labelSmall,
                                color = MorBilTextPrimary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MorBilGlassBg,
                            border = BorderStroke(1.dp, MorBilBorder),
                        ) {
                            Text(
                                text = priceLabel.ifBlank { "Free" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MorBilTextPrimary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Text(
                        text = title.ifBlank { "Your Event Title Goes Here" },
                        style = MaterialTheme.typography.titleLarge,
                        color = MorBilTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MorBilSky,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "${dateLabel.ifBlank { "This Sat" }} · ${timeLabel.ifBlank { "7:00 PM" }}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MorBilTextPrimary,
                        )
                    }
                    Text(
                        text = "${venue.ifBlank { "Venue" }} · $city",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MorBilTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
