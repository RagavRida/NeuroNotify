package com.neuronotify.sdk

import com.neuronotify.sdk.api.NeuroNotifyApiClient
import com.neuronotify.sdk.config.BrandConfig
import com.neuronotify.sdk.config.SDKConfig
import com.neuronotify.sdk.models.*

/**
 * NeuroNotify SDK — The single entry point for enterprises.
 *
 * Integration is 3 lines:
 *
 *   val engine = NeuroNotifySDK.init(context, "nn_live_xxx") {
 *       brand("Uber", "casual, young, reliable")
 *       festivalCalendar(FestivalCalendar.INDIA)
 *       language("hinglish")
 *   }
 *
 *   val decision = engine.decide(notification, context)
 *   // decision.action = DELIVER / DELAY / SILENCE / DISCARD
 *   // decision.rewrittenTitle = "Baarish mein driver aa raha hai! 🌧️"
 *
 * Three integration models:
 *
 * 1. SERVER-SIDE API  — Call REST API before sending push. No SDK in app.
 *    POST https://api.neuronotify.ai/v1/decide
 *
 * 2. ANDROID SDK      — Drop-in library. Intercepts notifications on device.
 *    implementation("com.neuronotify:sdk:1.0.0")
 *
 * 3. OEM SDK          — OS-level integration for phone manufacturers.
 *    Replaces the system notification manager.
 */
class NeuroNotifySDK private constructor(
    private val config: SDKConfig,
    private val apiClient: NeuroNotifyApiClient
) {

    // ──────────────────────────────────────────────
    // CORE API — What enterprises call
    // ──────────────────────────────────────────────

    /**
     * Make a notification decision.
     * This is the primary method — feed it a notification + context,
     * get back a decision with contextual personality rewrite.
     *
     * @param notification The notification to evaluate
     * @param context Optional context signals (time, weather, mood, etc.)
     * @return EngineDecision with action, rewritten text, and tone metadata
     */
    suspend fun decide(
        notification: NotificationInput,
        context: ContextInput? = null
    ): EngineDecision {
        return apiClient.decide(notification, context, config)
    }

    /**
     * Batch decide — Process multiple notifications at once.
     * More efficient than individual calls. Used for digest generation
     * or catching up after offline period.
     *
     * @param notifications List of notifications to evaluate
     * @param context Shared context for all notifications
     * @return List of decisions, one per notification
     */
    suspend fun decideBatch(
        notifications: List<NotificationInput>,
        context: ContextInput? = null
    ): List<EngineDecision> {
        return apiClient.decideBatch(notifications, context, config)
    }

    /**
     * Record user feedback — Tell the engine what the user did.
     * This is how the engine learns. Every feedback event improves
     * future decisions for this user.
     *
     * @param notificationId The notification that was acted on
     * @param action What the user did (OPENED, DISMISSED, IGNORED, REPLIED)
     * @param responseTimeMs How long before the user acted (null if IGNORED)
     */
    suspend fun recordFeedback(
        notificationId: String,
        action: UserFeedbackAction,
        responseTimeMs: Long? = null
    ) {
        apiClient.recordFeedback(notificationId, action, responseTimeMs, config)
    }

    /**
     * Generate smart reply suggestions for a conversation notification.
     *
     * @param notification The message notification
     * @param context Current context (affects reply tone)
     * @return List of 2-3 contextual reply suggestions
     */
    suspend fun generateReplies(
        notification: NotificationInput,
        context: ContextInput? = null
    ): List<SmartReplyResult> {
        return apiClient.generateReplies(notification, context, config)
    }

    /**
     * Generate a notification digest/summary for a time period.
     *
     * @param notifications All notifications in the period
     * @param context Current context (affects digest tone)
     * @return A narrative story summarizing the notifications
     */
    suspend fun generateDigest(
        notifications: List<NotificationInput>,
        context: ContextInput? = null
    ): DigestResult {
        return apiClient.generateDigest(notifications, context, config)
    }

    /**
     * Get analytics for an app's notification performance.
     *
     * @param appId The app identifier
     * @param periodDays Number of days to analyze (default 7)
     * @return Analytics including open rate, dismiss rate, optimal send times
     */
    suspend fun getAnalytics(
        appId: String,
        periodDays: Int = 7
    ): NotificationAnalytics {
        return apiClient.getAnalytics(appId, periodDays, config)
    }

    /**
     * Get the user's behavioral profile (anonymized).
     * Useful for understanding notification consumption patterns.
     */
    suspend fun getUserProfile(userId: String): UserProfileResult {
        return apiClient.getUserProfile(userId, config)
    }

    // ──────────────────────────────────────────────
    // CONFIGURATION — Runtime changes
    // ──────────────────────────────────────────────

    /**
     * Update tone preference at runtime (e.g., user changed setting).
     */
    fun setTonePreference(preference: TonePreferenceInput) {
        config.tonePreference = preference
    }

    /**
     * Update user context signals at runtime.
     * Call this when significant context changes (location, mode switch, etc.)
     */
    fun updateContext(context: ContextInput) {
        config.cachedContext = context
    }

    /**
     * Set custom rules that override AI decisions.
     */
    fun setCustomRules(rules: List<CustomRule>) {
        config.customRules = rules
    }

    // ──────────────────────────────────────────────
    // BUILDER — How enterprises initialize
    // ──────────────────────────────────────────────

    companion object {
        /**
         * Initialize the NeuroNotify SDK.
         *
         * Usage:
         *   val engine = NeuroNotifySDK.init("nn_live_xxx") {
         *       brand("Uber", "casual, young, reliable")
         *       festivalCalendar(FestivalCalendar.INDIA)
         *       language("hinglish")
         *       humor(0.6f)
         *       enableAgents(true)
         *   }
         */
        fun init(
            apiKey: String,
            configure: SDKBuilder.() -> Unit = {}
        ): NeuroNotifySDK {
            val builder = SDKBuilder(apiKey)
            builder.configure()
            val config = builder.build()
            val apiClient = NeuroNotifyApiClient(config.baseUrl)
            return NeuroNotifySDK(config, apiClient)
        }
    }
}

