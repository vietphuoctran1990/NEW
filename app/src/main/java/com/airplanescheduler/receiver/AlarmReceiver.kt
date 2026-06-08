package com.airplanescheduler.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.airplanescheduler.service.AirplaneModeService
import com.airplanescheduler.util.AirplaneModeHelper
import com.airplanescheduler.util.AlarmScheduler

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val scheduleId = intent.getIntExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1)
        val action = intent.getStringExtra(AlarmScheduler.EXTRA_ACTION) ?: return

        if (AirplaneModeHelper.isAccessibilityServiceEnabled(context)) {
            // Accessibility service is running — it will open QS and tap the tile
            AirplaneModeHelper.dispatchViaAccessibility(context, action)
            // Still start AirplaneModeService briefly to reschedule repeating alarms
            if (scheduleId != -1) {
                val svcIntent = Intent(context, AirplaneModeService::class.java).apply {
                    putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, scheduleId)
                    putExtra(AirplaneModeService.EXTRA_RESCHEDULE_ONLY, true)
                }
                context.startForegroundService(svcIntent)
            }
        } else {
            // Fallback: root shell / Settings.Global (works on rooted / older Android)
            val serviceIntent = Intent(context, AirplaneModeService::class.java).apply {
                putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, scheduleId)
                putExtra(AlarmScheduler.EXTRA_ACTION, action)
            }
            context.startForegroundService(serviceIntent)
        }
    }
}
