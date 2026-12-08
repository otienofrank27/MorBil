package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.auth.RememberedCredentialStore
import com.example.data.LocalEventsCatalog
import com.example.data.MorBilRepository
import com.example.data.MorBilSecurityService
import com.example.data.ProfilePreferences
import com.example.data.ProfileSettingsStore
import com.example.data.SupabaseAuthService
import com.example.location.LocationFetchResult
import com.example.location.LocationTracker
import com.example.model.DiscoveryEvent
import com.example.model.RsvpStatus
import com.example.model.UiState
import com.example.ui.components.EventDetailScreen
import com.example.ui.components.MorBilUserAvatar
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.HostScreen
import com.example.ui.screens.PlansScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SecurityCenterScreen
import kotlinx.coroutines.launch
import com.example.ui.theme.MorBilBgPrimary
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlue
import com.example.ui.theme.MorBilBlueTint
import com.example.ui.theme.MorBilBorder
import com.example.ui.theme.MorBilCardBg
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilSurfaceElevated
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary

const val ROUTE_DISCOVER = "discover"
const val ROUTE_PLANS = "plans"
const val ROUTE_HOST = "host"
const val ROUTE_PROFILE = "profile"

private data class MorBilNavItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val morBilNavItems = listOf(
    MorBilNavItem(
        route = ROUTE_DISCOVER,
        labelRes = R.string.nav_discover,
        selectedIcon = Icons.Rounded.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        testTag = "nav_discover_tab",
    ),
    MorBilNavItem(
        route = ROUTE_PLANS,
        labelRes = R.string.nav_plans,
        selectedIcon = Icons.Rounded.ConfirmationNumber,
        unselectedIcon = Icons.Outlined.ConfirmationNumber,
        testTag = "nav_plans_tab",
    ),
    MorBilNavItem(
        route = ROUTE_HOST,
        labelRes = R.string.nav_host,
        selectedIcon = Icons.Rounded.AddCircle,
        unselectedIcon = Icons.Outlined.AddCircleOutline,
        testTag = "nav_host_tab",
    ),
    MorBilNavItem(
        route = ROUTE_PROFILE,
        labelRes = R.string.nav_profile,
        selectedIcon = Icons.Rounded.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_profile_tab",
    ),
)

