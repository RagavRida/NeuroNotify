package com.neuronotify.notification

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.neuronotify.data.local.NotificationDao
import com.neuronotify.data.model.NotificationStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Worker that delivers delayed notifications at the scheduled time.
 */
@HiltWorker
class DelayedNotificationWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val notificationDao: NotificationDao,
    private val notificationRenderer: NotificationRenderer
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val notificationId = inputData.getString("notification_id") ?: return Result.failure()

        // Get the notification from database
        val notification = notificationDao.getById(notificationId)
        
        if (notification == null || notification.status != NotificationStatus.DELAYED) {
            return Result.success() // Nothing to do
        }

        // Render the notification
        notificationRenderer.renderNotification(notification)
        
        // Update status
        notificationDao.updateStatus(notificationId, NotificationStatus.DELIVERED)

        return Result.success()
    }
}
