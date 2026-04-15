package com.neuronotify.server.engine

import com.neuronotify.server.routes.*

/**
 * Server-side Decision Engine.
 *
 * This is the cloud version of the on-device AI engine.
 * It processes notification decisions via LLM calls and returns
 * contextually-rewritten notifications.
 *
 * In production this would:
 * - Connect to Gemini/OpenAI/Groq for LLM inference
 * - Use Redis for caching decisions and user profiles
 * - Use PostgreSQL for persistent storage
 * - Use the same ToneEngine logic from the Android app
 *
 * For now, it implements rule-based decisions as a working baseline
 * that can be deployed immediately while LLM integration is added.
 */
class DecisionEngine {

    // In production: validate against database of API keys
    private val validApiKeys = mutableSetOf(
        "nn_test_key_12345",
        "nn_live_demo"
    )

    fun validateApiKey(apiKey: String): Boolean {
        // Accept any key starting with "nn_" for development
        return apiKey.startsWith("nn_")
    }

    /**
     * Core decision method — processes a single notification.
     */
    fun decide(
        notification: NotificationInput,
        context: ContextInput?,
        brandConfig: BrandConfigInput,
        tonePreference: TonePreferenceInput?,
        customRules: List<CustomRule>
    ): EngineDecision {
        val text = "${notification.title} ${notification.body}".lowercase()

        // 1. Apply custom rules first
        for (rule in customRules) {
            val ruleResult = evaluateRule(rule, notification, context)
            if (ruleResult != null) {
                return ruleResult.copy(
                    notificationId = notification.id,
                    originalTitle = notification.title,
                    originalBody = notification.body,
                    reasoning = "Custom rule: ${rule.name}"
                )
            }
        }

        // 2. Classify intent
        val intent = classifyIntent(text, notification.category)

        // 3. Determine action based on context + intent
        val action = determineAction(notification, context, intent)
        val priority = determinePriority(text, notification.category, intent)

        // 4. Generate contextual rewrite
        val (rewrittenTitle, rewrittenBody) = rewriteWithContext(
            notification, context, brandConfig, tonePreference
        )

        // 5. Detect tone applied
        val toneApplied = determineToneApplied(context, brandConfig)
        val emoji = pickContextualEmoji(context, intent)
        val seasonalTag = detectSeasonalTag(context)

        return EngineDecision(
            notificationId = notification.id,
            action = action,
            priority = priority,
            rewrittenTitle = rewrittenTitle,
            rewrittenBody = rewrittenBody,
            originalTitle = notification.title,
            originalBody = notification.body,
            toneApplied = toneApplied,
            contextualEmoji = emoji,
            seasonalTag = seasonalTag,
            intent = intent,
            requiresResponse = intent in listOf("action_required", "conversation", "urgent"),
            reasoning = buildReasoning(action, priority, intent, context),
            confidence = 0.85f,
            modelUsed = "rule_engine_v1"
        )
    }

    fun recordFeedback(request: FeedbackRequest) {
        // In production: store in database, update user profile, retrain models
        println("Feedback recorded: ${request.notificationId} -> ${request.action}")
    }

    fun generateReplies(request: RepliesRequest): List<Map<String, Any>> {
        // In production: call LLM for contextual replies
        val title = request.notification.title
        return listOf(
            mapOf("text" to "Got it, thanks!", "tone" to "quick", "emoji" to "👍", "confidence" to 0.8f, "contextUsed" to "default"),
            mapOf("text" to "I'll check and get back to you", "tone" to "professional", "emoji" to null as Any?, "confidence" to 0.7f, "contextUsed" to "default"),
            mapOf("text" to "Noted!", "tone" to "casual", "emoji" to "✅", "confidence" to 0.75f, "contextUsed" to "default")
        )
    }

