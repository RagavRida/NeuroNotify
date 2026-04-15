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
 * Cross-App Intelligence Agent — Detects patterns ACROSS different apps.
 *
 * This is the feature no single app can do on its own. Only the notification
 * layer sees everything. This agent finds:
 *
 * 1. Cross-app duplicates: Same event reported by email + push + SMS
 * 2. Related chains: Uber confirms ride → GPay debits → Uber sends receipt
 * 3. Notification storms: 5 different apps all notifying at once
 * 4. App competition: Gmail and Outlook both notifying about same email
 * 5. Sequential patterns: Every day at 9 AM, user gets Slack + Jira + Email burst
 *
 * Runs every hour.
 */
@HiltWorker
class CrossAppIntelligenceAgent @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val notificationDao: NotificationDao,
    private val agentResultDao: AgentResultDao
) : CoroutineWorker(context, params) {

    private val gson = Gson()

    companion object {
        private const val TAG = "CrossAppAgent"
        private const val ANALYSIS_WINDOW_MS = 2 * 60 * 60 * 1000L // 2 hours
        private const val STORM_WINDOW_MS = 2 * 60 * 1000L // 2 minutes
        private const val STORM_THRESHOLD = 5 // 5 different apps in 2 min
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Cross-App Intelligence Agent running")

        try {
            val now = System.currentTimeMillis()
            val windowStart = now - ANALYSIS_WINDOW_MS
            val notifications = notificationDao.getSince(windowStart).first()

            if (notifications.size < 3) return Result.success()

            val patterns = mutableListOf<CrossAppPattern>()

            // 1. Detect cross-app notification storms
            patterns.addAll(detectMultiAppStorms(notifications, now))

            // 2. Detect cross-app duplicates (same event, different apps)
            patterns.addAll(detectCrossAppDuplicates(notifications))

            // 3. Detect related event chains
            patterns.addAll(detectRelatedChains(notifications))

            // 4. Detect attention competition (too many apps demanding attention)
            patterns.addAll(detectAttentionCompetition(notifications))

            // Store patterns
            for (pattern in patterns) {
                val result = AgentResult(
                    agentName = "cross_app_intelligence",
                    resultType = "cross_app_pattern",
                    targetNotificationId = null,
                    resultJson = gson.toJson(pattern),
                    confidence = 0.75f,
                    expiresAt = now + 2 * 60 * 60 * 1000L
                )
                agentResultDao.insert(result)
            }

            if (patterns.isNotEmpty()) {
                Log.d(TAG, "Found ${patterns.size} cross-app patterns")
            }

            agentResultDao.deleteExpired(now)
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Cross-App Intelligence Agent failed", e)
            return Result.retry()
        }
    }

    /**
     * Detect when many different apps send notifications in a short burst.
     */
    private fun detectMultiAppStorms(
        notifications: List<NotificationEntity>,
        now: Long
    ): List<CrossAppPattern> {
        val patterns = mutableListOf<CrossAppPattern>()
        val stormWindowStart = now - STORM_WINDOW_MS

        // Find notifications from different apps in the storm window
        val recentByApp = notifications
            .filter { it.timestamp > stormWindowStart }
            .groupBy { it.packageName }

        if (recentByApp.keys.size >= STORM_THRESHOLD) {
            patterns.add(
                CrossAppPattern(
                    patternType = "notification_storm",
                    involvedApps = recentByApp.keys.toList(),
                    description = "${recentByApp.keys.size} different apps sent notifications in the last 2 minutes",
                    suggestedAction = "batch",
                    severity = if (recentByApp.keys.size > 8) "high" else "medium"
                )
            )
        }
        return patterns
    }

    /**
     * Detect when multiple apps report the same event.
     * Example: Flight delay reported by email, airline app, and Google Calendar.
     */
    private fun detectCrossAppDuplicates(
        notifications: List<NotificationEntity>
    ): List<CrossAppPattern> {
        val patterns = mutableListOf<CrossAppPattern>()

        // Extract key entities from notification text
        val withEntities = notifications.map { notification ->
            val entities = extractKeyEntities("${notification.title} ${notification.body}")
            Pair(notification, entities)
        }

        // Group by shared entities across different apps
        for (i in withEntities.indices) {
            val (notifA, entitiesA) = withEntities[i]
            val relatedFromOtherApps = mutableListOf<NotificationEntity>()

            for (j in i + 1 until withEntities.size) {
                val (notifB, entitiesB) = withEntities[j]

                // Different app, but shared entities
                if (notifA.packageName != notifB.packageName) {
                    val shared = entitiesA.intersect(entitiesB)
                    if (shared.size >= 2) {
                        relatedFromOtherApps.add(notifB)
                    }
                }
            }

            if (relatedFromOtherApps.isNotEmpty()) {
                val allApps = (listOf(notifA) + relatedFromOtherApps)
                    .map { it.appName }
                    .distinct()

                patterns.add(
                    CrossAppPattern(
                        patternType = "duplicate_across_apps",
                        involvedApps = allApps,
                        description = "Same event reported by ${allApps.joinToString(", ")}",
                        suggestedAction = "deduplicate",
                        severity = "medium"
                    )
                )
            }
        }
        return patterns
    }

    /**
     * Detect related event chains across apps.
     * Example: Uber ride → GPay payment → Uber receipt
     */
    private fun detectRelatedChains(
        notifications: List<NotificationEntity>
    ): List<CrossAppPattern> {
        val patterns = mutableListOf<CrossAppPattern>()

        // Known related app pairs
        val relatedPairs = mapOf(
            "ride_payment" to listOf(
                setOf("com.ubercab", "com.google.android.apps.nbu.paisa.user"),
                setOf("com.rapido.passenger", "com.phonepe.app"),
                setOf("com.olacabs.customer", "com.google.android.apps.nbu.paisa.user")
            ),
            "food_payment" to listOf(
                setOf("in.swiggy.android", "com.google.android.apps.nbu.paisa.user"),
                setOf("com.application.zomato", "com.phonepe.app")
            ),
            "shopping_delivery" to listOf(
                setOf("in.amazon.mShop.android.shopping", "com.amazon.dee.app"),
                setOf("com.flipkart.android", "com.ekart.delivery")
            )
        )

        val appPackages = notifications.map { it.packageName }.toSet()

        for ((chainType, appSets) in relatedPairs) {
            for (appSet in appSets) {
                if (appSet.all { it in appPackages }) {
                    val involvedNotifications = notifications.filter { it.packageName in appSet }
                    if (involvedNotifications.size >= 2) {
                        // Check temporal proximity (within 30 min of each other)
                        val timeSpan = involvedNotifications.maxOf { it.timestamp } -
                                involvedNotifications.minOf { it.timestamp }

                        if (timeSpan < 30 * 60 * 1000L) {
                            patterns.add(
                                CrossAppPattern(
                                    patternType = "related_chain",
                                    involvedApps = involvedNotifications.map { it.appName }.distinct(),
                                    description = "Related $chainType chain detected",
                                    suggestedAction = "prioritize_one",
                                    severity = "low"
                                )
                            )
                        }
                    }
                }
            }
        }
        return patterns
    }

    /**
     * Detect when too many apps are competing for user's attention.
     */
    private fun detectAttentionCompetition(
        notifications: List<NotificationEntity>
    ): List<CrossAppPattern> {
        val patterns = mutableListOf<CrossAppPattern>()

        // Check 15-minute windows for attention overload
        val sorted = notifications.sortedBy { it.timestamp }
        val windowSize = 15 * 60 * 1000L // 15 minutes

        for (notification in sorted) {
            val windowEnd = notification.timestamp + windowSize
            val inWindow = sorted.filter { it.timestamp in notification.timestamp..windowEnd }
            val uniqueApps = inWindow.map { it.packageName }.distinct()

            if (uniqueApps.size >= 8 && inWindow.size >= 15) {
                patterns.add(
                    CrossAppPattern(
                        patternType = "attention_overload",
                        involvedApps = uniqueApps.take(10),
                        description = "${inWindow.size} notifications from ${uniqueApps.size} apps in 15 minutes",
                        suggestedAction = "batch",
                        severity = "high"
                    )
                )
                break // One detection per run is enough
            }
        }
        return patterns
    }

    /**
     * Extract key entities from text for cross-app matching.
     * Simple keyword extraction — in production, would use NER model.
     */
    private fun extractKeyEntities(text: String): Set<String> {
        val entities = mutableSetOf<String>()
        val lower = text.lowercase()

        // Extract money amounts
        val moneyPattern = Regex("[₹$]\\s*[\\d,]+\\.?\\d*|\\d+\\.?\\d*\\s*(inr|usd|rs)")
        moneyPattern.findAll(lower).forEach { entities.add("money:${it.value.trim()}") }

        // Extract order/booking IDs
        val idPattern = Regex("[A-Z]{2,4}[-#]?\\d{4,}")
        idPattern.findAll(text).forEach { entities.add("id:${it.value}") }

        // Extract key nouns (simplified)
        val keywords = listOf(
            "flight", "ride", "order", "delivery", "payment", "booking",
            "transfer", "refund", "otp", "meeting", "bill"
        )
        keywords.filter { lower.contains(it) }.forEach { entities.add("keyword:$it") }

        return entities
    }
}
