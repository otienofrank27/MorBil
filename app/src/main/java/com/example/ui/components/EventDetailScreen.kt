package com.example.ui.components

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DiscoveryEvent
import com.example.model.EventRsvp
import com.example.model.GatheringNote
import com.example.model.RsvpStatus
import com.example.model.UiState
import com.example.ui.theme.MorBilBgPrimary
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlue
import com.example.ui.theme.MorBilBlueTint
import com.example.ui.theme.MorBilBorder
import com.example.ui.theme.MorBilCardBg
import com.example.ui.theme.MorBilError
import com.example.ui.theme.MorBilGlassBg
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilSurfaceElevated
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventDetailScreen(
    event: DiscoveryEvent,
    distanceKm: Double,
    rsvp: EventRsvp?,
    currentUserId: String,
    notesState: UiState<List<GatheringNote>>,
    onBack: () -> Unit,
    onToggleGoing: () -> Unit,
    onToggleSave: () -> Unit,
    onSaveBringingNote: (RsvpStatus, String) -> Unit,
    onPostGatheringNote: (String) -> Unit,
    onCancelGathering: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val activeStatus = rsvp?.let { RsvpStatus.fromRaw(it.status) }
    var bringingNoteInput by remember(event.id, rsvp?.bringingNote) {
        mutableStateOf(rsvp?.bringingNote.orEmpty())
    }
    var boardNoteInput by remember(event.id) { mutableStateOf("") }

    val goingBg by animateColorAsState(
        targetValue = if (activeStatus == RsvpStatus.GOING) MorBilBlue else MorBilSurfaceElevated,
        animationSpec = tween(180),
        label = "detailGoingBg",
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MorBilBgPrimary,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .widthIn(max = 760.dp)
                    .align(Alignment.TopCenter)
                    .navigationBarsPadding(),
            ) {
                                                                 
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                ) {
                    Image(
                        painter = painterResource(id = categoryArtworkRes(event.category)),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MorBilBgPrimary.copy(alpha = 0.55f),
                                        MorBilBgPrimary.copy(alpha = 0.25f),
                                        MorBilBgPrimary.copy(alpha = 0.88f),
                                        MorBilBgPrimary,
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MorBilGlassBg,
                                border = BorderStroke(1.dp, MorBilBorder),
                            ) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("detail_back_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = MorBilTextPrimary,
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MorBilGlassBg,
                                border = BorderStroke(1.dp, MorBilBorder),
                            ) {
                                IconButton(
                                    onClick = {
                                        val shareText = buildString {
                                            append("${event.title} (${event.dateLabel} · ${event.timeLabel})\n")
                                            append("Where: ${event.venue}, ${event.neighborhood}, ${event.city}\n")
                                            append("Details: ${event.highlightPrompt}\n")
                                            append("Found on MorBil IRL")
                                        }
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                            type = "text/plain"
                                        }
                                        context.startActivity(
                                            Intent.createChooser(
                                                sendIntent,
                                                context.getString(R.string.share_event_chooser),
                                            )
                                        )
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("detail_share_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "Share event",
                                        tint = MorBilTextPrimary,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(42.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MorBilBlue,
                            ) {
                                Text(
                                    text = "${event.category.displayName.uppercase()} · ${event.priceLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MorBilTextPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                            if (event.communityHosted) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MorBilGlassBg,
                                    border = BorderStroke(1.dp, MorBilSky),
                                ) {
                                    Text(
                                        text = "HOSTED IRL",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MorBilSky,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Text(
                            text = event.title,
                            style = MaterialTheme.typography.displaySmall,
                            color = MorBilTextPrimary,
                        )

                        Spacer(Modifier.height(10.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MorBilUserAvatar(name = event.hostName, size = 30.dp)
                            Text(
                                text = "Hosted by ${event.hostName} · ${event.attendeeCount + if (activeStatus == RsvpStatus.GOING) 1 else 0} attending · ${formatDistanceLabel(distanceKm)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MorBilTextSecondary,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                                            
                    MorBilGlassCard(
                        containerColor = MorBilCardBg,
                        borderColor = MorBilBorder,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MorBilSky,
                            )
                            Column {
                                Text(
                                    text = event.dateLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MorBilTextPrimary,
                                )
                                Text(
                                    text = event.timeLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MorBilTextSecondary,
                                )
                            }
                        }
                        HorizontalDivider(color = MorBilBorder)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MorBilBlue,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = event.venue,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MorBilTextPrimary,
                                )
                                Text(
                                    text = "${event.neighborhood}, ${event.city}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MorBilTextSecondary,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MorBilBlueTint,
                                border = BorderStroke(1.dp, MorBilBorder),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Groups,
                                        contentDescription = null,
                                        tint = MorBilSky,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "${event.attendeeCount + if (activeStatus == RsvpStatus.GOING) 1 else 0}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MorBilSky,
                                    )
                                }
                            }
                        }
                    }

                                   
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = onToggleGoing,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("detail_going_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (activeStatus == RsvpStatus.GOING) MorBilSky else MorBilBorder,
                            ),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = goingBg,
                                contentColor = MorBilTextPrimary,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (activeStatus == RsvpStatus.GOING) "Going!" else "I'm Going",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }

                        OutlinedButton(
                            onClick = onToggleSave,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("detail_save_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (activeStatus == RsvpStatus.SAVED) MorBilSky else MorBilBorder,
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (activeStatus == RsvpStatus.SAVED) MorBilBlueTint else MorBilCardBg,
                                contentColor = MorBilTextPrimary,
                            ),
                        ) {
                            Icon(
                                imageVector = if (activeStatus == RsvpStatus.SAVED) {
                                    Icons.Rounded.Bookmark
                                } else {
                                    Icons.Rounded.BookmarkBorder
                                },
                                contentDescription = null,
                                tint = if (activeStatus == RsvpStatus.SAVED) MorBilSky else MorBilTextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (activeStatus == RsvpStatus.SAVED) "Saved" else "Interested",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }

                                    
                    MorBilGlassCard(
                        containerColor = MorBilBgSecondary,
                        borderColor = MorBilBorder,
                    ) {
                        Text(
                            text = "About this gathering",
                            style = MaterialTheme.typography.titleLarge,
                            color = MorBilTextPrimary,
                        )
                        Text(
                            text = event.description,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MorBilTextSecondary,
                        )
                        if (event.tags.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                event.tags.forEach { tag ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MorBilSurfaceElevated,
                                        border = BorderStroke(1.dp, MorBilBorder),
                                    ) {
                                        Text(
                                            text = "#$tag",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MorBilSky,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                                                    
                    MorBilGlassCard(
                        containerColor = MorBilCardBg,
                        borderColor = MorBilBorder,
                    ) {
                        Text(
                            text = "Your personal plan note",
                            style = MaterialTheme.typography.titleMedium,
                            color = MorBilTextPrimary,
                        )
                        Text(
                            text = "Jot down what to bring (e.g., \"Bringing 2 records for the swap crate\") or meetup instructions.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MorBilTextSecondary,
                        )
                        MorBilTextField(
                            value = bringingNoteInput,
                            onValueChange = { if (it.length <= 240) bringingNoteInput = it },
                            label = "Note or item to bring",
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_bringing_note_input"),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            MorBilPrimaryButton(
                                text = "Save Note to Plan",
                                enabled = bringingNoteInput.isNotBlank(),
                                onClick = {
                                    onSaveBringingNote(
                                        activeStatus ?: RsvpStatus.GOING,
                                        bringingNoteInput,
                                    )
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("detail_save_note_button"),
                            )
                        }
                    }

                                                            
                    if (event.communityHosted) {
                        MorBilGlassCard(
                            containerColor = MorBilCardBg,
                            borderColor = MorBilBorder,
                            contentPadding = PaddingValues(18.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = "Gathering Check-In Board",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MorBilTextPrimary,
                                    )
                                    Text(
                                        text = "Live updates & coordination with guests",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MorBilTextSecondary,
                                    )
                                }
                            }

                            when (notesState) {
                                is UiState.Loading -> {
                                    Text(
                                        text = "Loading check-in messages...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MorBilTextSecondary,
                                    )
                                }
                                is UiState.Error -> {
                                    MorBilErrorBanner(message = notesState.message)
                                }
                                is UiState.Success -> {
                                    if (notesState.data.isEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MorBilBgSecondary,
                                            border = BorderStroke(1.dp, MorBilBorder),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = "No check-in messages yet. Drop a welcome note or meeting landmark tip!",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MorBilTextSecondary,
                                                modifier = Modifier.padding(14.dp),
                                            )
                                        }
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            notesState.data.forEach { note ->
                                                val isMine = note.authorId == currentUserId
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                                                    verticalAlignment = Alignment.Bottom,
                                                ) {
                                                    if (!isMine) {
                                                        MorBilUserAvatar(name = note.authorName, size = 28.dp)
                                                        Spacer(Modifier.width(8.dp))
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(
                                                            topStart = 16.dp,
                                                            topEnd = 16.dp,
                                                            bottomStart = if (isMine) 16.dp else 4.dp,
                                                            bottomEnd = if (isMine) 4.dp else 16.dp,
                                                        ),
                                                        color = if (isMine) MorBilBlueTint else MorBilSurfaceElevated,
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (isMine) MorBilBlue.copy(alpha = 0.5f) else MorBilBorder,
                                                        ),
                                                        modifier = Modifier.widthIn(max = 360.dp),
                                                    ) {
                                                        Column(
                                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                                        ) {
                                                            Text(
                                                                text = if (isMine) "You" else note.authorName,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MorBilSky,
                                                                fontWeight = FontWeight.Bold,
                                                            )
                                                            Text(
                                                                text = note.body,
                                                                style = MaterialTheme.typography.bodyMedium,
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

                            if (event.status != "CANCELLED") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = boardNoteInput,
                                        onValueChange = { if (it.length <= 280) boardNoteInput = it },
                                        placeholder = { Text("Send a check-in message...") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        colors = morBilTextFieldColors(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("gathering_note_input"),
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = if (boardNoteInput.isNotBlank()) MorBilBlue else MorBilSurfaceElevated,
                                        border = BorderStroke(1.dp, MorBilBorder),
                                    ) {
                                        IconButton(
                                            onClick = {
                                                onPostGatheringNote(boardNoteInput)
                                                boardNoteInput = ""
                                            },
                                            enabled = boardNoteInput.isNotBlank(),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("post_gathering_note_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                                contentDescription = "Post update",
                                                tint = MorBilTextPrimary,
                                            )
                                        }
                                    }
                                }
                            }

                            if (event.hostId == currentUserId && event.status != "CANCELLED") {
                                HorizontalDivider(color = MorBilBorder)
                                TextButton(
                                    onClick = onCancelGathering,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("cancel_gathering_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Cancel,
                                        contentDescription = null,
                                        tint = MorBilError,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Cancel this gathering",
                                        color = MorBilError,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
