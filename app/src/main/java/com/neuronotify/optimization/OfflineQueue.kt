package com.neuronotify.optimization

import android.util.Log
import com.neuronotify.data.model.NotificationEntity
import java.util.concurrent.ConcurrentLinkedQueue
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Queues notifications for processing when LLM inference is unavailable
 * (offline, API key missing, rate limited).
 *
 * When connectivity returns, the queue is drained and notifications
 * are reprocessed through the AI engine.
 *
 * Max queue size: 100 notifications (prevents unbounded memory growth).
 */
@Singleton
class OfflineQueue @Inject constructor() {

    private val queue = ConcurrentLinkedQueue<QueuedNotification>()

    companion object {
        private const val TAG = "OfflineQueue"
        private const val MAX_QUEUE_SIZE = 100
        private const val MAX_AGE_MS = 60 * 60 * 1000L // 1 hour max age
    }

    data class QueuedNotification(
        val notification: NotificationEntity,
        val queuedAt: Long = System.currentTimeMillis()
    )

    /**
     * Add a notification to the offline queue.
     */
    fun enqueue(notification: NotificationEntity) {
        if (queue.size >= MAX_QUEUE_SIZE) {
            queue.poll() // Drop oldest
            Log.w(TAG, "Queue full, dropping oldest notification")
        }
        queue.add(QueuedNotification(notification))
        Log.d(TAG, "Queued for later processing: ${notification.appName} (queue size: ${queue.size})")
    }

    /**
     * Drain all queued notifications for reprocessing.
     * Removes expired items (older than 1 hour).
     */
    fun drain(): List<NotificationEntity> {
        val now = System.currentTimeMillis()
        val result = mutableListOf<NotificationEntity>()

        while (queue.isNotEmpty()) {
            val item = queue.poll() ?: break
            if (now - item.queuedAt < MAX_AGE_MS) {
                result.add(item.notification)
            }
        }

        if (result.isNotEmpty()) {
            Log.d(TAG, "Drained ${result.size} notifications from offline queue")
        }
        return result
    }

    fun size(): Int = queue.size
    fun isEmpty(): Boolean = queue.isEmpty()
}
