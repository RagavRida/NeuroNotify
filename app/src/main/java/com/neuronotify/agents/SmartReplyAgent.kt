package com.neuronotify.agents

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.neuronotify.ai.inference.LLMInference
import com.neuronotify.ai.tone.TonePreference
import com.neuronotify.context.ContextEngine
import com.neuronotify.data.local.AgentResultDao
import com.neuronotify.data.local.NotificationDao
import com.neuronotify.data.local.UserPreferencesDao
import com.neuronotify.data.model.NotificationStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Smart Reply Agent — Pre-generates contextual quick-reply suggestions for notifications.
 *
 * Runs every 30 minutes. Scans recently delivered notifications that look like
 * conversations (messaging apps, emails) and generates 2-3 reply suggestions
 * using the LLM, adapted to the current context and tone preference.
 *
 * Example:
 *   Notification: "Mom: Are you coming for dinner?"
 *   Context: Diwali evening, at friend's house
 *   Replies:
 *     - "Haan amma, thodi der mein aata hoon! Happy Diwali 🪔"
 *     - "On my way! 30 min"
 *     - "Can't make it today, celebrating with friends"
 */
@HiltWorker
class SmartReplyAgent @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val notificationDao: NotificationDao,
    private val agentResultDao: AgentResultDao,
    private val userPreferencesDao: UserPreferencesDao,
    private val contextEngine: ContextEngine,
    private val llmInference: LLMInference
) : CoroutineWorker(context, params) {

    private val gson = Gson()

    companion object {
        private const val TAG = "SmartReplyAgent"
        private val MESSAGING_CATEGORIES = listOf("msg", "social", "email")
        private val MESSAGING_APPS = listOf(
            "com.whatsapp", "com.google.android.apps.messaging",
            "org.telegram.messenger", "com.instagram.android",
            "com.slack", "com.microsoft.teams"
        )
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Smart Reply Agent running")

        try {
            // Get recently delivered notifications that look like conversations
            val recentNotifications = notificationDao
                .getByStatus(NotificationStatus.DELIVERED)
                .first()
                .filter { isConversational(it.packageName, it.category) }
                .filter { it.timestamp > System.currentTimeMillis() - 60 * 60 * 1000L } // Last hour
                .take(5) // Limit to save LLM calls

            if (recentNotifications.isEmpty()) {
                Log.d(TAG, "No conversational notifications to generate replies for")
                return Result.success()
            }

            // Get context and tone preference
            val context = contextEngine.getCurrentContext()
            val prefs = userPreferencesDao.get()
            val tonePreference = TonePreference.fromPreferenceString(prefs?.tonePreferences)

            for (notification in recentNotifications) {
                // Check if we already generated replies for this notification
                val existing = agentResultDao.getForNotification(
                    notification.id, "smart_replies"
                )
                if (existing != null && !existing.consumed) continue

                // Build a reply generation prompt
                val prompt = buildReplyPrompt(notification, context, tonePreference)

                // Call LLM for reply suggestions
                val llmResponse = try {
                    generateReplies(prompt)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to generate replies for ${notification.id}", e)
                    continue
                }

                if (llmResponse != null) {
                    val result = AgentResult(
                        agentName = "smart_reply",
                        resultType = "smart_replies",
                        targetNotificationId = notification.id,
                        resultJson = gson.toJson(llmResponse),
                        confidence = 0.8f,
                        expiresAt = System.currentTimeMillis() + 2 * 60 * 60 * 1000L // 2hr TTL
                    )
                    agentResultDao.insert(result)
                    Log.d(TAG, "Generated ${llmResponse.replies.size} replies for ${notification.appName}")
                }
            }

            // Cleanup expired results
            agentResultDao.deleteExpired(System.currentTimeMillis())

            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Smart Reply Agent failed", e)
            return Result.retry()
        }
    }

    private fun isConversational(packageName: String, category: String?): Boolean {
        return packageName in MESSAGING_APPS ||
                category?.lowercase() in MESSAGING_CATEGORIES
    }

    private fun buildReplyPrompt(
        notification: com.neuronotify.data.model.NotificationEntity,
        context: com.neuronotify.context.ContextSnapshot,
        tone: TonePreference
    ): String {
        val festivalRef = context.festivalContext?.activeFestivalName?.let {
            "Festival: $it is happening now."
        } ?: ""
        val weatherRef = context.weatherContext?.let {
            "Weather: ${it.feelsLike}, ${it.condition.name.lowercase()}"
        } ?: ""
        val timeRef = "Time: ${context.timeContext.hourOfDay}:${context.timeContext.minute}, ${context.timeContext.dayOfWeek}"

        return """Generate 3 quick reply suggestions for this notification.

Notification from ${notification.appName}:
Sender: ${notification.sender ?: "Unknown"}
Message: "${notification.title}: ${notification.body}"

Context:
$timeRef
$weatherRef
$festivalRef
User location: ${context.locationContext.locationType}
User activity: ${context.motionContext.activity}

Tone: ${tone.style.name.lowercase()}, Language: ${tone.language}, Humor: ${tone.humorLevel}

Generate exactly 3 replies: one casual/quick, one thoughtful, one contextual (using festival/weather/time reference if applicable).

Output JSON:
{
  "replies": [
    {"text": "reply text", "tone": "casual|formal|hinglish|quick", "emoji": "emoji or null", "confidence": 0.0-1.0},
    {"text": "...", "tone": "...", "emoji": "...", "confidence": 0.0-1.0},
    {"text": "...", "tone": "...", "emoji": "...", "confidence": 0.0-1.0}
  ],
  "contextUsed": "what context was used"
}"""
    }

    private suspend fun generateReplies(prompt: String): SmartReplySuggestions? {
        // Use LLM to generate replies
        // This would call the active LLM provider with the prompt
        // For now, return null if LLM is unavailable
        if (!llmInference.isAvailable()) return null

        // The actual LLM call would go through a simplified interface
        // that returns raw JSON. For the agent, we bypass the notification
        // processing pipeline and call the LLM directly.
        return null // Placeholder — connected when LLM direct-call API is added
    }
}
