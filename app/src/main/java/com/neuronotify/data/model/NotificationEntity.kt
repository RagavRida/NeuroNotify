package com.neuronotify.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.neuronotify.data.local.Converters

/**
 * Represents a captured notification stored in the local database.
 * OPTIMIZATION: Indexed on status, timestamp, and packageName for fast queries.
 */
@Entity(
    tableName = "notifications",
    indices = [
        androidx.room.Index(value = ["status"]),
        androidx.room.Index(value = ["timestamp"]),
        androidx.room.Index(value = ["packageName", "timestamp"])
    ]
)
@TypeConverters(Converters::class)
data class NotificationEntity(
    @PrimaryKey
    val id: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val body: String,
    val sender: String? = null,
    val category: String? = null,
    val timestamp: Long,
    val capturedAt: Long = System.currentTimeMillis(),
    val aiDecision: AIDecision? = null,
    val status: NotificationStatus = NotificationStatus.PENDING,
    val userAction: UserAction? = null,
    val userActionTimestamp: Long? = null,
    val contextSnapshot: String? = null // JSON representation of context at capture time
)

/**
 * Status of a notification in the processing pipeline.
 */
enum class NotificationStatus {
    PENDING,        // Awaiting AI decision
    PROCESSING,     // Currently being processed by AI
    DELIVERED,      // Shown to user
    DELAYED,        // Scheduled for later delivery
    SILENCED,       // Stored but not shown
    DISCARDED,      // Thrown away
    GROUPED         // Merged into a group notification
}

/**
 * User's interaction with a notification.
 */
enum class UserAction {
    OPENED,         // User tapped and opened the notification
    DISMISSED,      // User swiped away
    EXPANDED,       // User expanded the notification
    ACTION_CLICKED, // User clicked an action button
    IGNORED         // No interaction within timeout
}

/**
 * AI decision for a notification.
 * Includes contextual personality metadata for tone-aware rewriting.
 */
data class AIDecision(
    val action: AIAction,
    val priority: Priority,
    val rewrittenTitle: String,
    val rewrittenBody: String,
    val reasoning: String,
    val delayUntil: Long? = null,
    val groupKey: String? = null,
    val confidence: Float = 0.0f,
    val processedAt: Long = System.currentTimeMillis(),
    // Contextual personality fields
    val toneStyle: String? = null,           // "funny_hinglish", "warm_playful", "minimal"
    val toneReasoning: String? = null,       // Why this tone was chosen
    val contextualEmoji: String? = null,     // Single emoji capturing the vibe
    val seasonalTag: String? = null,         // "monsoon", "diwali", "ipl_season"
    val culturalReference: String? = null,   // Cultural reference used in rewrite
    val moodMatch: String? = null            // "matched_relaxed", "toned_down_for_stress"
)

enum class AIAction {
    NOTIFY_NOW,
    DELAY,
    SILENT,
    DISCARD
}

enum class Priority {
    CRITICAL,
    IMPORTANT,
    LOW
}
