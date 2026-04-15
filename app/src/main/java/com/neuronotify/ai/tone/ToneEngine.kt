package com.neuronotify.ai.tone

import com.neuronotify.context.ContextSnapshot
import com.neuronotify.context.providers.*
import com.neuronotify.data.model.Priority
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Selects the appropriate tone for notification rewriting based on all available context.
 * This is the brain behind contextual personality — it decides HOW a notification
 * should be rewritten based on season, festival, weather, mood, time, and user preference.
 *
 * Safety rails:
 * - CRITICAL notifications never get humor
 * - Emergency/fraud/safety topics always stay serious
 * - Stressed/irritated users get minimal tone regardless of settings
 */
@Singleton
class ToneEngine @Inject constructor() {

    companion object {
        private val NEVER_JOKE_TOPICS = listOf(
            "emergency", "accident", "fraud", "security", "breach", "hospital",
            "police", "ambulance", "fire", "death", "critical", "sos", "alert",
            "suspicious", "unauthorized", "cancelled", "failed", "declined"
        )
    }

    /**
     * Generate a tone directive based on all available context.
     * This directive is passed to the LLM to guide rewriting style.
     */
    fun generateToneDirective(
        context: ContextSnapshot,
        notificationText: String,
        notificationCategory: String?,
        notificationPriority: Priority?,
        tonePreference: TonePreference
    ): ToneDirective {

        // Safety check: never add humor to serious content
        val isSeriousTopic = NEVER_JOKE_TOPICS.any {
            notificationText.lowercase().contains(it)
        }
        val isCritical = notificationPriority == Priority.CRITICAL

        if (isSeriousTopic || isCritical) {
            return ToneDirective(
                style = "clear_and_direct",
                humorLevel = 0f,
                warmth = 0.6f,
                brevity = 0.9f,
                language = tonePreference.language,
                useEmojis = false,
                seasonReference = null,
                festivalReference = null,
                weatherReference = null,
                trendingReference = null,
                culturalFlavor = null,
                moodAdaptation = "serious_topic",
                reasoning = "Serious/critical notification — no humor applied"
            )
        }

        // Start with user's base preference
        var humor = tonePreference.humorLevel
        var warmth = 0.6f
        var brevity = 0.4f
        val reasons = mutableListOf<String>()

        // --- MOOD ADAPTATION (highest priority modifier) ---
        val moodContext = context.moodContext
        if (moodContext != null) {
            when (moodContext.inferredMood) {
                InferredMood.STRESSED, InferredMood.IRRITATED -> {
                    humor = (humor * 0.2f).coerceAtMost(0.1f)  // Kill almost all humor
                    brevity = 0.95f                              // Maximum brevity
                    warmth = 0.3f
                    reasons.add("User seems stressed — going minimal")
                }
                InferredMood.OVERWHELMED -> {
                    humor = humor * 0.3f
                    brevity = 0.9f
                    warmth = 0.5f
                    reasons.add("Notification overload — keeping it calm")
                }
                InferredMood.RELAXED -> {
                    humor = (humor * 1.3f).coerceAtMost(1f)
                    brevity = 0.3f  // Can be more verbose when relaxed
                    warmth = 0.8f
                    reasons.add("User is relaxed — more playful")
                }
                InferredMood.ENGAGED -> {
                    warmth = 0.7f
                    reasons.add("User is engaged")
                }
                InferredMood.BORED -> {
                    humor = (humor * 1.5f).coerceAtMost(1f)
                    warmth = 0.7f
                    reasons.add("User seems bored — adding entertainment")
                }
                InferredMood.PRODUCTIVE -> {
                    brevity = 0.8f
                    humor = humor * 0.5f
                    reasons.add("User is productive — keeping efficient")
                }
                else -> {} // NEUTRAL — no adjustment
            }
        }

        // --- FESTIVAL CONTEXT ---
        var festivalReference: String? = null
        val festivalContext = context.festivalContext
        if (festivalContext != null && festivalContext.activeFestival != null) {
            festivalReference = buildFestivalReference(festivalContext)
            humor = (humor * 1.2f).coerceAtMost(1f)
            warmth = (warmth + 0.2f).coerceAtMost(1f)
            reasons.add("${festivalContext.activeFestivalName} is ${festivalContext.festivalPhase?.name?.lowercase()}")
        } else if (festivalContext != null && festivalContext.upcomingFestival != null
            && (festivalContext.daysUntilNextFestival ?: 99) <= 3) {
            festivalReference = "${festivalContext.upcomingFestivalName} in ${festivalContext.daysUntilNextFestival} days!"
            reasons.add("${festivalContext.upcomingFestivalName} approaching")
        }

        // --- SEASON CONTEXT ---
        var seasonReference: String? = null
        val seasonContext = context.seasonContext
        if (seasonContext != null) {
            seasonReference = buildSeasonReference(seasonContext)

            // Day type affects tone
            when (seasonContext.dayType) {
                DayType.FRIDAY_VIBES -> {
                    humor = (humor * 1.2f).coerceAtMost(1f)
                    reasons.add("Friday vibes")
                }
                DayType.MONDAY_BLUES -> {
                    warmth = (warmth + 0.1f).coerceAtMost(1f)
                    reasons.add("Monday — gentle encouragement")
                }
                DayType.WEEKEND -> {
                    humor = (humor * 1.3f).coerceAtMost(1f)
                    reasons.add("Weekend — playful mode")
                }
                else -> {}
            }

            // Payday affects money-related notifications
            if (seasonContext.isPayday && notificationCategory in listOf("financial", "payment", "banking")) {
                reasons.add("Payday week!")
            }
        }

        // --- WEATHER CONTEXT ---
        var weatherReference: String? = null
        val weatherContext = context.weatherContext
        if (weatherContext != null) {
            weatherReference = buildWeatherReference(weatherContext)

            if (weatherContext.isExtreme) {
                warmth = (warmth + 0.2f).coerceAtMost(1f)
                reasons.add("Extreme weather — adding empathy")
            }
        }

        // --- TRENDING CONTEXT ---
        var trendingReference: String? = null
        val trendingContext = context.trendingContext
        if (trendingContext != null) {
            trendingReference = buildTrendingReference(trendingContext, tonePreference)
        }

        // --- TIME OF DAY ---
        val timeContext = context.timeContext
        when (timeContext.timeOfDayCategory) {
            TimeOfDayCategory.EARLY_MORNING -> {
                warmth = (warmth + 0.1f).coerceAtMost(1f)
                reasons.add("Early morning — gentle tone")
            }
            TimeOfDayCategory.LATE_NIGHT -> {
                humor = humor * 0.6f
                brevity = 0.8f
                reasons.add("Late night — subdued")
            }
            TimeOfDayCategory.EVENING -> {
                humor = (humor * 1.1f).coerceAtMost(1f)
                reasons.add("Evening — wind-down friendly")
            }
            else -> {}
        }

        // --- CULTURAL FLAVOR ---
        val culturalFlavor = if (tonePreference.culturalReferences) {
            buildCulturalFlavor(context, tonePreference)
        } else null

        // Build the directive
        val style = determineStyle(humor, warmth, brevity, tonePreference)

        return ToneDirective(
            style = style,
            humorLevel = humor,
            warmth = warmth,
            brevity = brevity,
            language = tonePreference.language,
            useEmojis = tonePreference.useEmojis,
            seasonReference = seasonReference,
            festivalReference = festivalReference,
            weatherReference = weatherReference,
            trendingReference = trendingReference,
            culturalFlavor = culturalFlavor,
            moodAdaptation = moodContext?.toneAdjustment ?: "balanced",
            reasoning = reasons.joinToString(". ")
        )
    }

