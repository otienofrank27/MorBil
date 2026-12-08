package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Festival
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DiscoveryEvent
import com.example.model.EventCategory
import com.example.model.EventRsvp
import com.example.model.RsvpStatus
import com.example.ui.theme.MorBilBgPrimary
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlue
import com.example.ui.theme.MorBilBlueTint
import com.example.ui.theme.MorBilBorder
import com.example.ui.theme.MorBilBorderAccent
import com.example.ui.theme.MorBilBorderSubtle
import com.example.ui.theme.MorBilCardBg
import com.example.ui.theme.MorBilGlassBg
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilSurfaceElevated
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

fun categoryIcon(category: EventCategory): ImageVector = when (category) {
    EventCategory.CONCERT -> Icons.Rounded.MusicNote
    EventCategory.FESTIVAL -> Icons.Rounded.Festival
    EventCategory.SOCIAL -> Icons.Rounded.Groups
    EventCategory.TALK -> Icons.Rounded.RecordVoiceOver
    EventCategory.MARKET -> Icons.Rounded.Storefront
}

@DrawableRes
fun categoryArtworkRes(category: EventCategory): Int = when (category) {
    EventCategory.CONCERT -> R.drawable.img_cat_concert
    EventCategory.FESTIVAL -> R.drawable.img_cat_festival
    EventCategory.SOCIAL -> R.drawable.img_cat_social
    EventCategory.TALK -> R.drawable.img_cat_talk
    EventCategory.MARKET -> R.drawable.img_cat_market
}

