package com.example.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.morBilCredentialDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "morbil_session_preferences"
)

data class SupabaseSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
    val expiresAtEpochSec: Long,
    val securitySessionId: String? = null,
    val securitySessionToken: String? = null,
    val twoFaVerifiedLocally: Boolean = false,
) {
    fun isExpiringSoon(nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean =
        expiresAtEpochSec <= nowEpochSec + 60L
}

data class RememberedSessionState(
    val rememberMeEnabled: Boolean = true,
    val rememberedIdentifier: String = "",
)

internal object RememberedIdentifierSanitizer {
    fun normalize(raw: String): String =
        raw.trim().take(120)

    fun looksSafeIdentifier(raw: String): Boolean {
        val cleaned = normalize(raw)
        if (cleaned.isEmpty()) return false
        return !cleaned.contains('\n') && !cleaned.contains('\r')
    }
}

private object KeystoreAesGcmCipher {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "morbil_remember_me_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_LENGTH_BYTES = 12

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(encoded: String): String? {
        if (encoded.isBlank()) return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= IV_LENGTH_BYTES) return null
            val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
            val cipherText = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherText), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            Log.w("SessionStore", "Could not decrypt stored value: ${e.message}")
            null
        }
    }
}

   
                                                                                  
                                                                        
                                                       
   
class RememberedCredentialStore(context: Context) {
    private val dataStore = context.applicationContext.morBilCredentialDataStore

    private object Keys {
        val REMEMBER_ME_ENABLED = booleanPreferencesKey("remember_me_enabled")
        val ENCRYPTED_IDENTIFIER = stringPreferencesKey("encrypted_login_identifier")
        val ENCRYPTED_SESSION = stringPreferencesKey("encrypted_supabase_session")
        val ENCRYPTED_DEVICE_ID = stringPreferencesKey("encrypted_device_id")
    }

