package com.neuronotify.agents

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Standardized output from any agent.
 * Stored in the database so the decision engine and UI can consume agent insights.
 */
@Entity(
    tableName = "agent_results",
    indices = [
        androidx.room.Index(value = ["agentName", "consumed"]),
        androidx.room.Index(value = ["resultType", "consumed"]),
        androidx.room.Index(value = ["expiresAt"])
    ]
)
data class AgentResult(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val agentName: String,              // "smart_reply", "digest", "deduplication", etc.
    val resultType: String,             // "smart_replies", "digest_story", "duplicate_group", etc.
    val targetNotificationId: String?,  // Notification this result applies to (null for global)
    val resultJson: String,             // JSON payload (agent-specific structure)
    val confidence: Float = 0f,         // 0-1 confidence in the result
    val timestamp: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + 24 * 60 * 60 * 1000L, // Default: 24hr TTL
    val consumed: Boolean = false       // Whether the result has been used
)

// --- Agent-specific result data classes (serialized to resultJson) ---

/**
 * Smart reply suggestions for a notification.
 */
data class SmartReplySuggestions(
    val notificationId: String,
    val replies: List<SmartReply>,
    val contextUsed: String          // "diwali_festive", "monday_work", "casual_evening"
)

data class SmartReply(
    val text: String,                // The reply text
    val tone: String,                // "casual", "formal", "hinglish", "quick"
    val emoji: String?,              // Optional emoji
    val confidence: Float            // How appropriate this reply is
)

/**
 * Daily digest / notification story.
 */
data class DigestStory(
    val period: String,              // "morning", "evening", "daily"
    val title: String,               // "Your Tuesday Recap"
    val story: String,               // AI-generated narrative summary
    val stats: DigestStats,
    val highlights: List<DigestHighlight>,
    val toneUsed: String             // Tone applied to the story
)

data class DigestStats(
    val totalReceived: Int,
    val delivered: Int,
    val silenced: Int,
    val timeSavedMinutes: Int,       // Estimated attention time saved
    val topApp: String,              // App that sent most notifications
    val topAppCount: Int
)

data class DigestHighlight(
    val title: String,
    val body: String,
    val app: String,
    val reason: String               // Why it's a highlight
)

/**
 * Duplicate notification group detected by DeduplicationAgent.
 */
data class DuplicateGroup(
    val groupId: String,
    val notificationIds: List<String>,
    val duplicateType: String,       // "same_content", "update_chain", "redundant_reminder"
    val bestNotificationId: String,  // The one to keep/show
    val reason: String
)

/**
 * Optimal delivery schedule learned by ScheduleOptimizationAgent.
 */
data class DeliverySchedule(
    val packageName: String,
    val optimalWindows: List<DeliveryWindow>,
    val worstTimes: List<Int>,       // Hours that get highest ignore rate
    val recommendation: String
)

data class DeliveryWindow(
    val startHour: Int,
    val endHour: Int,
    val engagementRate: Float,       // Historical open rate during this window
    val label: String                // "morning_commute", "lunch_break", "evening_wind_down"
)

/**
 * Cross-app pattern detected by CrossAppIntelligenceAgent.
 */
data class CrossAppPattern(
    val patternType: String,         // "notification_storm", "duplicate_across_apps", "related_chain"
    val involvedApps: List<String>,
    val description: String,
    val suggestedAction: String,     // "batch", "deduplicate", "prioritize_one"
    val severity: String             // "low", "medium", "high"
)

/**
 * Deep content classification by ContentClassificationAgent.
 */
data class ContentClassification(
    val notificationId: String,
    val intent: NotificationIntent,
    val entities: List<ExtractedEntity>,
    val sentiment: String,           // "positive", "negative", "neutral", "urgent"
    val requiresResponse: Boolean,
    val suggestedDeadline: Long?,    // When user should respond by
    val category: String             // "personal", "work", "financial", "social", "promotional"
)

enum class NotificationIntent {
    ACTION_REQUIRED,     // User needs to do something
    FYI,                 // Informational, no action needed
    PROMOTIONAL,         // Marketing/ads
    TRANSACTIONAL,       // Order status, payment confirmation
    SOCIAL,              // Likes, comments, follows
    URGENT,              // Time-sensitive, needs immediate attention
    REMINDER,            // Calendar reminder, to-do
    CONVERSATION         // Chat message, reply expected
}

data class ExtractedEntity(
    val type: String,    // "person", "money", "date", "location", "organization"
    val value: String,
    val confidence: Float
)

/**
 * User behavior profile built by UserProfileAgent.
 */
data class UserBehaviorProfile(
    val activeHours: List<Int>,          // Hours when user is most active
    val peakEngagementHour: Int,         // Single best hour
    val quietHours: List<Int>,           // Hours when user ignores most notifications
    val topApps: List<AppUsageProfile>,
    val averageDailyNotifications: Int,
    val attentionSpanMinutes: Float,     // Average time between notification checks
    val preferredResponseStyle: String,  // "quick_responder", "batch_checker", "selective_reader"
    val notificationFatigue: Float,      // 0-1, how fatigued by notifications
    val weekdayVsWeekendPattern: String, // "same", "more_active_weekday", "more_active_weekend"
    val lastUpdated: Long
)

data class AppUsageProfile(
    val packageName: String,
    val appName: String,
    val avgDailyCount: Int,
    val openRate: Float,
    val avgResponseTimeMs: Long,
    val peakHour: Int,
    val category: String                 // "messaging", "social", "productivity", "entertainment"
)