    fun generateDigest(request: DigestRequest): Map<String, Any> {
        val count = request.notifications.size
        val apps = request.notifications.map { it.appName }.distinct()
        val topApp = request.notifications.groupBy { it.appName }
            .maxByOrNull { it.value.size }

        return mapOf(
            "title" to "Your notification recap",
            "story" to "You received $count notifications from ${apps.size} apps. " +
                    "Top app: ${topApp?.key ?: "Unknown"} (${topApp?.value?.size ?: 0} notifications).",
            "stats" to mapOf(
                "totalReceived" to count,
                "delivered" to count,
                "silenced" to 0,
                "timeSavedMinutes" to 0,
                "topApp" to (topApp?.key ?: "Unknown"),
                "topAppCount" to (topApp?.value?.size ?: 0)
            ),
            "highlights" to request.notifications.take(3).map { n ->
                mapOf("title" to n.title, "body" to n.body, "app" to n.appName, "reason" to "Recent")
            },
            "toneUsed" to "friendly"
        )
    }

    fun getAnalytics(appId: String, days: Int): Map<String, Any> {
        // In production: query analytics database
        return mapOf(
            "appId" to appId,
            "periodDays" to days,
            "totalSent" to 0,
            "deliveredCount" to 0,
            "silencedCount" to 0,
            "discardedCount" to 0,
            "openRate" to 0.0f,
            "dismissRate" to 0.0f,
            "avgResponseTimeMs" to 0L,
            "optimalSendHours" to listOf(9, 12, 18),
            "worstSendHours" to listOf(2, 3, 4),
            "fatigueScore" to 0.0f,
            "tonePerformance" to emptyList<Any>(),
            "categoryBreakdown" to emptyMap<String, Int>()
        )
    }

    fun getUserProfile(userId: String): Map<String, Any> {
        // In production: query user profile database
        return mapOf(
            "userId" to userId,
            "responseStyle" to "moderate_responder",
            "peakEngagementHour" to 10,
            "quietHours" to listOf(23, 0, 1, 2, 3, 4, 5, 6),
            "notificationFatigue" to 0.3f,
            "preferredTone" to "friendly",
            "averageDailyNotifications" to 45,
            "weekdayVsWeekend" to "more_active_weekday"
        )
    }

    // ──────────────────────────────────────
    // Internal decision logic
    // ──────────────────────────────────────

    private fun evaluateRule(
        rule: CustomRule,
        notification: NotificationInput,
        context: ContextInput?
    ): EngineDecision? {
        // Simple rule evaluation — in production use a proper expression engine
        val condition = rule.condition.lowercase()

        val matches = when {
            condition.contains("category") -> {
                val category = notification.category?.lowercase() ?: ""
                condition.contains("'$category'") || condition.contains("\"$category\"")
            }
            else -> false
        }

        if (!matches) return null

        return EngineDecision(
            notificationId = notification.id,
            action = rule.action.uppercase(),
            priority = rule.priority?.uppercase() ?: "NORMAL",
            rewrittenTitle = notification.title,
            rewrittenBody = notification.body,
            originalTitle = notification.title,
            originalBody = notification.body,
            toneApplied = "rule_override",
            reasoning = "Custom rule matched: ${rule.name}",
            confidence = 1.0f
        )
    }

    private fun classifyIntent(text: String, category: String?): String {
        return when {
            listOf("urgent", "emergency", "critical", "asap").any { text.contains(it) } -> "urgent"
            listOf("confirm", "approve", "reply", "respond", "verify").any { text.contains(it) } -> "action_required"
            category?.lowercase() in listOf("msg", "social") -> "conversation"
            listOf("sale", "off", "discount", "offer", "deal").any { text.contains(it) } -> "promotional"
            listOf("order", "shipped", "delivered", "debited", "credited").any { text.contains(it) } -> "transactional"
            listOf("liked", "commented", "followed", "mentioned").any { text.contains(it) } -> "social"
            else -> "fyi"
        }
    }

