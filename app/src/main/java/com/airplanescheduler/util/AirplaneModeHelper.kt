package com.airplanescheduler.util

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

object AirplaneModeHelper {

    private const val TAG = "AirplaneModeHelper"

    fun isAirplaneModeOn(context: Context): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0

    /**
     * Attempts to toggle airplane mode.
     * Works reliably only on rooted devices or system apps.
     * On stock Android 7+ this requires root shell.
     */
    fun setAirplaneMode(context: Context, enable: Boolean): Boolean {
        return tryRootShell(enable) || tryWriteSettings(context, enable)
    }

    private fun tryRootShell(enable: Boolean): Boolean {
        return try {
            val value = if (enable) 1 else 0
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c",
                "settings put global airplane_mode_on $value && " +
                "am broadcast -a android.intent.action.AIRPLANE_MODE --ez state ${enable}"))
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
            val intent = Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED).apply {
                putExtra("state", enable)
            }
            context.sendBroadcast(intent)
            true
        } catch (e: Exception) {
            Log.d(TAG, "Write settings failed: ${e.message}")
            false
        }
    }
}
