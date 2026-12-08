package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

private val Context.morBilProfileSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "morbil_profile_settings"
)

data class ProfilePreferences(
    val avatarPath: String? = null,
    val bannerPath: String? = null,
    val bannerPreset: String = "FESTIVAL",
    val bannerLocation: String = "",
    val eventRemindersEnabled: Boolean = true,
    val communityUpdatesEnabled: Boolean = true,
    val securityAlertsEnabled: Boolean = true,
    val nearbyGpsEnabled: Boolean = true,
) {
    fun existingAvatarFile(): File? =
        avatarPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }

    fun existingBannerFile(): File? =
        bannerPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
}

class ProfileSettingsStore(private val context: Context) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.morBilProfileSettingsDataStore

    private fun keyAvatar(uid: String) = stringPreferencesKey("avatar_path_$uid")
    private fun keyBanner(uid: String) = stringPreferencesKey("banner_path_$uid")
    private fun keyBannerPreset(uid: String) = stringPreferencesKey("banner_preset_$uid")
    private fun keyBannerLocation(uid: String) = stringPreferencesKey("banner_location_$uid")
    private fun keyEventReminders(uid: String) = booleanPreferencesKey("notif_events_$uid")
    private fun keyCommunityUpdates(uid: String) = booleanPreferencesKey("notif_community_$uid")
    private fun keySecurityAlerts(uid: String) = booleanPreferencesKey("notif_security_$uid")
    private fun keyNearbyGps(uid: String) = booleanPreferencesKey("nearby_gps_$uid")

    private fun safeUidSegment(userId: String): String =
        userId.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "default_user" }.take(64)

    fun observeSettings(userId: String): Flow<ProfilePreferences> {
        val safeUid = safeUidSegment(userId)
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { prefs ->
                ProfilePreferences(
                    avatarPath = prefs[keyAvatar(safeUid)],
                    bannerPath = prefs[keyBanner(safeUid)],
                    bannerPreset = prefs[keyBannerPreset(safeUid)] ?: "FESTIVAL",
                    bannerLocation = prefs[keyBannerLocation(safeUid)].orEmpty(),
                    eventRemindersEnabled = prefs[keyEventReminders(safeUid)] ?: true,
                    communityUpdatesEnabled = prefs[keyCommunityUpdates(safeUid)] ?: true,
                    securityAlertsEnabled = prefs[keySecurityAlerts(safeUid)] ?: true,
                    nearbyGpsEnabled = prefs[keyNearbyGps(safeUid)] ?: true,
                )
            }
    }

    suspend fun savePickedProfilePhoto(userId: String, uri: Uri): Result<String> =
        savePickedImageInternal(userId = userId, kind = "avatar", uri = uri, maxDimension = 512)

    suspend fun savePickedBannerPhoto(userId: String, uri: Uri): Result<String> =
        savePickedImageInternal(userId = userId, kind = "banner", uri = uri, maxDimension = 1200)

    private suspend fun savePickedImageInternal(
        userId: String,
        kind: String,
        uri: Uri,
        maxDimension: Int,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val safeUid = safeUidSegment(userId)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected image."))

            val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalArgumentException("Could not decode selected image."))

            val mediaDir = File(appContext.filesDir, "morbil_media").apply {
                if (!exists()) mkdirs()
            }

            // Clean up any older cached image of the same kind for this user
            mediaDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("${safeUid}_${kind}_")) {
                    file.delete()
                }
            }

            val targetFile = File(mediaDir, "${safeUid}_${kind}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(targetFile).use { out ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            decoded.recycle()

            val absolutePath = targetFile.absolutePath
            dataStore.edit { prefs ->
                if (kind == "avatar") {
                    prefs[keyAvatar(safeUid)] = absolutePath
                } else {
                    prefs[keyBanner(safeUid)] = absolutePath
                    prefs[keyBannerPreset(safeUid)] = "CUSTOM"
                }
            }
            Result.success(absolutePath)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearProfilePhoto(userId: String) = withContext(Dispatchers.IO) {
        val safeUid = safeUidSegment(userId)
        val mediaDir = File(appContext.filesDir, "morbil_media")
        mediaDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("${safeUid}_avatar_")) {
                file.delete()
            }
        }
        dataStore.edit { prefs ->
            prefs.remove(keyAvatar(safeUid))
        }
    }

    suspend fun selectBannerPreset(userId: String, presetKey: String) = withContext(Dispatchers.IO) {
        val safeUid = safeUidSegment(userId)
        val mediaDir = File(appContext.filesDir, "morbil_media")
        mediaDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("${safeUid}_banner_")) {
                file.delete()
            }
        }
        dataStore.edit { prefs ->
            prefs.remove(keyBanner(safeUid))
            prefs[keyBannerPreset(safeUid)] = presetKey
        }
    }

    suspend fun saveBannerLocation(userId: String, location: String) {
        val safeUid = safeUidSegment(userId)
        val cleaned = location.trim().take(80)
        dataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(keyBannerLocation(safeUid))
            } else {
                prefs[keyBannerLocation(safeUid)] = cleaned
            }
        }
    }

    suspend fun updateNotificationSettings(
        userId: String,
        eventReminders: Boolean? = null,
        communityUpdates: Boolean? = null,
        securityAlerts: Boolean? = null,
        nearbyGps: Boolean? = null,
    ) {
        val safeUid = safeUidSegment(userId)
        dataStore.edit { prefs ->
            if (eventReminders != null) prefs[keyEventReminders(safeUid)] = eventReminders
            if (communityUpdates != null) prefs[keyCommunityUpdates(safeUid)] = communityUpdates
            if (securityAlerts != null) prefs[keySecurityAlerts(safeUid)] = securityAlerts
            if (nearbyGps != null) prefs[keyNearbyGps(safeUid)] = nearbyGps
        }
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        if (width <= 0 || height <= 0) return 1
        while ((width / inSampleSize) > maxDim * 2 || (height / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }
}
