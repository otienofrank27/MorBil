package com.example.ui.screens

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CityHub
import com.example.data.LocalEventsCatalog
import com.example.location.DeviceCoordinates
import com.example.location.LocationFetchResult
import com.example.location.LocationTracker
import com.example.model.DiscoveryEvent
import com.example.model.EventCategory
import com.example.model.EventRsvp
import com.example.model.Gathering
import com.example.model.RsvpStatus
import com.example.model.UiState
import com.example.ui.LocationUiState
import com.example.ui.components.EventPosterCard
import com.example.ui.components.HostCollectiveCard
import com.example.ui.components.MorBilEmptyStateCard
import com.example.ui.components.MorBilFilterPill
import com.example.ui.components.MorBilGlassCard
import com.example.ui.components.MorBilSectionHeader
import com.example.ui.components.MorBilSkeletonCard
import com.example.ui.components.NearbyRadarMapCard
import com.example.ui.components.TrendingEventCompactCard
import com.example.ui.components.categoryIcon
import com.example.ui.components.morBilTextFieldColors
import com.example.ui.theme.MorBilBgPrimary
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
import kotlinx.coroutines.launch
import java.util.Locale

private enum class DateQuickFilter(val label: String, val token: String?) {
    ALL("Any Date", null),
    THU("Thu", "Thu"),
    FRI("Fri", "Fri"),
    SAT("Sat", "Sat"),
    SUN("Sun", "Sun"),
}

private enum class EntryQuickFilter(val label: String) {
    ALL("All Events"),
    FREE("Free Entry"),
    HOSTED("Hosted IRL"),
}

