package com.neuronotify.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * User preferences stored locally.
 */
@Entity(tableName = "user_preferences")
data class UserPreferencesEntity(
    @PrimaryKey
    val id: Int = 1, // Singleton
    val naturalLanguagePreferences: String = "", // e.g., "Only notify me for family, money, or work"
    val currentMode: UserMode = UserMode.NORMAL,
    val cloudLlmEnabled: Boolean = true,
    val onDeviceFallback: Boolean = true,
    val dataRetentionHours: Int = 24,
    val sleepStartHour: Int = 22,
    val sleepEndHour: Int = 7,
    val homeLatitude: Double? = null,
    val homeLongitude: Double? = null,
    val workLatitude: Double? = null,
    val workLongitude: Double? = null,
    // Tone & personality preferences (stored as JSON string)
    val tonePreferences: String? = null,     // JSON of TonePreference
    val weatherApiKey: String? = null,       // OpenWeatherMap API key
    val newsApiKey: String? = null           // NewsAPI key for trending
)

/**
 * User modes that affect AI decision behavior.
 */
enum class UserMode {
    NORMAL,
    DEEP_FOCUS,
    STUDY,
    SLEEP,
    MEETING,
    EMERGENCY
}

/**
 * Per-app override settings.
 */
@Entity(tableName = "app_overrides")
data class AppOverride(
    @PrimaryKey
    val packageName: String,
    val alwaysAllow: Boolean = false,
    val alwaysBlock: Boolean = false,
    val customPriority: Priority? = null,
    val notes: String? = null
)
