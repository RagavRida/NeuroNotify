package com.neuronotify.context.providers

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityRecognitionClient
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.DetectedActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides motion/activity context (still, walking, driving, etc.).
 */
@Singleton
class MotionProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val activityRecognitionClient: ActivityRecognitionClient
) {
    // Cached latest activity result
    @Volatile
    private var lastActivity: DetectedActivity? = null
    @Volatile
    private var lastActivityTime: Long = 0

    companion object {
        private const val ACTIVITY_CACHE_DURATION_MS = 60_000L // 1 minute
    }

    /**
     * Get current motion context.
     */
    fun getMotionContext(): MotionContext {
        val activity = lastActivity
        
        if (activity == null || 
            System.currentTimeMillis() - lastActivityTime > ACTIVITY_CACHE_DURATION_MS) {
            return MotionContext(
                activity = ActivityType.UNKNOWN,
                confidence = 0f
            )
        }
        
        val activityType = when (activity.type) {
            DetectedActivity.STILL -> ActivityType.STILL
            DetectedActivity.WALKING -> ActivityType.WALKING
            DetectedActivity.RUNNING -> ActivityType.RUNNING
            DetectedActivity.ON_BICYCLE -> ActivityType.CYCLING
            DetectedActivity.IN_VEHICLE -> ActivityType.DRIVING
            DetectedActivity.ON_FOOT -> ActivityType.WALKING
            DetectedActivity.TILTING -> ActivityType.STILL
            else -> ActivityType.UNKNOWN
        }
        
        return MotionContext(
            activity = activityType,
            confidence = activity.confidence / 100f
        )
    }

    /**
     * Update activity from ActivityRecognition result.
     * Called by a BroadcastReceiver when activity changes.
     */
    fun updateActivity(result: ActivityRecognitionResult) {
        val mostProbable = result.mostProbableActivity
        lastActivity = mostProbable
        lastActivityTime = System.currentTimeMillis()
    }

    /**
     * Check if activity recognition permission is granted.
     */
    fun hasActivityRecognitionPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Request activity updates (should be called once during app setup).
     */
    fun requestActivityUpdates(pendingIntent: PendingIntent) {
        if (!hasActivityRecognitionPermission()) return
        
        try {
            activityRecognitionClient.requestActivityUpdates(
                30_000L, // 30 seconds
                pendingIntent
            )
        } catch (e: SecurityException) {
            // Permission not granted
        }
    }

    /**
     * Remove activity updates.
     */
    fun removeActivityUpdates(pendingIntent: PendingIntent) {
        activityRecognitionClient.removeActivityUpdates(pendingIntent)
    }
}

data class MotionContext(
    val activity: ActivityType,
    val confidence: Float
)

enum class ActivityType {
    STILL,
    WALKING,
    RUNNING,
    CYCLING,
    DRIVING,
    UNKNOWN
}
