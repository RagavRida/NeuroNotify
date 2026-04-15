package com.neuronotify.service

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.neuronotify.NeuroNotifyApp
import com.neuronotify.R
import com.neuronotify.context.ContextEngine
import com.neuronotify.ui.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import javax.inject.Inject

/**
 * Foreground service that continuously monitors context for optimal notification timing.
 * Designed for maximum reliability with wake locks and auto-restart capabilities.
 */
@AndroidEntryPoint
class ContextMonitorService : Service() {

    @Inject
    lateinit var contextEngine: ContextEngine

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var wakeLock: PowerManager.WakeLock? = null

    companion object {
        private const val TAG = "ContextMonitorService"
        private const val NOTIFICATION_ID = 1001
        private const val CONTEXT_REFRESH_INTERVAL_MS = 60_000L // 1 minute
        private const val RESTART_DELAY_MS = 1000L
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "Service created")
        startForeground(NOTIFICATION_ID, createServiceNotification())
        acquireWakeLock()
        startContextMonitoring()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "Service started with flags: $flags, startId: $startId")
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireWakeLock() {
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "NeuroNotify::ContextMonitorWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(10 * 60 * 1000L) // 10 minutes max, will be renewed
            }
            Log.d(TAG, "Wake lock acquired")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to acquire wake lock", e)
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) {
                    it.release()
                    Log.d(TAG, "Wake lock released")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release wake lock", e)
        }
    }

    private fun createServiceNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NeuroNotifyApp.CHANNEL_SERVICE)
            .setContentTitle("NeuroNotify Active")
            .setContentText("Intelligently managing your notifications")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun startContextMonitoring() {
        serviceScope.launch {
            while (isActive) {
                try {
                    // Refresh wake lock before critical work
                    wakeLock?.acquire(10 * 60 * 1000L)
                    
                    // Refresh context periodically
                    contextEngine.refreshContext()
                    Log.d(TAG, "Context refreshed successfully")
                    
                } catch (e: Exception) {
                    Log.e(TAG, "Error during context refresh", e)
                }
                delay(CONTEXT_REFRESH_INTERVAL_MS)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Log.w(TAG, "Task removed, scheduling restart")
        scheduleRestart()
    }

    private fun scheduleRestart() {
        try {
            val restartIntent = Intent(this, ServiceRestartReceiver::class.java).apply {
                action = ServiceRestartReceiver.ACTION_RESTART_SERVICE
            }
            val pendingIntent = PendingIntent.getBroadcast(
                this,
                1,
                restartIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
            )
            
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + RESTART_DELAY_MS,
                pendingIntent
            )
            
            Log.i(TAG, "Restart scheduled via AlarmManager")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule restart", e)
        }
    }

    override fun onDestroy() {
        Log.w(TAG, "Service destroyed")
        releaseWakeLock()
        serviceScope.cancel()
        
        // Schedule restart even on destroy
        scheduleRestart()
        
        super.onDestroy()
    }
}