    private fun buildFestivalReference(festival: FestivalContext): String? {
        val name = festival.activeFestivalName ?: return null
        val emoji = festival.festivalEmoji ?: ""
        val greeting = festival.greeting ?: ""

        return when (festival.festivalPhase) {
            FestivalPhase.DURING -> "$emoji $greeting ($name today!)"
            FestivalPhase.PRE -> "$emoji $name in ${festival.daysUntilNextFestival} days!"
            FestivalPhase.POST -> "Hope you had a great $name! $emoji"
            null -> null
        }
    }

    private fun buildSeasonReference(season: SeasonContext): String {
        val monthEvent = season.monthEvent
        val seasonName = season.season.name.lowercase()

        return when {
            monthEvent == "ipl_season" -> "IPL season is on!"
            monthEvent == "exam_season" -> "Exam season — focus mode"
            monthEvent == "mango_season" -> "Mango season!"
            monthEvent == "monsoon_arrival" -> "Monsoon has arrived!"
            monthEvent == "summer_holidays" -> "Summer holidays!"
            monthEvent == "new_year_week" -> "New year, fresh start"
            monthEvent == "april_fools" -> "April 1st — trust nothing!"
            else -> "$seasonName season"
        }
    }

    private fun buildWeatherReference(weather: WeatherContext): String? {
        return when {
            weather.isExtreme -> "Extreme weather: ${weather.description}"
            weather.condition == WeatherCondition.RAINY -> "It's raining outside"
            weather.condition == WeatherCondition.HEAVY_RAIN -> "Heavy rain — stay dry!"
            weather.condition == WeatherCondition.STORMY -> "Stormy weather"
            weather.condition == WeatherCondition.FOGGY -> "Foggy out there"
            weather.condition == WeatherCondition.SUNNY && weather.temperature >= 38 -> "Scorching ${weather.temperature}°C outside"
            weather.temperature <= 10 -> "Chilly ${weather.temperature}°C"
            weather.notificationVibe == "perfect_weather" -> "Beautiful weather today"
            else -> null // Don't force weather reference for mild conditions
        }
    }

