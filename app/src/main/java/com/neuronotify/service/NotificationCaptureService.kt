package com.neuronotify.service

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.neuronotify.ai.AIDecisionEngine
import com.neuronotify.context.ContextEngine
import com.neuronotify.data.local.NotificationDao
import com.neuronotify.data.model.NotificationEntity
import com.neuronotify.data.model.NotificationStatus
import com.neuronotify.data.model.UserAction
import com.neuronotify.notification.NotificationRenderer
import com.neuronotify.optimization.OfflineQueue
import com.neuronotify.optimization.RequestDeduplicator
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import javax.inject.Inject

/**
 * OPTIMIZED: System-level notification capture service.
 *
 * Optimizations applied:
 * 1. REQUEST DEDUPLICATION — Same notification posted twice in 5s → skip second.
 *    Android sometimes double-posts notifications (updates, group changes).
 * 2. OFFLINE QUEUE — When LLM is unavailable, queue notifications for later
 *    reprocessing instead of always falling back to rule-based decisions.
 * 3. STRUCTURED CONCURRENCY — SupervisorJob prevents one failed notification
 *    from cancelling processing of others.
 */
@AndroidEntryPoint
class NotificationCaptureService : NotificationListenerService() {

    @Inject lateinit var notificationDao: NotificationDao
    @Inject lateinit var contextEngine: ContextEngine
    @Inject lateinit var aiDecisionEngine: AIDecisionEngine
    @Inject lateinit var notificationRenderer: NotificationRenderer
    @Inject lateinit var requestDeduplicator: RequestDeduplicator
    @Inject lateinit var offlineQueue: OfflineQueue

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    companion object {
        private const val TAG = "NotificationCapture"
        private val IGNORED_PACKAGES = setOf(
            "com.neuronotify",
            "android",
            "com.android.systemui"
        )
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(TAG, "NotificationListenerService connected")

        // Drain offline queue on reconnection
        serviceScope.launch {
            val queued = offlineQueue.drain()
            if (queued.isNotEmpty()) {
                Log.i(TAG, "Reprocessing ${queued.size} queued notifications")
                for (notification in queued) {
                    try {
                        val context = contextEngine.getCurrentContext()
                        val decision = aiDecisionEngine.processNotification(notification, context)
                        val updated = notification.copy(
                            aiDecision = decision,
                            status = when (decision.action) {
                                com.neuronotify.data.model.AIAction.NOTIFY_NOW -> NotificationStatus.DELIVERED
                                com.neuronotify.data.model.AIAction.DELAY -> NotificationStatus.DELAYED
                                com.neuronotify.data.model.AIAction.SILENT -> NotificationStatus.SILENCED
                                com.neuronotify.data.model.AIAction.DISCARD -> NotificationStatus.DISCARDED
                            }
                        )
                        notificationDao.update(updated)
                        if (decision.action == com.neuronotify.data.model.AIAction.NOTIFY_NOW) {
                            notificationRenderer.renderNotification(updated)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to reprocess queued notification", e)
                    }
                }
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.i(TAG, "NotificationListenerService disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName in IGNORED_PACKAGES) return
        if (sbn.isOngoing) return

        val notificationKey = generateNotificationId(sbn)

        // OPTIMIZATION: Deduplicate rapid re-posts of the same notification
        if (!requestDeduplicator.tryAcquire(notificationKey)) return

        serviceScope.launch {
            try {
                val entity = extractNotificationEntity(sbn)
                notificationDao.insert(entity)
                Log.d(TAG, "Captured: ${entity.appName}: ${entity.title}")

                val context = contextEngine.getCurrentContext()
                val decision = aiDecisionEngine.processNotification(entity, context)

                val updatedEntity = entity.copy(
                    aiDecision = decision,
                    status = when (decision.action) {
                        com.neuronotify.data.model.AIAction.NOTIFY_NOW -> NotificationStatus.PROCESSING
                        com.neuronotify.data.model.AIAction.DELAY -> NotificationStatus.DELAYED
                        com.neuronotify.data.model.AIAction.SILENT -> NotificationStatus.SILENCED
                        com.neuronotify.data.model.AIAction.DISCARD -> NotificationStatus.DISCARDED
                    },
                    contextSnapshot = contextEngine.getContextAsJson()
                )
                notificationDao.update(updatedEntity)
                cancelNotification(sbn.key)

                when (decision.action) {
                    com.neuronotify.data.model.AIAction.NOTIFY_NOW -> {
                        notificationRenderer.renderNotification(updatedEntity)
                        notificationDao.updateStatus(entity.id, NotificationStatus.DELIVERED)
                    }
                    com.neuronotify.data.model.AIAction.DELAY -> {
                        notificationRenderer.scheduleDelayedNotification(updatedEntity, decision.delayUntil!!)
                    }
                    com.neuronotify.data.model.AIAction.SILENT -> {
                        Log.d(TAG, "Silenced: ${entity.title}")
                    }
                    com.neuronotify.data.model.AIAction.DISCARD -> {
                        Log.d(TAG, "Discarded: ${entity.title}")
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error processing notification", e)
                // OPTIMIZATION: Queue for later if processing fails
                try {
                    val entity = extractNotificationEntity(sbn)
                    offlineQueue.enqueue(entity)
                } catch (ex: Exception) {
                    Log.e(TAG, "Failed to queue notification", ex)
                }
            } finally {
                requestDeduplicator.release(notificationKey)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap?, reason: Int) {
        if (sbn.packageName in IGNORED_PACKAGES) return

        serviceScope.launch {
            try {
                val notificationId = generateNotificationId(sbn)
                val userAction = when (reason) {
                    REASON_CLICK -> UserAction.OPENED
                    REASON_CANCEL -> UserAction.DISMISSED
                    REASON_CANCEL_ALL -> UserAction.DISMISSED
                    else -> null
                }
                userAction?.let {
                    notificationDao.updateUserAction(
                        id = notificationId,
                        action = it,
                        timestamp = System.currentTimeMillis()
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling notification removal", e)
            }
        }
    }

    private fun extractNotificationEntity(sbn: StatusBarNotification): NotificationEntity {
        val notification = sbn.notification
        val extras = notification.extras
        val appName = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(sbn.packageName, 0)
            ).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            sbn.packageName
        }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val sender = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME)?.toString()

        return NotificationEntity(
            id = generateNotificationId(sbn),
            packageName = sbn.packageName,
            appName = appName,
            title = title,
            body = body,
            sender = sender,
            category = notification.category,
            timestamp = sbn.postTime,
            status = NotificationStatus.PENDING
        )
    }

    private fun generateNotificationId(sbn: StatusBarNotification): String {
        return "${sbn.packageName}:${sbn.id}:${sbn.postTime}"
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
