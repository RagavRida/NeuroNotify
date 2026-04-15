package com.neuronotify.agents

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.gson.Gson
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
 * Digest Agent — Generates AI-powered notification story summaries.
 *
 * Runs every 4 hours. Analyzes all notifications received in the period and
 * generates a narrative digest instead of a flat list.
 *
 * Example output (Diwali day):
 * "Busy Diwali! Papa sent ₹5001 shagun this morning. You ordered sweets from
 *  Swiggy (smart move). Amazon shipped your gifts. Family WhatsApp group
 *  exploded with 47 messages. Total spent: ₹12,000. Net Diwali damage: ₹6,499.
 *  Happy Diwali! 🪔"
 *
 * This is the killer feature — no notification system tells you a STORY of your day.
 */
@HiltWorker
class DigestAgent @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val notificationDao: NotificationDao,
    private val agentResultDao: AgentResultDao,
    private val userPreferencesDao: UserPreferencesDao,
    private val contextEngine: ContextEngine
) : CoroutineWorker(context, params) {

    private val gson = Gson()

    companion object {
        private const val TAG = "DigestAgent"
        private const val DIGEST_WINDOW_MS = 4 * 60 * 60 * 1000L // 4 hours
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Digest Agent running")

        try {
            val now = System.currentTimeMillis()
            val windowStart = now - DIGEST_WINDOW_MS

            // Get all notifications in the digest window
            val notifications = notificationDao.getSince(windowStart).first()

            if (notifications.isEmpty()) {
                Log.d(TAG, "No notifications in digest window")
                return Result.success()
            }

            // Build stats
            val totalReceived = notifications.size
            val delivered = notifications.count { it.status == NotificationStatus.DELIVERED }
            val silenced = notifications.count { it.status == NotificationStatus.SILENCED }
            val discarded = notifications.count { it.status == NotificationStatus.DISCARDED }
            val delayed = notifications.count { it.status == NotificationStatus.DELAYED }

            // Calculate time saved (assume 15 seconds per notification not shown)
            val notificationsBlocked = silenced + discarded
            val timeSavedMinutes = (notificationsBlocked * 15) / 60

            // Find top app
            val appCounts = notifications.groupBy { it.appName }
                .mapValues { it.value.size }
                .toList()
                .sortedByDescending { it.second }

            val topApp = appCounts.firstOrNull()
            val topAppName = topApp?.first ?: "Unknown"
            val topAppCount = topApp?.second ?: 0

            // Build highlights (top 5 most important delivered notifications)
            val highlights = notifications
                .filter { it.status == NotificationStatus.DELIVERED }
                .filter { it.aiDecision != null }
                .sortedByDescending { it.aiDecision?.confidence ?: 0f }
                .take(5)
                .map { notification ->
                    DigestHighlight(
                        title = notification.aiDecision?.rewrittenTitle ?: notification.title,
                        body = notification.aiDecision?.rewrittenBody ?: notification.body,
                        app = notification.appName,
                        reason = notification.aiDecision?.reasoning ?: "Delivered"
                    )
                }

            // Get context for tone
            val context = contextEngine.getCurrentContext()
            val prefs = userPreferencesDao.get()
            val tonePreference = TonePreference.fromPreferenceString(prefs?.tonePreferences)

            // Determine digest period name
            val periodName = when (context.timeContext.hourOfDay) {
                in 5..11 -> "morning"
                in 12..16 -> "afternoon"
                in 17..20 -> "evening"
                else -> "night"
            }

            // Build the story (for now, template-based; will use LLM when connected)
            val story = buildStoryTemplate(
                notifications = notifications,
                appCounts = appCounts,
                delivered = delivered,
                silenced = silenced,
                timeSavedMinutes = timeSavedMinutes,
                context = context,
                tonePreference = tonePreference
            )

            val dayName = context.timeContext.dayOfWeek.name.lowercase()
                .replaceFirstChar { it.uppercase() }

            val digest = DigestStory(
                period = periodName,
                title = "Your $dayName $periodName recap",
                story = story,
                stats = DigestStats(
                    totalReceived = totalReceived,
                    delivered = delivered,
                    silenced = silenced,
                    timeSavedMinutes = timeSavedMinutes,
                    topApp = topAppName,
                    topAppCount = topAppCount
                ),
                highlights = highlights,
                toneUsed = tonePreference.style.name.lowercase()
            )

            // Store the digest
            val result = AgentResult(
                agentName = "digest",
                resultType = "digest_story",
                targetNotificationId = null, // Global result
                resultJson = gson.toJson(digest),
                confidence = 0.85f,
                expiresAt = now + 8 * 60 * 60 * 1000L // 8hr TTL
            )
            agentResultDao.insert(result)

            Log.d(TAG, "Digest generated: $totalReceived notifications, ${timeSavedMinutes}min saved")

            // Cleanup old digests
            agentResultDao.deleteExpired(now)

            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Digest Agent failed", e)
            return Result.retry()
        }
    }

    private fun buildStoryTemplate(
        notifications: List<com.neuronotify.data.model.NotificationEntity>,
        appCounts: List<Pair<String, Int>>,
        delivered: Int,
        silenced: Int,
        timeSavedMinutes: Int,
        context: com.neuronotify.context.ContextSnapshot,
        tonePreference: TonePreference
    ): String {
        val sb = StringBuilder()

        // Opening line based on context
        val festivalName = context.festivalContext?.activeFestivalName
        val weather = context.weatherContext?.feelsLike
        val dayType = context.seasonContext?.dayType?.name?.lowercase()?.replace("_", " ")

        if (festivalName != null) {
            sb.append("$festivalName vibes! ")
        } else if (dayType == "friday vibes") {
            sb.append("TGIF! ")
        } else if (dayType == "monday blues") {
            sb.append("Monday survived! ")
        }

        // Stats line
        sb.append("You received ${notifications.size} notifications. ")
        if (silenced > 0) {
            sb.append("NeuroNotify silenced $silenced of them")
            if (timeSavedMinutes > 0) {
                sb.append(" (saved you ~${timeSavedMinutes} minutes)")
            }
            sb.append(". ")
        }

        // App breakdown
        if (appCounts.size > 1) {
            val top3 = appCounts.take(3)
            val breakdown = top3.joinToString(", ") { "${it.first} (${it.second})" }
            sb.append("Top apps: $breakdown. ")
        }

        // Weather mention if notable
        if (weather == "rainy" || weather == "scorching" || weather == "freezing") {
            sb.append("$weather weather out there — ")
            if (weather == "rainy") sb.append("perfect chai weather. ")
            else if (weather == "scorching") sb.append("stay hydrated! ")
            else sb.append("bundle up! ")
        }

        // Closing
        if (festivalName != null) {
            sb.append("Happy $festivalName! ${context.festivalContext?.festivalEmoji ?: ""}")
        }

        return sb.toString().trim()
    }
}
