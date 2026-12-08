package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthScreen
import com.example.auth.CompleteRegistrationScreen
import com.example.auth.EmailOtpVerificationScreen
import com.example.auth.MandatoryTwoFactorSetupScreen
import com.example.auth.RememberedCredentialStore
import com.example.auth.SupabaseSession
import com.example.auth.TwoFactorChallengeScreen
import com.example.data.MorBilRepository
import com.example.data.MorBilSecurityService
import com.example.data.SessionRestoreResult
import com.example.data.SupabaseApiException
import com.example.data.SupabaseAuthService
import com.example.model.SecurityStatus
import com.example.model.UserProfile
import com.example.ui.MorBilMainFeature
import com.example.ui.components.MorBilErrorBanner
import com.example.ui.components.MorBilGlassCard
import com.example.ui.components.MorBilPrimaryButton
import com.example.ui.components.MorBilSecondaryButton
import com.example.ui.components.MorBilSplashScreen
import com.example.ui.components.SplashTimingSpec
import com.example.ui.components.rememberReducedMotionEnabled
import com.example.ui.theme.MorBilBgPrimary
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.MorBilTextSecondary
import com.example.ui.theme.MorBilTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException

private data class PendingPreSessionOtp(
    val email: String,
    val temporaryPassword: String,
)

private sealed interface SecurityGateState {
    data object Checking : SecurityGateState
    data class NeedsEmailOtp(val email: String) : SecurityGateState
    data class NeedsTotpSetup(val email: String) : SecurityGateState
    data class NeedsTwoFactorChallenge(val status: SecurityStatus) : SecurityGateState
    data object Authorized : SecurityGateState
    data class Error(val message: String) : SecurityGateState
}

private sealed interface ProfileGateState {
    data object Loading : ProfileGateState
    data object NeedsRegistration : ProfileGateState
    data class Ready(val profile: UserProfile) : ProfileGateState
    data class Error(val message: String) : ProfileGateState
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            MorBilTheme {
                MorBilRootNavigation()
            }
        }
    }
}

