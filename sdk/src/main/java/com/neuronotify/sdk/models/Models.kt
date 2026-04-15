package com.neuronotify.sdk.models

/**
 * NeuroNotify SDK — Public Data Models
 * These are the contracts enterprises code against.
 * Designed for simplicity — minimal required fields, rich optional context.
 */

// ──────────────────────────────────────────────
// INPUT MODELS — What enterprises send
// ──────────────────────────────────────────────

/**
 * A notification to be evaluated by the engine.
 */
data class NotificationInput(
    val id: String,                         // Unique notification ID (enterprise generates this)
    val appId: String,                      // Package name, bundle ID, or custom app key
    val appName: String,                    // Human-readable app name
    val title: String,                      // Notification title
    val body: String,                       // Notification body text
    val sender: String? = null,             // Who sent it (person name, channel name)
    val category: String? = null,           // "messaging", "promotional", "transactional", etc.
    val timestamp: Long = System.currentTimeMillis(),
    val userId: String? = null,             // End-user ID for personalization
    val metadata: Map<String, String> = emptyMap() // Custom key-values for rule matching
)

/**
 * Context signals the enterprise provides.
 * ALL fields are optional — the engine adapts to whatever is available.
 * More context = better decisions.
 */
data class ContextInput(
    // Time (auto-detected if not provided)
    val timestamp: Long? = null,
    val timezone: String? = null,           // "Asia/Kolkata", "America/New_York"

    // User state
    val userMode: String? = null,           // "normal", "focus", "sleep", "meeting", "driving"
    val isScreenOn: Boolean? = null,
    val isDndActive: Boolean? = null,

    // Location
    val locationType: String? = null,       // "home", "work", "commuting", "traveling"
    val latitude: Double? = null,
    val longitude: Double? = null,
    val country: String? = null,            // "IN", "US", "UK" — for festival/cultural context

    // Activity
    val activity: String? = null,           // "still", "walking", "driving", "running"

    // Calendar
    val inMeeting: Boolean? = null,
    val meetingTitle: String? = null,
    val meetingEndsAt: Long? = null,

    // Weather (auto-fetched from coordinates if not provided)
    val weatherCondition: String? = null,   // "sunny", "rainy", "cloudy", "stormy"
    val temperature: Int? = null,           // Celsius

    // User behavior (from your analytics)
    val recentDismissRate: Float? = null,   // 0-1, how much user is dismissing lately
    val lastAppOpenMs: Long? = null,        // When user last opened the app
    val userEngagementScore: Float? = null, // 0-1, overall engagement with your app

    // Custom context
    val customSignals: Map<String, String> = emptyMap()
)

/**
 * Tone preference from the end user.
 */
data class TonePreferenceInput(
    val style: String = "friendly",         // "funny", "friendly", "professional", "sarcastic", "gen_z", "minimal"
    val language: String = "en",            // "en", "hi", "hinglish", "ta", "te"
    val humorLevel: Float = 0.5f,           // 0.0 (serious) to 1.0 (maximum fun)
    val useEmojis: Boolean = true,
    val culturalReferences: Boolean = true
)

// ──────────────────────────────────────────────
// OUTPUT MODELS — What enterprises receive
// ──────────────────────────────────────────────

/**
 * The engine's decision for a notification.
 */
data class EngineDecision(
    val notificationId: String,
    val action: DecisionAction,             // DELIVER, DELAY, SILENCE, DISCARD
    val priority: DecisionPriority,         // CRITICAL, HIGH, NORMAL, LOW

    // Contextually rewritten text
    val rewrittenTitle: String,             // Tone-aware rewritten title
    val rewrittenBody: String,              // Tone-aware rewritten body
    val originalTitle: String,              // Original for comparison
    val originalBody: String,

    // Tone metadata
    val toneApplied: String,                // "funny_hinglish", "warm_playful", "minimal"
    val contextualEmoji: String?,           // Single emoji capturing the vibe
    val seasonalTag: String?,               // "monsoon", "diwali", "ipl_season"
    val culturalReference: String?,         // Cultural reference used

    // Timing
    val delayUntilMs: Long? = null,         // Epoch ms for DELAY action
    val optimalDeliveryWindow: String? = null, // "11:00-12:00" learned optimal time

    // Grouping
    val groupKey: String? = null,           // Semantic grouping key
    val isDuplicate: Boolean = false,       // Detected as duplicate of another notification
    val duplicateOfId: String? = null,      // ID of the original if duplicate

    // Classification
    val intent: String? = null,             // "action_required", "fyi", "promotional", "urgent"
    val entities: List<EntityResult> = emptyList(), // Extracted entities
    val requiresResponse: Boolean = false,
    val suggestedDeadlineMs: Long? = null,

    // Reasoning
    val reasoning: String,                  // Why this decision was made
    val confidence: Float,                  // 0-1 confidence score

    // Processing metadata
    val processedInMs: Long = 0,            // How long the decision took
    val modelUsed: String? = null           // Which LLM model was used
)

