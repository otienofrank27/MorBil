package com.example.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AuthInputValidator
import com.example.data.LocalEventsCatalog
import com.example.data.MorBilRepository
import com.example.data.MorBilSecurityService
import com.example.data.PasswordRecoveryDispatchResult
import com.example.data.ProfileValidator
import com.example.data.RegisterWithOtpResult
import com.example.data.SupabaseAuthService
import com.example.data.SupabaseConfig
import com.example.model.EventCategory
import com.example.model.UserProfile
import com.example.ui.components.rememberReducedMotionEnabled
import com.example.ui.components.MorBilErrorBanner
import com.example.ui.components.MorBilFilterPill
import com.example.ui.components.MorBilGlassCard
import com.example.ui.components.MorBilPrimaryButton
import com.example.ui.components.MorBilSecondaryButton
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
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary
import kotlinx.coroutines.launch

enum class AuthModeTab(val label: String) {
    LOG_IN("Log In"),
    SIGN_UP("Sign Up"),
}

@Composable
fun AuthScreen(
    credentialStore: RememberedCredentialStore? = null,
    authService: SupabaseAuthService? = null,
    repository: MorBilRepository? = null,
    securityService: MorBilSecurityService? = null,
    sessionNotice: String? = null,
    onDismissNotice: () -> Unit = {},
    onPendingEmailOtp: (email: String, password: String) -> Unit = { _, _ -> },
    onAuthSuccess: (SupabaseSession) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resolvedStore = remember(context, credentialStore) {
        credentialStore ?: RememberedCredentialStore(context.applicationContext)
    }
    val resolvedAuth = remember(resolvedStore, authService) {
        authService ?: SupabaseAuthService(resolvedStore)
    }
    val resolvedRepo = remember(resolvedStore, resolvedAuth, repository) {
        repository ?: MorBilRepository(sessionStore = resolvedStore, authService = resolvedAuth)
    }
    val resolvedSecurity = remember(resolvedStore, resolvedAuth, securityService) {
        securityService ?: MorBilSecurityService(sessionStore = resolvedStore, authService = resolvedAuth)
    }
    val supabaseConfigured = remember { SupabaseConfig().isConfigured() }

    val rememberedPrefs by resolvedStore.stateFlow.collectAsStateWithLifecycle(
        initialValue = RememberedSessionState()
    )

    var selectedTab by remember { mutableStateOf(AuthModeTab.LOG_IN) }
    var rememberMeEnabled by remember { mutableStateOf(true) }
    var userClearedEmail by remember { mutableStateOf(false) }

    // Log In state
    var loginEmail by remember { mutableStateOf("") }
    var loginPassword by remember { mutableStateOf("") }
    var loginPasswordVisible by remember { mutableStateOf(false) }

    // Forgot Password state
    var showResetPassword by remember { mutableStateOf(false) }
    var resetEmail by remember { mutableStateOf("") }
    var resetCodeSent by remember { mutableStateOf(false) }
    var resetOtp by remember { mutableStateOf("") }
    var resetNewPassword by remember { mutableStateOf("") }
    var resetConfirmPassword by remember { mutableStateOf("") }
    var resetNewPasswordVisible by remember { mutableStateOf(false) }
    var resetConfirmPasswordVisible by remember { mutableStateOf(false) }
    var isResetting by remember { mutableStateOf(false) }

    // Sign Up state
    var fullName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var usernameEditedManually by remember { mutableStateOf(false) }
    var signUpEmail by remember { mutableStateOf("") }
    var signUpPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var signUpPasswordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(resolvedStore) {
        val stored = resolvedStore.currentRememberedState()
        rememberMeEnabled = stored.rememberMeEnabled
        if (stored.rememberMeEnabled && stored.rememberedIdentifier.isNotBlank() && !userClearedEmail && loginEmail.isBlank()) {
            loginEmail = stored.rememberedIdentifier
            resetEmail = stored.rememberedIdentifier
        }
    }

    LaunchedEffect(rememberedPrefs.rememberMeEnabled, rememberedPrefs.rememberedIdentifier) {
        rememberMeEnabled = rememberedPrefs.rememberMeEnabled
        if (rememberedPrefs.rememberMeEnabled &&
            rememberedPrefs.rememberedIdentifier.isNotBlank() &&
            !userClearedEmail &&
            loginEmail.isBlank()
        ) {
            loginEmail = rememberedPrefs.rememberedIdentifier
            resetEmail = rememberedPrefs.rememberedIdentifier
        }
    }

    fun submitLogIn() {
        errorMessage = null
        infoMessage = null
        onDismissNotice()
        val validationError = AuthInputValidator.validateLogIn(loginEmail, loginPassword)
        if (validationError != null) {
            errorMessage = validationError
            return
        }
        scope.launch {
            isLoading = true
            val result = resolvedAuth.signInWithPassword(
                email = loginEmail,
                password = loginPassword,
                rememberMe = rememberMeEnabled,
            )
            result.onSuccess { session ->
                val loginStatus = resolvedSecurity.registerLoginSession().getOrNull()
                if (loginStatus != null && !loginStatus.emailVerified) {
                    resolvedSecurity.triggerImmediateEmailOtp(session.email)
                }
                isLoading = false
                loginPassword = ""
                onAuthSuccess(session)
            }.onFailure { err ->
                val isEmailUnconfirmed = err is com.example.data.SupabaseApiException &&
                    err.message.contains("confirm your email", ignoreCase = true)
                if (isEmailUnconfirmed) {
                    val trimmedEmail = loginEmail.trim()
                    val pwdCopy = loginPassword
                    resolvedSecurity.triggerImmediateEmailOtp(trimmedEmail)
                    isLoading = false
                    loginPassword = ""
                    onPendingEmailOtp(trimmedEmail, pwdCopy)
                } else {
                    isLoading = false
                    errorMessage = err.localizedMessage ?: "Log in failed. Check your credentials."
                }
            }
        }
    }

    fun submitPasswordReset() {
        errorMessage = null
        infoMessage = null
        val targetEmail = resetEmail.ifBlank { loginEmail }.trim()
        val validationError = AuthInputValidator.validateResetEmail(targetEmail)
        if (validationError != null) {
            errorMessage = validationError
            return
        }
        scope.launch {
            isResetting = true
            val result = resolvedSecurity.requestPasswordRecovery(targetEmail)
            isResetting = false
            result.onSuccess { dispatch ->
                resetEmail = targetEmail
                when (dispatch) {
                    is PasswordRecoveryDispatchResult.RecoveryOtpSent -> {
                        resetCodeSent = true
                        resetOtp = ""
                        infoMessage = "We sent a 6-digit recovery code to $targetEmail."
                    }
                    is PasswordRecoveryDispatchResult.FallbackResetLinkSent -> {
                        showResetPassword = false
                        resetCodeSent = false
                        infoMessage = "Password reset link sent to $targetEmail."
                    }
                }
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Could not start password recovery."
            }
        }
    }

    fun submitCompletePasswordRecovery() {
        errorMessage = null
        infoMessage = null
        val targetEmail = resetEmail.ifBlank { loginEmail }.trim()
        val validationError = AuthInputValidator.validatePasswordRecoveryCompletion(
            email = targetEmail,
            otp = resetOtp,
            newPassword = resetNewPassword,
            confirmNewPassword = resetConfirmPassword,
        )
        if (validationError != null) {
            errorMessage = validationError
            return
        }
        scope.launch {
            isResetting = true
            val result = resolvedSecurity.completePasswordRecovery(
                email = targetEmail,
                otp = resetOtp,
                newPassword = resetNewPassword,
            )
            isResetting = false
            result.onSuccess {
                loginEmail = targetEmail
                loginPassword = ""
                showResetPassword = false
                resetCodeSent = false
                resetOtp = ""
                resetNewPassword = ""
                resetConfirmPassword = ""
                infoMessage = "Password updated. Sign in with your new password and authenticator code."
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Could not verify recovery code."
            }
        }
    }

    val defaultHomeCity = remember { LocalEventsCatalog.cityHubs.first().name }
    val defaultInterests = remember { listOf(EventCategory.CONCERT, EventCategory.SOCIAL) }

    fun submitSignUp() {
        errorMessage = null
        infoMessage = null
        onDismissNotice()
        val effectiveUsername = username.ifBlank {
            ProfileValidator.suggestUsername(fullName, signUpEmail)
        }
        val validationError = AuthInputValidator.validateSignUp(
            fullName = fullName,
            username = effectiveUsername,
            email = signUpEmail,
            password = signUpPassword,
            confirmPassword = confirmPassword,
            homeCity = defaultHomeCity,
            bio = null,
            interests = defaultInterests,
        )
        if (validationError != null) {
            errorMessage = validationError
            return
        }

        scope.launch {
            isLoading = true
            val regResult = resolvedSecurity.registerAccountAndSendOtp(
                email = signUpEmail,
                password = signUpPassword,
                fullName = fullName,
                username = effectiveUsername,
                homeCity = defaultHomeCity,
                bio = "",
                interests = defaultInterests,
                rememberMe = rememberMeEnabled,
            )
            regResult.onSuccess { outcome ->
                when (outcome) {
                    is RegisterWithOtpResult.Authenticated -> {
                        resolvedSecurity.triggerImmediateEmailOtp(outcome.session.email)
                        resolvedSecurity.registerLoginSession()
                        isLoading = false
                        signUpPassword = ""
                        confirmPassword = ""
                        onAuthSuccess(outcome.session)
                    }

                    is RegisterWithOtpResult.EmailOtpSent -> {
                        val pwdCopy = signUpPassword
                        isLoading = false
                        signUpPassword = ""
                        confirmPassword = ""
                        onPendingEmailOtp(outcome.email, pwdCopy)
                    }
                }
            }.onFailure { err ->
                isLoading = false
                errorMessage = err.localizedMessage ?: "Unable to create account."
            }
        }
    }

    val bannerError = errorMessage ?: sessionNotice

    MorBilAtmosphericBackdrop {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            val isWide = maxWidth >= 760.dp

            val authCardContent: @Composable () -> Unit = {
                SupabaseAuthCard(
                    selectedTab = selectedTab,
                    supabaseConfigured = supabaseConfigured,
                    loginEmail = loginEmail,
                    loginPassword = loginPassword,
                    loginPasswordVisible = loginPasswordVisible,
                    showResetPassword = showResetPassword,
                    resetEmail = resetEmail,
                    resetCodeSent = resetCodeSent,
                    resetOtp = resetOtp,
                    resetNewPassword = resetNewPassword,
                    resetConfirmPassword = resetConfirmPassword,
                    resetNewPasswordVisible = resetNewPasswordVisible,
                    resetConfirmPasswordVisible = resetConfirmPasswordVisible,
                    isResetting = isResetting,
                    fullName = fullName,
                    username = username,
                    signUpEmail = signUpEmail,
                    signUpPassword = signUpPassword,
                    confirmPassword = confirmPassword,
                    signUpPasswordVisible = signUpPasswordVisible,
                    confirmPasswordVisible = confirmPasswordVisible,
                    isLoading = isLoading,
                    errorMessage = bannerError,
                    infoMessage = infoMessage,
                    onTabSelected = { tab ->
                        selectedTab = tab
                        errorMessage = null
                        infoMessage = null
                        onDismissNotice()
                    },
                    onLoginEmailChange = { if (it.length <= 120) loginEmail = it },
                    onClearLoginEmail = {
                        userClearedEmail = true
                        loginEmail = ""
                        scope.launch { resolvedStore.clearSavedIdentifier() }
                    },
                    onLoginPasswordChange = { if (it.length <= 128) loginPassword = it },
                    onToggleLoginPasswordVisibility = { loginPasswordVisible = !loginPasswordVisible },
                    onToggleForgotPassword = {
                        showResetPassword = !showResetPassword
                        if (!showResetPassword) {
                            resetCodeSent = false
                            resetOtp = ""
                            resetNewPassword = ""
                            resetConfirmPassword = ""
                        } else if (resetEmail.isBlank()) {
                            resetEmail = loginEmail
                        }
                    },
                    onResetEmailChange = { if (it.length <= 120) resetEmail = it },
                    onResetOtpChange = { input ->
                        val digits = input.filter { it.isDigit() }.take(6)
                        resetOtp = digits
                    },
                    onResetNewPasswordChange = { if (it.length <= 128) resetNewPassword = it },
                    onResetConfirmPasswordChange = { if (it.length <= 128) resetConfirmPassword = it },
                    onToggleResetNewPasswordVisibility = { resetNewPasswordVisible = !resetNewPasswordVisible },
                    onToggleResetConfirmPasswordVisibility = { resetConfirmPasswordVisible = !resetConfirmPasswordVisible },
                    onResetBackToEmailStep = {
                        resetCodeSent = false
                        resetOtp = ""
                        errorMessage = null
                    },
                    onSendResetEmail = ::submitPasswordReset,
                    onCompletePasswordRecovery = ::submitCompletePasswordRecovery,
                    onFullNameChange = { input ->
                        if (input.length <= 60) {
                            fullName = input
                            if (!usernameEditedManually) {
                                username = ProfileValidator.suggestUsername(input, signUpEmail)
                            }
                        }
                    },
                    onUsernameChange = { input ->
                        val filtered = input.filter { it.isLetterOrDigit() || it == '_' || it == '.' }
                        if (filtered.length <= 30) {
                            usernameEditedManually = filtered.isNotBlank()
                            username = filtered.lowercase()
                        }
                    },
                    onSignUpEmailChange = { input ->
                        if (input.length <= 120) {
                            signUpEmail = input
                            if (!usernameEditedManually && fullName.isBlank()) {
                                username = ProfileValidator.suggestUsername("", input)
                            }
                        }
                    },
                    onSignUpPasswordChange = { if (it.length <= 128) signUpPassword = it },
                    onConfirmPasswordChange = { if (it.length <= 128) confirmPassword = it },
                    onToggleSignUpPasswordVisibility = { signUpPasswordVisible = !signUpPasswordVisible },
                    onToggleConfirmPasswordVisibility = { confirmPasswordVisible = !confirmPasswordVisible },
                    onSubmitLogIn = ::submitLogIn,
                    onSubmitSignUp = ::submitSignUp,
                )
            }

            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 1040.dp)
                        .align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        AuthBrandHeader(large = true)
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        authCardContent()
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 500.dp)
                        .align(Alignment.Center),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    AuthBrandHeader(large = false)
                    authCardContent()
                }
            }
        }
    }
}

