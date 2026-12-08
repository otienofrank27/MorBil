package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.auth.RecoveryCodesGrid
import com.example.auth.SixDigitCodeField
import com.example.data.MorBilSecurityService
import com.example.data.SupabaseAuthService
import com.example.model.LoginActivityEntry
import com.example.model.SecurityDetails
import com.example.model.SecurityInputValidator
import com.example.model.TrackedSession
import com.example.ui.components.MorBilErrorBanner
import com.example.ui.components.MorBilGlassCard
import com.example.ui.components.MorBilPrimaryButton
import com.example.ui.components.MorBilSecondaryButton
import com.example.ui.theme.MorBilBgPrimary
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlueTint
import com.example.ui.theme.MorBilBorder
import com.example.ui.theme.MorBilBorderAccent
import com.example.ui.theme.MorBilError
import com.example.ui.theme.MorBilErrorContainer
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilSurfaceElevated
import com.example.ui.theme.MorBilTextMuted
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun SecurityCenterScreen(
    email: String,
    securityService: MorBilSecurityService,
    authService: SupabaseAuthService,
    onBack: () -> Unit,
    onSignedOut: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var details by remember { mutableStateOf<SecurityDetails?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isActionBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    var showRegeneratePanel by remember { mutableStateOf(false) }
    var regenTotpCode by remember { mutableStateOf("") }
    var freshRecoveryCodes by remember { mutableStateOf<List<String>?>(null) }

    fun loadDetails() {
        scope.launch {
            isLoading = true
            errorMessage = null
            val res = securityService.fetchSecurityDetails()
            isLoading = false
            res.onSuccess { details = it }
                .onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Unable to load security details."
                }
        }
    }

    LaunchedEffect(Unit) {
        loadDetails()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MorBilBgPrimary),
    ) {
        val maxContentWidth = if (maxWidth >= 780.dp) 900.dp else 660.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .widthIn(max = maxContentWidth)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("security_center_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to profile",
                            tint = MorBilTextPrimary,
                        )
                    }
                    Column {
                        Text(
                            text = "Account Security & 2FA",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MorBilTextPrimary,
                        )
                        Text(
                            text = email.ifBlank { "Protected Account" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MorBilSky,
                        )
                    }
                }

                IconButton(
                    enabled = !isLoading && !isActionBusy,
                    onClick = { loadDetails() },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh security status",
                        tint = MorBilSky,
                    )
                }
            }

            if (infoMessage != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MorBilBlueTint,
                    border = BorderStroke(1.dp, MorBilBorderAccent),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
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
                            text = infoMessage!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MorBilTextPrimary,
                        )
                    }
                }
            }

            if (errorMessage != null) {
                MorBilErrorBanner(message = errorMessage!!)
            }

            if (isLoading && details == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MorBilSky)
                }
            } else if (details != null) {
                val activeDetails = details!!
                val status = activeDetails.status

                if (status.suspiciousAlertActive && !status.suspiciousAlertMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MorBilErrorContainer,
                        border = BorderStroke(1.dp, MorBilError.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = "Suspicious activity warning",
                                    tint = MorBilError,
                                )
                                Text(
                                    text = "Suspicious Activity Alert",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MorBilTextPrimary,
                                )
                            }
                            Text(
                                text = status.suspiciousAlertMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MorBilTextPrimary,
                            )
                            TextButton(
                                enabled = !isActionBusy,
                                onClick = {
                                    scope.launch {
                                        isActionBusy = true
                                        securityService.dismissSuspiciousAlert()
                                            .onSuccess {
                                                infoMessage = "Security alert acknowledged."
                                                loadDetails()
                                            }
                                            .onFailure { errorMessage = it.localizedMessage }
                                        isActionBusy = false
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Text("Confirm Activity Was Me", color = MorBilSky)
                            }
                        }
                    }
                }

                // 1. Verification & Recovery Overview Card
                MorBilGlassCard(borderColor = MorBilBorderAccent) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MorBilSky,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Protection Status",
                            style = MaterialTheme.typography.titleMedium,
                            color = MorBilTextPrimary,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SecurityStatusTile(
                            label = "Email OTP",
                            value = if (status.emailVerified) "Verified" else "Pending",
                            modifier = Modifier.weight(1f),
                        )
                        SecurityStatusTile(
                            label = "Authenticator",
                            value = if (status.totpEnrolled) "Active" else "Required",
                            modifier = Modifier.weight(1f),
                        )
                        SecurityStatusTile(
                            label = "Recovery Codes",
                            value = "${status.recoveryCodesRemaining} left",
                            modifier = Modifier.weight(1f),
                        )
                    }

                    HorizontalDivider(color = MorBilBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MorBilSecondaryButton(
                            text = if (showRegeneratePanel) "Cancel Codes" else "Regenerate Codes",
                            leadingIcon = Icons.Rounded.Key,
                            enabled = !isActionBusy,
                            onClick = {
                                showRegeneratePanel = !showRegeneratePanel
                                freshRecoveryCodes = null
                                regenTotpCode = ""
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("security_regen_recovery_button"),
                        )
                        MorBilSecondaryButton(
                            text = "Password Reset",
                            leadingIcon = Icons.Rounded.LockReset,
                            enabled = !isActionBusy && email.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    isActionBusy = true
                                    authService.recoverPassword(email)
                                        .onSuccess {
                                            infoMessage = "Password reset instructions sent to $email."
                                        }
                                        .onFailure { errorMessage = it.localizedMessage }
                                    isActionBusy = false
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("security_password_reset_button"),
                        )
                    }

                    if (showRegeneratePanel) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MorBilBgSecondary,
                            border = BorderStroke(1.dp, MorBilBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (freshRecoveryCodes == null) {
                                    Text(
                                        text = "Confirm with your 6-digit authenticator code to replace old recovery codes with 10 fresh ones:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MorBilTextSecondary,
                                    )
                                    SixDigitCodeField(
                                        value = regenTotpCode,
                                        onValueChange = { regenTotpCode = it },
                                    )
                                    MorBilPrimaryButton(
                                        text = "Generate New Recovery Codes",
                                        isLoading = isActionBusy,
                                        enabled = regenTotpCode.length == 6,
                                        onClick = {
                                            scope.launch {
                                                isActionBusy = true
                                                errorMessage = null
                                                securityService.regenerateRecoveryCodes(regenTotpCode)
                                                    .onSuccess { codes ->
                                                        freshRecoveryCodes = codes
                                                        regenTotpCode = ""
                                                        loadDetails()
                                                    }
                                                    .onFailure { errorMessage = it.localizedMessage }
                                                isActionBusy = false
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    val newCodes = freshRecoveryCodes!!
                                    Text(
                                        text = "Save these new single-use recovery codes now — previous codes are revoked.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MorBilSky,
                                    )
                                    RecoveryCodesGrid(codes = newCodes)
                                    MorBilSecondaryButton(
                                        text = "Copy All New Recovery Codes",
                                        leadingIcon = Icons.Rounded.ContentCopy,
                                        onClick = {
                                            clipboard.setText(AnnotatedString(newCodes.joinToString("\n")))
                                            infoMessage = "New recovery codes copied to clipboard."
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Tracked Devices & Sessions
                val activeSessions = activeDetails.sessions.filter { it.isActive }
                MorBilGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Devices,
                                contentDescription = null,
                                tint = MorBilSky,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Active Devices (${activeSessions.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MorBilTextPrimary,
                            )
                        }
                    }

                    activeSessions.forEach { session ->
                        SessionDeviceRow(
                            session = session,
                            enabled = !isActionBusy,
                            onRevoke = {
                                scope.launch {
                                    isActionBusy = true
                                    securityService.revokeSession(session.id)
                                        .onSuccess { revokedCurrent ->
                                            if (revokedCurrent) {
                                                onSignedOut()
                                            } else {
                                                infoMessage = "Signed out ${session.deviceName}."
                                                loadDetails()
                                            }
                                        }
                                        .onFailure { errorMessage = it.localizedMessage }
                                    isActionBusy = false
                                }
                            },
                        )
                    }

                    if (activeSessions.size > 1) {
                        MorBilSecondaryButton(
                            text = "Log Out All Other Devices",
                            enabled = !isActionBusy,
                            onClick = {
                                scope.launch {
                                    isActionBusy = true
                                    securityService.revokeAllSessions(includeCurrent = false)
                                        .onSuccess {
                                            infoMessage = "Signed out all other devices."
                                            loadDetails()
                                        }
                                        .onFailure { errorMessage = it.localizedMessage }
                                    isActionBusy = false
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("security_logout_other_devices_button"),
                        )
                    }

                    MorBilSecondaryButton(
                        text = "Log Out From All Devices (Including This One)",
                        leadingIcon = Icons.AutoMirrored.Rounded.Logout,
                        enabled = !isActionBusy,
                        onClick = {
                            scope.launch {
                                isActionBusy = true
                                securityService.revokeAllSessions(includeCurrent = true)
                                    .onSuccess { onSignedOut() }
                                    .onFailure {
                                        errorMessage = it.localizedMessage
                                        isActionBusy = false
                                    }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("security_logout_all_devices_button"),
                    )
                }

                // 3. Login & Security Activity History
                MorBilGlassCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MorBilSky,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Recent Security Activity",
                            style = MaterialTheme.typography.titleMedium,
                            color = MorBilTextPrimary,
                        )
                    }

                    if (activeDetails.activities.isEmpty()) {
                        Text(
                            text = "No security events recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MorBilTextSecondary,
                        )
                    } else {
                        activeDetails.activities.forEach { entry ->
                            ActivityRow(entry = entry)
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun SecurityStatusTile(
    label: String,
    value: String,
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
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = MorBilSky,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MorBilTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SessionDeviceRow(
    session: TrackedSession,
    enabled: Boolean,
    onRevoke: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MorBilBgSecondary,
        border = BorderStroke(
            1.dp,
            if (session.suspicious) MorBilError.copy(alpha = 0.6f)
            else if (session.isCurrent) MorBilBorderAccent
            else MorBilBorder,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhoneAndroid,
                    contentDescription = null,
                    tint = if (session.suspicious) MorBilError else MorBilSky,
                    modifier = Modifier.size(22.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = session.deviceName,
                            style = MaterialTheme.typography.labelLarge,
                            color = MorBilTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (session.isCurrent) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MorBilBlueTint,
                            ) {
                                Text(
                                    text = "This device",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MorBilSky,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    val metaLine = buildString {
                        if (session.osVersion.isNotBlank()) append(session.osVersion)
                        if (!session.ipPrefix.isNullOrBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(session.ipPrefix)
                        }
                        val lastSeen = formatUtcTimestamp(session.lastActiveAtIso)
                        if (lastSeen.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(lastSeen)
                        }
                    }
                    Text(
                        text = metaLine.ifBlank { "Active session" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MorBilTextSecondary,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            TextButton(
                enabled = enabled,
                onClick = onRevoke,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text(
                    text = if (session.isCurrent) "Log Out" else "Revoke",
                    style = MaterialTheme.typography.labelLarge,
                    color = MorBilError,
                )
            }
        }
    }
}

@Composable
private fun ActivityRow(entry: LoginActivityEntry) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (entry.suspicious) MorBilErrorContainer.copy(alpha = 0.65f) else MorBilSurfaceElevated.copy(alpha = 0.65f),
        border = BorderStroke(
            1.dp,
            if (entry.suspicious) MorBilError.copy(alpha = 0.55f) else MorBilBorder,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (entry.suspicious) Icons.Rounded.WarningAmber else Icons.Rounded.Security,
                contentDescription = null,
                tint = if (entry.suspicious) MorBilError else MorBilSky,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(16.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MorBilTextPrimary,
                )
                val ts = formatUtcTimestamp(entry.createdAtIso)
                Text(
                    text = buildString {
                        if (entry.deviceName.isNotBlank()) append(entry.deviceName)
                        if (ts.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(ts)
                        }
                    }.ifBlank { entry.eventType },
                    style = MaterialTheme.typography.labelSmall,
                    color = MorBilTextMuted,
                )
            }
        }
    }
}

private fun formatUtcTimestamp(rawIso: String?): String {
    val clean = rawIso?.take(19) ?: return ""
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val date = parser.parse(clean) ?: return ""
        val out = SimpleDateFormat("MMM d, HH:mm", Locale.US)
        out.format(date)
    }.getOrDefault("")
}
