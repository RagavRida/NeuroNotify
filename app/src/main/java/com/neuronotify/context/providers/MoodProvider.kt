package com.neuronotify.context.providers

import com.neuronotify.data.local.BehaviorDao
import com.neuronotify.data.local.NotificationDao
import com.neuronotify.data.model.NotificationStatus
import com.neuronotify.data.model.UserAction
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OPTIMIZED: Infers user mood with EMA smoothing.
 *
 * New optimization:
 * MOOD SMOOTHING — Uses exponential moving average over a 15-minute window
 * to prevent tone whiplash. Without smoothing, a single burst of dismissals
 * could flip mood from RELAXED → IRRITATED → back to RELAXED in minutes,
 * causing jarring tone changes. EMA (alpha=0.3) ensures smooth transitions.
 */
@Singleton
class MoodProvider @Inject constructor(
    private val behaviorDao: BehaviorDao,
    private val notificationDao: NotificationDao
) {

    // EMA-smoothed mood scores — persist across calls
    private var smoothedDismissRate: Float = 0f
    private var smoothedOpenRate: Float = 0.5f
    private var smoothedIgnoreRate: Float = 0f
    private var lastSmoothedMood: InferredMood = InferredMood.NEUTRAL
    private var smoothingInitialized = false

    companion object {
        private const val ANALYSIS_WINDOW_MS = 2 * 60 * 60 * 1000L
        private const val SHORT_WINDOW_MS = 30 * 60 * 1000L
        private const val EMA_ALPHA = 0.3f // Smoothing factor: 0.3 = moderate responsiveness
    }

    suspend fun getMoodContext(): MoodContext {
        val now = System.currentTimeMillis()
        val windowStart = now - ANALYSIS_WINDOW_MS
        val shortWindowStart = now - SHORT_WINDOW_MS

        val recentNotifications = try {
            notificationDao.getSince(windowStart).first()
        } catch (e: Exception) {
            emptyList()
        }

        val totalReceived = recentNotifications.size
        val dismissedCount = recentNotifications.count { it.userAction == UserAction.DISMISSED }
        val openedCount = recentNotifications.count { it.userAction == UserAction.OPENED }
        val ignoredCount = recentNotifications.count { it.userAction == UserAction.IGNORED }

        val interactedCount = dismissedCount + openedCount + ignoredCount
        val rawDismissRate = if (interactedCount > 0) dismissedCount.toFloat() / interactedCount else 0f
        val rawOpenRate = if (interactedCount > 0) openedCount.toFloat() / interactedCount else 0.5f
        val rawIgnoreRate = if (interactedCount > 0) ignoredCount.toFloat() / interactedCount else 0f

        // MOOD SMOOTHING: Apply EMA to prevent tone whiplash
        if (!smoothingInitialized) {
            smoothedDismissRate = rawDismissRate
            smoothedOpenRate = rawOpenRate
            smoothedIgnoreRate = rawIgnoreRate
            smoothingInitialized = true
        } else {
            smoothedDismissRate = EMA_ALPHA * rawDismissRate + (1 - EMA_ALPHA) * smoothedDismissRate
            smoothedOpenRate = EMA_ALPHA * rawOpenRate + (1 - EMA_ALPHA) * smoothedOpenRate
            smoothedIgnoreRate = EMA_ALPHA * rawIgnoreRate + (1 - EMA_ALPHA) * smoothedIgnoreRate
        }

        val responseTimes = recentNotifications
            .filter { it.userAction != null && it.userActionTimestamp != null }
            .map { it.userActionTimestamp!! - it.timestamp }
            .filter { it > 0 }

        val avgResponseTime = if (responseTimes.isNotEmpty()) responseTimes.average().toLong() else null

        val notificationLoad = when {
            totalReceived > 50 -> NotificationLoad.OVERWHELMING
            totalReceived > 25 -> NotificationLoad.HIGH
            totalReceived > 10 -> NotificationLoad.NORMAL
            else -> NotificationLoad.LOW
        }

        val recentBurstCount = recentNotifications.count { it.timestamp > shortWindowStart }
        val isBurst = recentBurstCount > 10

        // Use SMOOTHED rates for mood inference (prevents whiplash)
        val inferredMood = inferMood(
            dismissRate = smoothedDismissRate,
            openRate = smoothedOpenRate,
            ignoreRate = smoothedIgnoreRate,
            avgResponseTime = avgResponseTime,
            notificationLoad = notificationLoad,
            isBurst = isBurst
        )
        lastSmoothedMood = inferredMood

        val toneAdjustment = when (inferredMood) {
            InferredMood.STRESSED -> "minimal"
            InferredMood.IRRITATED -> "brief_and_gentle"
            InferredMood.OVERWHELMED -> "calm_and_minimal"
            InferredMood.PRODUCTIVE -> "efficient"
            InferredMood.RELAXED -> "playful"
            InferredMood.ENGAGED -> "warm_and_fun"
            InferredMood.BORED -> "entertaining"
            InferredMood.NEUTRAL -> "balanced"
        }

        return MoodContext(
            inferredMood = inferredMood,
            notificationLoad = notificationLoad,
            dismissRate = smoothedDismissRate,
            openRate = smoothedOpenRate,
            avgResponseTimeMs = avgResponseTime,
            isBurstDetected = isBurst,
            toneAdjustment = toneAdjustment,
            recentNotificationCount = totalReceived,
            engagementLevel = categorizeEngagement(smoothedOpenRate, avgResponseTime)
        )
    }

    private fun inferMood(
        dismissRate: Float, openRate: Float, ignoreRate: Float,
        avgResponseTime: Long?, notificationLoad: NotificationLoad, isBurst: Boolean
    ): InferredMood {
        return when {
            dismissRate > 0.6f && isBurst -> InferredMood.IRRITATED
            dismissRate > 0.5f -> InferredMood.STRESSED
            ignoreRate > 0.5f && notificationLoad >= NotificationLoad.HIGH -> InferredMood.OVERWHELMED
            avgResponseTime != null && avgResponseTime < 30_000 && openRate > 0.6f -> InferredMood.ENGAGED
            openRate > 0.5f && avgResponseTime != null && avgResponseTime < 120_000 -> InferredMood.PRODUCTIVE
            notificationLoad <= NotificationLoad.LOW && ignoreRate < 0.3f -> InferredMood.RELAXED
            ignoreRate > 0.4f && notificationLoad <= NotificationLoad.NORMAL -> InferredMood.BORED
            else -> InferredMood.NEUTRAL
        }
    }

    private fun categorizeEngagement(openRate: Float, avgResponseTime: Long?): String {
        return when {
            openRate > 0.7f && (avgResponseTime ?: Long.MAX_VALUE) < 30_000 -> "highly_engaged"
            openRate > 0.5f -> "moderately_engaged"
            openRate > 0.3f -> "passively_engaged"
            else -> "disengaged"
        }
    }
}

data class MoodContext(
    val inferredMood: InferredMood,
    val notificationLoad: NotificationLoad,
    val dismissRate: Float,
    val openRate: Float,
    val avgResponseTimeMs: Long?,
    val isBurstDetected: Boolean,
    val toneAdjustment: String,
    val recentNotificationCount: Int,
    val engagementLevel: String
)

enum class InferredMood {
    PRODUCTIVE, RELAXED, ENGAGED, STRESSED, IRRITATED, OVERWHELMED, BORED, NEUTRAL
}

enum class NotificationLoad {
    LOW, NORMAL, HIGH, OVERWHELMING
}
