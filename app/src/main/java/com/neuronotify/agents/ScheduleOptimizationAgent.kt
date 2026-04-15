package com.neuronotify.agents

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.neuronotify.data.local.AgentResultDao
import com.neuronotify.data.local.BehaviorDao
import com.neuronotify.data.local.PriorityScoreDao
import com.neuronotify.data.model.UserAction
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Schedule Optimization Agent — Learns the user's optimal notification delivery windows.
 *
 * Runs every 2 hours. Analyzes behavior records to determine:
 * - When the user is most responsive (by hour of day)
 * - When notifications get ignored (worst delivery times)
 * - Per-app optimal windows
 *
 * This data is used by the decision engine to shift DELAY notifications
 * to windows where the user is most likely to engage.
 *
 * Example insight:
 *   "Promotional notifications from Swiggy get 4x more opens if delivered
 *    between 11:30-12:30 PM (lunch decision time) vs 3 PM (post-lunch slump)"
 */
@HiltWorker
class ScheduleOptimizationAgent @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val behaviorDao: BehaviorDao,
    private val priorityScoreDao: PriorityScoreDao,
    private val agentResultDao: AgentResultDao
) : CoroutineWorker(context, params) {

    private val gson = Gson()

    companion object {
        private const val TAG = "ScheduleOptAgent"
        private const val ANALYSIS_WINDOW_DAYS = 7
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Schedule Optimization Agent running")

        try {
            val now = System.currentTimeMillis()
            val windowStart = now - (ANALYSIS_WINDOW_DAYS * 24 * 60 * 60 * 1000L)

            // Get all priority scores to know which apps to analyze
            val allScores = priorityScoreDao.getAllScoresSnapshot()

            // Get packages to analyze
            val packages = allScores.map { it.packageName }.distinct()

            for (packageName in packages) {
                val records = behaviorDao.getByPackage(packageName, limit = 500)
                if (records.size < 10) continue // Need enough data

                // Analyze engagement by hour of day
                val hourlyEngagement = analyzeHourlyEngagement(records)
                val optimalWindows = findOptimalWindows(hourlyEngagement)
                val worstTimes = findWorstTimes(hourlyEngagement)

                if (optimalWindows.isEmpty()) continue

                val schedule = DeliverySchedule(
                    packageName = packageName,
                    optimalWindows = optimalWindows,
                    worstTimes = worstTimes,
                    recommendation = buildRecommendation(optimalWindows, worstTimes)
                )

                val result = AgentResult(
                    agentName = "schedule_optimization",
                    resultType = "delivery_schedule",
                    targetNotificationId = null,
                    resultJson = gson.toJson(schedule),
                    confidence = if (records.size > 50) 0.9f else 0.6f,
                    expiresAt = now + 12 * 60 * 60 * 1000L // 12hr TTL
                )
                agentResultDao.insert(result)
            }

            agentResultDao.deleteExpired(now)
            Log.d(TAG, "Schedule optimization complete for ${packages.size} apps")
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Schedule Optimization Agent failed", e)
            return Result.retry()
        }
    }

    /**
     * Analyze engagement rate per hour of day.
     * Returns a map of hour (0-23) to engagement score (0-1).
     */
    private fun analyzeHourlyEngagement(
        records: List<com.neuronotify.data.model.BehaviorRecord>
    ): Map<Int, HourlyMetrics> {
        val hourlyBuckets = mutableMapOf<Int, MutableList<com.neuronotify.data.model.BehaviorRecord>>()

        for (record in records) {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = record.timestamp }
            val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
            hourlyBuckets.getOrPut(hour) { mutableListOf() }.add(record)
        }

        return hourlyBuckets.mapValues { (_, hourRecords) ->
            val opens = hourRecords.count { it.action == UserAction.OPENED || it.action == UserAction.ACTION_CLICKED }
            val dismisses = hourRecords.count { it.action == UserAction.DISMISSED }
            val ignores = hourRecords.count { it.action == UserAction.IGNORED }
            val total = hourRecords.size

            val openRate = if (total > 0) opens.toFloat() / total else 0f
            val avgResponseTime = hourRecords
                .mapNotNull { it.responseTimeMs }
                .filter { it > 0 }
                .let { times -> if (times.isNotEmpty()) times.average().toLong() else null }

            HourlyMetrics(
                hour = hourRecords.first().let {
                    java.util.Calendar.getInstance().apply { timeInMillis = it.timestamp }
                        .get(java.util.Calendar.HOUR_OF_DAY)
                },
                openRate = openRate,
                dismissRate = if (total > 0) dismisses.toFloat() / total else 0f,
                ignoreRate = if (total > 0) ignores.toFloat() / total else 0f,
                avgResponseTimeMs = avgResponseTime,
                sampleSize = total
            )
        }
    }

    /**
     * Find the best delivery windows based on engagement data.
     */
    private fun findOptimalWindows(hourlyMetrics: Map<Int, HourlyMetrics>): List<DeliveryWindow> {
        val windows = mutableListOf<DeliveryWindow>()

        // Sort hours by open rate
        val ranked = hourlyMetrics.entries
            .filter { it.value.sampleSize >= 3 } // Need minimum data
            .sortedByDescending { it.value.openRate }

        // Find contiguous high-engagement windows
        val goodHours = ranked
            .filter { it.value.openRate >= 0.4f }
            .map { it.key }
            .sorted()

        if (goodHours.isEmpty()) return windows

        // Group contiguous hours into windows
        var windowStart = goodHours[0]
        var windowEnd = goodHours[0]

        for (i in 1 until goodHours.size) {
            if (goodHours[i] == windowEnd + 1) {
                windowEnd = goodHours[i]
            } else {
                windows.add(createWindow(windowStart, windowEnd, hourlyMetrics))
                windowStart = goodHours[i]
                windowEnd = goodHours[i]
            }
        }
        windows.add(createWindow(windowStart, windowEnd, hourlyMetrics))

        return windows.sortedByDescending { it.engagementRate }
    }

    private fun createWindow(
        startHour: Int,
        endHour: Int,
        metrics: Map<Int, HourlyMetrics>
    ): DeliveryWindow {
        val avgEngagement = (startHour..endHour)
            .mapNotNull { metrics[it]?.openRate }
            .average()
            .toFloat()

        val label = when (startHour) {
            in 6..8 -> "morning_commute"
            in 9..11 -> "morning_work"
            in 12..13 -> "lunch_break"
            in 14..16 -> "afternoon"
            in 17..19 -> "evening_commute"
            in 20..22 -> "evening_wind_down"
            else -> "off_hours"
        }

        return DeliveryWindow(
            startHour = startHour,
            endHour = endHour + 1, // End is exclusive
            engagementRate = avgEngagement,
            label = label
        )
    }

    private fun findWorstTimes(hourlyMetrics: Map<Int, HourlyMetrics>): List<Int> {
        return hourlyMetrics.entries
            .filter { it.value.sampleSize >= 3 }
            .filter { it.value.ignoreRate > 0.5f || it.value.openRate < 0.2f }
            .map { it.key }
            .sorted()
    }

    private fun buildRecommendation(
        optimalWindows: List<DeliveryWindow>,
        worstTimes: List<Int>
    ): String {
        val best = optimalWindows.firstOrNull()
        val sb = StringBuilder()

        if (best != null) {
            sb.append("Best delivery: ${best.startHour}:00-${best.endHour}:00 (${best.label}, ${(best.engagementRate * 100).toInt()}% engagement)")
        }
        if (worstTimes.isNotEmpty()) {
            sb.append(". Avoid: ${worstTimes.joinToString(", ") { "${it}:00" }}")
        }

        return sb.toString()
    }
}

private data class HourlyMetrics(
    val hour: Int,
    val openRate: Float,
    val dismissRate: Float,
    val ignoreRate: Float,
    val avgResponseTimeMs: Long?,
    val sampleSize: Int
)
