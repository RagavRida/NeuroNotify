package com.neuronotify

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.neuronotify.agents.AgentOrchestrator
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class NeuroNotifyApp : Application() {

    @Inject lateinit var agentOrchestrator: AgentOrchestrator

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()

        // Schedule periodic health checks to restart services if killed
        com.neuronotify.worker.ServiceHealthWorker.schedule(this)

        // Schedule all intelligent agents
        agentOrchestrator.scheduleAllAgents()

        // OPTIMIZATION: Schedule overnight database cleanup (charging + idle)
        com.neuronotify.worker.DatabaseCleanupWorker.schedule(this)
    }

    private fun createNotificationChannels() {
        val notificationManager = getSystemService(NotificationManager::class.java)

        // Main notification channel for AI-enhanced notifications
        val mainChannel = NotificationChannel(
            CHANNEL_NOTIFICATIONS,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.notification_channel_description)
            enableLights(true)
            enableVibration(true)
        }

        // Critical notifications channel (bypasses DND)
        val criticalChannel = NotificationChannel(
            CHANNEL_CRITICAL,
            "Critical Notifications",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Urgent notifications that bypass Do Not Disturb"
            enableLights(true)
            enableVibration(true)
            setBypassDnd(true)
        }

        // Service channel for foreground service
        val serviceChannel = NotificationChannel(
            CHANNEL_SERVICE,
            getString(R.string.service_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.service_channel_description)
            setShowBadge(false)
        }

        // Digest channel for grouped notifications
        val digestChannel = NotificationChannel(
            CHANNEL_DIGEST,
            "Notification Digest",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Batched notification summaries"
        }

        notificationManager.createNotificationChannels(
            listOf(mainChannel, criticalChannel, serviceChannel, digestChannel)
        )
    }

    companion object {
        const val CHANNEL_NOTIFICATIONS = "neuronotify_main"
        const val CHANNEL_CRITICAL = "neuronotify_critical"
        const val CHANNEL_SERVICE = "neuronotify_service"
        const val CHANNEL_DIGEST = "neuronotify_digest"
    }
}
