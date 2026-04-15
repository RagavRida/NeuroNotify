package com.neuronotify.context.providers

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides device state context (screen, battery, audio mode, etc.).
 */
@Singleton
class DeviceStateProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val powerManager: PowerManager = 
        context.getSystemService(Context.POWER_SERVICE) as PowerManager
    
    private val audioManager: AudioManager = 
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /**
     * Get current device state.
     */
    fun getDeviceState(): DeviceContext {
        return DeviceContext(
            screenOn = powerManager.isInteractive,
            isPowerSaveMode = powerManager.isPowerSaveMode,
            batteryLevel = getBatteryLevel(),
            isCharging = isCharging(),
            ringerMode = getRingerMode(),
            isDndActive = isDndActive()
        )
    }

    private fun getBatteryLevel(): Int {
        val batteryIntent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        
        return if (level >= 0 && scale > 0) {
            (level * 100 / scale)
        } else {
            -1
        }
    }

    private fun isCharging(): Boolean {
        val batteryIntent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
               status == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun getRingerMode(): RingerMode {
        return when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> RingerMode.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> RingerMode.VIBRATE
            AudioManager.RINGER_MODE_NORMAL -> RingerMode.NORMAL
            else -> RingerMode.NORMAL
        }
    }

    private fun isDndActive(): Boolean {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
        return notificationManager?.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
    }
}

data class DeviceContext(
    val screenOn: Boolean,
    val isPowerSaveMode: Boolean,
    val batteryLevel: Int,
    val isCharging: Boolean,
    val ringerMode: RingerMode,
    val isDndActive: Boolean
)

enum class RingerMode {
    SILENT,
    VIBRATE,
    NORMAL
}
