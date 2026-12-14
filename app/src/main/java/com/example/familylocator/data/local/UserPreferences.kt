package com.example.familylocator.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.familylocator.model.DestinationTemplate
import com.example.familylocator.model.TripHistoryEntry
import com.example.familylocator.model.UserProfile
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class UserPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasCompletedOnboarding(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, completed).apply()
    }

    fun getOrCreateUserId(): String {
        val existing = prefs.getString(KEY_USER_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "usr_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        prefs.edit().putString(KEY_USER_ID, created).apply()
        return created
    }

    fun getOrCreatePairingCode(): String {
        val existing = prefs.getString(KEY_PAIRING_CODE, null)
        if (!existing.isNullOrBlank()) return existing
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val suffix = (1..6).map { chars.random() }.joinToString("")
        val created = "FL-$suffix"
        prefs.edit().putString(KEY_PAIRING_CODE, created).apply()
        return created
    }

    fun loadUserProfile(): UserProfile {
        val id = getOrCreateUserId()
        val pairingCode = getOrCreatePairingCode()
        return UserProfile(
            id = id,
            name = prefs.getString(KEY_NAME, "") ?: "",
            email = prefs.getString(KEY_EMAIL, "") ?: "",
            mobile = prefs.getString(KEY_MOBILE, "") ?: "",
            bio = prefs.getString(KEY_BIO, "Live Location Active") ?: "Live Location Active",
            avatarInitials = prefs.getString(KEY_INITIALS, "ME") ?: "ME",
            colorHex = prefs.getString(KEY_COLOR_HEX, "#EC407A") ?: "#EC407A",
            pairingCode = pairingCode,
            partnerId = prefs.getString(KEY_PARTNER_ID, null),
            partnerName = prefs.getString(KEY_PARTNER_NAME, null),
            pairChannelId = prefs.getString(KEY_PAIR_CHANNEL_ID, "pair_$pairingCode") ?: "pair_$pairingCode",
            isPaired = prefs.getBoolean(KEY_IS_PAIRED, false),
            isMonitoringActive = prefs.getBoolean(KEY_IS_MONITORING_ACTIVE, false),
            homeAddress = prefs.getString(KEY_HOME_ADDRESS, "") ?: "",
            workAddress = prefs.getString(KEY_WORK_ADDRESS, "") ?: "",
            schoolAddress = prefs.getString(KEY_SCHOOL_ADDRESS, "") ?: "",
            homeLat = prefs.getFloat(KEY_HOME_LAT, 0f).takeIf { it != 0f }?.toDouble(),
            homeLon = prefs.getFloat(KEY_HOME_LON, 0f).takeIf { it != 0f }?.toDouble(),
            workLat = prefs.getFloat(KEY_WORK_LAT, 0f).takeIf { it != 0f }?.toDouble(),
            workLon = prefs.getFloat(KEY_WORK_LON, 0f).takeIf { it != 0f }?.toDouble(),
            schoolLat = prefs.getFloat(KEY_SCHOOL_LAT, 0f).takeIf { it != 0f }?.toDouble(),
            schoolLon = prefs.getFloat(KEY_SCHOOL_LON, 0f).takeIf { it != 0f }?.toDouble()
        )
    }

    fun saveUserProfile(profile: UserProfile) {
        prefs.edit().apply {
            putString(KEY_USER_ID, profile.id)
            putString(KEY_NAME, profile.name)
            putString(KEY_EMAIL, profile.email)
            putString(KEY_MOBILE, profile.mobile)
            putString(KEY_BIO, profile.bio)
            putString(KEY_INITIALS, profile.avatarInitials)
            putString(KEY_COLOR_HEX, profile.colorHex)
            putString(KEY_PAIRING_CODE, profile.pairingCode)
            putString(KEY_PARTNER_ID, profile.partnerId)
            putString(KEY_PARTNER_NAME, profile.partnerName)
            putString(KEY_PAIR_CHANNEL_ID, profile.pairChannelId)
            putBoolean(KEY_IS_PAIRED, profile.isPaired)
            putBoolean(KEY_IS_MONITORING_ACTIVE, profile.isMonitoringActive)
            putString(KEY_HOME_ADDRESS, profile.homeAddress)
            putString(KEY_WORK_ADDRESS, profile.workAddress)
            putString(KEY_SCHOOL_ADDRESS, profile.schoolAddress)
            putFloat(KEY_HOME_LAT, profile.homeLat?.toFloat() ?: 0f)
            putFloat(KEY_HOME_LON, profile.homeLon?.toFloat() ?: 0f)
            putFloat(KEY_WORK_LAT, profile.workLat?.toFloat() ?: 0f)
            putFloat(KEY_WORK_LON, profile.workLon?.toFloat() ?: 0f)
            putFloat(KEY_SCHOOL_LAT, profile.schoolLat?.toFloat() ?: 0f)
            putFloat(KEY_SCHOOL_LON, profile.schoolLon?.toFloat() ?: 0f)
        }.apply()
    }

    fun loadCustomDestinationTemplates(): List<DestinationTemplate> {
        val raw = prefs.getString(KEY_CUSTOM_TEMPLATES, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<DestinationTemplate>>(raw)
                .filterNot { it.id in BUILT_IN_TEMPLATE_IDS }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveCustomDestinationTemplates(templates: List<DestinationTemplate>) {
        val customTemplates = templates.filterNot { it.id in BUILT_IN_TEMPLATE_IDS }
        try {
            prefs.edit()
                .putString(KEY_CUSTOM_TEMPLATES, json.encodeToString(customTemplates))
                .apply()
        } catch (_: Exception) {
        }
    }

    fun getLastMonitorStopTimestamp(): Long = prefs.getLong(KEY_LAST_STOP_TS, 0L)

    fun setLastMonitorStopTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_LAST_STOP_TS, ts).apply()
    }

    fun loadTripHistory(): List<TripHistoryEntry> {
        val raw = prefs.getString(KEY_TRIP_HISTORY, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<TripHistoryEntry>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveTripHistory(entries: List<TripHistoryEntry>) {
        val trimmed = entries.take(50)
        try {
            prefs.edit().putString(KEY_TRIP_HISTORY, json.encodeToString(trimmed)).apply()
        } catch (_: Exception) {
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    companion object {
        private const val PREFS_NAME = "family_locator_prefs"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_NAME = "name"
        private const val KEY_EMAIL = "email"
        private const val KEY_MOBILE = "mobile"
        private const val KEY_BIO = "bio"
        private const val KEY_INITIALS = "initials"
        private const val KEY_COLOR_HEX = "color_hex"
        private const val KEY_PAIRING_CODE = "pairing_code"
        private const val KEY_PARTNER_ID = "partner_id"
        private const val KEY_PARTNER_NAME = "partner_name"
        private const val KEY_PAIR_CHANNEL_ID = "pair_channel_id"
        private const val KEY_IS_PAIRED = "is_paired"
        private const val KEY_IS_MONITORING_ACTIVE = "is_monitoring_active"
        private const val KEY_HOME_ADDRESS = "home_address"
        private const val KEY_WORK_ADDRESS = "work_address"
        private const val KEY_SCHOOL_ADDRESS = "school_address"
        private const val KEY_HOME_LAT = "home_lat"
        private const val KEY_HOME_LON = "home_lon"
        private const val KEY_WORK_LAT = "work_lat"
        private const val KEY_WORK_LON = "work_lon"
        private const val KEY_SCHOOL_LAT = "school_lat"
        private const val KEY_SCHOOL_LON = "school_lon"
        private const val KEY_LAST_STOP_TS = "last_stop_ts"
        private const val KEY_TRIP_HISTORY = "trip_history_json"
        private const val KEY_CUSTOM_TEMPLATES = "custom_destination_templates_json"
        private val BUILT_IN_TEMPLATE_IDS = setOf("home", "work", "school")
    }
}