/**
 * Fluent builder for SDK configuration.
 */
class SDKBuilder(private val apiKey: String) {
    private var brandName: String = ""
    private var brandPersonality: String = "friendly and professional"
    private var festivalCalendar: FestivalCalendar = FestivalCalendar.INDIA
    private var language: String = "en"
    private var humor: Float = 0.5f
    private var useEmojis: Boolean = true
    private var culturalReferences: Boolean = true
    private var baseUrl: String = "https://api.neuronotify.ai"
    private var enableAgents: Boolean = true
    private var enableWeather: Boolean = true
    private var enableTrending: Boolean = true
    private var customRules: List<CustomRule> = emptyList()
    private var neverJokeAbout: List<String> = emptyList()
    private var notificationTones: Map<String, ToneRule> = emptyMap()
    private var webhookUrl: String? = null

    fun brand(name: String, personality: String) { brandName = name; brandPersonality = personality }
    fun festivalCalendar(calendar: FestivalCalendar) { festivalCalendar = calendar }
    fun language(lang: String) { language = lang }
    fun humor(level: Float) { humor = level.coerceIn(0f, 1f) }
    fun useEmojis(enabled: Boolean) { useEmojis = enabled }
    fun culturalReferences(enabled: Boolean) { culturalReferences = enabled }
    fun baseUrl(url: String) { baseUrl = url }
    fun enableAgents(enabled: Boolean) { enableAgents = enabled }
    fun enableWeather(enabled: Boolean) { enableWeather = enabled }
    fun enableTrending(enabled: Boolean) { enableTrending = enabled }
    fun customRules(rules: List<CustomRule>) { customRules = rules }
    fun neverJokeAbout(topics: List<String>) { neverJokeAbout = topics }
    fun notificationTones(tones: Map<String, ToneRule>) { notificationTones = tones }
    fun webhook(url: String) { webhookUrl = url }

    internal fun build(): SDKConfig = SDKConfig(
        apiKey = apiKey,
        brandConfig = BrandConfig(
            name = brandName,
            personality = brandPersonality,
            festivalCalendar = festivalCalendar,
            language = language,
            humorLevel = humor,
            useEmojis = useEmojis,
            culturalReferences = culturalReferences,
            neverJokeAbout = neverJokeAbout,
            notificationTones = notificationTones
        ),
        baseUrl = baseUrl,
        enableAgents = enableAgents,
        enableWeather = enableWeather,
        enableTrending = enableTrending,
        customRules = customRules,
        webhookUrl = webhookUrl
    )
}
