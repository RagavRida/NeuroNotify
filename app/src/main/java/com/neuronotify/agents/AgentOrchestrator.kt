package com.neuronotify.agents

import android.content.Context
import android.util.Log
import androidx.work.*
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OPTIMIZED: Central agent orchestrator with battery-aware scheduling.
 *
 * Optimizations applied:
 * 1. IDLE-AWARE SCHEDULING — Heavy agents (UserProfile, ScheduleOpt) only run
 *    when device is idle + charging (maintenance windows).
 * 2. STAGGERED INITIAL DELAYS — Agents don't all start at once after boot.
 *    Spread over 1-10 minutes to avoid CPU/battery spike.
 * 3. AGENT PRIORITY — Deduplication runs first (blocks duplicate work),
 *    UserProfile runs last (least time-sensitive).
 * 4. BATTERY-NOT-LOW constraint on all agents.
 * 5. BACKPRESSURE — Agents check notification volume; skip processing
 *    if queue is empty (handled in each agent's doWork()).
 */
@Singleton
class AgentOrchestrator @Inject constructor(
    private val context: Context
) {
    companion object {
        private const val TAG = "AgentOrchestrator"
    }

    fun scheduleAllAgents() {
        Log.i(TAG, "Scheduling all NeuroNotify agents (optimized)")

        // Priority 1: Deduplication — runs first, blocks duplicate work
        scheduleAgent(
            workerClass = DeduplicationAgent::class.java,
            uniqueName = "deduplication_agent",
            intervalMinutes = 15,
            initialDelayMinutes = 1,
            requiresNetwork = false,
            requiresIdle = false
        )

        // Priority 2: Content classification — enriches data for other agents
        scheduleAgent(
            workerClass = ContentClassificationAgent::class.java,
            uniqueName = "content_classification_agent",
            intervalMinutes = 30,
            initialDelayMinutes = 2,
            requiresNetwork = true,
            requiresIdle = false
        )

        // Priority 3: Smart replies — user-facing, moderate urgency
        scheduleAgent(
            workerClass = SmartReplyAgent::class.java,
            uniqueName = "smart_reply_agent",
            intervalMinutes = 30,
            initialDelayMinutes = 3,
            requiresNetwork = true,
            requiresIdle = false
        )

        // Priority 4: Cross-app intelligence
        scheduleAgent(
            workerClass = CrossAppIntelligenceAgent::class.java,
            uniqueName = "cross_app_intelligence_agent",
            intervalMinutes = 60,
            initialDelayMinutes = 5,
            requiresNetwork = false,
            requiresIdle = false
        )

        // Priority 5: Digest — runs less often, can wait for idle
        scheduleAgent(
            workerClass = DigestAgent::class.java,
            uniqueName = "digest_agent",
            intervalMinutes = 240,
            initialDelayMinutes = 7,
            requiresNetwork = true,
            requiresIdle = false
        )

        // Priority 6: Schedule optimization — heavy analytics, idle + charging only
        scheduleAgent(
            workerClass = ScheduleOptimizationAgent::class.java,
            uniqueName = "schedule_optimization_agent",
            intervalMinutes = 120,
            initialDelayMinutes = 8,
            requiresNetwork = false,
            requiresIdle = true  // Only when device is idle
        )

        // Priority 7: User profile — heaviest, runs least often, idle + charging
        scheduleAgent(
            workerClass = UserProfileAgent::class.java,
            uniqueName = "user_profile_agent",
            intervalMinutes = 360,
            initialDelayMinutes = 10,
            requiresNetwork = false,
            requiresIdle = true  // Only when device is idle
        )

        Log.i(TAG, "All agents scheduled with staggered delays and battery constraints")
    }

    fun runAgentNow(agentClass: Class<out ListenableWorker>, tag: String) {
        val request = OneTimeWorkRequest.Builder(agentClass)
            .addTag(tag)
            .build()

        WorkManager.getInstance(context).enqueue(request)
        Log.d(TAG, "Triggered on-demand: $tag")
    }

    fun cancelAllAgents() {
        WorkManager.getInstance(context).cancelAllWork()
        Log.i(TAG, "All agents cancelled")
    }

    private fun scheduleAgent(
        workerClass: Class<out ListenableWorker>,
        uniqueName: String,
        intervalMinutes: Long,
        initialDelayMinutes: Long,
        requiresNetwork: Boolean,
        requiresIdle: Boolean
    ) {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .apply {
                if (requiresNetwork) setRequiredNetworkType(NetworkType.CONNECTED)
                if (requiresIdle) {
                    setRequiresDeviceIdle(true)
                    setRequiresCharging(true)  // Heavy agents: idle + charging
                }
            }
            .build()

        val request = PeriodicWorkRequest.Builder(
            workerClass,
            intervalMinutes, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES) // Staggered start
            .addTag(uniqueName)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                PeriodicWorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()

        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(
                uniqueName,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )

        val idleFlag = if (requiresIdle) ", idle+charging" else ""
        Log.d(TAG, "Scheduled: $uniqueName (every ${intervalMinutes}min, delay=${initialDelayMinutes}min$idleFlag)")
    }
}
