package com.neuronotify.worker

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.neuronotify.service.ContextMonitorService
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager job to check if critical services are running.
 * If services are dead, this worker will restart them.
 * 
 * WorkManager survives app kills and Doze mode, making it ideal for health checks.
 */
@HiltWorker
class ServiceHealthWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    companion object {
        private const val TAG = "ServiceHealthWorker"
        private const val WORK_NAME = "service_health_check"
        private const val INTERVAL_MINUTES = 15L
        
        /**
         * Schedule periodic health checks. Call this from Application.onCreate()
         */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ServiceHealthWorker>(
                INTERVAL_MINUTES, TimeUnit.MINUTES
            ).build()
            
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
            
            Log.i(TAG, "Scheduled periodic health check every $INTERVAL_MINUTES minutes")
        }
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Running service health check")
        
        val isContextServiceRunning = isServiceRunning(ContextMonitorService::class.java)
        
        if (!isContextServiceRunning) {
            Log.w(TAG, "ContextMonitorService not running, restarting...")
            restartContextMonitorService()
        } else {
            Log.d(TAG, "All services running normally")
        }
        
        return Result.success()
    }

    private fun isServiceRunning(serviceClass: Class<*>): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        
        @Suppress("DEPRECATION")
        for (service in manager.getRunningServices(Integer.MAX_VALUE)) {
            if (serviceClass.name == service.service.className) {
                return true
            }
        }
        return false
    }

    private fun restartContextMonitorService() {
        try {
            val serviceIntent = Intent(context, ContextMonitorService::class.java)
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            
            Log.i(TAG, "ContextMonitorService restarted successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restart ContextMonitorService", e)
        }
    }
}
