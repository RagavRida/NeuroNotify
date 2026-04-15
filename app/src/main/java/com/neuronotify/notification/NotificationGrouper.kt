package com.neuronotify.notification

import com.neuronotify.data.model.NotificationEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Groups notifications based on AI-assigned group keys or intelligent rules.
 */
@Singleton
class NotificationGrouper @Inject constructor() {

    /**
     * Group notifications by their group keys.
     */
    fun groupByKey(notifications: List<NotificationEntity>): Map<String?, List<NotificationEntity>> {
        return notifications.groupBy { it.aiDecision?.groupKey }
    }

    /**
     * Group notifications by app.
     */
    fun groupByApp(notifications: List<NotificationEntity>): Map<String, List<NotificationEntity>> {
        return notifications.groupBy { it.packageName }
    }

    /**
     * Intelligently group notifications based on content similarity.
     */
    fun intelligentGroup(notifications: List<NotificationEntity>): List<NotificationGroup> {
        val groups = mutableListOf<NotificationGroup>()
        val processed = mutableSetOf<String>()

        for (notification in notifications) {
            if (notification.id in processed) continue

            // Find similar notifications
            val similar = notifications.filter { other ->
                other.id !in processed && areSimilar(notification, other)
            }

            if (similar.size > 1) {
                groups.add(NotificationGroup(
                    key = generateGroupKey(notification),
                    notifications = similar,
                    title = generateGroupTitle(similar),
                    summary = generateGroupSummary(similar)
                ))
                processed.addAll(similar.map { it.id })
            } else {
                groups.add(NotificationGroup(
                    key = notification.id,
                    notifications = listOf(notification),
                    title = notification.aiDecision?.rewrittenTitle ?: notification.title,
                    summary = notification.aiDecision?.rewrittenBody ?: notification.body
                ))
                processed.add(notification.id)
            }
        }

        return groups
    }

    /**
     * Check if two notifications are similar enough to group.
     */
    private fun areSimilar(a: NotificationEntity, b: NotificationEntity): Boolean {
        // Same app
        if (a.packageName != b.packageName) return false

        // Same sender
        if (a.sender != null && b.sender != null && a.sender == b.sender) return true

        // Same AI-assigned group key
        if (a.aiDecision?.groupKey != null && 
            a.aiDecision.groupKey == b.aiDecision?.groupKey) return true

        // Within time window (30 minutes)
        val timeWindow = 30 * 60 * 1000L
        if (kotlin.math.abs(a.timestamp - b.timestamp) > timeWindow) return false

        return false
    }

    private fun generateGroupKey(notification: NotificationEntity): String {
        return "${notification.packageName}_${notification.sender ?: "default"}"
    }

    private fun generateGroupTitle(notifications: List<NotificationEntity>): String {
        val app = notifications.firstOrNull()?.appName ?: "App"
        val count = notifications.size
        return "$count messages from $app"
    }

    private fun generateGroupSummary(notifications: List<NotificationEntity>): String {
        return notifications.take(3).joinToString("\n") { 
            it.aiDecision?.rewrittenTitle ?: it.title 
        }
    }
}

/**
 * Represents a group of related notifications.
 */
data class NotificationGroup(
    val key: String,
    val notifications: List<NotificationEntity>,
    val title: String,
    val summary: String
)