@Composable
private fun SupabaseAuthCard(
    selectedTab: AuthModeTab,
    supabaseConfigured: Boolean,
    loginEmail: String,
    loginPassword: String,
    loginPasswordVisible: Boolean,
    showResetPassword: Boolean,
    resetEmail: String,
    resetCodeSent: Boolean,
    resetOtp: String,
    resetNewPassword: String,
    resetConfirmPassword: String,
    resetNewPasswordVisible: Boolean,
    resetConfirmPasswordVisible: Boolean,
    isResetting: Boolean,
    fullName: String,
    username: String,
    signUpEmail: String,
    signUpPassword: String,
    confirmPassword: String,
    signUpPasswordVisible: Boolean,
    confirmPasswordVisible: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onTabSelected: (AuthModeTab) -> Unit,
    onLoginEmailChange: (String) -> Unit,
    onClearLoginEmail: () -> Unit,
    onLoginPasswordChange: (String) -> Unit,
    onToggleLoginPasswordVisibility: () -> Unit,
    onToggleForgotPassword: () -> Unit,
    onResetEmailChange: (String) -> Unit,
    onResetOtpChange: (String) -> Unit,
    onResetNewPasswordChange: (String) -> Unit,
    onResetConfirmPasswordChange: (String) -> Unit,
    onToggleResetNewPasswordVisibility: () -> Unit,
    onToggleResetConfirmPasswordVisibility: () -> Unit,
    onResetBackToEmailStep: () -> Unit,
    onSendResetEmail: () -> Unit,
    onCompletePasswordRecovery: () -> Unit,
    onFullNameChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onSignUpEmailChange: (String) -> Unit,
    onSignUpPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onToggleSignUpPasswordVisibility: () -> Unit,
    onToggleConfirmPasswordVisibility: () -> Unit,
    onSubmitLogIn: () -> Unit,
    onSubmitSignUp: () -> Unit,
) {
    val fieldColors = morBilTextFieldColors()
    val reduceMotion = rememberReducedMotionEnabled()

    MorBilGlassCard(
        containerColor = MorBilCardBg,
        borderColor = MorBilBorder,
        modifier = Modifier.fillMaxWidth(),
    ) {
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
                AuthModeTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    val tabBg by animateColorAsState(
                        targetValue = if (isSelected) MorBilBlue else Color.Transparent,
                        animationSpec = tween(180),
                        label = "authTabBg",
                    )
                    val tabText by animateColorAsState(
                        targetValue = if (isSelected) MorBilTextPrimary else MorBilTextSecondary,
                        animationSpec = tween(180),
                        label = "authTabText",
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = tabBg,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onTabSelected(tab) }
                            .testTag(if (tab == AuthModeTab.LOG_IN) "auth_tab_login" else "auth_tab_signup"),
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = tabText,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }

        if (!supabaseConfigured) {
            MorBilErrorBanner(
                message = "Configure SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets to enable login and registration.",
                modifier = Modifier.testTag("auth_config_warning"),
            )
        }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                } else {
                    (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                        slideInVertically(
                            animationSpec = tween(240, easing = FastOutSlowInEasing),
                            initialOffsetY = { it / 28 },
                        )) togetherWith fadeOut(tween(170))
                }
            },
            label = "authFormContent",
        ) { tab ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = stringResource(
                        if (tab == AuthModeTab.LOG_IN) {
                            R.string.auth_welcome_login
                        } else {
                            R.string.auth_welcome_signup
                        }
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = MorBilTextPrimary,
                    modifier = Modifier.testTag("auth_welcome_heading"),
                )
                if (tab == AuthModeTab.LOG_IN) {
                    OutlinedTextField(
                        value = loginEmail,
                        onValueChange = onLoginEmailChange,
                        label = { Text("Email") },
                        placeholder = { Text("you@example.com") },
                        leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                        trailingIcon = {
                            if (loginEmail.isNotBlank()) {
                                IconButton(
                                    onClick = onClearLoginEmail,
                                    modifier = Modifier.testTag("auth_clear_saved_identifier"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear saved email",
                                        tint = MorBilTextSecondary,
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_email_input"),
                    )

                    OutlinedTextField(
                        value = loginPassword,
                        onValueChange = onLoginPasswordChange,
                        label = { Text("Password") },
                        placeholder = { Text("Enter your password") },
                        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = onToggleLoginPasswordVisibility,
                                modifier = Modifier.testTag("auth_password_visibility_toggle"),
                            ) {
                                Icon(
                                    imageVector = if (loginPasswordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (loginPasswordVisible) {
                                        "Hide password"
                                    } else {
                                        "Show password"
                                    },
                                    tint = MorBilTextSecondary,
                                )
                            }
                        },
                        singleLine = true,
                        visualTransformation = if (loginPasswordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_password_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = onToggleForgotPassword,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("auth_forgot_password_button"),
                        ) {
                            Text(
                                text = if (showResetPassword) "Hide reset password" else "Forgot password?",
                                style = MaterialTheme.typography.labelLarge,
                                color = MorBilSky,
                            )
                        }
                    }

                    AnimatedVisibility(visible = showResetPassword) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MorBilBgSecondary,
                            border = BorderStroke(1.dp, MorBilBorderAccent),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = if (resetCodeSent) "Verify Recovery Code" else "Reset Password",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MorBilTextPrimary,
                                )
                                if (!resetCodeSent) {
                                    OutlinedTextField(
                                        value = resetEmail,
                                        onValueChange = onResetEmailChange,
                                        label = { Text("Account Email") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Email,
                                            imeAction = ImeAction.Done,
                                        ),
                                        colors = fieldColors,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("auth_reset_email_input"),
                                    )
                                    MorBilSecondaryButton(
                                        text = "Send Recovery Code",
                                        isLoading = isResetting,
                                        onClick = onSendResetEmail,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("auth_send_reset_button"),
                                    )
                                } else {
                                    Text(
                                        text = "Enter the 6-digit code emailed to ${resetEmail.trim()} and choose a new password.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MorBilTextSecondary,
                                    )
                                    OutlinedTextField(
                                        value = resetOtp,
                                        onValueChange = onResetOtpChange,
                                        label = { Text("6-Digit Recovery Code") },
                                        placeholder = { Text("000000") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Number,
                                            imeAction = ImeAction.Next,
                                        ),
                                        colors = fieldColors,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("auth_reset_otp_input"),
                                    )
                                    OutlinedTextField(
                                        value = resetNewPassword,
                                        onValueChange = onResetNewPasswordChange,
                                        label = { Text("New Password") },
                                        singleLine = true,
                                        trailingIcon = {
                                            IconButton(
                                                onClick = onToggleResetNewPasswordVisibility,
                                                modifier = Modifier.minimumInteractiveComponentSize(),
                                            ) {
                                                Icon(
                                                    imageVector = if (resetNewPasswordVisible) {
                                                        Icons.Rounded.VisibilityOff
                                                    } else {
                                                        Icons.Rounded.Visibility
                                                    },
                                                    contentDescription = if (resetNewPasswordVisible) {
                                                        "Hide new password"
                                                    } else {
                                                        "Show new password"
                                                    },
                                                )
                                            }
                                        },
                                        visualTransformation = if (resetNewPasswordVisible) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Password,
                                            imeAction = ImeAction.Next,
                                        ),
                                        colors = fieldColors,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("auth_reset_new_password_input"),
                                    )
                                    OutlinedTextField(
                                        value = resetConfirmPassword,
                                        onValueChange = onResetConfirmPasswordChange,
                                        label = { Text("Confirm New Password") },
                                        singleLine = true,
                                        trailingIcon = {
                                            IconButton(
                                                onClick = onToggleResetConfirmPasswordVisibility,
                                                modifier = Modifier.minimumInteractiveComponentSize(),
                                            ) {
                                                Icon(
                                                    imageVector = if (resetConfirmPasswordVisible) {
                                                        Icons.Rounded.VisibilityOff
                                                    } else {
                                                        Icons.Rounded.Visibility
                                                    },
                                                    contentDescription = if (resetConfirmPasswordVisible) {
                                                        "Hide confirm password"
                                                    } else {
                                                        "Show confirm password"
                                                    },
                                                )
                                            }
                                        },
                                        visualTransformation = if (resetConfirmPasswordVisible) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Password,
                                            imeAction = ImeAction.Done,
                                        ),
                                        colors = fieldColors,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("auth_reset_confirm_password_input"),
                                    )
                                    MorBilPrimaryButton(
                                        text = "Update Password",
                                        isLoading = isResetting,
                                        onClick = onCompletePasswordRecovery,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("auth_complete_reset_button"),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        TextButton(
                                            onClick = onResetBackToEmailStep,
                                            enabled = !isResetting,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("auth_reset_change_email_button"),
                                        ) {
                                            Text("Change email", color = MorBilTextSecondary)
                                        }
                                        TextButton(
                                            onClick = onSendResetEmail,
                                            enabled = !isResetting,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("auth_reset_resend_button"),
                                        ) {
                                            Text("Resend code", color = MorBilSky)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = onFullNameChange,
                        label = { Text("Full Name *") },
                        placeholder = { Text("e.g., Amara Okafor") },
                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_full_name_input"),
                    )

                    OutlinedTextField(
                        value = username,
                        onValueChange = onUsernameChange,
                        label = { Text("Username *") },
                        placeholder = { Text("amara.ke") },
                        leadingIcon = { Icon(Icons.Rounded.AlternateEmail, contentDescription = null) },
                        supportingText = { Text("3–30 characters: letters, numbers, dots, underscores") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Next,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_username_input"),
                    )

                    OutlinedTextField(
                        value = signUpEmail,
                        onValueChange = onSignUpEmailChange,
                        label = { Text("Email *") },
                        placeholder = { Text("you@example.com") },
                        leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_signup_email_input"),
                    )

                    OutlinedTextField(
                        value = signUpPassword,
                        onValueChange = onSignUpPasswordChange,
                        label = { Text("Password *") },
                        placeholder = { Text("At least 8 characters") },
                        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = onToggleSignUpPasswordVisibility,
                                modifier = Modifier.testTag("auth_signup_password_visibility_toggle"),
                            ) {
                                Icon(
                                    imageVector = if (signUpPasswordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (signUpPasswordVisible) {
                                        "Hide password"
                                    } else {
                                        "Show password"
                                    },
                                    tint = MorBilTextSecondary,
                                )
                            }
                        },
                        singleLine = true,
                        visualTransformation = if (signUpPasswordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_signup_password_input"),
                    )

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = onConfirmPasswordChange,
                        label = { Text("Confirm Password *") },
                        placeholder = { Text("Re-enter password") },
                        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = onToggleConfirmPasswordVisibility,
                                modifier = Modifier.testTag("auth_confirm_password_visibility_toggle"),
                            ) {
                                Icon(
                                    imageVector = if (confirmPasswordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (confirmPasswordVisible) {
                                        "Hide confirm password"
                                    } else {
                                        "Show confirm password"
                                    },
                                    tint = MorBilTextSecondary,
                                )
                            }
                        },
                        singleLine = true,
                        visualTransformation = if (confirmPasswordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_confirm_password_input"),
                    )
                }
            }
        }

        if (infoMessage != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MorBilBlueTint,
                border = BorderStroke(1.dp, MorBilBorderAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_info_banner"),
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
                        text = infoMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MorBilTextPrimary,
                    )
                }
            }
        }

        if (errorMessage != null) {
            MorBilErrorBanner(
                message = errorMessage,
                modifier = Modifier.testTag("auth_error_banner"),
            )
        }

        MorBilPrimaryButton(
            text = if (selectedTab == AuthModeTab.SIGN_UP) "Create Account" else "Log In",
            leadingIcon = if (selectedTab == AuthModeTab.SIGN_UP) {
                Icons.Rounded.PersonAdd
            } else {
                Icons.AutoMirrored.Rounded.Login
            },
            onClick = if (selectedTab == AuthModeTab.SIGN_UP) onSubmitSignUp else onSubmitLogIn,
            isLoading = isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("auth_submit_button"),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompleteRegistrationScreen(
    session: SupabaseSession,
    repository: MorBilRepository,
    credentialStore: RememberedCredentialStore? = null,
    onRegistered: (UserProfile) -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val resolvedStore = remember(context, credentialStore) {
        credentialStore ?: RememberedCredentialStore(context.applicationContext)
    }
    val scope = rememberCoroutineScope()
    val accountEmail = session.email.trim()

    var fullName by remember(session.userId) { mutableStateOf("") }
    var username by remember(session.userId) {
        mutableStateOf(ProfileValidator.suggestUsername("", accountEmail))
    }
    var homeCity by remember(session.userId) {
        mutableStateOf(LocalEventsCatalog.cityHubs.first().name)
    }
    var bio by remember(session.userId) { mutableStateOf("") }
    var selectedInterests by remember(session.userId) {
        mutableStateOf(setOf(EventCategory.CONCERT, EventCategory.SOCIAL))
    }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val fieldColors = morBilTextFieldColors()

    fun submitRegistration() {
        errorMessage = null
        val clientError = ProfileValidator.validateRegistration(
            fullName = fullName,
            username = username,
            email = accountEmail,
            homeCity = homeCity,
            bio = bio.takeIf { it.isNotBlank() },
            interests = selectedInterests.toList(),
        )
        if (clientError != null) {
            errorMessage = clientError
            return
        }

        scope.launch {
            isSubmitting = true
            val result = repository.registerUserProfile(
                fullName = fullName,
                username = username,
                email = accountEmail,
                homeCity = homeCity,
                bio = bio,
                interests = selectedInterests.toList(),
            )
            isSubmitting = false
            result.onSuccess { savedProfile ->
                val hint = savedProfile.email.ifBlank { savedProfile.username }
                if (hint.isNotBlank()) {
                    resolvedStore.saveRememberedIdentifier(hint)
                }
                onRegistered(savedProfile)
            }.onFailure { err ->
                errorMessage = err.localizedMessage
                    ?: "Could not save your profile to Supabase. Check your connection and try again."
            }
        }
    }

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
                    .widthIn(max = 580.dp)
                    .align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                AuthBrandHeader(large = false)

                MorBilGlassCard(
                    containerColor = MorBilCardBg,
                    borderColor = MorBilBorderAccent,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Complete your MorBil profile",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MorBilTextPrimary,
                    )

                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { if (it.length <= 60) fullName = it },
                        label = { Text("Full Name *") },
                        placeholder = { Text("e.g., Amara Okafor") },
                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_full_name_input"),
                    )

                    OutlinedTextField(
                        value = username,
                        onValueChange = { input ->
                            val filtered = input.filter { it.isLetterOrDigit() || it == '_' || it == '.' }
                            if (filtered.length <= 30) username = filtered.lowercase()
                        },
                        label = { Text("Username *") },
                        placeholder = { Text("amara.ke") },
                        leadingIcon = { Icon(Icons.Rounded.AlternateEmail, contentDescription = null) },
                        supportingText = { Text("3–30 characters: letters, numbers, dots, underscores") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Next,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_username_input"),
                    )

                    OutlinedTextField(
                        value = accountEmail.ifBlank { "No email on account" },
                        onValueChange = {},
                        readOnly = true,
                        enabled = false,
                        label = { Text("Email") },
                        leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_email_display"),
                    )

                    Text(
                        text = "Home City / Hub *",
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
                                selected = homeCity.equals(hub.name, ignoreCase = true),
                                accentDot = true,
                                onClick = { homeCity = hub.name },
                                modifier = Modifier.testTag("reg_city_chip_${hub.name.lowercase().replace(" ", "_")}"),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = homeCity,
                        onValueChange = { if (it.length <= 60) homeCity = it },
                        label = { Text("City or Neighborhood *") },
                        leadingIcon = { Icon(Icons.Rounded.LocationOn, contentDescription = null) },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_city_input"),
                    )

                    OutlinedTextField(
                        value = bio,
                        onValueChange = { if (it.length <= 200) bio = it },
                        label = { Text("Bio (optional)") },
                        placeholder = { Text("Afro-fusion nights, tech salons & weekend swaps...") },
                        minLines = 2,
                        maxLines = 3,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_bio_input"),
                    )

                    Text(
                        text = "Your IRL Interests * (select at least 1)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MorBilTextPrimary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EventCategory.entries.forEach { category ->
                            val isSelected = category in selectedInterests
                            MorBilFilterPill(
                                label = category.shortLabel,
                                selected = isSelected,
                                leadingIcon = categoryIcon(category),
                                onClick = {
                                    selectedInterests = if (isSelected) {
                                        selectedInterests - category
                                    } else {
                                        selectedInterests + category
                                    }
                                },
                                modifier = Modifier.testTag("reg_interest_${category.name.lowercase()}"),
                            )
                        }
                    }

                    if (errorMessage != null) {
                        MorBilErrorBanner(
                            message = errorMessage!!,
                            modifier = Modifier.testTag("reg_error_banner"),
                        )
                    }

                    MorBilPrimaryButton(
                        text = "Complete Registration",
                        leadingIcon = Icons.Rounded.CheckCircle,
                        isLoading = isSubmitting,
                        onClick = ::submitRegistration,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_submit_button"),
                    )

                    HorizontalDivider(color = MorBilBorder)

                    MorBilSecondaryButton(
                        text = "Log Out",
                        leadingIcon = Icons.AutoMirrored.Rounded.Logout,
                        enabled = !isSubmitting,
                        onClick = onSignOut,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_sign_out_button"),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MorBilAtmosphericBackdrop(
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(MorBilBgSecondary, MorBilBgPrimary)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MorBilBlue.copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.85f, size.height * 0.14f),
                    radius = size.width * 0.65f,
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.85f, size.height * 0.14f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MorBilSky.copy(alpha = 0.12f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.12f, size.height * 0.86f),
                    radius = size.width * 0.52f,
                ),
                radius = size.width * 0.52f,
                center = Offset(size.width * 0.12f, size.height * 0.86f),
            )
            drawCircle(
                color = MorBilBorder,
                radius = size.minDimension * 0.44f,
                center = Offset(size.width * 0.85f, size.height * 0.14f),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        content()
    }
}

@Composable
internal fun AuthBrandHeader(large: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(
            space = 14.dp,
            alignment = Alignment.CenterHorizontally,
        ),
    ) {
        Image(
            painter = painterResource(id = R.drawable.morbil_logo),
            contentDescription = "MorBil logo",
            modifier = Modifier.size(if (large) 60.dp else 48.dp),
        )
        Text(
            text = "MorBil",
            style = if (large) {
                MaterialTheme.typography.displayMedium
            } else {
                MaterialTheme.typography.displaySmall
            },
            fontWeight = FontWeight.Bold,
            color = MorBilTextPrimary,
        )
    }
}
