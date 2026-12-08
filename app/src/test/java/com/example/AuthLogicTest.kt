package com.example

import com.example.data.AuthInputValidator
import com.example.data.ProfileValidator
import com.example.model.EventCategory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthLogicTest {

    @Test
    fun `validateRegistration accepts complete valid profile inputs`() {
        val error = ProfileValidator.validateRegistration(
            fullName = "Amina Wanjiku",
            username = "@amina.wanjiku",
            email = "amina@example.co.ke",
            homeCity = "Nairobi",
            bio = "Afrobeats concerts & East Africa tech meetups",
            interests = listOf(EventCategory.CONCERT, EventCategory.TALK),
        )
        assertNull(error)
    }

    @Test
    fun `validateRegistration rejects invalid names usernames emails cities bios and empty interests`() {
        assertNotNull(
            ProfileValidator.validateRegistration(
                fullName = "A",
                username = "amina_k",
                email = "amina@example.com",
                homeCity = "Nairobi",
                bio = null,
                interests = listOf(EventCategory.CONCERT),
            )
        )
        assertNotNull(
            ProfileValidator.validateRegistration(
                fullName = "Amina Wanjiku",
                username = "bad handle!",
                email = "amina@example.com",
                homeCity = "Nairobi",
                bio = null,
                interests = listOf(EventCategory.CONCERT),
            )
        )
        assertNotNull(
            ProfileValidator.validateRegistration(
                fullName = "Amina Wanjiku",
                username = "amina_k",
                email = "not-an-email",
                homeCity = "Nairobi",
                bio = null,
                interests = listOf(EventCategory.CONCERT),
            )
        )
        assertNotNull(
            ProfileValidator.validateRegistration(
                fullName = "Amina Wanjiku",
                username = "amina_k",
                email = "amina@example.com",
                homeCity = "",
                bio = null,
                interests = listOf(EventCategory.CONCERT),
            )
        )
        assertNotNull(
            ProfileValidator.validateRegistration(
                fullName = "Amina Wanjiku",
                username = "amina_k",
                email = "amina@example.com",
                homeCity = "Nairobi",
                bio = "x".repeat(201),
                interests = listOf(EventCategory.CONCERT),
            )
        )
        assertNotNull(
            ProfileValidator.validateRegistration(
                fullName = "Amina Wanjiku",
                username = "amina_k",
                email = "amina@example.com",
                homeCity = "Nairobi",
                bio = null,
                interests = emptyList(),
            )
        )
    }

    @Test
    fun `validateProfileUpdate enforces displayName and allows optional bio`() {
        assertNull(
            ProfileValidator.validateProfileUpdate(
                fullName = "Amina Wanjiku",
                displayName = "Amina W.",
                username = "amina_w",
                homeCity = "Mombasa",
                bio = "",
                interests = listOf(EventCategory.FESTIVAL),
            )
        )
        assertNotNull(
            ProfileValidator.validateProfileUpdate(
                fullName = "Amina Wanjiku",
                displayName = "",
                username = "amina_w",
                homeCity = "Mombasa",
                bio = null,
                interests = listOf(EventCategory.FESTIVAL),
            )
        )
    }

    @Test
    fun `suggestUsername produces a valid sanitized handle`() {
        val handle = ProfileValidator.suggestUsername("Amina Wanjiku!", "amina@example.com")
        assertTrue(handle.matches(Regex("^[a-zA-Z0-9_.]{3,30}$")))
        assertEquals("amina.wanjiku", handle)

        val fallback = ProfileValidator.suggestUsername("!!", null)
        assertTrue(fallback.matches(Regex("^[a-zA-Z0-9_.]{3,30}$")))
        assertEquals("morbil.user", fallback)
    }

    @Test
    fun `remembered identifier sanitizer trims truncates and rejects multiline input`() {
        assertEquals(
            "amina@example.com",
            com.example.auth.RememberedIdentifierSanitizer.normalize("  amina@example.com  ")
        )
        assertEquals(
            120,
            com.example.auth.RememberedIdentifierSanitizer.normalize("a".repeat(200)).length
        )
        assertTrue(com.example.auth.RememberedIdentifierSanitizer.looksSafeIdentifier("amina.ke"))
        org.junit.Assert.assertFalse(
            com.example.auth.RememberedIdentifierSanitizer.looksSafeIdentifier("   ")
        )
        org.junit.Assert.assertFalse(
            com.example.auth.RememberedIdentifierSanitizer.looksSafeIdentifier("amina\nsecret")
        )
    }

    @Test
    fun `auth input validator validates login signup and password reset forms`() {
        assertNull(AuthInputValidator.validateLogIn("amina@example.co.ke", "pass1234"))
        assertNotNull(AuthInputValidator.validateLogIn("bad-email", "pass1234"))
        assertNotNull(AuthInputValidator.validateLogIn("amina@example.co.ke", ""))

        assertNull(AuthInputValidator.validateResetEmail("amina@example.co.ke"))
        assertNotNull(AuthInputValidator.validateResetEmail("invalid"))

        assertNull(
            AuthInputValidator.validateSignUp(
                fullName = "Amina Wanjiku",
                username = "amina_w",
                email = "amina@example.co.ke",
                password = "strongPassword99",
                confirmPassword = "strongPassword99",
                homeCity = "Nairobi",
                bio = "Tech & live music",
                interests = listOf(EventCategory.CONCERT),
            )
        )
        assertNotNull(
            AuthInputValidator.validateSignUp(
                fullName = "Amina Wanjiku",
                username = "amina_w",
                email = "amina@example.co.ke",
                password = "short",
                confirmPassword = "short",
                homeCity = "Nairobi",
                bio = null,
                interests = listOf(EventCategory.CONCERT),
            )
        )
        assertNotNull(
            AuthInputValidator.validateSignUp(
                fullName = "Amina Wanjiku",
                username = "amina_w",
                email = "amina@example.co.ke",
                password = "strongPassword99",
                confirmPassword = "differentPassword99",
                homeCity = "Nairobi",
                bio = null,
                interests = listOf(EventCategory.CONCERT),
            )
        )
    }

    @Test
    fun `security input validator normalizes six digit codes recovery codes and manual secrets`() {
        assertEquals("482910", com.example.model.SecurityInputValidator.normalizeOtpDigits("48-29 1099"))
        assertNull(com.example.model.SecurityInputValidator.validateSixDigitCode("019283", "authenticator code"))
        assertNotNull(com.example.model.SecurityInputValidator.validateSixDigitCode("12345", "authenticator code"))

        assertEquals("ABCD-EFGH", com.example.model.SecurityInputValidator.formatRecoveryCodeInput("ab cd!efgh12"))
        assertNull(com.example.model.SecurityInputValidator.validateRecoveryCode("ABCD-EFGH"))
        assertNotNull(com.example.model.SecurityInputValidator.validateRecoveryCode("ABCD-EF"))

        assertEquals("JBSW Y3DP EHPK 3PXP", com.example.model.SecurityInputValidator.formatManualSecret("jbswy3dpehpk3pxp"))
    }

    @Test
    fun `security status requires verified email enrolled totp active session and non-revoked state`() {
        val fullyAuthorized = com.example.model.SecurityStatus(
            email = "amina@example.co.ke",
            emailVerified = true,
            totpEnrolled = true,
            sessionTwoFaVerified = true,
            sessionRevoked = false,
        )
        assertTrue(fullyAuthorized.isFullyAuthorized)

        org.junit.Assert.assertFalse(fullyAuthorized.copy(emailVerified = false).isFullyAuthorized)
        org.junit.Assert.assertFalse(fullyAuthorized.copy(totpEnrolled = false).isFullyAuthorized)
        org.junit.Assert.assertFalse(fullyAuthorized.copy(sessionTwoFaVerified = false).isFullyAuthorized)
        org.junit.Assert.assertFalse(fullyAuthorized.copy(sessionRevoked = true).isFullyAuthorized)
    }

    @Test
    fun `splash timing waits for both minimum animation hold and session restoration`() {
        assertTrue(com.example.ui.components.SplashTimingSpec.holdDurationMillis(reduceMotion = false) in 2000L..3500L)
        assertTrue(
            com.example.ui.components.SplashTimingSpec.holdDurationMillis(reduceMotion = true) <
                com.example.ui.components.SplashTimingSpec.holdDurationMillis(reduceMotion = false)
        )
        org.junit.Assert.assertFalse(
            com.example.ui.components.SplashTimingSpec.canAdvance(minimumElapsed = false, sessionRestoreComplete = true)
        )
        org.junit.Assert.assertFalse(
            com.example.ui.components.SplashTimingSpec.canAdvance(minimumElapsed = true, sessionRestoreComplete = false)
        )
        assertTrue(
            com.example.ui.components.SplashTimingSpec.canAdvance(minimumElapsed = true, sessionRestoreComplete = true)
        )
    }

    @Test
    fun `otp dispatch coordinator coalesces concurrent calls and supports forced resend`() = runBlocking {
        var now = 1_000_000L
        var networkCalls = 0
        val coordinator = com.example.data.OtpDispatchCoordinator(nowMs = { now })

        val gate = CompletableDeferred<Unit>()
        val first = async {
            coordinator.getOrStart(
                email = "Amina@Example.com",
                forceResend = false,
                scope = this@runBlocking,
            ) {
                networkCalls += 1
                gate.await()
                Result.success(com.example.data.OtpDispatchInfo(expiresInSeconds = 600, cooldownSeconds = 60))
            }
        }
        val second = async {
            coordinator.getOrStart(
                email = "amina@example.com",
                forceResend = false,
                scope = this@runBlocking,
            ) {
                networkCalls += 1
                Result.success(com.example.data.OtpDispatchInfo(expiresInSeconds = 600, cooldownSeconds = 60))
            }
        }

        yield()
        gate.complete(Unit)

        assertTrue(first.await().isSuccess)
        assertTrue(second.await().isSuccess)
        assertEquals(1, networkCalls)

        now += 15_000L
        val cached = coordinator.getOrStart(
            email = "amina@example.com",
            forceResend = false,
            scope = this@runBlocking,
        ) {
            networkCalls += 1
            Result.success(com.example.data.OtpDispatchInfo(expiresInSeconds = 600, cooldownSeconds = 60))
        }.getOrThrow()
        assertEquals(1, networkCalls)
        assertTrue(cached.alreadyDispatched)
        assertEquals(45, cached.cooldownSeconds)
        assertEquals(585, cached.expiresInSeconds)

        val forced = coordinator.getOrStart(
            email = "amina@example.com",
            forceResend = true,
            scope = this@runBlocking,
        ) {
            networkCalls += 1
            Result.success(com.example.data.OtpDispatchInfo(expiresInSeconds = 600, cooldownSeconds = 60))
        }.getOrThrow()
        assertEquals(2, networkCalls)
        org.junit.Assert.assertFalse(forced.alreadyDispatched)
    }

    @Test
    fun `otp dispatch coordinator recordDispatched skips redundant initial network request`() = runBlocking {
        var now = 2_000_000L
        var networkCalls = 0
        val coordinator = com.example.data.OtpDispatchCoordinator(nowMs = { now })

        coordinator.recordDispatched(
            email = "MarvinFrank2680@gmail.com",
            info = com.example.data.OtpDispatchInfo(expiresInSeconds = 600, cooldownSeconds = 60),
        )

        now += 5_000L
        val cached = coordinator.getOrStart(
            email = "marvinfrank2680@gmail.com",
            forceResend = false,
            scope = this@runBlocking,
        ) {
            networkCalls += 1
            Result.success(com.example.data.OtpDispatchInfo(expiresInSeconds = 600, cooldownSeconds = 60))
        }.getOrThrow()

        assertEquals(0, networkCalls)
        assertTrue(cached.alreadyDispatched)
        assertEquals(55, cached.cooldownSeconds)
        assertEquals(595, cached.expiresInSeconds)
    }

    @Test
    fun `auth input validator validates password recovery OTP and matching new password`() {
        assertNull(
            AuthInputValidator.validatePasswordRecoveryCompletion(
                email = "amina@example.co.ke",
                otp = "482910",
                newPassword = "newStrongPassword9",
                confirmNewPassword = "newStrongPassword9",
            )
        )
        assertNotNull(
            AuthInputValidator.validatePasswordRecoveryCompletion(
                email = "invalid-email",
                otp = "482910",
                newPassword = "newStrongPassword9",
                confirmNewPassword = "newStrongPassword9",
            )
        )
        assertNotNull(
            AuthInputValidator.validatePasswordRecoveryCompletion(
                email = "amina@example.co.ke",
                otp = "12345",
                newPassword = "newStrongPassword9",
                confirmNewPassword = "newStrongPassword9",
            )
        )
        assertNotNull(
            AuthInputValidator.validatePasswordRecoveryCompletion(
                email = "amina@example.co.ke",
                otp = "482910",
                newPassword = "short",
                confirmNewPassword = "short",
            )
        )
        assertNotNull(
            AuthInputValidator.validatePasswordRecoveryCompletion(
                email = "amina@example.co.ke",
                otp = "482910",
                newPassword = "newStrongPassword9",
                confirmNewPassword = "differentPassword9",
            )
        )
    }
}
