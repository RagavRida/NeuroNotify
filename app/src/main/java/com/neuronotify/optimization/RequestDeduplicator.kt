package com.neuronotify.optimization

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Deduplicates in-flight notification processing requests.
 *
 * Problem: Same notification can be posted multiple times by Android system,
 * or rapid updates to the same notification trigger redundant AI calls.
 *
 * Solution: Track in-flight requests by notification key. If a request
 * for the same notification is already being processed, skip it.
 * Uses a short window (5 seconds) to allow legitimate re-processing.
 */
@Singleton
class RequestDeduplicator @Inject constructor() {

    // Maps notification key -> timestamp of when processing started
    private val inFlight = ConcurrentHashMap<String, Long>()

    companion object {
        private const val TAG = "RequestDedup"
        private const val DEDUP_WINDOW_MS = 5_000L // 5 seconds
    }

    /**
     * Try to acquire a processing lock for this notification.
     * Returns true if this is a new request, false if it's a duplicate.
     */
    fun tryAcquire(notificationKey: String): Boolean {
        val now = System.currentTimeMillis()

        val existing = inFlight[notificationKey]
        if (existing != null && now - existing < DEDUP_WINDOW_MS) {
            Log.d(TAG, "Duplicate request skipped: $notificationKey")
            return false
        }

        inFlight[notificationKey] = now
        cleanup()
        return true
    }

    /**
     * Release the processing lock for a notification.
     */
    fun release(notificationKey: String) {
        inFlight.remove(notificationKey)
    }

    /**
     * Clean up expired entries to prevent memory leaks.
     */
    private fun cleanup() {
        if (inFlight.size > 50) {
            val now = System.currentTimeMillis()
            inFlight.entries.removeIf { now - it.value > DEDUP_WINDOW_MS * 2 }
        }
    }
}