@Composable
fun MorBilMainFeature(
    currentUserId: String,
    userEmail: String?,
    userDisplayName: String,
    credentialStore: RememberedCredentialStore? = null,
    repository: MorBilRepository? = null,
    securityService: MorBilSecurityService? = null,
    authService: SupabaseAuthService? = null,
    onSignOut: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val resolvedStore = remember(context, credentialStore) {
        credentialStore ?: RememberedCredentialStore(context.applicationContext)
    }
    val resolvedSettingsStore = remember(context) {
        ProfileSettingsStore(context.applicationContext)
    }
    val resolvedAuth = remember(resolvedStore, authService) {
        authService ?: SupabaseAuthService(resolvedStore)
    }
    val resolvedSecurity = remember(resolvedStore, resolvedAuth, securityService) {
        securityService ?: MorBilSecurityService(sessionStore = resolvedStore, authService = resolvedAuth)
    }
    val viewModel: MorBilViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val resolvedRepo = repository ?: MorBilRepository(
                    sessionStore = credentialStore ?: RememberedCredentialStore(app)
                )
                MorBilViewModel(
                    repository = resolvedRepo,
                    currentUserId = currentUserId,
                    initialDisplayName = userDisplayName,
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val profilePreferences by resolvedSettingsStore.observeSettings(currentUserId)
        .collectAsStateWithLifecycle(initialValue = ProfilePreferences())
    val rsvpsState by viewModel.rsvpsState.collectAsStateWithLifecycle()
    val gatheringsState by viewModel.gatheringsState.collectAsStateWithLifecycle()
    val notesState by viewModel.selectedGatheringNotesState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedCityHub by viewModel.selectedCityHub.collectAsStateWithLifecycle()
    val deviceCoordinates by viewModel.deviceCoordinates.collectAsStateWithLifecycle()
    val usingGpsAnchor by viewModel.usingGpsAnchor.collectAsStateWithLifecycle()
    val locationUiState by viewModel.locationUiState.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()

    val liveDisplayName = (profileState as? UiState.Success)?.data?.displayName
        ?.takeIf { it.isNotBlank() }
        ?: userDisplayName.ifBlank { "MorBil Explorer" }
    val avatarFile = profilePreferences.existingAvatarFile()

    val rsvpsList = (rsvpsState as? UiState.Success)?.data.orEmpty()
    val plansBadgeCount = rsvpsList.size

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedbackMessage) {
        val msg = feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    var activeDetailEvent by remember { mutableStateOf<DiscoveryEvent?>(null) }
    var showSecurityCenter by remember { mutableStateOf(false) }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DISCOVER

    fun navigateToRoute(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    AnimatedContent(
        targetState = Pair(activeDetailEvent, showSecurityCenter),
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160))
        },
        label = "detailTransition",
    ) { (detailEvent, securityOpen) ->
        if (securityOpen) {
            SecurityCenterScreen(
                email = userEmail.orEmpty(),
                securityService = resolvedSecurity,
                authService = resolvedAuth,
                onBack = { showSecurityCenter = false },
                onSignedOut = {
                    showSecurityCenter = false
                    onSignOut()
                },
            )
        } else if (detailEvent != null) {
            val currentRsvp = rsvpsList.firstOrNull { it.eventId == detailEvent.id }
            val anchorLat = if (usingGpsAnchor && deviceCoordinates != null) {
                deviceCoordinates!!.latitude
            } else {
                selectedCityHub.latitude
            }
            val anchorLon = if (usingGpsAnchor && deviceCoordinates != null) {
                deviceCoordinates!!.longitude
            } else {
                selectedCityHub.longitude
            }

            val liveEvent = if (detailEvent.communityHosted) {
                (gatheringsState as? UiState.Success)?.data
                    ?.firstOrNull { it.id == detailEvent.id }
                    ?.toDiscoveryEvent() ?: detailEvent
            } else {
                detailEvent
            }

            EventDetailScreen(
                event = liveEvent,
                distanceKm = liveEvent.distanceKmFrom(anchorLat, anchorLon),
                rsvp = currentRsvp,
                currentUserId = currentUserId,
                notesState = notesState,
                onBack = {
                    viewModel.selectGatheringForNotes(null)
                    activeDetailEvent = null
                },
                onToggleGoing = {
                    viewModel.toggleRsvp(liveEvent, RsvpStatus.GOING, currentRsvp)
                },
                onToggleSave = {
                    viewModel.toggleRsvp(liveEvent, RsvpStatus.SAVED, currentRsvp)
                },
                onSaveBringingNote = { status, note ->
                    viewModel.saveBringingNote(liveEvent, status, note)
                },
                onPostGatheringNote = { body ->
                    viewModel.postGatheringNote(
                        gatheringId = liveEvent.id,
                        memberUids = liveEvent.gatheringMemberUids,
                        body = body,
                    )
                },
                onCancelGathering = {
                    viewModel.cancelGathering(liveEvent.id)
                    viewModel.selectGatheringForNotes(null)
                    activeDetailEvent = null
                },
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useDesktopTopBar = maxWidth >= 840.dp
                val useRail = maxWidth in 600.dp..839.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MorBilBgPrimary,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = {
                        SnackbarHost(snackbarHostState) { data ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MorBilSurfaceElevated,
                                border = BorderStroke(1.dp, MorBilSky.copy(alpha = 0.45f)),
                                shadowElevation = 8.dp,
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .widthIn(max = 520.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MorBilSky,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = data.visuals.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MorBilTextPrimary,
                                    )
                                }
                            }
                        }
                    },
                    topBar = {
                        if (useDesktopTopBar) {
                            MorBilDesktopTopBar(
                                currentRoute = currentRoute,
                                userDisplayName = liveDisplayName,
                                avatarModel = avatarFile,
                                plansCount = plansBadgeCount,
                                onNavigate = ::navigateToRoute,
                                onSignOut = onSignOut,
                            )
                        }
                    },
                    bottomBar = {
                        if (!useDesktopTopBar && !useRail) {
                            MorBilMobileBottomBar(
                                currentRoute = currentRoute,
                                plansCount = plansBadgeCount,
                                onNavigate = ::navigateToRoute,
                            )
                        }
                    },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        if (useRail) {
                            MorBilTabletNavRail(
                                currentRoute = currentRoute,
                                userDisplayName = liveDisplayName,
                                avatarModel = avatarFile,
                                onNavigate = ::navigateToRoute,
                            )
                        }

                        Box(modifier = Modifier.fillMaxSize()) {
                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_DISCOVER,
                                enterTransition = { fadeIn(animationSpec = tween(200)) },
                                exitTransition = { fadeOut(animationSpec = tween(140)) },
                                popEnterTransition = { fadeIn(animationSpec = tween(200)) },
                                popExitTransition = { fadeOut(animationSpec = tween(140)) },
                            ) {
                                composable(ROUTE_DISCOVER) {
                                    DiscoverScreen(
                                        userDisplayName = liveDisplayName,
                                        searchQuery = searchQuery,
                                        selectedCategory = selectedCategory,
                                        selectedCityHub = selectedCityHub,
                                        deviceCoordinates = deviceCoordinates,
                                        usingGpsAnchor = usingGpsAnchor,
                                        locationUiState = locationUiState,
                                        rsvpsState = rsvpsState,
                                        gatheringsState = gatheringsState,
                                        onSearchQueryChange = viewModel::setSearchQuery,
                                        onSelectCategory = viewModel::selectCategory,
                                        onSelectCityHub = viewModel::selectCityHub,
                                        onStartFetchingLocation = viewModel::startFetchingLocation,
                                        onGpsLocated = viewModel::applyDeviceCoordinates,
                                        onLocationDenied = viewModel::markLocationDenied,
                                        onLocationUnavailable = viewModel::markLocationUnavailable,
                                        onOpenEvent = { event ->
                                            if (event.communityHosted) {
                                                viewModel.selectGatheringForNotes(event.id)
                                            } else {
                                                viewModel.selectGatheringForNotes(null)
                                            }
                                            activeDetailEvent = event
                                        },
                                        onToggleRsvp = viewModel::toggleRsvp,
                                        onHostClick = { navigateToRoute(ROUTE_HOST) },
                                    )
                                }
                                composable(ROUTE_PLANS) {
                                    val myGatheringsState = when (val state = gatheringsState) {
                                        is UiState.Success -> UiState.Success(
                                            state.data.filter {
                                                it.hostId == currentUserId || currentUserId in it.memberUids
                                            }
                                        )
                                        is UiState.Loading -> UiState.Loading
                                        is UiState.Error -> state
                                    }
                                    PlansScreen(
                                        rsvpsState = rsvpsState,
                                        gatheringsState = myGatheringsState,
                                        onOpenEventById = { eventId ->
                                            val found = LocalEventsCatalog.curatedEvents.firstOrNull { it.id == eventId }
                                            if (found != null) {
                                                viewModel.selectGatheringForNotes(null)
                                                activeDetailEvent = found
                                            }
                                        },
                                        onOpenGathering = { gatheringEvent ->
                                            viewModel.selectGatheringForNotes(gatheringEvent.id)
                                            activeDetailEvent = gatheringEvent
                                        },
                                        onRemoveRsvp = viewModel::removeRsvp,
                                        onExploreClick = { navigateToRoute(ROUTE_DISCOVER) },
                                    )
                                }
                                composable(ROUTE_HOST) {
                                    HostScreen(
                                        defaultCity = selectedCityHub.name,
                                        usingGpsAnchor = usingGpsAnchor,
                                        deviceCoordinates = deviceCoordinates,
                                        isSubmitting = isSubmitting,
                                        onCreateGathering = { title, cat, desc, venue, hood, city, date, time, price, cap, tags, onSuccess ->
                                            viewModel.createGathering(
                                                title = title,
                                                category = cat,
                                                description = desc,
                                                venue = venue,
                                                neighborhood = hood,
                                                city = city,
                                                dateLabel = date,
                                                timeLabel = time,
                                                priceLabel = price,
                                                capacity = cap,
                                                tagsRaw = tags,
                                            ) {
                                                onSuccess()
                                                navigateToRoute(ROUTE_PLANS)
                                            }
                                        },
                                    )
                                }
                                composable(ROUTE_PROFILE) {
                                    ProfileScreen(
                                        email = userEmail,
                                        fallbackName = userDisplayName,
                                        profileState = profileState,
                                        rsvpsState = rsvpsState,
                                        gatheringsState = gatheringsState,
                                        currentUserId = currentUserId,
                                        isSubmitting = isSubmitting,
                                        profilePreferences = profilePreferences,
                                        settingsStore = resolvedSettingsStore,
                                        usingGpsAnchor = usingGpsAnchor,
                                        credentialStore = resolvedStore,
                                        onOpenSecurityCenter = { showSecurityCenter = true },
                                        onRefreshLocation = {
                                            scope.launch {
                                                viewModel.startFetchingLocation()
                                                when (val res = LocationTracker.fetchCurrentCoordinates(context)) {
                                                    is LocationFetchResult.Success -> viewModel.applyDeviceCoordinates(res.coordinates)
                                                    LocationFetchResult.PermissionMissing -> viewModel.markLocationDenied(false)
                                                    LocationFetchResult.Unavailable -> viewModel.markLocationUnavailable()
                                                }
                                            }
                                        },
                                        onDisableGpsSorting = viewModel::disableGpsSorting,
                                        onShowMessage = viewModel::showMessage,
                                        onSaveProfile = viewModel::saveProfile,
                                        onSyncProfilePreferences = viewModel::syncProfilePreferences,
                                        onOpenEvent = { event ->
                                            if (event.communityHosted) {
                                                viewModel.selectGatheringForNotes(event.id)
                                            } else {
                                                viewModel.selectGatheringForNotes(null)
                                            }
                                            activeDetailEvent = event
                                        },
                                        onSignOut = onSignOut,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MorBilDesktopTopBar(
    currentRoute: String,
    userDisplayName: String,
    avatarModel: Any?,
    plansCount: Int,
    onNavigate: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MorBilBgSecondary)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onNavigate(ROUTE_DISCOVER) }
                    .padding(end = 8.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.morbil_logo),
                    contentDescription = "MorBil logo",
                    modifier = Modifier.size(34.dp),
                )
                Column {
                    Text(
                        text = "MORBIL",
                        style = MaterialTheme.typography.titleLarge,
                        color = MorBilTextPrimary,
                    )
                    Text(
                        text = "CONNECT. EXPLORE. BELONG.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MorBilSky,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                morBilNavItems.forEach { item ->
                    val selected = currentRoute == item.route
                    val label = stringResource(item.labelRes)
                    val interactionSource = remember { MutableInteractionSource() }
                    val hovered by interactionSource.collectIsHoveredAsState()
                    val bgColor by animateColorAsState(
                        targetValue = when {
                            selected -> MorBilBlueTint
                            hovered -> MorBilSurfaceElevated
                            else -> Color.Transparent
                        },
                        animationSpec = tween(160),
                        label = "topNavBg",
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = bgColor,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) MorBilBlue.copy(alpha = 0.65f) else Color.Transparent,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = androidx.compose.material3.ripple(),
                                onClick = { onNavigate(item.route) },
                            )
                            .testTag(item.testTag),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = label,
                                tint = if (selected) MorBilSky else MorBilTextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MorBilTextPrimary else MorBilTextSecondary,
                            )
                            if (item.route == ROUTE_PLANS && plansCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MorBilBlue,
                                ) {
                                    Text(
                                        text = plansCount.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MorBilTextPrimary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MorBilCardBg,
                    border = BorderStroke(1.dp, MorBilBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable { onNavigate(ROUTE_DISCOVER) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search events",
                            tint = MorBilSky,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Explore Feed",
                            style = MaterialTheme.typography.labelMedium,
                            color = MorBilTextSecondary,
                        )
                    }
                }

                Box {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MorBilCardBg,
                        border = BorderStroke(1.dp, MorBilBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { menuExpanded = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MorBilUserAvatar(
                                name = userDisplayName,
                                size = 32.dp,
                                avatarModel = avatarModel,
                            )
                            Text(
                                text = userDisplayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MorBilTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp),
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Account menu",
                                tint = MorBilTextSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = MorBilCardBg,
                        border = BorderStroke(1.dp, MorBilBorder),
                    ) {
                        DropdownMenuItem(
                            text = { Text("Profile & Preferences", color = MorBilTextPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.Person, null, tint = MorBilSky) },
                            onClick = {
                                menuExpanded = false
                                onNavigate(ROUTE_PROFILE)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("My IRL Plans", color = MorBilTextPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.ConfirmationNumber, null, tint = MorBilSky) },
                            onClick = {
                                menuExpanded = false
                                onNavigate(ROUTE_PLANS)
                            },
                        )
                        HorizontalDivider(color = MorBilBorder)
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.sign_out), color = MorBilTextPrimary) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Logout, null, tint = MorBilTextSecondary) },
                            onClick = {
                                menuExpanded = false
                                onSignOut()
                            },
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MorBilBorder)
    }
}

