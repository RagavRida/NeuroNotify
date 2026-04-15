package com.neuronotify.optimization

import android.util.Log
import com.neuronotify.data.model.AIDecision
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caches recent notification decisions to avoid redundant LLM calls.
 *
 * Cache key = hash of (appId + title + body + userMode).
 * Hit rate is ~15-20% for promotional notification blasts where the same
 * content is sent to multiple users or repeated.
 *
 * TTL: 5 minutes (context can change, so decisions become stale).
 */
@Singleton
class DecisionCache @Inject constructor() {

    private val cache = LRUCache<String, CachedDecision>(
        maxSize = 200,
        ttlMs = 5 * 60 * 1000L // 5 minutes
    )

    private var hits = 0L
    private var misses = 0L

    companion object {
        private const val TAG = "DecisionCache"
    }

    /**
     * Look up a cached decision for this notification + context combination.
     * Returns null on cache miss.
     */
    fun get(packageName: String, title: String, body: String, userMode: String?): AIDecision? {
        val key = computeKey(packageName, title, body, userMode)
        val cached = cache.get(key)
        if (cached != null) {
            hits++
            Log.d(TAG, "Cache HIT (rate=${hitRate()}%): $packageName")
            return cached.decision
        }
        misses++
        return null
    }

    /**
     * Store a decision in the cache.
     */
    fun put(packageName: String, title: String, body: String, userMode: String?, decision: AIDecision) {
        val key = computeKey(packageName, title, body, userMode)
        cache.put(key, CachedDecision(decision, System.currentTimeMillis()))
    }

    fun hitRate(): Int {
        val total = hits + misses
        return if (total > 0) ((hits.toFloat() / total) * 100).toInt() else 0
    }

    fun stats(): String = "hits=$hits, misses=$misses, rate=${hitRate()}%, size=${cache.size()}"

    private fun computeKey(packageName: String, title: String, body: String, userMode: String?): String {
        val input = "$packageName|$title|$body|${userMode ?: "normal"}"
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
    }

    private data class CachedDecision(val decision: AIDecision, val cachedAt: Long)
}
