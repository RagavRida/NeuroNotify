package com.neuronotify.behavior

import com.neuronotify.data.local.BehaviorDao
import com.neuronotify.data.local.PriorityScoreDao
import com.neuronotify.data.model.BehaviorRecord
import com.neuronotify.data.model.PriorityScore
import com.neuronotify.data.model.UserAction
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks user behavior with notifications for learning preferences.
 */
@Singleton
class BehaviorTracker @Inject constructor(
    private val behaviorDao: BehaviorDao,
    private val priorityScoreDao: PriorityScoreDao,
    private val priorityScorer: PriorityScorer
) {
    
    /**
     * Record a user action on a notification.
     */
    suspend fun recordAction(
        notificationId: String,
        packageName: String,
        sender: String?,
        action: UserAction,
        responseTimeMs: Long?,
        contextJson: String?
    ) {
        // Store behavior record
        val record = BehaviorRecord(
            notificationId = notificationId,
            packageName = packageName,
            sender = sender,
            action = action,
            responseTimeMs = responseTimeMs,
            contextAtAction = contextJson
        )
        behaviorDao.insert(record)
        
        // Update priority scores and invalidate cache
        updatePriorityScore(packageName, sender, action, responseTimeMs)
        // OPTIMIZATION: Invalidate LRU cache so next lookup gets fresh score
        priorityScorer.invalidateCache(packageName, sender)
    }

    /**
     * Update priority score based on user action using exponential moving average.
     */
    private suspend fun updatePriorityScore(
        packageName: String,
        sender: String?,
        action: UserAction,
        responseTimeMs: Long?
    ) {
        val senderKey = sender ?: "*"
        val existingScore = priorityScoreDao.getScore(packageName, senderKey)
        
        val (newScore, openCount, dismissCount, avgResponseTime) = if (existingScore != null) {
            // Exponential moving average with alpha = 0.1
            val alpha = 0.1f
            val actionScore = when (action) {
                UserAction.OPENED -> 100f
                UserAction.ACTION_CLICKED -> 90f
                UserAction.EXPANDED -> 70f
                UserAction.DISMISSED -> 20f
                UserAction.IGNORED -> 10f
            }
            
            val newScoreValue = alpha * actionScore + (1 - alpha) * existingScore.score
            
            val newOpenCount = if (action == UserAction.OPENED) existingScore.openCount + 1 else existingScore.openCount
            val newDismissCount = if (action == UserAction.DISMISSED) existingScore.dismissCount + 1 else existingScore.dismissCount
            
            // Update average response time
            val newAvgResponseTime = if (responseTimeMs != null && existingScore.avgResponseTimeMs != null) {
                ((existingScore.avgResponseTimeMs * 0.9) + (responseTimeMs * 0.1)).toLong()
            } else {
                responseTimeMs ?: existingScore.avgResponseTimeMs
            }
            
            Tuple4(newScoreValue, newOpenCount, newDismissCount, newAvgResponseTime)
        } else {
            // Initial score based on first interaction
            val initialScore = when (action) {
                UserAction.OPENED -> 70f
                UserAction.ACTION_CLICKED -> 75f
                UserAction.EXPANDED -> 60f
                UserAction.DISMISSED -> 40f
                UserAction.IGNORED -> 30f
            }
            val openCount = if (action == UserAction.OPENED) 1 else 0
            val dismissCount = if (action == UserAction.DISMISSED) 1 else 0
            Tuple4(initialScore, openCount, dismissCount, responseTimeMs)
        }
        
        priorityScoreDao.upsert(
            PriorityScore(
                packageName = packageName,
                sender = senderKey,
                score = newScore,
                openCount = openCount,
                dismissCount = dismissCount,
                avgResponseTimeMs = avgResponseTime
            )
        )
    }

    /**
     * Clean up old behavior records.
     */
    suspend fun cleanupOldRecords(retentionHours: Int = 24 * 7) {
        val cutoff = System.currentTimeMillis() - (retentionHours * 60 * 60 * 1000L)
        behaviorDao.deleteOlderThan(cutoff)
    }
}

private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
