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
 * Deduplication Agent — Detects and groups duplicate/related notifications.
 *
 * Runs every 15 minutes. Finds:
 * 1. Same content from different channels (email + push about same event)
 * 2. Update chains (delivery: ordered → shipped → out for delivery → delivered)
 * 3. Redundant reminders (3 calendar reminders for the same meeting)
 * 4. Notification storms (same app sending 10+ in short burst)
 *
 * Marks duplicates so the decision engine can suppress or merge them.
 */
@HiltWorker
class DeduplicationAgent @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val notificationDao: NotificationDao,
    private val agentResultDao: AgentResultDao
) : CoroutineWorker(context, params) {

    private val gson = Gson()

    companion object {
        private const val TAG = "DeduplicationAgent"
        private const val WINDOW_MS = 30 * 60 * 1000L // Last 30 minutes
        private const val SIMILARITY_THRESHOLD = 0.7f
        private const val STORM_THRESHOLD = 10 // 10+ from same app in 5 min
        private const val STORM_WINDOW_MS = 5 * 60 * 1000L
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Deduplication Agent running")

        try {
            val now = System.currentTimeMillis()
            val windowStart = now - WINDOW_MS

            val recentNotifications = notificationDao.getSince(windowStart).first()
                .filter { it.status != NotificationStatus.DISCARDED }

            if (recentNotifications.size < 2) {
                return Result.success()
            }

            val duplicateGroups = mutableListOf<DuplicateGroup>()

            // 1. Detect exact/near-exact content duplicates
            val contentDuplicates = findContentDuplicates(recentNotifications)
            duplicateGroups.addAll(contentDuplicates)

            // 2. Detect update chains (same app, evolving content)
            val updateChains = findUpdateChains(recentNotifications)
            duplicateGroups.addAll(updateChains)

            // 3. Detect notification storms
            val storms = findNotificationStorms(recentNotifications, now)
            duplicateGroups.addAll(storms)

            // 4. Detect redundant reminders
            val redundantReminders = findRedundantReminders(recentNotifications)
            duplicateGroups.addAll(redundantReminders)

            // Store results
            for (group in duplicateGroups) {
                val result = AgentResult(
                    agentName = "deduplication",
                    resultType = "duplicate_group",
                    targetNotificationId = group.bestNotificationId,
                    resultJson = gson.toJson(group),
                    confidence = 0.85f,
                    expiresAt = now + 60 * 60 * 1000L // 1hr TTL
                )
                agentResultDao.insert(result)
            }

            if (duplicateGroups.isNotEmpty()) {
                Log.d(TAG, "Found ${duplicateGroups.size} duplicate groups")
            }

            agentResultDao.deleteExpired(now)
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Deduplication Agent failed", e)
            return Result.retry()
        }
    }

    /**
     * Find notifications with very similar content (possibly from different channels).
     */
    private fun findContentDuplicates(notifications: List<NotificationEntity>): List<DuplicateGroup> {
        val groups = mutableListOf<DuplicateGroup>()
        val processed = mutableSetOf<String>()

        for (i in notifications.indices) {
            if (notifications[i].id in processed) continue

            val similar = mutableListOf(notifications[i])

            for (j in i + 1 until notifications.size) {
                if (notifications[j].id in processed) continue

                val similarity = calculateSimilarity(
                    "${notifications[i].title} ${notifications[i].body}",
                    "${notifications[j].title} ${notifications[j].body}"
                )

                if (similarity >= SIMILARITY_THRESHOLD) {
                    similar.add(notifications[j])
                    processed.add(notifications[j].id)
                }
            }

            if (similar.size > 1) {
                processed.add(notifications[i].id)
                // Keep the most recent one as "best"
                val best = similar.maxByOrNull { it.timestamp }!!
                groups.add(
                    DuplicateGroup(
                        groupId = "content_dup_${System.currentTimeMillis()}",
                        notificationIds = similar.map { it.id },
                        duplicateType = "same_content",
                        bestNotificationId = best.id,
                        reason = "Duplicate content detected across ${similar.map { it.appName }.distinct().joinToString(", ")}"
                    )
                )
            }
        }
        return groups
    }

    /**
     * Find update chains — same app sending progressively updated notifications.
     * Example: "Order placed" → "Order confirmed" → "Shipped" → "Out for delivery"
     */
    private fun findUpdateChains(notifications: List<NotificationEntity>): List<DuplicateGroup> {
        val groups = mutableListOf<DuplicateGroup>()

        // Group by app + sender
        val byAppSender = notifications.groupBy { "${it.packageName}:${it.sender ?: "*"}" }

        for ((key, appNotifications) in byAppSender) {
            if (appNotifications.size < 2) continue

            // Check if titles follow a progression pattern
            val sorted = appNotifications.sortedBy { it.timestamp }
            val isChain = isUpdateChain(sorted)

            if (isChain) {
                val latest = sorted.last()
                groups.add(
                    DuplicateGroup(
                        groupId = "update_chain_${System.currentTimeMillis()}",
                        notificationIds = sorted.map { it.id },
                        duplicateType = "update_chain",
                        bestNotificationId = latest.id,
                        reason = "Update chain: show only latest status"
                    )
                )
            }
        }
        return groups
    }

    /**
     * Detect notification storms (same app flooding in short burst).
     */
    private fun findNotificationStorms(
        notifications: List<NotificationEntity>,
        now: Long
    ): List<DuplicateGroup> {
        val groups = mutableListOf<DuplicateGroup>()
        val stormWindowStart = now - STORM_WINDOW_MS

        val recentByApp = notifications
            .filter { it.timestamp > stormWindowStart }
            .groupBy { it.packageName }

        for ((packageName, appNotifications) in recentByApp) {
            if (appNotifications.size >= STORM_THRESHOLD) {
                // This app is storming
                val latest = appNotifications.maxByOrNull { it.timestamp }!!
                groups.add(
                    DuplicateGroup(
                        groupId = "storm_${packageName}_${System.currentTimeMillis()}",
                        notificationIds = appNotifications.map { it.id },
                        duplicateType = "notification_storm",
                        bestNotificationId = latest.id,
                        reason = "${appNotifications.size} notifications from ${latest.appName} in 5 min — storm detected"
                    )
                )
            }
        }
        return groups
    }

    /**
     * Find redundant reminders (same event, multiple reminders).
     */
    private fun findRedundantReminders(notifications: List<NotificationEntity>): List<DuplicateGroup> {
        val groups = mutableListOf<DuplicateGroup>()
        val reminders = notifications.filter {
            it.category?.lowercase() in listOf("reminder", "alarm", "event")
        }

        val byContent = reminders.groupBy { it.title.lowercase().trim() }
        for ((_, duplicates) in byContent) {
            if (duplicates.size > 1) {
                val latest = duplicates.maxByOrNull { it.timestamp }!!
                groups.add(
                    DuplicateGroup(
                        groupId = "reminder_dup_${System.currentTimeMillis()}",
                        notificationIds = duplicates.map { it.id },
                        duplicateType = "redundant_reminder",
                        bestNotificationId = latest.id,
                        reason = "${duplicates.size} reminders for \"${latest.title}\""
                    )
                )
            }
        }
        return groups
    }

    /**
     * Check if a sequence of notifications forms an update chain.
     */
    private fun isUpdateChain(sorted: List<NotificationEntity>): Boolean {
        // Heuristic: if titles share 40%+ words but differ, it's likely an update chain
        if (sorted.size < 2) return false

        val firstWords = sorted.first().title.lowercase().split(" ").toSet()
        val lastWords = sorted.last().title.lowercase().split(" ").toSet()
        val overlap = firstWords.intersect(lastWords).size.toFloat()
        val maxSize = maxOf(firstWords.size, lastWords.size).toFloat()

        // Some overlap but not identical = update chain
        return overlap / maxSize in 0.3f..0.9f
    }

    /**
     * Simple word-overlap similarity metric.
     */
    private fun calculateSimilarity(text1: String, text2: String): Float {
        val words1 = text1.lowercase().split(Regex("\\s+")).filter { it.length > 2 }.toSet()
        val words2 = text2.lowercase().split(Regex("\\s+")).filter { it.length > 2 }.toSet()

        if (words1.isEmpty() || words2.isEmpty()) return 0f

        val intersection = words1.intersect(words2).size.toFloat()
        val union = words1.union(words2).size.toFloat()

        return if (union > 0) intersection / union else 0f
    }
}
