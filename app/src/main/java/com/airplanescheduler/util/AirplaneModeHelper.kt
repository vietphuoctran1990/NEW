package com.airplanescheduler.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityManager
import com.airplanescheduler.service.AirplaneAccessibilityService

object AirplaneModeHelper {

    private const val TAG = "AirplaneModeHelper"

    fun isAirplaneModeOn(context: Context): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0

    /** Returns true if our AccessibilityService is enabled AND connected. */
    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        // First check via AccessibilityManager (connected check)
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = am.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        val ourComponent = ComponentName(context, AirplaneAccessibilityService::class.java)
        if (enabled.any { it.resolveInfo.serviceInfo.let { si ->
                ComponentName(si.packageName, si.name) == ourComponent } }) {
            return true
        }
        // Fallback: read the settings string (covers declared-but-not-yet-connected state)
        val settingsValue = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return settingsValue.split(":").any {
            ComponentName.unflattenFromString(it) == ourComponent
        }
    }

    /**
     * Dispatch a toggle command to the AccessibilityService via broadcast.
     * The service handles opening Quick Settings and clicking the tile.
     */
    fun dispatchViaAccessibility(context: Context, action: String) {
        val intent = Intent(AirplaneAccessibilityService.ACTION_TOGGLE).apply {
            setPackage(context.packageName)
            putExtra(AlarmScheduler.EXTRA_ACTION, action)
        }
        context.sendBroadcast(intent)
    }

    /**
     * Direct toggle — works on rooted devices or older Android.
     * On Android 7+ stock this will silently fail; used as last-resort fallback.
     */
    fun setAirplaneMode(context: Context, enable: Boolean): Boolean {
        return tryRootShell(enable) || tryWriteSettings(context, enable)
    }

    private fun tryRootShell(enable: Boolean): Boolean {
        return try {
            val value = if (enable) 1 else 0
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c",
                "settings put global airplane_mode_on $value && " +
                "am broadcast -a android.intent.action.AIRPLANE_MODE --ez state $enable"))
            process.waitFor() == 0
        } catch (e: Exception) {
            Log.d(TAG, "Root shell failed: ${e.message}")
            false
        }
    }

    private fun tryWriteSettings(context: Context, enable: Boolean): Boolean {
        return try {
            Settings.Global.putInt(
                context.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                if (enable) 1 else 0
            )
            context.sendBroadcast(Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED).apply {
                putExtra("state", enable)
            })
            true
        } catch (e: Exception) {
            Log.d(TAG, "Write settings failed: ${e.message}")
            false
        }
    }
}
