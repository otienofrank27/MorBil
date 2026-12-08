package com.example.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.MorBilSecurityService
import com.example.model.SecurityInputValidator
import com.example.model.SecurityStatus
import com.example.model.TotpEnrollmentChallenge
import com.example.ui.components.MorBilErrorBanner
import com.example.ui.components.MorBilGlassCard
import com.example.ui.components.MorBilPrimaryButton
import com.example.ui.components.MorBilSecondaryButton
import com.example.ui.components.TotpQrCodeCard
import com.example.ui.components.morBilTextFieldColors
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlue
import com.example.ui.theme.MorBilBlueTint
import com.example.ui.theme.MorBilBorder
import com.example.ui.theme.MorBilBorderAccent
import com.example.ui.theme.MorBilCardBg
import com.example.ui.theme.MorBilError
import com.example.ui.theme.MorBilErrorContainer
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilSurfaceElevated
import com.example.ui.theme.MorBilTextMuted
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun EmailOtpVerificationScreen(
    email: String,
    securityService: MorBilSecurityService,
    sendInitialOtpOnAppear: Boolean,
    onVerified: () -> Unit,
    onSignOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var otpCode by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var isVerifying by remember { mutableStateOf(false) }
    var cooldownSeconds by remember { mutableIntStateOf(0) }
    var expirySeconds by remember { mutableIntStateOf(600) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var initialSendTriggered by remember { mutableStateOf(false) }

    fun triggerSendOtp(isResend: Boolean) {
        scope.launch {
            isSending = true
            errorMessage = null
            if (isResend) infoMessage = null
            val res = securityService.sendEmailOtp(
                pendingEmail = email,
                forceResend = isResend,
            )
            isSending = false
            res.onSuccess { dispatch ->
                expirySeconds = dispatch.expiresInSeconds
                cooldownSeconds = dispatch.cooldownSeconds
                infoMessage = if (isResend) {
                    "A new 6-digit verification code has been sent to $email."
                } else {
                    "We sent a 6-digit verification code to $email."
                }
            }.onFailure { err ->
                val apiErr = err as? com.example.data.SupabaseApiException
                val retryAfter = apiErr?.retryAfterSeconds
                if (retryAfter != null && retryAfter > 0) {
                    cooldownSeconds = maxOf(cooldownSeconds, retryAfter)
                }
                if (!isResend && apiErr?.statusCode == 429 && retryAfter != null) {
                    infoMessage = "A 6-digit verification code was already sent to $email. You can request another in ${retryAfter}s."
                    errorMessage = null
                } else {
                    errorMessage = err.localizedMessage ?: "Unable to send verification code right now."
                }
            }
        }
    }

    LaunchedEffect(sendInitialOtpOnAppear, email) {
        if (!initialSendTriggered) {
            initialSendTriggered = true
            if (sendInitialOtpOnAppear) {
                triggerSendOtp(isResend = false)
            } else {
                infoMessage = "Enter the 6-digit verification code sent to $email, or tap Resend Code."
            }
        }
    }

    LaunchedEffect(cooldownSeconds) {
        while (cooldownSeconds > 0) {
            delay(1000L)
            cooldownSeconds -= 1
        }
    }

    LaunchedEffect(expirySeconds) {
        while (expirySeconds > 0) {
            delay(1000L)
            expirySeconds -= 1
        }
    }

    fun submitOtp() {
        val err = SecurityInputValidator.validateSixDigitCode(otpCode, "email verification code")
        if (err != null) {
            errorMessage = err
            return
        }
        scope.launch {
            isVerifying = true
            errorMessage = null
            val res = securityService.verifyEmailOtp(otp = otpCode, pendingEmail = email)
            isVerifying = false
            res.onSuccess {
                otpCode = ""
                onVerified()
            }.onFailure { e ->
                errorMessage = e.localizedMessage ?: "Verification failed. Please check the code."
            }
        }
    }

    SecurityGateScaffold {
        MorBilGlassCard(
            containerColor = MorBilCardBg,
            borderColor = MorBilBorderAccent,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MorBilBlueTint,
                    border = BorderStroke(1.dp, MorBilBorderAccent),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MarkEmailRead,
                        contentDescription = null,
                        tint = MorBilSky,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Verify your email",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MorBilTextPrimary,
                    )
                    Text(
                        text = "Step 1 of 2 · Security verification",
                        style = MaterialTheme.typography.labelMedium,
                        color = MorBilSky,
                    )
                }
            }

            Text(
                text = "Enter the 6-digit verification code sent to $email. You must confirm your email before configuring two-factor authentication.",
                style = MaterialTheme.typography.bodyMedium,
                color = MorBilTextSecondary,
            )

            SixDigitCodeField(
                value = otpCode,
                onValueChange = {
                    otpCode = SecurityInputValidator.normalizeOtpDigits(it)
                    errorMessage = null
                },
                modifier = Modifier.testTag("otp_code_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val mins = expirySeconds / 60
                val secs = expirySeconds % 60
                Text(
                    text = if (expirySeconds > 0) {
                        "Expires in %02d:%02d".format(mins, secs)
                    } else {
                        "Code expired — request a new one"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (expirySeconds > 0) MorBilTextSecondary else MorBilError,
                )

                TextButton(
                    enabled = cooldownSeconds == 0 && !isSending && !isVerifying,
                    onClick = { triggerSendOtp(isResend = true) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("otp_resend_button"),
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = MorBilSky,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = if (cooldownSeconds > 0) {
                            "Resend (${cooldownSeconds}s)"
                        } else {
                            "Resend Code"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (cooldownSeconds == 0) MorBilSky else MorBilTextMuted,
                    )
                }
            }

            if (infoMessage != null) {
                SecurityInfoBanner(message = infoMessage!!)
            }
            if (errorMessage != null) {
                MorBilErrorBanner(
                    message = errorMessage!!,
                    modifier = Modifier.testTag("otp_error_banner"),
                )
            }

            MorBilPrimaryButton(
                text = "Verify Email",
                leadingIcon = Icons.Rounded.CheckCircle,
                isLoading = isVerifying,
                enabled = !isSending && otpCode.length == 6,
                onClick = ::submitOtp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("otp_verify_button"),
            )

            HorizontalDivider(color = MorBilBorder)

            MorBilSecondaryButton(
                text = "Log Out",
                leadingIcon = Icons.AutoMirrored.Rounded.Logout,
                enabled = !isVerifying,
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("otp_sign_out_button"),
            )
        }
    }
}

@Composable
fun MandatoryTwoFactorSetupScreen(
    email: String,
    securityService: MorBilSecurityService,
    onSetupFinished: () -> Unit,
    onSignOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var challenge by remember { mutableStateOf<TotpEnrollmentChallenge?>(null) }
    var isLoadingSetup by remember { mutableStateOf(true) }
    var totpCode by remember { mutableStateOf("") }
    var isConfirming by remember { mutableStateOf(false) }
    var recoveryCodes by remember { mutableStateOf<List<String>?>(null) }
    var savedCodesConfirmed by remember { mutableStateOf(false) }
    var copiedSecretFeedback by remember { mutableStateOf(false) }
    var copiedRecoveryFeedback by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun loadSetupChallenge() {
        scope.launch {
            isLoadingSetup = true
            errorMessage = null
            val res = securityService.startTotpEnrollment()
            isLoadingSetup = false
            res.onSuccess { challenge = it }
                .onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Failed to initialize 2FA setup."
                }
        }
    }

    LaunchedEffect(Unit) {
        loadSetupChallenge()
    }

    fun confirmEnrollment() {
        val err = SecurityInputValidator.validateSixDigitCode(totpCode, "authenticator code")
        if (err != null) {
            errorMessage = err
            return
        }
        scope.launch {
            isConfirming = true
            errorMessage = null
            val res = securityService.confirmTotpEnrollment(totpCode)
            isConfirming = false
            res.onSuccess { confirmation ->
                totpCode = ""
                                                                                                    
                challenge = null
                if (confirmation.recoveryCodes.isEmpty()) {
                    onSetupFinished()
                } else {
                    recoveryCodes = confirmation.recoveryCodes
                }
            }.onFailure { e ->
                errorMessage = e.localizedMessage ?: "Could not verify authenticator code."
            }
        }
    }

    SecurityGateScaffold {
        MorBilGlassCard(
            containerColor = MorBilCardBg,
            borderColor = MorBilBorderAccent,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MorBilBlueTint,
                    border = BorderStroke(1.dp, MorBilBorderAccent),
                ) {
                    Icon(
                        imageVector = if (recoveryCodes == null) Icons.Rounded.QrCode2 else Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = MorBilSky,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (recoveryCodes == null) {
                            "Set up Authenticator 2FA"
                        } else {
                            "Save Your Recovery Codes"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        color = MorBilTextPrimary,
                    )
                    Text(
                        text = "Step 2 of 2 · Mandatory account protection",
                        style = MaterialTheme.typography.labelMedium,
                        color = MorBilSky,
                    )
                }
            }

            if (recoveryCodes == null) {
                Text(
                    text = "Scan the QR code below with Google Authenticator, Microsoft Authenticator, or any TOTP app for $email.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MorBilTextSecondary,
                )

                if (isLoadingSetup) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MorBilSky)
                    }
                } else if (challenge != null) {
                    val activeChallenge = challenge!!
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        TotpQrCodeCard(
                            otpauthUri = activeChallenge.otpauthUri,
                            size = 200.dp,
                            modifier = Modifier.testTag("totp_qr_code"),
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MorBilBgSecondary,
                        border = BorderStroke(1.dp, MorBilBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Manual setup key (if you can't scan)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MorBilTextSecondary,
                            )
                            Text(
                                text = SecurityInputValidator.formatManualSecret(activeChallenge.manualSecret),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MorBilSky,
                            )
                            MorBilSecondaryButton(
                                text = if (copiedSecretFeedback) "Copied Setup Key" else "Copy Setup Key",
                                leadingIcon = Icons.Rounded.ContentCopy,
                                onClick = {
                                    clipboard.setText(AnnotatedString(activeChallenge.manualSecret))
                                    copiedSecretFeedback = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("totp_copy_secret_button"),
                            )
                        }
                    }

                    Text(
                        text = "Enter the 6-digit code shown in your authenticator app to confirm setup:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MorBilTextPrimary,
                    )

                    SixDigitCodeField(
                        value = totpCode,
                        onValueChange = {
                            totpCode = SecurityInputValidator.normalizeOtpDigits(it)
                            errorMessage = null
                        },
                        modifier = Modifier.testTag("totp_setup_code_input"),
                    )

                    if (errorMessage != null) {
                        MorBilErrorBanner(
                            message = errorMessage!!,
                            modifier = Modifier.testTag("totp_setup_error_banner"),
                        )
                    }

                    MorBilPrimaryButton(
                        text = "Activate 2FA & Generate Recovery Codes",
                        leadingIcon = Icons.Rounded.Security,
                        isLoading = isConfirming,
                        enabled = totpCode.length == 6,
                        onClick = ::confirmEnrollment,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("totp_setup_confirm_button"),
                    )
                } else {
                    if (errorMessage != null) {
                        MorBilErrorBanner(message = errorMessage!!)
                    }
                    MorBilSecondaryButton(
                        text = "Retry Setup",
                        leadingIcon = Icons.Rounded.Refresh,
                        onClick = ::loadSetupChallenge,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                val codes = recoveryCodes!!
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MorBilBlueTint,
                    border = BorderStroke(1.dp, MorBilBorderAccent),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Store these single-use recovery codes offline. For your security, they are displayed only once and let you recover your account if you lose your authenticator device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MorBilTextPrimary,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                RecoveryCodesGrid(codes = codes)

                MorBilSecondaryButton(
                    text = if (copiedRecoveryFeedback) "Recovery Codes Copied" else "Copy All Recovery Codes",
                    leadingIcon = Icons.Rounded.ContentCopy,
                    onClick = {
                        clipboard.setText(AnnotatedString(codes.joinToString("\n")))
                        copiedRecoveryFeedback = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("totp_copy_recovery_button"),
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MorBilBgSecondary,
                    border = BorderStroke(1.dp, MorBilBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { savedCodesConfirmed = !savedCodesConfirmed },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = savedCodesConfirmed,
                            onCheckedChange = { savedCodesConfirmed = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = MorBilBlue,
                                checkmarkColor = MorBilTextPrimary,
                                uncheckedColor = MorBilTextSecondary,
                            ),
                            modifier = Modifier.testTag("recovery_codes_saved_checkbox"),
                        )
                        Text(
                            text = "I have securely saved these recovery codes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MorBilTextPrimary,
                        )
                    }
                }

                MorBilPrimaryButton(
                    text = "Continue to MorBil",
                    leadingIcon = Icons.Rounded.CheckCircle,
                    enabled = savedCodesConfirmed,
                    onClick = {
                        recoveryCodes = null
                        onSetupFinished()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("totp_setup_finish_button"),
                )
            }

            HorizontalDivider(color = MorBilBorder)

            MorBilSecondaryButton(
                text = "Log Out",
                leadingIcon = Icons.AutoMirrored.Rounded.Logout,
                enabled = !isConfirming,
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("totp_setup_sign_out_button"),
            )
        }
    }
}