data class EntityResult(
    val type: String,                       // "money", "time", "otp", "person", "location"
    val value: String,
    val confidence: Float
)

enum class DecisionAction {
    DELIVER,        // Show to user now
    DELAY,          // Schedule for later
    SILENCE,        // Store but don't show
    DISCARD,        // Drop completely
    BATCH           // Add to digest/group
}

enum class DecisionPriority {
    CRITICAL,       // Emergency, financial, family — always deliver
    HIGH,           // Important, user usually opens these
    NORMAL,         // Standard
    LOW             // Can be delayed or silenced
}

// ──────────────────────────────────────────────
// FEEDBACK MODELS — How the engine learns
// ──────────────────────────────────────────────

enum class UserFeedbackAction {
    OPENED,             // User tapped and opened
    DISMISSED,          // User swiped away
    IGNORED,            // No interaction within timeout
    REPLIED,            // User replied (messaging)
    ACTION_CLICKED,     // User clicked an action button
    EXPANDED,           // User expanded the notification
    MUTED_APP           // User muted the entire app (important signal!)
}

// ──────────────────────────────────────────────
// SMART REPLY MODELS
// ──────────────────────────────────────────────

data class SmartReplyResult(
    val text: String,                       // Reply text
    val tone: String,                       // "casual", "formal", "hinglish", "quick"
    val emoji: String?,
    val confidence: Float,
    val contextUsed: String                 // What context influenced this reply
)

// ──────────────────────────────────────────────
// DIGEST MODELS
// ──────────────────────────────────────────────

data class DigestResult(
    val title: String,                      // "Your Tuesday Evening Recap"
    val story: String,                      // Narrative summary
    val stats: DigestStats,
    val highlights: List<DigestHighlightResult>,
    val toneUsed: String
)

data class DigestStats(
    val totalReceived: Int,
    val delivered: Int,
    val silenced: Int,
    val timeSavedMinutes: Int,
    val topApp: String,
    val topAppCount: Int
)

data class DigestHighlightResult(
    val title: String,
    val body: String,
    val app: String,
    val reason: String
)

// ──────────────────────────────────────────────
// ANALYTICS MODELS
// ──────────────────────────────────────────────

data class NotificationAnalytics(
    val appId: String,
    val periodDays: Int,
    val totalSent: Int,
    val deliveredCount: Int,
    val silencedCount: Int,
    val discardedCount: Int,
    val openRate: Float,                    // % opened by users
    val dismissRate: Float,                 // % swiped away
    val avgResponseTimeMs: Long,
    val optimalSendHours: List<Int>,        // Best hours to send
    val worstSendHours: List<Int>,          // Worst hours
    val fatigueScore: Float,                // 0-1, how annoyed users are
    val tonePerformance: List<TonePerformance>, // Which tones work best
    val categoryBreakdown: Map<String, Int> // intent → count
)

data class TonePerformance(
    val tone: String,                       // "funny_hinglish", "professional"
    val openRate: Float,                    // Open rate when this tone was used
    val sampleSize: Int
)

// ──────────────────────────────────────────────
// USER PROFILE MODELS
// ──────────────────────────────────────────────

data class UserProfileResult(
    val userId: String,
    val responseStyle: String,              // "quick_responder", "batch_checker", "selective_reader"
    val peakEngagementHour: Int,
    val quietHours: List<Int>,
    val notificationFatigue: Float,         // 0-1
    val preferredTone: String,
    val averageDailyNotifications: Int,
    val weekdayVsWeekend: String            // "same", "more_active_weekday", "more_active_weekend"
)

// ──────────────────────────────────────────────
// RULES ENGINE
// ──────────────────────────────────────────────

/**
 * Custom rules that enterprises define alongside AI.
 * Rules run BEFORE AI (cheaper), AI handles everything else.
 *
 * Example:
 *   CustomRule(
 *     name = "urgent_slack_in_meeting",
 *     condition = "app == 'slack' AND context.inMeeting == true AND sender IN vip_list",
 *     action = "DELAY",
 *     delayUntil = "context.meetingEndsAt"
 *   )
 */
data class CustomRule(
    val name: String,
    val condition: String,                  // Rule expression
    val action: String,                     // "DELIVER", "DELAY", "SILENCE", "DISCARD"
    val priority: String? = null,           // Override priority
    val delayUntil: String? = null,         // Expression for delay time
    val overrideTone: String? = null        // Force specific tone
)

data class ToneRule(
    val humor: Float,
    val warmth: Float = 0.5f
)

enum class FestivalCalendar {
    INDIA,
    USA,
    MIDDLE_EAST,
    SOUTHEAST_ASIA,
    EUROPE,
    JAPAN,
    CHINA,
    CUSTOM
}