    private fun determineAction(
        notification: NotificationInput,
        context: ContextInput?,
        intent: String
    ): String {
        // Critical intents always deliver
        if (intent == "urgent") return "DELIVER"

        // Sleep mode
        if (context?.userMode == "sleep" && intent !in listOf("urgent", "action_required")) {
            return "SILENCE"
        }

        // Meeting mode — delay non-critical
        if (context?.inMeeting == true && intent !in listOf("urgent", "action_required")) {
            return "DELAY"
        }

        // Promotional during DND
        if (context?.isDndActive == true && intent == "promotional") {
            return "DISCARD"
        }

        // High dismiss rate — user is annoyed, silence low-priority
        if ((context?.recentDismissRate ?: 0f) > 0.6f && intent == "promotional") {
            return "SILENCE"
        }

        return "DELIVER"
    }

    private fun determinePriority(text: String, category: String?, intent: String): String {
        return when {
            intent == "urgent" -> "CRITICAL"
            listOf("emergency", "fraud", "security", "fire").any { text.contains(it) } -> "CRITICAL"
            intent == "action_required" -> "HIGH"
            intent == "transactional" -> "HIGH"
            intent == "conversation" -> "NORMAL"
            intent == "promotional" -> "LOW"
            intent == "social" -> "LOW"
            else -> "NORMAL"
        }
    }

    private fun rewriteWithContext(
        notification: NotificationInput,
        context: ContextInput?,
        brandConfig: BrandConfigInput,
        tonePreference: TonePreferenceInput?
    ): Pair<String, String> {
        // In production: call LLM with ToneDirective for contextual rewriting
        // For now: template-based contextual additions

        var title = notification.title
        var body = notification.body

        val weather = context?.weatherCondition?.lowercase()
        val country = context?.country?.lowercase()

        // Add weather context if relevant
        if (weather == "rainy" && brandConfig.humor > 0.3) {
            if (body.contains("arriving") || body.contains("on the way")) {
                body = "$body — umbrella ready? 🌧️"
            }
        }

        // Add emoji if enabled
        if (brandConfig.useEmojis) {
            val emoji = pickContextualEmoji(context, classifyIntent(
                "${notification.title} ${notification.body}".lowercase(),
                notification.category
            ))
            if (emoji != null && !title.contains(emoji)) {
                title = "$title $emoji"
            }
        }

        return Pair(title, body)
    }

    private fun determineToneApplied(context: ContextInput?, brandConfig: BrandConfigInput): String {
        val lang = brandConfig.language.lowercase()
        val humor = brandConfig.humor

        return when {
            humor > 0.7 && lang == "hinglish" -> "funny_hinglish"
            humor > 0.7 -> "funny_casual"
            humor > 0.4 -> "warm_playful"
            humor > 0.2 -> "friendly"
            else -> "professional"
        }
    }

    private fun pickContextualEmoji(context: ContextInput?, intent: String): String? {
        return when {
            context?.weatherCondition?.lowercase() == "rainy" -> "🌧️"
            context?.weatherCondition?.lowercase() == "sunny" && (context.temperature ?: 0) > 35 -> "🥵"
            intent == "urgent" -> "⚠️"
            intent == "transactional" -> "📦"
            intent == "conversation" -> "💬"
            intent == "promotional" -> "🏷️"
            intent == "social" -> "❤️"
            else -> null
        }
    }

    private fun detectSeasonalTag(context: ContextInput?): String? {
        // In production: use the full SeasonProvider + FestivalProvider logic
        val month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH)
        return when (month) {
            java.util.Calendar.JULY, java.util.Calendar.AUGUST, java.util.Calendar.SEPTEMBER -> "monsoon"
            java.util.Calendar.APRIL, java.util.Calendar.MAY -> "ipl_season"
            java.util.Calendar.OCTOBER -> "festive_season"
            java.util.Calendar.DECEMBER -> "year_end"
            else -> null
        }
    }

    private fun buildReasoning(action: String, priority: String, intent: String, context: ContextInput?): String {
        val parts = mutableListOf<String>()
        parts.add("Intent: $intent")
        parts.add("Action: $action ($priority)")

        context?.userMode?.let { parts.add("User mode: $it") }
        context?.inMeeting?.let { if (it) parts.add("User in meeting") }
        context?.weatherCondition?.let { parts.add("Weather: $it") }

        return parts.joinToString(". ") + "."
    }
}
