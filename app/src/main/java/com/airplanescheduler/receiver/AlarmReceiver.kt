package com.airplanescheduler.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.airplanescheduler.service.AirplaneModeService
import com.airplanescheduler.util.AlarmScheduler

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val scheduleId = intent.getIntExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1)
        val action = intent.getStringExtra(AlarmScheduler.EXTRA_ACTION) ?: return

        val serviceIntent = Intent(context, AirplaneModeService::class.java).apply {
            putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(AlarmScheduler.EXTRA_ACTION, action)
        }
        context.startForegroundService(serviceIntent)
    }
}
