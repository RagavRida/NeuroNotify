package com.neuronotify.agents

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.neuronotify.data.local.AgentResultDao
import com.neuronotify.data.local.NotificationDao
import com.neuronotify.data.model.NotificationEntity
import com.neuronotify.data.model.NotificationStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Content Classification Agent — Deep intent and entity classification.
 *
 * Goes beyond the basic AI decision to deeply understand WHAT a notification
 * is about. This enables features like:
 * - "Show me all notifications that need my response"
 * - "What financial transactions happened today?"
 * - "Any urgent messages I missed?"
 *
 * Runs every 30 minutes on recently delivered notifications.
 *
 * Classification categories:
 * - Intent: ACTION_REQUIRED, FYI, PROMOTIONAL, TRANSACTIONAL, SOCIAL, URGENT, REMINDER, CONVERSATION
 * - Entities: person names, money amounts, dates, locations, organizations
 * - Sentiment: positive, negative, neutral, urgent
 * - Response needed: yes/no with suggested deadline
 */
@HiltWorker
class ContentClassificationAgent @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val notificationDao: NotificationDao,
    private val agentResultDao: AgentResultDao
) : CoroutineWorker(context, params) {

    private val gson = Gson()

    companion object {
        private const val TAG = "ContentClassAgent"
        private const val WINDOW_MS = 60 * 60 * 1000L // Last 1 hour
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Content Classification Agent running")

        try {
            val now = System.currentTimeMillis()
            val windowStart = now - WINDOW_MS

            val notifications = notificationDao.getSince(windowStart).first()
                .filter { it.status != NotificationStatus.DISCARDED }

            for (notification in notifications) {
                // Skip if already classified
                val existing = agentResultDao.getForNotification(
                    notification.id, "content_classification"
                )
                if (existing != null) continue

                val classification = classifyContent(notification)

                val result = AgentResult(
                    agentName = "content_classification",
                    resultType = "content_classification",
                    targetNotificationId = notification.id,
                    resultJson = gson.toJson(classification),
                    confidence = classification.entities.let {
                        if (it.isNotEmpty()) 0.85f else 0.7f
                    },
                    expiresAt = now + 24 * 60 * 60 * 1000L
                )
                agentResultDao.insert(result)
            }

            agentResultDao.deleteExpired(now)
            Log.d(TAG, "Classified ${notifications.size} notifications")
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Content Classification Agent failed", e)
            return Result.retry()
        }
    }

    /**
     * Classify a notification's content using rule-based analysis.
     * In production, this would use the LLM for deeper understanding.
     */
    private fun classifyContent(notification: NotificationEntity): ContentClassification {
        val text = "${notification.title} ${notification.body}".lowercase()
        val appName = notification.appName.lowercase()

        val intent = classifyIntent(text, notification.category, appName)
        val entities = extractEntities(notification.title, notification.body)
        val sentiment = classifySentiment(text)
        val requiresResponse = doesRequireResponse(intent, text)
        val deadline = estimateDeadline(intent, text)
        val category = classifyCategory(text, appName, notification.packageName)

        return ContentClassification(
            notificationId = notification.id,
            intent = intent,
            entities = entities,
            sentiment = sentiment,
            requiresResponse = requiresResponse,
            suggestedDeadline = deadline,
            category = category
        )
    }

    private fun classifyIntent(text: String, category: String?, appName: String): NotificationIntent {
        return when {
            // Urgent signals
            containsAny(text, "urgent", "asap", "immediately", "emergency", "critical") ->
                NotificationIntent.URGENT

            // Action required signals
            containsAny(text, "confirm", "approve", "accept", "reply", "respond",
                "verify", "complete", "review", "sign", "pay now") ->
                NotificationIntent.ACTION_REQUIRED

            // Conversation signals
            category?.lowercase() in listOf("msg", "social") ||
                    containsAny(appName, "whatsapp", "telegram", "messenger", "slack", "teams") ->
                NotificationIntent.CONVERSATION

            // Reminder signals
            category?.lowercase() in listOf("reminder", "alarm", "event") ||
                    containsAny(text, "reminder", "don't forget", "upcoming", "starts in") ->
                NotificationIntent.REMINDER

            // Transactional signals
            containsAny(text, "order", "shipped", "delivered", "confirmed", "booked",
                "debited", "credited", "receipt", "invoice", "otp") ->
                NotificationIntent.TRANSACTIONAL

            // Social signals
            containsAny(text, "liked", "commented", "followed", "mentioned",
                "tagged", "shared", "reacted", "story") ->
                NotificationIntent.SOCIAL

            // Promotional signals
            containsAny(text, "sale", "off", "discount", "offer", "deal",
                "limited time", "exclusive", "free", "win", "cashback", "coupon") ->
                NotificationIntent.PROMOTIONAL

            // Default
            else -> NotificationIntent.FYI
        }
    }

    private fun extractEntities(title: String, body: String): List<ExtractedEntity> {
        val text = "$title $body"
        val entities = mutableListOf<ExtractedEntity>()

        // Money amounts
        val moneyPattern = Regex("[₹$]\\s*([\\d,]+\\.?\\d*)|([\\d,]+\\.?\\d*)\\s*(INR|USD|Rs\\.?)")
        moneyPattern.findAll(text).forEach {
            entities.add(ExtractedEntity("money", it.value.trim(), 0.9f))
        }

        // Time/date references
        val timePattern = Regex("\\d{1,2}:\\d{2}\\s*(AM|PM|am|pm)?|\\d{1,2}\\s*(AM|PM|am|pm)")
        timePattern.findAll(text).forEach {
            entities.add(ExtractedEntity("time", it.value.trim(), 0.8f))
        }

        // OTP codes
        val otpPattern = Regex("\\b\\d{4,6}\\b")
        if (text.lowercase().contains("otp") || text.lowercase().contains("code") ||
            text.lowercase().contains("verify")) {
            otpPattern.findAll(text).forEach {
                entities.add(ExtractedEntity("otp", it.value, 0.95f))
            }
        }

        // Phone numbers
        val phonePattern = Regex("\\+?\\d{10,13}")
        phonePattern.findAll(text).forEach {
            entities.add(ExtractedEntity("phone", it.value, 0.7f))
        }

        // Order/tracking IDs
        val orderPattern = Regex("[A-Z]{2,5}[-]?\\d{6,}")
        orderPattern.findAll(text).forEach {
            entities.add(ExtractedEntity("order_id", it.value, 0.75f))
        }

        return entities.distinctBy { "${it.type}:${it.value}" }
    }

    private fun classifySentiment(text: String): String {
        val urgentWords = listOf("urgent", "emergency", "critical", "alert", "warning", "failed", "declined")
        val negativeWords = listOf("cancel", "fail", "error", "denied", "expired", "suspended", "blocked")
        val positiveWords = listOf("success", "congrat", "welcome", "approved", "completed", "delivered", "earned")

        return when {
            urgentWords.any { text.contains(it) } -> "urgent"
            negativeWords.any { text.contains(it) } -> "negative"
            positiveWords.any { text.contains(it) } -> "positive"
            else -> "neutral"
        }
    }

    private fun doesRequireResponse(intent: NotificationIntent, text: String): Boolean {
        return intent == NotificationIntent.ACTION_REQUIRED ||
                intent == NotificationIntent.CONVERSATION ||
                intent == NotificationIntent.URGENT ||
                containsAny(text, "reply", "respond", "answer", "call back", "?")
    }

    private fun estimateDeadline(intent: NotificationIntent, text: String): Long? {
        val now = System.currentTimeMillis()
        return when {
            intent == NotificationIntent.URGENT -> now + 30 * 60 * 1000L // 30 min
            containsAny(text, "otp", "verify", "expires") -> now + 10 * 60 * 1000L // 10 min
            intent == NotificationIntent.ACTION_REQUIRED -> now + 4 * 60 * 60 * 1000L // 4 hours
            intent == NotificationIntent.CONVERSATION -> now + 2 * 60 * 60 * 1000L // 2 hours
            else -> null
        }
    }

    private fun classifyCategory(text: String, appName: String, packageName: String): String {
        return when {
            containsAny(text, "₹", "$", "payment", "debit", "credit", "bank", "upi") -> "financial"
            containsAny(appName, "whatsapp", "telegram", "messenger") -> "personal"
            containsAny(appName, "slack", "teams", "jira", "outlook", "gmail") -> "work"
            containsAny(text, "sale", "offer", "discount", "deal") -> "promotional"
            containsAny(appName, "instagram", "twitter", "facebook", "snapchat") -> "social"
            containsAny(text, "order", "delivery", "shipped") -> "shopping"
            containsAny(appName, "uber", "rapido", "ola", "swiggy", "zomato") -> "services"
            else -> "general"
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        val lower = text.lowercase()
        return keywords.any { lower.contains(it) }
    }
}