@Composable
fun TwoFactorChallengeScreen(
    email: String,
    securityStatus: SecurityStatus,
    securityService: MorBilSecurityService,
    onVerified: () -> Unit,
    onSignOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var useRecoveryMode by remember { mutableStateOf(false) }
    var totpCode by remember { mutableStateOf("") }
    var recoveryInput by remember { mutableStateOf("") }
    var isVerifying by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun submitVerification() {
        errorMessage = null
        if (useRecoveryMode) {
            val validation = SecurityInputValidator.validateRecoveryCode(recoveryInput)
            if (validation != null) {
                errorMessage = validation
                return
            }
            scope.launch {
                isVerifying = true
                val res = securityService.verifyRecoveryCode(recoveryInput)
                isVerifying = false
                res.onSuccess {
                    recoveryInput = ""
                    onVerified()
                }.onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Invalid recovery code."
                }
            }
        } else {
            val validation = SecurityInputValidator.validateSixDigitCode(totpCode, "authenticator code")
            if (validation != null) {
                errorMessage = validation
                return
            }
            scope.launch {
                isVerifying = true
                val res = securityService.verifyTotpLogin(totpCode)
                isVerifying = false
                res.onSuccess {
                    totpCode = ""
                    onVerified()
                }.onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Invalid authenticator code."
                }
            }
        }
    }

    SecurityGateScaffold {
        MorBilGlassCard(
            containerColor = MorBilCardBg,
            borderColor = MorBilBorderAccent,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MorBilBlueTint,
                    border = BorderStroke(1.dp, MorBilBorderAccent),
                ) {
                    Icon(
                        imageVector = if (useRecoveryMode) Icons.Rounded.Key else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MorBilSky,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (useRecoveryMode) "Account Recovery Code" else "Two-Factor Verification",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MorBilTextPrimary,
                    )
                    Text(
                        text = email.ifBlank { "Protected MorBil Account" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MorBilSky,
                    )
                }
            }

            if (securityStatus.suspiciousAlertActive && !securityStatus.suspiciousAlertMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MorBilErrorContainer,
                    border = BorderStroke(1.dp, MorBilError.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = "Security alert",
                            tint = MorBilError,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = securityStatus.suspiciousAlertMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MorBilTextPrimary,
                        )
                    }
                }
            }

            Text(
                text = if (useRecoveryMode) {
                    "Enter one of your unused 8-character recovery codes. Each recovery code can only be used once."
                } else {
                    "Enter the current 6-digit code from your authenticator app to unlock this device session."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MorBilTextSecondary,
            )

            AnimatedVisibility(visible = !useRecoveryMode) {
                SixDigitCodeField(
                    value = totpCode,
                    onValueChange = {
                        totpCode = SecurityInputValidator.normalizeOtpDigits(it)
                        errorMessage = null
                    },
                    modifier = Modifier.testTag("twofa_totp_input"),
                )
            }

            AnimatedVisibility(visible = useRecoveryMode) {
                OutlinedTextField(
                    value = recoveryInput,
                    onValueChange = {
                        recoveryInput = SecurityInputValidator.formatRecoveryCodeInput(it)
                        errorMessage = null
                    },
                    label = { Text("8-Character Recovery Code") },
                    placeholder = { Text("ABCD-EFGH") },
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done,
                    ),
                    colors = morBilTextFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("twofa_recovery_input"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = {
                        useRecoveryMode = !useRecoveryMode
                        errorMessage = null
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("twofa_toggle_recovery_button"),
                ) {
                    Text(
                        text = if (useRecoveryMode) {
                            "Use authenticator code instead"
                        } else {
                            "Lost authenticator? Use a recovery code"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MorBilSky,
                    )
                }
            }

            if (errorMessage != null) {
                MorBilErrorBanner(
                    message = errorMessage!!,
                    modifier = Modifier.testTag("twofa_error_banner"),
                )
            }

            MorBilPrimaryButton(
                text = "Verify & Unlock MorBil",
                leadingIcon = Icons.Rounded.VerifiedUser,
                isLoading = isVerifying,
                enabled = if (useRecoveryMode) {
                    SecurityInputValidator.normalizeRecoveryCode(recoveryInput).length >= 8
                } else {
                    totpCode.length == 6
                },
                onClick = ::submitVerification,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("twofa_verify_button"),
            )

            HorizontalDivider(color = MorBilBorder)

            MorBilSecondaryButton(
                text = "Log Out",
                leadingIcon = Icons.AutoMirrored.Rounded.Logout,
                enabled = !isVerifying,
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("twofa_sign_out_button"),
            )
        }
    }
}

