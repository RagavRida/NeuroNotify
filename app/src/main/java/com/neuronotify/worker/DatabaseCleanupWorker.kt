package com.neuronotify.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.neuronotify.data.local.AgentResultDao
import com.neuronotify.data.local.BehaviorDao
import com.neuronotify.data.local.NotificationDao
import com.neuronotify.data.local.UserPreferencesDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * OPTIMIZATION: Scheduled database vacuuming.
 *
 * Runs once daily during overnight idle window (device charging + idle).
 * Cleans up:
 * - Notifications older than retention period (default 24 hours)
 * - Behavior records older than 7 days
 * - Expired agent results
 *
 * Without cleanup, the DB grows unboundedly:
 * - 50 notifications/hour × 24 hours = 1,200 rows/day
 * - After 30 days = 36,000 rows → slow queries, wasted storage
 *
 * With cleanup: DB stays under 2,000 rows → fast queries always.
 */
@HiltWorker
class DatabaseCleanupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val notificationDao: NotificationDao,
    private val behaviorDao: BehaviorDao,
    private val agentResultDao: AgentResultDao,
    private val userPreferencesDao: UserPreferencesDao
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "DBCleanupWorker"
        private const val WORK_NAME = "database_cleanup"

        /**
         * Schedule daily cleanup during overnight idle.
         */
        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .build()

            val request = PeriodicWorkRequest.Builder(
                DatabaseCleanupWorker::class.java,
                24, TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .setInitialDelay(6, TimeUnit.HOURS) // First run after 6 hours
                .build()

            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )

            Log.d(TAG, "Database cleanup scheduled (daily, charging+idle)")
        }
    }

    override suspend fun doWork(): Result {
        Log.i(TAG, "Database cleanup starting")

        try {
            val now = System.currentTimeMillis()

            // Get retention period from user preferences (default 24 hours)
            val prefs = userPreferencesDao.get()
            val retentionHours = prefs?.dataRetentionHours ?: 24
            val notificationCutoff = now - (retentionHours * 60 * 60 * 1000L)

            // Clean old notifications
            notificationDao.deleteOlderThan(notificationCutoff)
            Log.d(TAG, "Cleaned notifications older than $retentionHours hours")

            // Clean behavior records (keep 7 days for learning)
            val behaviorCutoff = now - (7 * 24 * 60 * 60 * 1000L)
            behaviorDao.deleteOlderThan(behaviorCutoff)
            Log.d(TAG, "Cleaned behavior records older than 7 days")

            // Clean expired agent results
            agentResultDao.deleteExpired(now)
            Log.d(TAG, "Cleaned expired agent results")

            Log.i(TAG, "Database cleanup complete")
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Database cleanup failed", e)
            return Result.retry()
        }
    }
}
