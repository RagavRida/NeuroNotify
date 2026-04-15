package com.neuronotify.sdk.config

import com.neuronotify.sdk.models.*

/**
 * Internal SDK configuration.
 */
data class SDKConfig(
    val apiKey: String,
    val brandConfig: BrandConfig,
    val baseUrl: String = "https://api.neuronotify.ai",
    val enableAgents: Boolean = true,
    val enableWeather: Boolean = true,
    val enableTrending: Boolean = true,
    var customRules: List<CustomRule> = emptyList(),
    val webhookUrl: String? = null,

    // Mutable runtime state
    var tonePreference: TonePreferenceInput? = null,
    var cachedContext: ContextInput? = null
)

/**
 * Brand-specific configuration for the enterprise.
 */
data class BrandConfig(
    val name: String,
    val personality: String,                    // "casual, young, reliable"
    val festivalCalendar: FestivalCalendar,
    val language: String,
    val humorLevel: Float,
    val useEmojis: Boolean,
    val culturalReferences: Boolean,
    val neverJokeAbout: List<String> = emptyList(),  // Topics to never add humor to
    val notificationTones: Map<String, ToneRule> = emptyMap() // Per notification-type tone rules
)
