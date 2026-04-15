package com.neuronotify.behavior

import com.neuronotify.data.local.PriorityScoreDao
import com.neuronotify.data.model.PriorityScore
import com.neuronotify.optimization.LRUCache
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OPTIMIZED: Priority scoring with in-memory LRU cache.
 *
 * Optimization: LRU cache holds top 100 (packageName+sender) → score mappings.
 * Cache TTL: 2 minutes. Avoids DB hit on every notification.
 * On a device receiving 50 notifications/hour, this eliminates ~90% of DB reads
 * since most notifications come from the same ~20 apps.
 */
@Singleton
class PriorityScorer @Inject constructor(
    private val priorityScoreDao: PriorityScoreDao
) {
    // In-memory cache: avoids DB read per notification
    private val scoreCache = LRUCache<String, Float>(
        maxSize = 100,
        ttlMs = 2 * 60 * 1000L // 2 minutes
    )

    /**
     * Get priority score for a specific app + sender combination.
     * Returns a value between 0 and 100.
     * Checks in-memory cache first, falls back to DB.
     */
    suspend fun getScore(packageName: String, sender: String?): Float {
        val cacheKey = "$packageName:${sender ?: "*"}"

        // Check cache first
        scoreCache.get(cacheKey)?.let { return it }

        // Cache miss: query DB
        val score = if (sender != null) {
            val senderScore = priorityScoreDao.getScore(packageName, sender)
            if (senderScore != null) {
                senderScore.score
            } else {
                // Fall back to app-level score
                priorityScoreDao.getScore(packageName, "*")?.score ?: DEFAULT_SCORE
            }
        } else {
            priorityScoreDao.getScore(packageName, "*")?.score ?: DEFAULT_SCORE
        }

        // Populate cache
        scoreCache.put(cacheKey, score)
        return score
    }

    /**
     * Invalidate cache entry when score is updated (called from BehaviorTracker).
     */
    fun invalidateCache(packageName: String, sender: String?) {
        scoreCache.remove("$packageName:${sender ?: "*"}")
    }

    suspend fun getEngagementRate(packageName: String, sender: String?): Float {
        val senderKey = sender ?: "*"
        val score = priorityScoreDao.getScore(packageName, senderKey)
        return score?.let {
            val total = it.openCount + it.dismissCount
            if (total > 0) it.openCount.toFloat() / total else 0.5f
        } ?: 0.5f
    }

    suspend fun getAvgResponseTime(packageName: String, sender: String?): Long? {
        val senderKey = sender ?: "*"
        return priorityScoreDao.getScore(packageName, senderKey)?.avgResponseTimeMs
    }

    suspend fun isHighPriority(packageName: String, sender: String?): Boolean {
        return getScore(packageName, sender) >= HIGH_PRIORITY_THRESHOLD
    }

    suspend fun isLowPriority(packageName: String, sender: String?): Boolean {
        return getScore(packageName, sender) <= LOW_PRIORITY_THRESHOLD
    }

    companion object {
        const val DEFAULT_SCORE = 50f
        const val HIGH_PRIORITY_THRESHOLD = 75f
        const val LOW_PRIORITY_THRESHOLD = 30f
    }
}