    val stateFlow: Flow<RememberedSessionState> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val rememberEnabled = prefs[Keys.REMEMBER_ME_ENABLED] ?: true
            val encrypted = prefs[Keys.ENCRYPTED_IDENTIFIER].orEmpty()
            val decrypted = if (rememberEnabled && encrypted.isNotBlank()) {
                KeystoreAesGcmCipher.decrypt(encrypted).orEmpty()
            } else {
                ""
            }
            RememberedSessionState(
                rememberMeEnabled = rememberEnabled,
                rememberedIdentifier = decrypted,
            )
        }

    val sessionFlow: Flow<SupabaseSession?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            decodeSession(prefs[Keys.ENCRYPTED_SESSION])
        }

    suspend fun currentRememberedState(): RememberedSessionState = stateFlow.first()

    suspend fun currentSession(): SupabaseSession? = sessionFlow.first()

    suspend fun currentSecuritySessionToken(): String? =
        currentSession()?.securitySessionToken?.takeIf { it.isNotBlank() }

    suspend fun getOrCreateDeviceId(): String {
        val prefs = dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .first()
        val existing = prefs[Keys.ENCRYPTED_DEVICE_ID]?.let { KeystoreAesGcmCipher.decrypt(it) }
        if (!existing.isNullOrBlank() && existing.length >= 16) {
            return existing
        }
        val generated = UUID.randomUUID().toString()
        dataStore.edit { mutablePrefs ->
            try {
                mutablePrefs[Keys.ENCRYPTED_DEVICE_ID] = KeystoreAesGcmCipher.encrypt(generated)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            }
        }
        return generated
    }

    suspend fun saveSession(
        session: SupabaseSession,
        rememberMe: Boolean? = null,
        identifierHint: String? = null,
    ) {
        val existing = currentSession()
        val mergedSession = session.copy(
            securitySessionId = session.securitySessionId ?: existing?.securitySessionId,
            securitySessionToken = session.securitySessionToken ?: existing?.securitySessionToken,
            twoFaVerifiedLocally = session.twoFaVerifiedLocally || (existing?.twoFaVerifiedLocally == true && existing.userId == session.userId),
        )
        persistSessionInternal(mergedSession, rememberMe, identifierHint)
    }

    suspend fun updateSecuritySessionBinding(
        securitySessionId: String?,
        securitySessionToken: String?,
        twoFaVerifiedLocally: Boolean,
    ) {
        val existing = currentSession() ?: return
        val updated = existing.copy(
            securitySessionId = securitySessionId ?: existing.securitySessionId,
            securitySessionToken = securitySessionToken ?: existing.securitySessionToken,
            twoFaVerifiedLocally = twoFaVerifiedLocally,
        )
        persistSessionInternal(updated, rememberMe = null, identifierHint = null)
    }

    private suspend fun persistSessionInternal(
        session: SupabaseSession,
        rememberMe: Boolean?,
        identifierHint: String?,
    ) {
        val payloadJson = JSONObject().apply {
            put("accessToken", session.accessToken)
            put("refreshToken", session.refreshToken)
            put("userId", session.userId)
            put("email", session.email)
            put("expiresAtEpochSec", session.expiresAtEpochSec)
            if (!session.securitySessionId.isNullOrBlank()) {
                put("securitySessionId", session.securitySessionId)
            }
            if (!session.securitySessionToken.isNullOrBlank()) {
                put("securitySessionToken", session.securitySessionToken)
            }
            put("twoFaVerifiedLocally", session.twoFaVerifiedLocally)
        }.toString()

        dataStore.edit { prefs ->
            try {
                prefs[Keys.ENCRYPTED_SESSION] = KeystoreAesGcmCipher.encrypt(payloadJson)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("SessionStore", "Could not persist encrypted session: ${e.message}")
            }

            val shouldRemember = rememberMe ?: (prefs[Keys.REMEMBER_ME_ENABLED] ?: true)
            prefs[Keys.REMEMBER_ME_ENABLED] = shouldRemember
            val cleanHint = RememberedIdentifierSanitizer.normalize(
                identifierHint ?: session.email
            )
            if (shouldRemember && RememberedIdentifierSanitizer.looksSafeIdentifier(cleanHint)) {
                try {
                    prefs[Keys.ENCRYPTED_IDENTIFIER] = KeystoreAesGcmCipher.encrypt(cleanHint)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w("SessionStore", "Could not persist remembered identifier: ${e.message}")
                }
            } else if (!shouldRemember) {
                prefs.remove(Keys.ENCRYPTED_IDENTIFIER)
            }
        }
    }

    suspend fun clearSessionOnly() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_SESSION)
            val keepHint = prefs[Keys.REMEMBER_ME_ENABLED] ?: true
            if (!keepHint) {
                prefs.remove(Keys.ENCRYPTED_IDENTIFIER)
            }
        }
    }

    suspend fun setRememberMeEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.REMEMBER_ME_ENABLED] = enabled
            if (!enabled) {
                prefs.remove(Keys.ENCRYPTED_IDENTIFIER)
            }
        }
    }

    suspend fun saveRememberedIdentifier(identifier: String) {
        val clean = RememberedIdentifierSanitizer.normalize(identifier)
        dataStore.edit { prefs ->
            if ((prefs[Keys.REMEMBER_ME_ENABLED] ?: true) &&
                RememberedIdentifierSanitizer.looksSafeIdentifier(clean)
            ) {
                try {
                    prefs[Keys.ENCRYPTED_IDENTIFIER] = KeystoreAesGcmCipher.encrypt(clean)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                }
            }
        }
    }

    suspend fun clearSavedIdentifier() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_IDENTIFIER)
        }
    }

    private fun decodeSession(encoded: String?): SupabaseSession? {
        if (encoded.isNullOrBlank()) return null
        val jsonText = KeystoreAesGcmCipher.decrypt(encoded) ?: return null
        return try {
            val obj = JSONObject(jsonText)
            val accessToken = obj.optString("accessToken")
            val refreshToken = obj.optString("refreshToken")
            val userId = obj.optString("userId")
            val email = obj.optString("email")
            val expiresAt = obj.optLong("expiresAtEpochSec", 0L)
            val securitySessionId = obj.optString("securitySessionId").takeIf { it.isNotBlank() }
            val securitySessionToken = obj.optString("securitySessionToken").takeIf { it.isNotBlank() }
            val twoFaVerifiedLocally = obj.optBoolean("twoFaVerifiedLocally", false)
            if (accessToken.isBlank() || refreshToken.isBlank() || userId.isBlank()) {
                null
            } else {
                SupabaseSession(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    userId = userId,
                    email = email,
                    expiresAtEpochSec = expiresAt,
                    securitySessionId = securitySessionId,
                    securitySessionToken = securitySessionToken,
                    twoFaVerifiedLocally = twoFaVerifiedLocally,
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
