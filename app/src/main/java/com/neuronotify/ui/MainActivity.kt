package com.neuronotify.ui

import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.app.NotificationManagerCompat
import com.neuronotify.service.ContextMonitorService
import com.neuronotify.service.NotificationCaptureService
import com.neuronotify.ui.theme.NeuroNotifyTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        setContent {
            NeuroNotifyTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NeuroNotifyApp(
                        hasNotificationAccess = hasNotificationListenerPermission(),
                        onRequestNotificationAccess = { openNotificationAccessSettings() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        
        // Start services if permissions are granted
        if (hasNotificationListenerPermission()) {
            startContextMonitorService()
        }
    }

    private fun hasNotificationListenerPermission(): Boolean {
        val componentName = ComponentName(this, NotificationCaptureService::class.java)
        val enabledListeners = Settings.Secure.getString(
            contentResolver,
            "enabled_notification_listeners"
        )
        return enabledListeners?.contains(componentName.flattenToString()) == true
    }

    private fun openNotificationAccessSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        startActivity(intent)
    }

    private fun startContextMonitorService() {
        val serviceIntent = Intent(this, ContextMonitorService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }
}
