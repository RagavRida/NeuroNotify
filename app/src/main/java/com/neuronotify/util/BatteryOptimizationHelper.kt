package com.neuronotify.util

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log

/**
 * Helper class to manage battery optimization exemption.
 * Guides users to exempt the app from Doze mode for reliable background execution.
 */
object BatteryOptimizationHelper {

    private const val TAG = "BatteryOptHelper"

    /**
     * Check if the app is exempted from battery optimizations (Doze mode).
     */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Request battery optimization exemption.
     * This opens the system settings page for the user to manually exempt the app.
     * 
     * Note: Direct exemption via ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
     * is restricted on Play Store apps, so we guide users to settings instead.
     */
    @SuppressLint("BatteryLife")
    fun requestBatteryOptimizationExemption(context: Context) {
        try {
            if (isIgnoringBatteryOptimizations(context)) {
                Log.d(TAG, "Already exempted from battery optimizations")
                return
            }

            val intent = Intent().apply {
                action = Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            
            context.startActivity(intent)
            Log.i(TAG, "Opened battery optimization exemption dialog")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to request battery optimization exemption", e)
            // Fallback to app-specific battery settings
            openAppBatterySettings(context)
        }
    }

    /**
     * Open the app's battery settings page.
     * Fallback when direct exemption request fails.
     */
    fun openAppBatterySettings(context: Context) {
        try {
            val intent = Intent().apply {
                action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open app settings", e)
        }
    }

    /**
     * Get a user-friendly message about battery optimization status.
     */
    fun getStatusMessage(context: Context): String {
        return if (isIgnoringBatteryOptimizations(context)) {
            "✓ Battery optimization disabled - App can run reliably in background"
        } else {
            "⚠ Battery optimization enabled - App may be killed in background. Tap to fix."
        }
    }
}