@Composable
fun DiscoverScreen(
    userDisplayName: String,
    searchQuery: String,
    selectedCategory: EventCategory?,
    selectedCityHub: CityHub,
    deviceCoordinates: DeviceCoordinates?,
    usingGpsAnchor: Boolean,
    locationUiState: LocationUiState,
    rsvpsState: UiState<List<EventRsvp>>,
    gatheringsState: UiState<List<Gathering>>,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (EventCategory?) -> Unit,
    onSelectCityHub: (CityHub) -> Unit,
    onStartFetchingLocation: () -> Unit,
    onGpsLocated: (DeviceCoordinates) -> Unit,
    onLocationDenied: (Boolean) -> Unit,
    onLocationUnavailable: () -> Unit,
    onOpenEvent: (DiscoveryEvent) -> Unit,
    onToggleRsvp: (DiscoveryEvent, RsvpStatus, EventRsvp?) -> Unit,
    onHostClick: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    var hasRequestedOnLaunch by remember { mutableStateOf(false) }

    var showRadarMap by remember { mutableStateOf(true) }
    var dateFilter by remember { mutableStateOf(DateQuickFilter.ALL) }
    var entryFilter by remember { mutableStateOf(EntryQuickFilter.ALL) }
    var selectedHostFilter by remember { mutableStateOf<String?>(null) }

    fun fetchCurrentLocation() {
        scope.launch {
            onStartFetchingLocation()
            when (val result = LocationTracker.fetchCurrentCoordinates(context)) {
                is LocationFetchResult.Success -> onGpsLocated(result.coordinates)
                LocationFetchResult.PermissionMissing -> onLocationDenied(false)
                LocationFetchResult.Unavailable -> onLocationUnavailable()
            }
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchCurrentLocation()
        } else {
            val permanentlyDenied = !LocationTracker.shouldShowRationale(activity)
            onLocationDenied(permanentlyDenied)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasRequestedOnLaunch) {
            hasRequestedOnLaunch = true
            if (LocationTracker.hasLocationPermission(context) && deviceCoordinates == null) {
                fetchCurrentLocation()
            }
        }
    }

    val anchorLat = if (usingGpsAnchor && deviceCoordinates != null) {
        deviceCoordinates.latitude
    } else {
        selectedCityHub.latitude
    }
    val anchorLon = if (usingGpsAnchor && deviceCoordinates != null) {
        deviceCoordinates.longitude
    } else {
        selectedCityHub.longitude
    }

    val rsvps = (rsvpsState as? UiState.Success)?.data.orEmpty()
    val rsvpByEventId = rsvps.associateBy { it.eventId }

    val hostedEvents = (gatheringsState as? UiState.Success)?.data
        .orEmpty()
        .filter { it.status != "CANCELLED" }
        .map { it.toDiscoveryEvent() }

    val allEvents = (hostedEvents + LocalEventsCatalog.curatedEvents)
    val cityEventsPool = allEvents
        .filter { event ->
            event.communityHosted || event.city.equals(selectedCityHub.name, ignoreCase = true)
        }
        .sortedBy { it.distanceKmFrom(anchorLat, anchorLon) }

    val collectives = remember(cityEventsPool) {
        cityEventsPool
            .groupBy { it.hostName }
            .entries
            .map { (host, list) -> Triple(host, list.first(), list.size) }
    }

    val filteredEvents = allEvents
        .filter { event ->
            val categoryMatch = selectedCategory == null || event.category == selectedCategory
            val queryMatch = searchQuery.isBlank() ||
                event.title.contains(searchQuery, ignoreCase = true) ||
                event.venue.contains(searchQuery, ignoreCase = true) ||
                event.neighborhood.contains(searchQuery, ignoreCase = true) ||
                event.city.contains(searchQuery, ignoreCase = true) ||
                event.hostName.contains(searchQuery, ignoreCase = true) ||
                event.tags.any { it.contains(searchQuery, ignoreCase = true) }
            val cityMatch = searchQuery.isNotBlank() ||
                selectedHostFilter != null ||
                event.communityHosted ||
                event.city.equals(selectedCityHub.name, ignoreCase = true)
            val dateMatch = dateFilter.token == null ||
                event.dateLabel.contains(dateFilter.token!!, ignoreCase = true)
            val entryMatch = when (entryFilter) {
                EntryQuickFilter.ALL -> true
                EntryQuickFilter.FREE -> event.priceLabel.equals("Free", ignoreCase = true)
                EntryQuickFilter.HOSTED -> event.communityHosted
            }
            val hostMatch = selectedHostFilter == null || event.hostName == selectedHostFilter
            categoryMatch && queryMatch && cityMatch && dateMatch && entryMatch && hostMatch
        }
        .sortedBy { it.distanceKmFrom(anchorLat, anchorLon) }

    val hasActiveSubFilter = searchQuery.isNotBlank() ||
        selectedCategory != null ||
        dateFilter != DateQuickFilter.ALL ||
        entryFilter != EntryQuickFilter.ALL ||
        selectedHostFilter != null

    val firstName = userDisplayName.trim().split(" ").firstOrNull().orEmpty().ifBlank { "Explorer" }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MorBilBgPrimary),
    ) {
        val useTwoColumns = maxWidth >= 720.dp
        val maxContentWidth = if (useTwoColumns) 1080.dp else 680.dp
        val featuredEvent = if (!hasActiveSubFilter) filteredEvents.firstOrNull() else null
        val feedEvents = if (featuredEvent != null) filteredEvents.drop(1) else filteredEvents

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = maxContentWidth)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
                                                              
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.morbil_logo),
                                contentDescription = "MorBil logo",
                                modifier = Modifier.size(32.dp),
                            )
                            Text(
                                text = "Welcome, $firstName",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MorBilTextPrimary,
                            )
                        }
                        Text(
                            text = when {
                                locationUiState is LocationUiState.Fetching -> "Locating your coordinates..."
                                usingGpsAnchor && deviceCoordinates != null -> String.format(
                                    Locale.US,
                                    "GPS (%.4f, %.4f) • %s",
                                    deviceCoordinates.latitude,
                                    deviceCoordinates.longitude,
                                    selectedCityHub.name,
                                )
                                else -> "${selectedCityHub.name}, ${selectedCityHub.country} · CONNECT. EXPLORE. BELONG."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MorBilTextSecondary,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (showRadarMap) MorBilBlueTint else MorBilCardBg,
                            border = BorderStroke(1.dp, if (showRadarMap) MorBilSky else MorBilBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { showRadarMap = !showRadarMap }
                                .testTag("toggle_map_button"),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Map,
                                    contentDescription = "Toggle discovery map",
                                    tint = if (showRadarMap) MorBilSky else MorBilTextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (usingGpsAnchor) MorBilBlue else MorBilCardBg,
                            border = BorderStroke(1.dp, if (usingGpsAnchor) MorBilSky else MorBilBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    if (LocationTracker.hasLocationPermission(context)) {
                                        fetchCurrentLocation()
                                    } else {
                                        locationLauncher.launch(LocationTracker.locationPermissions)
                                    }
                                }
                                .testTag("gps_locate_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (locationUiState is LocationUiState.Fetching) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MorBilTextPrimary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.MyLocation,
                                        contentDescription = "Use device GPS",
                                        tint = if (usingGpsAnchor) MorBilTextPrimary else MorBilSky,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                Text(
                                    text = if (usingGpsAnchor) "GPS On" else "Near Me",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MorBilTextPrimary,
                                )
                            }
                        }
                    }
                }
            }

                                                                 
            if (!LocationTracker.hasLocationPermission(context) && !usingGpsAnchor) {
                item {
                    val deniedState = locationUiState as? LocationUiState.Denied
                    MorBilGlassCard(
                        containerColor = MorBilBgSecondary,
                        borderColor = MorBilBorderAccent,
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (deniedState != null) {
                                        Icons.Rounded.LocationOff
                                    } else {
                                        Icons.Rounded.MyLocation
                                    },
                                    contentDescription = null,
                                    tint = MorBilSky,
                                )
                                Column {
                                    Text(
                                        text = if (deniedState?.permanentlyDenied == true) {
                                            "Location permission is off"
                                        } else {
                                            "Discover events closest to you"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MorBilTextPrimary,
                                    )
                                    Text(
                                        text = if (deniedState?.permanentlyDenied == true) {
                                            "Enable location in Settings to sort events by real distance."
                                        } else {
                                            "Allow location access for live coordinate sorting."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MorBilTextSecondary,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = {
                                    if (deniedState?.permanentlyDenied == true) {
                                        LocationTracker.openAppSettings(context)
                                    } else {
                                        locationLauncher.launch(LocationTracker.locationPermissions)
                                    }
                                },
                                border = BorderStroke(1.dp, MorBilBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("location_permission_action_button"),
                            ) {
                                Text(
                                    text = if (deniedState?.permanentlyDenied == true) "Settings" else "Allow",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MorBilSky,
                                )
                            }
                        }
                    }
                }
            }

                                                  
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search concerts, festivals, communities, Nairobi, Lagos...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search events",
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier.testTag("clear_search_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = "Clear search",
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = morBilTextFieldColors(containerColor = MorBilCardBg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("discover_search_input"),
                )
            }

                                                             
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LocalEventsCatalog.cityHubs.forEach { hub ->
                            val selected = !usingGpsAnchor && selectedCityHub.name == hub.name
                            MorBilFilterPill(
                                label = hub.name,
                                selected = selected,
                                accentDot = true,
                                onClick = { onSelectCityHub(hub) },
                                modifier = Modifier.testTag("city_chip_${hub.name.lowercase().replace(" ", "_")}"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MorBilFilterPill(
                            label = "All Vibes",
                            selected = selectedCategory == null,
                            onClick = { onSelectCategory(null) },
                            modifier = Modifier.testTag("category_chip_all"),
                        )
                        EventCategory.entries.forEach { category ->
                            val isSelected = selectedCategory == category
                            MorBilFilterPill(
                                label = category.shortLabel,
                                selected = isSelected,
                                leadingIcon = categoryIcon(category),
                                onClick = {
                                    onSelectCategory(if (isSelected) null else category)
                                },
                                modifier = Modifier.testTag("category_chip_${category.name.lowercase()}"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DateQuickFilter.entries.forEach { filter ->
                            MorBilFilterPill(
                                label = filter.label,
                                selected = dateFilter == filter,
                                onClick = {
                                    dateFilter = if (dateFilter == filter) DateQuickFilter.ALL else filter
                                },
                                modifier = Modifier.testTag("date_filter_${filter.name.lowercase()}"),
                            )
                        }
                        EntryQuickFilter.entries.filter { it != EntryQuickFilter.ALL }.forEach { filter ->
                            MorBilFilterPill(
                                label = filter.label,
                                selected = entryFilter == filter,
                                onClick = {
                                    entryFilter = if (entryFilter == filter) EntryQuickFilter.ALL else filter
                                },
                                modifier = Modifier.testTag("entry_filter_${filter.name.lowercase()}"),
                            )
                        }
                    }
                }
            }

                                                                              
            if (showRadarMap && filteredEvents.isNotEmpty()) {
                item {
                    AnimatedVisibility(visible = showRadarMap) {
                        NearbyRadarMapCard(
                            events = filteredEvents,
                            anchorLat = anchorLat,
                            anchorLon = anchorLon,
                            hubLabel = selectedCityHub.name,
                            usingGps = usingGpsAnchor,
                            onOpenEvent = onOpenEvent,
                        )
                    }
                }
            }

                                            
            if (featuredEvent != null) {
                item {
                    val featuredRsvp = rsvpByEventId[featuredEvent.id]
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MorBilSectionHeader(
                            title = "Featured in ${selectedCityHub.name}",
                            subtitle = "${hostedEvents.size} community-hosted · ${rsvps.count { RsvpStatus.fromRaw(it.status) == RsvpStatus.GOING }} in your plans",
                            actionLabel = "Host IRL",
                            onActionClick = onHostClick,
                        )
                        EventPosterCard(
                            event = featuredEvent,
                            distanceKm = featuredEvent.distanceKmFrom(anchorLat, anchorLon),
                            rsvp = featuredRsvp,
                            featured = true,
                            onCardClick = { onOpenEvent(featuredEvent) },
                            onToggleGoing = { onToggleRsvp(featuredEvent, RsvpStatus.GOING, featuredRsvp) },
                            onToggleSave = { onToggleRsvp(featuredEvent, RsvpStatus.SAVED, featuredRsvp) },
                        )
                    }
                }
            }

                                                     
            if (!hasActiveSubFilter && cityEventsPool.size > 1) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MorBilSectionHeader(
                            title = "Trending Nearby",
                            subtitle = "Closest IRL scenes around ${selectedCityHub.name}",
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                items = cityEventsPool.take(6),
                                key = { "trending_${it.id}" },
                            ) { item ->
                                val rsvp = rsvpByEventId[item.id]
                                TrendingEventCompactCard(
                                    event = item,
                                    distanceKm = item.distanceKmFrom(anchorLat, anchorLon),
                                    rsvp = rsvp,
                                    onClick = { onOpenEvent(item) },
                                    onToggleGoing = { onToggleRsvp(item, RsvpStatus.GOING, rsvp) },
                                )
                            }
                        }
                    }
                }
            }

                                                         
            if (collectives.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MorBilSectionHeader(
                            title = "Hosts & Collectives",
                            subtitle = if (selectedHostFilter != null) {
                                "Filtering by $selectedHostFilter"
                            } else {
                                "Tap a local collective to filter its events"
                            },
                            actionLabel = if (selectedHostFilter != null) "Clear" else null,
                            onActionClick = if (selectedHostFilter != null) {
                                { selectedHostFilter = null }
                            } else null,
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(
                                items = collectives,
                                key = { "collective_${it.first}" },
                            ) { (hostName, sampleEvent, count) ->
                                HostCollectiveCard(
                                    hostName = hostName,
                                    cityName = sampleEvent.city,
                                    eventCount = count,
                                    category = sampleEvent.category,
                                    selected = selectedHostFilter == hostName,
                                    onClick = {
                                        selectedHostFilter = if (selectedHostFilter == hostName) null else hostName
                                    },
                                )
                            }
                        }
                    }
                }
            }

                                                                         
            if (gatheringsState is UiState.Loading && allEvents.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MorBilSkeletonCard(height = 240.dp)
                        MorBilSkeletonCard(height = 240.dp)
                    }
                }
            } else if (filteredEvents.isEmpty()) {
                item {
                    MorBilEmptyStateCard(
                        icon = Icons.Rounded.Explore,
                        title = "No matching events nearby",
                        description = "Try switching African hubs, adjusting your date or entry filter, or hosting your own IRL gathering.",
                        actionLabel = "Reset all filters",
                        onActionClick = {
                            onSearchQueryChange("")
                            onSelectCategory(null)
                            dateFilter = DateQuickFilter.ALL
                            entryFilter = EntryQuickFilter.ALL
                            selectedHostFilter = null
                        },
                        actionTestTag = "reset_filters_button",
                    )
                }
            } else if (feedEvents.isNotEmpty()) {
                item {
                    MorBilSectionHeader(
                        title = if (hasActiveSubFilter) {
                            "Matching Events (${filteredEvents.size})"
                        } else {
                            "Recommended & Upcoming"
                        },
                        subtitle = "Sorted by distance from ${if (usingGpsAnchor) "your GPS" else selectedCityHub.name}",
                    )
                }

                if (useTwoColumns) {
                    val rows = feedEvents.chunked(2)
                    items(
                        items = rows,
                        key = { pair -> pair.joinToString("_") { it.id } },
                    ) { rowEvents ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            rowEvents.forEach { event ->
                                val rsvp = rsvpByEventId[event.id]
                                EventPosterCard(
                                    event = event,
                                    distanceKm = event.distanceKmFrom(anchorLat, anchorLon),
                                    rsvp = rsvp,
                                    featured = false,
                                    onCardClick = { onOpenEvent(event) },
                                    onToggleGoing = { onToggleRsvp(event, RsvpStatus.GOING, rsvp) },
                                    onToggleSave = { onToggleRsvp(event, RsvpStatus.SAVED, rsvp) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowEvents.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(
                        items = feedEvents,
                        key = { it.id },
                    ) { event ->
                        val rsvp = rsvpByEventId[event.id]
                        EventPosterCard(
                            event = event,
                            distanceKm = event.distanceKmFrom(anchorLat, anchorLon),
                            rsvp = rsvp,
                            featured = false,
                            onCardClick = { onOpenEvent(event) },
                            onToggleGoing = { onToggleRsvp(event, RsvpStatus.GOING, rsvp) },
                            onToggleSave = { onToggleRsvp(event, RsvpStatus.SAVED, rsvp) },
                        )
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onHostClick,
            containerColor = MorBilBlue,
            contentColor = MorBilTextPrimary,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MorBilTextPrimary,
                )
            },
            text = {
                Text(
                    text = "Host IRL",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp)
                .testTag("discover_host_fab"),
        )
    }
}