@Composable
fun MorBilRootNavigation() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()

    val sessionStore = remember(appContext) { RememberedCredentialStore(appContext) }
    val authService = remember(sessionStore) { SupabaseAuthService(sessionStore) }
    val securityService = remember(sessionStore, authService) {
        MorBilSecurityService(sessionStore = sessionStore, authService = authService)
    }
    val repository = remember(sessionStore, authService) {
        MorBilRepository(sessionStore = sessionStore, authService = authService)
    }

    val persistedSession by sessionStore.sessionFlow.collectAsStateWithLifecycle(initialValue = null)
    var splashFinished by rememberSaveable { mutableStateOf(false) }
    var sessionRestoreComplete by remember { mutableStateOf(false) }
    var sessionNotice by remember { mutableStateOf<String?>(null) }
    var pendingPreSessionOtp by remember { mutableStateOf<PendingPreSessionOtp?>(null) }
    val reduceMotion = rememberReducedMotionEnabled()

    LaunchedEffect(Unit) {
        when (val outcome = authService.restoreAndValidateSession()) {
            is SessionRestoreResult.Authenticated -> {
                sessionNotice = null
            }
            is SessionRestoreResult.Unauthenticated -> {
                sessionNotice = outcome.notice
            }
        }
        sessionRestoreComplete = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MorBilBgPrimary),
    ) {
        AnimatedContent(
            targetState = splashFinished,
            transitionSpec = {
                val enter = if (reduceMotion) {
                    fadeIn(tween(200))
                } else {
                    fadeIn(tween(SplashTimingSpec.AUTH_ENTER_MS, easing = FastOutSlowInEasing)) +
                        slideInVertically(
                            animationSpec = tween(
                                durationMillis = SplashTimingSpec.AUTH_ENTER_MS,
                                easing = FastOutSlowInEasing,
                            ),
                            initialOffsetY = { it / 16 },
                        )
                }
                val exit = fadeOut(
                    tween(
                        durationMillis = if (reduceMotion) 180 else SplashTimingSpec.EXIT_FADE_MS,
                        easing = FastOutSlowInEasing,
                    )
                )
                enter togetherWith exit
            },
            label = "morbilLaunchTransition",
        ) { isSplashComplete ->
            if (!isSplashComplete) {
                MorBilSplashScreen(
                    readyToProceed = sessionRestoreComplete,
                    onFinished = { splashFinished = true },
                )
            } else {
                val session = persistedSession
                if (!sessionRestoreComplete && session == null) {
                    CenteredStatusScreen("Restoring your MorBil session...")
                } else if (session == null) {
                    val pending = pendingPreSessionOtp
                    if (pending != null) {
                        EmailOtpVerificationScreen(
                            email = pending.email,
                            securityService = securityService,
                            sendInitialOtpOnAppear = true,
                            onVerified = {
                                val emailCopy = pending.email
                                val passwordCopy = pending.temporaryPassword
                                scope.launch {
                                    val saved = sessionStore.currentSession()
                                    if (saved != null) {
                                        pendingPreSessionOtp = null
                                        securityService.registerLoginSession()
                                    } else {
                                        val loginRes = authService.signInWithPassword(
                                            email = emailCopy,
                                            password = passwordCopy,
                                            rememberMe = true,
                                        )
                                        pendingPreSessionOtp = null
                                        loginRes.onSuccess {
                                            securityService.registerLoginSession()
                                        }.onFailure { err ->
                                            sessionNotice = err.localizedMessage
                                                ?: "Email verified! Please log in with your password to finish 2FA setup."
                                        }
                                    }
                                }
                            },
                            onSignOut = {
                                pendingPreSessionOtp = null
                            },
                        )
                    } else {
                        AuthScreen(
                            credentialStore = sessionStore,
                            authService = authService,
                            repository = repository,
                            securityService = securityService,
                            sessionNotice = sessionNotice,
                            onDismissNotice = { sessionNotice = null },
                            onPendingEmailOtp = { email, password ->
                                pendingPreSessionOtp = PendingPreSessionOtp(email = email, temporaryPassword = password)
                            },
                            onAuthSuccess = { sessionNotice = null },
                        )
                    }
                } else {
                    key(session.userId) {
                        SecurityVerificationGate(
                            session = session,
                            securityService = securityService,
                            authService = authService,
                            repository = repository,
                            credentialStore = sessionStore,
                            onSessionInvalidated = { notice ->
                                scope.launch {
                                    securityService.clearSessionCaches()
                                    authService.signOut()
                                    sessionNotice = notice
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityVerificationGate(
    session: SupabaseSession,
    securityService: MorBilSecurityService,
    authService: SupabaseAuthService,
    repository: MorBilRepository,
    credentialStore: RememberedCredentialStore,
    onSessionInvalidated: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var gateState by remember(session.userId) { mutableStateOf<SecurityGateState>(SecurityGateState.Checking) }
    var checkVersion by remember(session.userId) { mutableIntStateOf(0) }
    var sendInitialOtpOnEntry by remember(session.userId) { mutableStateOf(true) }

    LaunchedEffect(session.userId, checkVersion) {
        gateState = SecurityGateState.Checking
        val freshLoginStatus = if (checkVersion == 0) {
            securityService.consumeRecentLoginStatus(session.userId)
        } else {
            null
        }
        val statusResult = if (freshLoginStatus != null) {
            Result.success(freshLoginStatus)
        } else {
            securityService.fetchSecurityStatus()
        }
        statusResult.onSuccess { status ->
            if (status.sessionRevoked) {
                onSessionInvalidated("This device session was signed out or revoked. Please log in again.")
                return@LaunchedEffect
            }
            when {
                !status.emailVerified -> {
                    gateState = SecurityGateState.NeedsEmailOtp(status.email.ifBlank { session.email })
                }
                !status.totpEnrolled -> {
                    gateState = SecurityGateState.NeedsTotpSetup(status.email.ifBlank { session.email })
                }
                !status.sessionTwoFaVerified -> {
                                                                                                          
                    val readyStatus = if (status.sessionId == null) {
                        securityService.registerLoginSession().getOrElse { status }
                    } else {
                        status
                    }
                    gateState = SecurityGateState.NeedsTwoFactorChallenge(readyStatus)
                }
                else -> {
                    gateState = SecurityGateState.Authorized
                }
            }
        }.onFailure { err ->
            when {
                err is SupabaseApiException && err.isAuthInvalid -> {
                    onSessionInvalidated("Your session expired or was revoked. Please log in again.")
                }
                err is IOException && session.twoFaVerifiedLocally -> {
                                                                                                                
                    gateState = SecurityGateState.Authorized
                }
                else -> {
                    gateState = SecurityGateState.Error(
                        err.localizedMessage ?: "Unable to verify account security status with Supabase."
                    )
                }
            }
        }
    }

    when (val current = gateState) {
        SecurityGateState.Checking -> {
            CenteredStatusScreen("Verifying account security...")
        }

        is SecurityGateState.NeedsEmailOtp -> {
            EmailOtpVerificationScreen(
                email = current.email,
                securityService = securityService,
                sendInitialOtpOnAppear = sendInitialOtpOnEntry,
                onVerified = {
                    sendInitialOtpOnEntry = false
                    checkVersion++
                },
                onSignOut = {
                    scope.launch { onSessionInvalidated(null) }
                },
            )
        }

        is SecurityGateState.NeedsTotpSetup -> {
            MandatoryTwoFactorSetupScreen(
                email = current.email,
                securityService = securityService,
                onSetupFinished = { checkVersion++ },
                onSignOut = {
                    scope.launch { onSessionInvalidated(null) }
                },
            )
        }

        is SecurityGateState.NeedsTwoFactorChallenge -> {
            TwoFactorChallengeScreen(
                email = current.status.email.ifBlank { session.email },
                securityStatus = current.status,
                securityService = securityService,
                onVerified = { checkVersion++ },
                onSignOut = {
                    scope.launch { onSessionInvalidated(null) }
                },
            )
        }

        SecurityGateState.Authorized -> {
            AuthenticatedProfileGate(
                session = session,
                repository = repository,
                credentialStore = credentialStore,
                securityService = securityService,
                authService = authService,
                onSignOut = { onSessionInvalidated(null) },
            )
        }

        is SecurityGateState.Error -> {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MorBilBgPrimary,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MorBilGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp),
                    ) {
                        Text(
                            text = "Security Verification Required",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MorBilTextPrimary,
                        )
                        MorBilErrorBanner(message = current.message)
                        MorBilPrimaryButton(
                            text = "Retry Verification",
                            onClick = { checkVersion++ },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        MorBilSecondaryButton(
                            text = "Log Out",
                            onClick = { onSessionInvalidated(null) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredStatusScreen(message: String) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MorBilBgPrimary,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(color = MorBilSky)
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MorBilTextSecondary,
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedProfileGate(
    session: SupabaseSession,
    repository: MorBilRepository,
    credentialStore: RememberedCredentialStore,
    securityService: MorBilSecurityService,
    authService: SupabaseAuthService,
    onSignOut: () -> Unit,
) {
    var retryCounter by remember { mutableIntStateOf(0) }
    var confirmedProfile by remember(session.userId) { mutableStateOf<UserProfile?>(null) }

    val gateState by remember(session.userId, retryCounter) {
        repository.observeUserProfile(session.userId)
            .map { profile ->
                if (profile != null &&
                    profile.fullName.isNotBlank() &&
                    profile.username.isNotBlank() &&
                    profile.email.isNotBlank()
                ) {
                    ProfileGateState.Ready(profile)
                } else {
                    ProfileGateState.NeedsRegistration
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(
                    ProfileGateState.Error(
                        error.localizedMessage
                            ?: "Unable to load your profile from Supabase."
                    )
                )
            }
    }.collectAsStateWithLifecycle(initialValue = ProfileGateState.Loading)

    val effectiveState = when (val live = gateState) {
        is ProfileGateState.Ready -> live
        else -> confirmedProfile?.let { ProfileGateState.Ready(it) } ?: live
    }

    LaunchedEffect(effectiveState) {
        if (effectiveState is ProfileGateState.Ready) {
            val savedHint = effectiveState.profile.email
                .ifBlank { session.email }
                .ifBlank { effectiveState.profile.username }
            if (savedHint.isNotBlank()) {
                credentialStore.saveRememberedIdentifier(savedHint)
            }
        }
    }

    when (effectiveState) {
        ProfileGateState.Loading -> {
            CenteredStatusScreen("Syncing your MorBil profile...")
        }

        ProfileGateState.NeedsRegistration -> {
            CompleteRegistrationScreen(
                session = session,
                repository = repository,
                credentialStore = credentialStore,
                onRegistered = { saved -> confirmedProfile = saved },
                onSignOut = onSignOut,
            )
        }

        is ProfileGateState.Ready -> {
            MorBilMainFeature(
                currentUserId = session.userId,
                userEmail = effectiveState.profile.email.ifBlank { session.email },
                userDisplayName = effectiveState.profile.displayName.ifBlank {
                    effectiveState.profile.fullName.ifBlank { "MorBil Explorer" }
                },
                credentialStore = credentialStore,
                repository = repository,
                securityService = securityService,
                authService = authService,
                onSignOut = onSignOut,
            )
        }

        is ProfileGateState.Error -> {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MorBilBgPrimary,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MorBilGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp),
                    ) {
                        Text(
                            text = "Supabase Sync Issue",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MorBilTextPrimary,
                        )
                        MorBilErrorBanner(message = effectiveState.message)
                        MorBilPrimaryButton(
                            text = "Retry Connection",
                            onClick = { retryCounter++ },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        MorBilSecondaryButton(
                            text = "Log Out",
                            onClick = onSignOut,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
