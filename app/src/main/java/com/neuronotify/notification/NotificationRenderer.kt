package com.neuronotify.notification

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.neuronotify.NeuroNotifyApp
import com.neuronotify.R
import com.neuronotify.data.model.NotificationEntity
import com.neuronotify.data.model.Priority
import com.neuronotify.ui.MainActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Renders AI-processed notifications to the system.
 */
@Singleton
class NotificationRenderer @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val notificationManager: NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        private const val NOTIFICATION_GROUP = "com.neuronotify.GROUP"
        private const val SUMMARY_ID = 0
    }

    /**
     * Render a notification based on AI decision.
     */
    fun renderNotification(entity: NotificationEntity) {
        val decision = entity.aiDecision ?: return

        val channelId = when (decision.priority) {
            Priority.CRITICAL -> NeuroNotifyApp.CHANNEL_CRITICAL
            Priority.IMPORTANT -> NeuroNotifyApp.CHANNEL_NOTIFICATIONS
            Priority.LOW -> NeuroNotifyApp.CHANNEL_NOTIFICATIONS
        }

        // Create intent to open the original app
        val intent = context.packageManager.getLaunchIntentForPackage(entity.packageName)
            ?: Intent(context, MainActivity::class.java)
        
        val pendingIntent = PendingIntent.getActivity(
            context,
            entity.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Build the notification
        val title = decision.rewrittenTitle.ifEmpty { entity.title }
        val body = decision.rewrittenBody.ifEmpty { entity.body }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setWhen(entity.timestamp)
            .setShowWhen(true)
            .setCategory(mapCategory(entity.category))

        // Add priority-specific styling
        when (decision.priority) {
            Priority.CRITICAL -> {
                builder.priority = NotificationCompat.PRIORITY_HIGH
                builder.setDefaults(NotificationCompat.DEFAULT_ALL)
            }
            Priority.IMPORTANT -> {
                builder.priority = NotificationCompat.PRIORITY_DEFAULT
            }
            Priority.LOW -> {
                builder.priority = NotificationCompat.PRIORITY_LOW
                builder.setDefaults(0)
            }
        }

        // Add grouping if specified
        decision.groupKey?.let { groupKey ->
            builder.setGroup(groupKey)
        }

        // Add expanded style for longer content
        if (body.length > 50) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        // Add sub-text with app name
        builder.setSubText(entity.appName)

        notificationManager.notify(entity.id.hashCode(), builder.build())
    }

    /**
     * Schedule a delayed notification using WorkManager.
     */
    fun scheduleDelayedNotification(entity: NotificationEntity, deliveryTime: Long) {
        val delay = deliveryTime - System.currentTimeMillis()
        if (delay <= 0) {
            // Deliver immediately if delay has passed
            renderNotification(entity)
            return
        }

        val inputData = workDataOf(
            "notification_id" to entity.id,
            "package_name" to entity.packageName,
            "app_name" to entity.appName,
            "title" to (entity.aiDecision?.rewrittenTitle ?: entity.title),
            "body" to (entity.aiDecision?.rewrittenBody ?: entity.body),
            "timestamp" to entity.timestamp,
            "priority" to (entity.aiDecision?.priority?.name ?: "LOW")
        )

        val workRequest = OneTimeWorkRequestBuilder<DelayedNotificationWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag("delayed_notification_${entity.id}")
            .build()

        WorkManager.getInstance(context).enqueue(workRequest)
    }

    /**
     * Render a grouped digest notification.
     */
    fun renderDigestNotification(notifications: List<NotificationEntity>) {
        if (notifications.isEmpty()) return

        val count = notifications.size
        val summary = when {
            count == 1 -> notifications.first().let { it.aiDecision?.rewrittenTitle ?: it.title }
            else -> "$count notifications"
        }

        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle("$count new notifications")
        
        notifications.take(5).forEach { entity ->
            val title = entity.aiDecision?.rewrittenTitle ?: entity.title
            inboxStyle.addLine("${entity.appName}: $title")
        }
        
        if (count > 5) {
            inboxStyle.setSummaryText("+${count - 5} more")
        }

        val builder = NotificationCompat.Builder(context, NeuroNotifyApp.CHANNEL_DIGEST)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$count new notifications")
            .setContentText(summary)
            .setStyle(inboxStyle)
            .setGroup(NOTIFICATION_GROUP)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setContentIntent(createMainActivityIntent())

        notificationManager.notify(SUMMARY_ID, builder.build())
    }

    /**
     * Cancel a scheduled delayed notification.
     */
    fun cancelDelayedNotification(notificationId: String) {
        WorkManager.getInstance(context).cancelAllWorkByTag("delayed_notification_$notificationId")
    }

    private fun createMainActivityIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun mapCategory(category: String?): String {
        return when (category?.lowercase()) {
            "msg", "message" -> Notification.CATEGORY_MESSAGE
            "email" -> Notification.CATEGORY_EMAIL
            "call" -> Notification.CATEGORY_CALL
            "alarm" -> Notification.CATEGORY_ALARM
            "reminder" -> Notification.CATEGORY_REMINDER
            "social" -> Notification.CATEGORY_SOCIAL
            "promo" -> Notification.CATEGORY_PROMO
            else -> Notification.CATEGORY_STATUS
        }
    }
}
