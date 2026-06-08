package com.airplanescheduler.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.airplanescheduler.data.ScheduleRepository
import com.airplanescheduler.util.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val repo = ScheduleRepository(context)
        CoroutineScope(Dispatchers.IO).launch {
            repo.getEnabledSchedules().forEach { schedule ->
                AlarmScheduler.scheduleAlarms(context, schedule)
            }
        }
    }
}
