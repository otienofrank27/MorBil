package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.LocalEventsCatalog
import com.example.model.DiscoveryEvent
import com.example.model.EventCategory
import com.example.model.EventRsvp
import com.example.model.Gathering
import com.example.model.RsvpStatus
import com.example.model.UiState
import com.example.ui.components.MorBilEmptyStateCard
import com.example.ui.components.MorBilErrorBanner
import com.example.ui.components.MorBilFilterPill
import com.example.ui.components.MorBilGlassCard
import com.example.ui.components.MorBilSkeletonCard
import com.example.ui.components.categoryArtworkRes
import com.example.ui.theme.MorBilBgPrimary
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlue
import com.example.ui.theme.MorBilBlueTint
import com.example.ui.theme.MorBilBorder
import com.example.ui.theme.MorBilCardBg
import com.example.ui.theme.MorBilErrorContainer
import com.example.ui.theme.MorBilOnErrorContainer
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilSurfaceElevated
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary

private enum class PlansSegmentFilter(val label: String) {
    ALL("All"),
    GOING("Going"),
    SAVED("Interested"),
    HOSTED("Hosted IRL"),
}

@Composable
fun PlansScreen(
    rsvpsState: UiState<List<EventRsvp>>,
    gatheringsState: UiState<List<Gathering>>,
    onOpenEventById: (String) -> Unit,
    onOpenGathering: (DiscoveryEvent) -> Unit,
    onRemoveRsvp: (String) -> Unit,
    onExploreClick: () -> Unit,
) {
    var activeFilter by remember { mutableStateOf(PlansSegmentFilter.ALL) }

    val rsvps = (rsvpsState as? UiState.Success)?.data.orEmpty()
    val going = rsvps.filter { RsvpStatus.fromRaw(it.status) == RsvpStatus.GOING }
    val saved = rsvps.filter { RsvpStatus.fromRaw(it.status) == RsvpStatus.SAVED }
    val hosted = (gatheringsState as? UiState.Success)?.data.orEmpty()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MorBilBgPrimary),
    ) {
        val maxContentWidth = if (maxWidth >= 720.dp) 920.dp else 680.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = maxContentWidth)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "My IRL Plans",
                        style = MaterialTheme.typography.displaySmall,
                        color = MorBilTextPrimary,
                    )
                    Text(
                        text = "Your active RSVPs, bookmarked events, and hosted gatherings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MorBilTextSecondary,
                    )
                }
            }

                                       
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PlansMetricTile(
                        count = going.size,
                        label = "Going",
                        highlighted = true,
                        modifier = Modifier.weight(1f),
                    )
                    PlansMetricTile(
                        count = saved.size,
                        label = "Interested",
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                    )
                    PlansMetricTile(
                        count = hosted.size,
                        label = "Hosted",
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

                                 
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlansSegmentFilter.entries.forEach { seg ->
                        MorBilFilterPill(
                            label = seg.label,
                            selected = activeFilter == seg,
                            onClick = { activeFilter = seg },
                        )
                    }
                }
            }

                                                 
            if (activeFilter == PlansSegmentFilter.ALL || activeFilter == PlansSegmentFilter.HOSTED) {
                when (gatheringsState) {
                    is UiState.Loading -> {
                        item { MorBilSkeletonCard(height = 120.dp) }
                    }
                    is UiState.Error -> {
                        item { MorBilErrorBanner(gatheringsState.message) }
                    }
                    is UiState.Success -> {
                        if (gatheringsState.data.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Hosted & Joined Gatherings (${gatheringsState.data.size})",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MorBilTextPrimary,
                                )
                            }
                            items(gatheringsState.data, key = { "gathering_${it.id}" }) { gathering ->
                                val asEvent = gathering.toDiscoveryEvent()
                                MorBilGlassCard(
                                    onClick = { onOpenGathering(asEvent) },
                                    containerColor = MorBilCardBg,
                                    borderColor = MorBilBorder,
                                    contentPadding = PaddingValues(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("hosted_gathering_card_${gathering.id}"),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Image(
                                            painter = painterResource(id = categoryArtworkRes(asEvent.category)),
                                            contentDescription = gathering.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(76.dp)
                                                .clip(RoundedCornerShape(14.dp)),
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = if (gathering.status == "CANCELLED") {
                                                        MorBilErrorContainer
                                                    } else {
                                                        MorBilBlue
                                                    },
                                                ) {
                                                    Text(
                                                        text = if (gathering.status == "CANCELLED") "CANCELLED" else "HOSTED IRL",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (gathering.status == "CANCELLED") {
                                                            MorBilOnErrorContainer
                                                        } else {
                                                            MorBilTextPrimary
                                                        },
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                                    )
                                                }
                                                Text(
                                                    text = "${gathering.memberUids.size}/${gathering.capacity} spots",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MorBilSky,
                                                )
                                            }
                                            Text(
                                                text = gathering.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MorBilTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${gathering.dateLabel} · ${gathering.timeLabel} · ${gathering.venue}",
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
                    }
                }
            }

                                   
            if (activeFilter != PlansSegmentFilter.HOSTED) {
                when (rsvpsState) {
                    is UiState.Loading -> {
                        item { MorBilSkeletonCard(height = 140.dp) }
                    }
                    is UiState.Error -> {
                        item { MorBilErrorBanner(rsvpsState.message) }
                    }
                    is UiState.Success -> {
                        val showEmpty = when (activeFilter) {
                            PlansSegmentFilter.ALL -> rsvps.isEmpty() && hosted.isEmpty()
                            PlansSegmentFilter.GOING -> going.isEmpty()
                            PlansSegmentFilter.SAVED -> saved.isEmpty()
                            PlansSegmentFilter.HOSTED -> false
                        }

                        if (showEmpty) {
                            item {
                                MorBilEmptyStateCard(
                                    icon = Icons.AutoMirrored.Rounded.EventNote,
                                    title = "Your calendar is wide open",
                                    description = "Tap \"Count me in\" or bookmark an event in Discover to build your IRL lineup.",
                                    actionLabel = "Explore Nearby Events",
                                    onActionClick = onExploreClick,
                                    actionTestTag = "plans_explore_button",
                                )
                            }
                        }

                        if ((activeFilter == PlansSegmentFilter.ALL || activeFilter == PlansSegmentFilter.GOING) && going.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Going (${going.size})",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MorBilTextPrimary,
                                )
                            }
                            items(going, key = { "rsvp_${it.id}" }) { rsvp ->
                                RsvpPlanCard(
                                    rsvp = rsvp,
                                    isGoing = true,
                                    onOpen = {
                                        val matchingCatalog = LocalEventsCatalog.curatedEvents.any { it.id == rsvp.eventId }
                                        if (matchingCatalog) onOpenEventById(rsvp.eventId)
                                    },
                                    onRemove = { onRemoveRsvp(rsvp.id.ifBlank { rsvp.eventId }) },
                                )
                            }
                        }

                        if ((activeFilter == PlansSegmentFilter.ALL || activeFilter == PlansSegmentFilter.SAVED) && saved.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Interested & Saved (${saved.size})",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MorBilTextPrimary,
                                )
                            }
                            items(saved, key = { "saved_${it.id}" }) { rsvp ->
                                RsvpPlanCard(
                                    rsvp = rsvp,
                                    isGoing = false,
                                    onOpen = {
                                        val matchingCatalog = LocalEventsCatalog.curatedEvents.any { it.id == rsvp.eventId }
                                        if (matchingCatalog) onOpenEventById(rsvp.eventId)
                                    },
                                    onRemove = { onRemoveRsvp(rsvp.id.ifBlank { rsvp.eventId }) },
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun PlansMetricTile(
    count: Int,
    label: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (highlighted) MorBilBlueTint else MorBilCardBg,
        border = BorderStroke(1.dp, if (highlighted) MorBilBlue.copy(alpha = 0.55f) else MorBilBorder),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineMedium,
                color = if (highlighted) MorBilSky else MorBilTextPrimary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MorBilTextSecondary,
            )
        }
    }
}

@Composable
private fun RsvpPlanCard(
    rsvp: EventRsvp,
    isGoing: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val category = EventCategory.fromRaw(rsvp.category)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MorBilCardBg,
        border = BorderStroke(1.dp, MorBilBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onOpen)
            .testTag("plan_card_${rsvp.eventId}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = categoryArtworkRes(category)),
                    contentDescription = rsvp.eventTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(78.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isGoing) MorBilBlue else MorBilSurfaceElevated,
                            border = BorderStroke(1.dp, if (isGoing) MorBilSky else MorBilBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (isGoing) Icons.Rounded.CheckCircle else Icons.Rounded.Bookmark,
                                    contentDescription = null,
                                    tint = if (isGoing) MorBilTextPrimary else MorBilSky,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = if (isGoing) "GOING · ${category.shortLabel.uppercase()}" else "SAVED · ${category.shortLabel.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MorBilTextPrimary,
                                )
                            }
                        }

                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("remove_plan_${rsvp.eventId}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove plan",
                                tint = MorBilTextSecondary,
                            )
                        }
                    }

                    Text(
                        text = rsvp.eventTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MorBilTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MorBilSky,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "${rsvp.dateLabel} · ${rsvp.timeLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MorBilTextPrimary,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MorBilTextSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "${rsvp.venue}, ${rsvp.neighborhood}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MorBilTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (!rsvp.bringingNote.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MorBilBgSecondary,
                    border = BorderStroke(1.dp, MorBilBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Note: ${rsvp.bringingNote}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MorBilSky,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
    }
}
