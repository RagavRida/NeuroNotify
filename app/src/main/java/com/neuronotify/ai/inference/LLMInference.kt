package com.neuronotify.ai.inference

import com.neuronotify.context.ContextSnapshot
import com.neuronotify.data.model.AIAction
import com.neuronotify.data.model.AIDecision
import com.neuronotify.data.model.NotificationEntity
import com.neuronotify.data.model.Priority

/**
 * Interface for LLM inference (supports both cloud and on-device).
 */
interface LLMInference {
    
    /**
     * Process a notification and get AI decision.
     */
    suspend fun processNotification(
        notification: NotificationEntity,
        context: ContextSnapshot,
        priorityScore: Float,
        userPreferences: String
    ): AIDecision

    /**
     * Check if the inference engine is available.
     */
    suspend fun isAvailable(): Boolean

    /**
     * Get the name of the inference provider.
     */
    fun getProviderName(): String

    /**
     * Configure the inference engine with a specific provider.
     */
    fun configure(config: ProviderConfig)
}

/**
 * Response structure from LLM.
 * Now includes contextual personality fields for tone-aware rewriting.
 */
data class LLMResponse(
    val action: String,
    val priority: String,
    val rewrittenTitle: String,
    val rewrittenBody: String,
    val reasoning: String,
    val delayUntil: String?,
    val groupKey: String?,
    val confidence: Float = 0.0f,
    // Contextual personality fields (returned by LLM)
    val toneApplied: String? = null,
    val contextualEmoji: String? = null,
    val seasonalTag: String? = null,
    val culturalReference: String? = null
) {
    fun toAIDecision(): AIDecision {
        val aiAction = when (action.lowercase()) {
            "notify_now" -> AIAction.NOTIFY_NOW
            "delay" -> AIAction.DELAY
            "silent" -> AIAction.SILENT
            "discard" -> AIAction.DISCARD
            else -> AIAction.NOTIFY_NOW
        }

        val aiPriority = when (priority.lowercase()) {
            "critical" -> Priority.CRITICAL
            "important" -> Priority.IMPORTANT
            "low" -> Priority.LOW
            else -> Priority.LOW
        }

        val delayTimestamp = delayUntil?.let {
            try {
                // Parse ISO timestamp or relative time
                java.time.Instant.parse(it).toEpochMilli()
            } catch (e: Exception) {
                null
            }
        }

        return AIDecision(
            action = aiAction,
            priority = aiPriority,
            rewrittenTitle = rewrittenTitle,
            rewrittenBody = rewrittenBody,
            reasoning = reasoning,
            delayUntil = delayTimestamp,
            groupKey = groupKey,
            confidence = confidence.coerceIn(0f, 1f),
            toneStyle = toneApplied,
            contextualEmoji = contextualEmoji,
            seasonalTag = seasonalTag,
            culturalReference = culturalReference
        )
    }
}