@Composable
internal fun RecoveryCodesGrid(codes: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        codes.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { code ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MorBilBgSecondary,
                        border = BorderStroke(1.dp, MorBilBorder),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = code,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MorBilSky,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        )
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun SixDigitCodeField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = { onValueChange(SecurityInputValidator.normalizeOtpDigits(it)) },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done,
        ),
        singleLine = true,
        cursorBrush = SolidColor(MorBilSky),
        modifier = modifier.fillMaxWidth(),
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(6) { idx ->
                    val char = value.getOrNull(idx)?.toString().orEmpty()
                    val isFocusedCell = value.length == idx || (value.length == 6 && idx == 5)
                    val borderColor = when {
                        isFocusedCell -> MorBilSky
                        char.isNotEmpty() -> MorBilBlue.copy(alpha = 0.7f)
                        else -> MorBilBorder
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MorBilSurfaceElevated)
                            .border(
                                width = if (isFocusedCell) 1.5.dp else 1.dp,
                                color = borderColor,
                                shape = RoundedCornerShape(14.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = char,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MorBilTextPrimary,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun SecurityInfoBanner(message: String) {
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
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MorBilTextPrimary,
            )
        }
    }
}

@Composable
private fun SecurityGateScaffold(content: @Composable () -> Unit) {
    MorBilAtmosphericBackdrop {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .align(Alignment.Center),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                AuthBrandHeader(large = false)
                content()
            }
        }
    }
}
