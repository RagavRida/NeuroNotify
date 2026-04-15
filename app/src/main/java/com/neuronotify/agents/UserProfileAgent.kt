package com.neuronotify.agents

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.neuronotify.data.local.AgentResultDao
import com.neuronotify.data.local.BehaviorDao
import com.neuronotify.data.local.NotificationDao
import com.neuronotify.data.local.PriorityScoreDao
import com.neuronotify.data.model.UserAction
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * User Profile Agent — Builds a comprehensive behavioral profile of the user.
 *
 * Runs every 6 hours. Analyzes all historical behavior data to understand:
 * - When the user is active vs passive
 * - Which apps matter most
 * - What notification handling style they prefer
 * - How fatigued they are by notifications
 * - Weekday vs weekend patterns
 *
 * This profile is used by the ToneEngine and decision engine to personalize
 * everything — from tone to delivery timing.
 *
 * This is the LONG-TERM LEARNING agent. While MoodProvider gives real-time
 * mood (last 2 hours), this agent builds a stable, persistent understanding
 * of who the user IS as a notification consumer.
 */
@HiltWorker
class UserProfileAgent @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val behaviorDao: BehaviorDao,
    private val notificationDao: NotificationDao,
    private val priorityScoreDao: PriorityScoreDao,
    private val agentResultDao: AgentResultDao
) : CoroutineWorker(context, params) {

    private val gson = Gson()

    companion object {
        private const val TAG = "UserProfileAgent"
        private const val ANALYSIS_DAYS = 7
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "User Profile Agent running")

        try {
            val now = System.currentTimeMillis()
            val windowStart = now - (ANALYSIS_DAYS * 24 * 60 * 60 * 1000L)

            // Get all notifications in analysis window
            val notifications = notificationDao.getSince(windowStart).first()
            if (notifications.size < 20) {
                Log.d(TAG, "Not enough data to build profile (${notifications.size} notifications)")
                return Result.success()
            }

            // Analyze active hours
            val hourlyActivity = IntArray(24)
            val hourlyOpens = IntArray(24)
            val hourlyDismisses = IntArray(24)

            for (notification in notifications) {
                val cal = java.util.Calendar.getInstance().apply { timeInMillis = notification.timestamp }
                val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
                hourlyActivity[hour]++

                when (notification.userAction) {
                    UserAction.OPENED, UserAction.ACTION_CLICKED -> hourlyOpens[hour]++
                    UserAction.DISMISSED -> hourlyDismisses[hour]++
                    else -> {}
                }
            }

            val activeHours = (0..23).filter { hourlyActivity[it] > 0 }
                .sortedByDescending { hourlyOpens[it] }

            val peakEngagementHour = activeHours.firstOrNull() ?: 9
            val quietHours = (0..23).filter {
                hourlyActivity[it] == 0 || (hourlyActivity[it] > 0 &&
                        hourlyOpens[it].toFloat() / hourlyActivity[it] < 0.1f)
            }

            // Analyze top apps
            val allScores = priorityScoreDao.getAllScoresSnapshot()
            val topApps = allScores
                .filter { it.sender == "*" } // App-level scores only
                .sortedByDescending { it.score }
                .take(10)
                .map { score ->
                    val appNotifications = notifications.filter { it.packageName == score.packageName }
                    val avgDaily = appNotifications.size / ANALYSIS_DAYS

                    AppUsageProfile(
                        packageName = score.packageName,
                        appName = appNotifications.firstOrNull()?.appName ?: score.packageName,
                        avgDailyCount = avgDaily,
                        openRate = if (score.openCount + score.dismissCount > 0)
                            score.openCount.toFloat() / (score.openCount + score.dismissCount)
                        else 0.5f,
                        avgResponseTimeMs = score.avgResponseTimeMs ?: 0L,
                        peakHour = findPeakHour(appNotifications),
                        category = categorizeApp(score.packageName)
                    )
                }

            // Calculate notification fatigue
            val avgDaily = notifications.size / ANALYSIS_DAYS
            val totalDismissed = notifications.count { it.userAction == UserAction.DISMISSED }
            val totalIgnored = notifications.count { it.userAction == UserAction.IGNORED }
            val fatigueRate = if (notifications.isNotEmpty()) {
                (totalDismissed + totalIgnored).toFloat() / notifications.size
            } else 0f

            // Determine response style
            val responseTimes = notifications
                .filter { it.userAction == UserAction.OPENED && it.userActionTimestamp != null }
                .map { it.userActionTimestamp!! - it.timestamp }
                .filter { it > 0 }

            val avgResponseTime = if (responseTimes.isNotEmpty()) responseTimes.average() else Double.MAX_VALUE
            val responseStyle = when {
                avgResponseTime < 60_000 -> "quick_responder"
                avgResponseTime < 300_000 -> "moderate_responder"
                avgResponseTime < 1800_000 -> "batch_checker"
                else -> "selective_reader"
            }

            // Attention span (average time between notification checks)
            val openTimestamps = notifications
                .filter { it.userAction == UserAction.OPENED }
                .map { it.userActionTimestamp ?: it.timestamp }
                .sorted()

            val attentionSpan = if (openTimestamps.size >= 2) {
                val gaps = openTimestamps.zipWithNext().map { (a, b) -> b - a }
                (gaps.average() / 60_000).toFloat() // Convert to minutes
            } else 30f // Default 30 minutes

            // Weekday vs weekend pattern
            val weekdayNotifs = notifications.count { notification ->
                val cal = java.util.Calendar.getInstance().apply { timeInMillis = notification.timestamp }
                val dow = cal.get(java.util.Calendar.DAY_OF_WEEK)
                dow != java.util.Calendar.SATURDAY && dow != java.util.Calendar.SUNDAY
            }
            val weekendNotifs = notifications.size - weekdayNotifs
            val weekdayDaily = weekdayNotifs / 5f // 5 weekdays
            val weekendDaily = weekendNotifs / 2f // 2 weekend days

            val weekdayVsWeekend = when {
                weekdayDaily > weekendDaily * 1.5f -> "more_active_weekday"
                weekendDaily > weekdayDaily * 1.5f -> "more_active_weekend"
                else -> "same"
            }

            val profile = UserBehaviorProfile(
                activeHours = activeHours.take(12),
                peakEngagementHour = peakEngagementHour,
                quietHours = quietHours,
                topApps = topApps,
                averageDailyNotifications = avgDaily,
                attentionSpanMinutes = attentionSpan,
                preferredResponseStyle = responseStyle,
                notificationFatigue = fatigueRate.coerceIn(0f, 1f),
                weekdayVsWeekendPattern = weekdayVsWeekend,
                lastUpdated = now
            )

            // Delete old profile and store new one
            agentResultDao.deleteByAgent("user_profile")
            val result = AgentResult(
                agentName = "user_profile",
                resultType = "user_behavior_profile",
                targetNotificationId = null,
                resultJson = gson.toJson(profile),
                confidence = if (notifications.size > 100) 0.9f else 0.7f,
                expiresAt = now + 24 * 60 * 60 * 1000L // 24hr TTL
            )
            agentResultDao.insert(result)

            Log.d(TAG, "User profile built: ${notifications.size} notifications analyzed, " +
                    "peak=$peakEngagementHour, style=$responseStyle, fatigue=${(fatigueRate * 100).toInt()}%")

            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "User Profile Agent failed", e)
            return Result.retry()
        }
    }

    private fun findPeakHour(notifications: List<com.neuronotify.data.model.NotificationEntity>): Int {
        if (notifications.isEmpty()) return 9
        val hourCounts = IntArray(24)
        for (n in notifications) {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = n.timestamp }
            hourCounts[cal.get(java.util.Calendar.HOUR_OF_DAY)]++
        }
        return hourCounts.indices.maxByOrNull { hourCounts[it] } ?: 9
    }

    private fun categorizeApp(packageName: String): String {
        return when {
            packageName.contains("whatsapp") || packageName.contains("telegram") ||
                    packageName.contains("messenger") -> "messaging"
            packageName.contains("instagram") || packageName.contains("twitter") ||
                    packageName.contains("facebook") -> "social"
            packageName.contains("slack") || packageName.contains("teams") ||
                    packageName.contains("jira") || packageName.contains("outlook") -> "productivity"
            packageName.contains("uber") || packageName.contains("rapido") ||
                    packageName.contains("swiggy") || packageName.contains("zomato") -> "services"
            packageName.contains("amazon") || packageName.contains("flipkart") -> "shopping"
            packageName.contains("paytm") || packageName.contains("phonepe") ||
                    packageName.contains("gpay") -> "finance"
            else -> "other"
        }
    }
}