    private fun buildTrendingReference(trending: TrendingContext, pref: TonePreference): String? {
        if (!pref.culturalReferences) return null

        return when {
            trending.isCricketLive -> "Cricket buzz: ${trending.topics.find { it.key == "cricket" }?.headline}"
            trending.hasBreakingNews -> null // Don't use breaking news for fun
            trending.dominantCategory == TrendingCategory.SPORTS ->
                trending.topics.find { it.category == TrendingCategory.SPORTS }?.headline
            trending.dominantCategory == TrendingCategory.ENTERTAINMENT ->
                trending.topics.find { it.category == TrendingCategory.ENTERTAINMENT }?.headline
            else -> null
        }
    }

    private fun buildCulturalFlavor(context: ContextSnapshot, pref: TonePreference): String? {
        val flavors = mutableListOf<String>()

        // Cricket reference if live
        if (context.trendingContext?.isCricketLive == true) {
            flavors.add("cricket")
        }

        // Season-specific culture
        when (context.seasonContext?.season) {
            Season.MONSOON -> flavors.add("chai_pakora")
            Season.WINTER -> flavors.add("cozy_winter")
            Season.SUMMER -> flavors.add("beat_the_heat")
            else -> {}
        }

        // Festival culture
        context.festivalContext?.activeFestival?.let {
            flavors.add(it.name.lowercase())
        }

        return if (flavors.isNotEmpty()) flavors.joinToString(",") else null
    }

    private fun determineStyle(humor: Float, warmth: Float, brevity: Float, pref: TonePreference): String {
        return when {
            brevity > 0.85f -> "minimal"
            humor > 0.7f && pref.style == ToneStyle.SARCASTIC -> "witty_sarcastic"
            humor > 0.7f && pref.language == "hinglish" -> "funny_hinglish"
            humor > 0.7f -> "funny_casual"
            humor > 0.4f && warmth > 0.6f -> "warm_playful"
            warmth > 0.7f -> "warm_friendly"
            brevity > 0.6f -> "efficient"
            else -> pref.style.name.lowercase()
        }
    }
}

/**
 * The complete tone directive passed to the LLM.
 * This tells the LLM exactly how to rewrite the notification.
 */
data class ToneDirective(
    val style: String,                  // "funny_hinglish", "warm_playful", "minimal", etc.
    val humorLevel: Float,              // 0.0 (dead serious) to 1.0 (maximum fun)
    val warmth: Float,                  // 0.0 (cold/robotic) to 1.0 (warm/personal)
    val brevity: Float,                 // 0.0 (verbose ok) to 1.0 (ultra brief)
    val language: String,               // "en", "hi", "hinglish", "ta"
    val useEmojis: Boolean,
    val seasonReference: String?,       // "monsoon season", "IPL season is on!"
    val festivalReference: String?,     // "Happy Diwali!", "Holi in 2 days!"
    val weatherReference: String?,      // "It's raining outside", "Scorching 42°C"
    val trendingReference: String?,     // "India won the match!"
    val culturalFlavor: String?,        // "cricket,chai_pakora,diwali"
    val moodAdaptation: String,         // "playful", "minimal", "brief_and_gentle"
    val reasoning: String               // Why this tone was chosen
)

/**
 * User's tone preference (stored in UserPreferencesEntity).
 */
data class TonePreference(
    val style: ToneStyle = ToneStyle.FRIENDLY,
    val language: String = "en",            // "en", "hi", "hinglish", "ta", "te"
    val humorLevel: Float = 0.5f,           // 0.0 to 1.0
    val useEmojis: Boolean = true,
    val culturalReferences: Boolean = true,  // Cricket, Bollywood, local references
    val ageGroup: AgeGroup = AgeGroup.MILLENNIAL
) {
    companion object {
        val DEFAULT = TonePreference()

        fun fromPreferenceString(prefString: String?): TonePreference {
            if (prefString.isNullOrBlank()) return DEFAULT
            // Parse from stored JSON or return default
            return try {
                com.google.gson.Gson().fromJson(prefString, TonePreference::class.java)
            } catch (e: Exception) {
                DEFAULT
            }
        }
    }
}

enum class ToneStyle {
    FUNNY,          // Maximum humor
    FRIENDLY,       // Warm and approachable
    PROFESSIONAL,   // Clean and efficient
    SARCASTIC,      // Witty with edge
    MINIMAL,        // As few words as possible
    POETIC,         // Lyrical and creative
    GEN_Z           // Internet culture, slang, memes
}

enum class AgeGroup {
    GEN_Z,          // Born after 1997 — memes, internet culture, slang
    MILLENNIAL,     // Born 1981-1996 — balanced humor, cultural references
    PROFESSIONAL    // Formal, clean, no slang
}