@Composable
private fun MorBilTabletNavRail(
    currentRoute: String,
    userDisplayName: String,
    avatarModel: Any?,
    onNavigate: (String) -> Unit,
) {
    Row(modifier = Modifier.fillMaxHeight()) {
        NavigationRail(
            containerColor = MorBilBgSecondary,
            header = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.morbil_logo),
                        contentDescription = "MorBil logo",
                        modifier = Modifier.size(36.dp),
                    )
                    MorBilUserAvatar(
                        name = userDisplayName,
                        size = 32.dp,
                        avatarModel = avatarModel,
                        modifier = Modifier.clickable { onNavigate(ROUTE_PROFILE) },
                    )
                }
            },
        ) {
            morBilNavItems.forEach { item ->
                val selected = currentRoute == item.route
                val label = stringResource(item.labelRes)
                NavigationRailItem(
                    selected = selected,
                    onClick = { onNavigate(item.route) },
                    icon = {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = label,
                        )
                    },
                    label = { Text(label) },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = MorBilSky,
                        selectedTextColor = MorBilTextPrimary,
                        indicatorColor = MorBilBlueTint,
                        unselectedIconColor = MorBilTextSecondary,
                        unselectedTextColor = MorBilTextSecondary,
                    ),
                    modifier = Modifier.testTag(item.testTag),
                )
            }
        }
        VerticalDivider(thickness = 1.dp, color = MorBilBorder)
    }
}

@Composable
private fun MorBilMobileBottomBar(
    currentRoute: String,
    plansCount: Int,
    onNavigate: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MorBilBgSecondary),
    ) {
        HorizontalDivider(thickness = 1.dp, color = MorBilBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            morBilNavItems.forEach { item ->
                val selected = currentRoute == item.route
                val label = stringResource(item.labelRes)
                val pillBg by animateColorAsState(
                    targetValue = if (selected) MorBilBlueTint else Color.Transparent,
                    animationSpec = tween(180),
                    label = "mobileNavPill",
                )
                val iconTint by animateColorAsState(
                    targetValue = if (selected) MorBilSky else MorBilTextSecondary,
                    animationSpec = tween(180),
                    label = "mobileNavIcon",
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = pillBg,
                    border = if (selected) BorderStroke(1.dp, MorBilBlue.copy(alpha = 0.45f)) else null,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onNavigate(item.route) }
                        .testTag(item.testTag),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = label,
                                tint = iconTint,
                                modifier = Modifier.size(22.dp),
                            )
                            if (item.route == ROUTE_PLANS && plansCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .padding(start = 14.dp)
                                        .size(7.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(MorBilBlue)
                                )
                            }
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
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
}