fun formatDistanceLabel(distanceKm: Double): String {
    return if (distanceKm < 1.0) {
        val meters = (distanceKm * 1000).toInt().coerceAtLeast(100)
        "${meters}m"
    } else if (distanceKm < 50.0) {
        String.format(Locale.US, "%.1f km", distanceKm)
    } else {
        "${distanceKm.toInt()} km"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventPosterCard(
    event: DiscoveryEvent,
    distanceKm: Double,
    rsvp: EventRsvp?,
    featured: Boolean = false,
    onCardClick: () -> Unit,
    onToggleGoing: () -> Unit,
    onToggleSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeStatus = rsvp?.let { RsvpStatus.fromRaw(it.status) }
    val goingSelected = activeStatus == RsvpStatus.GOING
    val savedSelected = activeStatus == RsvpStatus.SAVED

    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    val goingBg by animateColorAsState(
        targetValue = if (goingSelected) MorBilBlue else MorBilSurfaceElevated,
        animationSpec = tween(180),
        label = "goingBg",
    )
    val goingBorder by animateColorAsState(
        targetValue = if (goingSelected) MorBilSky else MorBilBorder,
        animationSpec = tween(180),
        label = "goingBorder",
    )
    val cardBorder by animateColorAsState(
        targetValue = when {
            isHovered -> MorBilSky.copy(alpha = 0.65f)
            featured || event.communityHosted -> MorBilBorderAccent
            else -> MorBilBorder
        },
        animationSpec = tween(160),
        label = "posterCardBorder",
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onCardClick,
            )
            .testTag("event_card_${event.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MorBilCardBg),
        border = BorderStroke(1.dp, cardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = if (featured) 4.dp else 0.dp),
    ) {
        Column {
                                                          
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            ) {
                Image(
                    painter = painterResource(id = categoryArtworkRes(event.category)),
                    contentDescription = "${event.title} photography",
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
                                    MorBilCardBg.copy(alpha = 0.72f),
                                    MorBilCardBg,
                                )
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MorBilGlassBg,
                            border = BorderStroke(1.dp, MorBilBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = categoryIcon(event.category),
                                    contentDescription = event.category.shortLabel,
                                    tint = MorBilSky,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = event.category.shortLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MorBilTextPrimary,
                                )
                            }
                        }

                        if (event.communityHosted) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MorBilBlue,
                            ) {
                                Text(
                                    text = "HOSTED IRL",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MorBilTextPrimary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                )
                            }
                        } else if (featured) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MorBilSky,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MorBilBgPrimary,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = "FEATURED",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MorBilBgPrimary,
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MorBilGlassBg,
                        border = BorderStroke(1.dp, MorBilBorder),
                    ) {
                        Text(
                            text = "${event.priceLabel} · ${formatDistanceLabel(distanceKm)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MorBilTextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                Text(
                    text = event.highlightPrompt,
                    style = MaterialTheme.typography.labelMedium,
                    color = MorBilSky,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = event.title,
                    style = if (featured) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    color = MorBilTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = event.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MorBilTextSecondary,
                    maxLines = if (featured) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Event time",
                            tint = MorBilSky,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "${event.dateLabel} · ${event.timeLabel}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MorBilTextPrimary,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = "Venue",
                            tint = MorBilTextSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "${event.venue}, ${event.neighborhood} · ${event.city}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MorBilTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (event.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        event.tags.take(3).forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MorBilSurfaceElevated,
                                border = BorderStroke(1.dp, MorBilBorderSubtle),
                            ) {
                                Text(
                                    text = "#$tag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MorBilTextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MorBilUserAvatar(name = event.hostName, size = 26.dp)
                        Text(
                            text = "${event.attendeeCount + if (goingSelected) 1 else 0} going · ${event.hostName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MorBilTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onToggleSave,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("save_event_${event.id}"),
                        ) {
                            Icon(
                                imageVector = if (savedSelected) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = if (savedSelected) "Remove bookmark" else "Save event",
                                tint = if (savedSelected) MorBilSky else MorBilTextSecondary,
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = goingBg,
                            border = BorderStroke(1.dp, goingBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onToggleGoing)
                                .testTag("going_button_${event.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = if (goingSelected) Icons.Rounded.CheckCircle else Icons.Rounded.EventAvailable,
                                    contentDescription = if (goingSelected) "Going" else "RSVP Going",
                                    tint = MorBilTextPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (goingSelected) "Going" else "Count me in",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MorBilTextPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrendingEventCompactCard(
    event: DiscoveryEvent,
    distanceKm: Double,
    rsvp: EventRsvp?,
    onClick: () -> Unit,
    onToggleGoing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val goingSelected = rsvp?.let { RsvpStatus.fromRaw(it.status) } == RsvpStatus.GOING

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MorBilCardBg),
        border = BorderStroke(1.dp, MorBilBorder),
        modifier = modifier
            .width(268.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("trending_card_${event.id}"),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            ) {
                Image(
                    painter = painterResource(id = categoryArtworkRes(event.category)),
                    contentDescription = event.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MorBilBgPrimary.copy(alpha = 0.25f),
                                    Color.Transparent,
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
                        .padding(10.dp),
                ) {
                    Text(
                        text = formatDistanceLabel(distanceKm),
                        style = MaterialTheme.typography.labelSmall,
                        color = MorBilSky,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MorBilGlassBg,
                    border = BorderStroke(1.dp, MorBilBorder),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                ) {
                    Text(
                        text = event.priceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MorBilTextPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MorBilTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${event.dateLabel} · ${event.venue}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MorBilTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${event.attendeeCount + if (goingSelected) 1 else 0} attending",
                        style = MaterialTheme.typography.labelMedium,
                        color = MorBilSky,
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (goingSelected) MorBilBlue else MorBilSurfaceElevated,
                        border = BorderStroke(1.dp, if (goingSelected) MorBilSky else MorBilBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onToggleGoing),
                    ) {
                        Text(
                            text = if (goingSelected) "Going" else "RSVP",
                            style = MaterialTheme.typography.labelMedium,
                            color = MorBilTextPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HostCollectiveCard(
    hostName: String,
    cityName: String,
    eventCount: Int,
    category: EventCategory,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MorBilBlueTint else MorBilCardBg,
        border = BorderStroke(1.dp, if (selected) MorBilSky else MorBilBorder),
        modifier = modifier
            .width(214.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("collective_card_${hostName.lowercase().replace(" ", "_")}"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MorBilUserAvatar(
                name = hostName,
                size = 40.dp,
                highlightBorder = selected,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = hostName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MorBilTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$cityName · $eventCount ${if (eventCount == 1) "event" else "events"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) MorBilSky else MorBilTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = categoryIcon(category),
                contentDescription = null,
                tint = MorBilSky,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
fun NearbyRadarMapCard(
    events: List<DiscoveryEvent>,
    anchorLat: Double,
    anchorLon: Double,
    hubLabel: String,
    usingGps: Boolean,
    onOpenEvent: (DiscoveryEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mapEvents = remember(events) { events.take(5) }
    var focusedEventId by remember(mapEvents) { mutableStateOf(mapEvents.firstOrNull()?.id) }
    val focusedEvent = mapEvents.firstOrNull { it.id == focusedEventId } ?: mapEvents.firstOrNull()

    val maxSpan = remember(mapEvents, anchorLat, anchorLon) {
        val latSpan = mapEvents.maxOfOrNull { abs(it.latitude - anchorLat) } ?: 0.04
        val lonSpan = mapEvents.maxOfOrNull { abs(it.longitude - anchorLon) } ?: 0.04
        max(0.025, max(latSpan, lonSpan) * 1.35)
    }

    MorBilGlassCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MorBilCardBg,
        borderColor = MorBilBorder,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
    ) {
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
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (usingGps) "Live GPS Discovery Radar" else "$hubLabel Coordinate Map",
                    style = MaterialTheme.typography.titleMedium,
                    color = MorBilTextPrimary,
                )
            }
            Text(
                text = "${mapEvents.size} nearby pins",
                style = MaterialTheme.typography.labelMedium,
                color = MorBilSky,
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(178.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MorBilBgPrimary)
                .border(1.dp, MorBilBorderSubtle, RoundedCornerShape(16.dp)),
        ) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val centerX = w / 2f
            val centerY = h / 2f

            Canvas(modifier = Modifier.fillMaxSize()) {
                val gridStep = 28.dp.toPx()
                var x = gridStep
                while (x < size.width) {
                    drawLine(
                        color = MorBilBorderSubtle,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1f,
                    )
                    x += gridStep
                }
                var y = gridStep
                while (y < size.height) {
                    drawLine(
                        color = MorBilBorderSubtle,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f,
                    )
                    y += gridStep
                }

                listOf(0.18f, 0.34f, 0.48f).forEach { factor ->
                    drawCircle(
                        color = MorBilBlue.copy(alpha = 0.24f),
                        radius = size.minDimension * factor,
                        center = Offset(size.width / 2f, size.height / 2f),
                        style = Stroke(width = 1.2.dp.toPx()),
                    )
                }

                drawCircle(
                    color = MorBilSky.copy(alpha = 0.25f),
                    radius = 16.dp.toPx(),
                    center = Offset(size.width / 2f, size.height / 2f),
                )
                drawCircle(
                    color = MorBilSky,
                    radius = 6.dp.toPx(),
                    center = Offset(size.width / 2f, size.height / 2f),
                )
            }

            mapEvents.forEach { evt ->
                val normX = ((evt.longitude - anchorLon) / maxSpan).toFloat().coerceIn(-0.85f, 0.85f)
                val normY = (-(evt.latitude - anchorLat) / maxSpan).toFloat().coerceIn(-0.8f, 0.8f)
                val px = (centerX + normX * (w * 0.42f)).roundToInt()
                val py = (centerY + normY * (h * 0.40f)).roundToInt()
                val isSelected = evt.id == focusedEvent?.id

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) MorBilBlue else MorBilSurfaceElevated,
                    border = BorderStroke(1.5.dp, if (isSelected) MorBilTextPrimary else MorBilSky),
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (px - 44).coerceIn(8, (w - 96).toInt().coerceAtLeast(8)),
                                y = (py - 28).coerceIn(8, (h - 60).toInt().coerceAtLeast(8)),
                            )
                        }
                        .clip(RoundedCornerShape(50))
                        .clickable { focusedEventId = evt.id }
                        .testTag("map_pin_${evt.id}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = categoryIcon(evt.category),
                            contentDescription = evt.title,
                            tint = if (isSelected) MorBilTextPrimary else MorBilSky,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = formatDistanceLabel(evt.distanceKmFrom(anchorLat, anchorLon)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MorBilTextPrimary,
                        )
                    }
                }
            }
        }

        if (focusedEvent != null) {
            AnimatedContent(
                targetState = focusedEvent,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "mapSelection",
            ) { selected ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MorBilBgSecondary,
                    border = BorderStroke(1.dp, MorBilBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenEvent(selected) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = selected.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = MorBilTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${selected.venue} · ${selected.dateLabel} · ${formatDistanceLabel(selected.distanceKmFrom(anchorLat, anchorLon))}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MorBilTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Open event",
                            tint = MorBilSky,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
