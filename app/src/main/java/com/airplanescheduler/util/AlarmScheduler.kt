package com.airplanescheduler.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.airplanescheduler.data.Schedule
import com.airplanescheduler.receiver.AlarmReceiver
import java.util.Calendar

object AlarmScheduler {

    const val EXTRA_SCHEDULE_ID = "schedule_id"
    const val EXTRA_ACTION = "action"
    const val ACTION_AIRPLANE_ON = "airplane_on"
    const val ACTION_AIRPLANE_OFF = "airplane_off"

    // Request code offsets: ON uses id*2, OFF uses id*2+1
    private fun onRequestCode(id: Int) = id * 2
    private fun offRequestCode(id: Int) = id * 2 + 1

    fun scheduleAlarms(context: Context, schedule: Schedule) {
        cancelAlarms(context, schedule)
        if (!schedule.isEnabled) return

        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        scheduleAlarm(context, am, schedule, ACTION_AIRPLANE_ON,
            schedule.hourOn, schedule.minuteOn, onRequestCode(schedule.id))
        scheduleAlarm(context, am, schedule, ACTION_AIRPLANE_OFF,
            schedule.hourOff, schedule.minuteOff, offRequestCode(schedule.id))
    }

    private fun scheduleAlarm(
        context: Context,
        am: AlarmManager,
        schedule: Schedule,
        action: String,
        hour: Int,
        minute: Int,
        requestCode: Int
    ) {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_SCHEDULE_ID, schedule.id)
            putExtra(EXTRA_ACTION, action)
        }
        val pi = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerTime = nextTriggerTime(hour, minute, schedule.repeatDayList)

        if (schedule.repeatDays.isBlank()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pi)
        } else {
            am.setRepeating(
                AlarmManager.RTC_WAKEUP,
                triggerTime,
                AlarmManager.INTERVAL_DAY,
                pi
            )
        }
    }

    fun cancelAlarms(context: Context, schedule: Schedule) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelPi(context, am, schedule.id, ACTION_AIRPLANE_ON, onRequestCode(schedule.id))
        cancelPi(context, am, schedule.id, ACTION_AIRPLANE_OFF, offRequestCode(schedule.id))
    }

    private fun cancelPi(context: Context, am: AlarmManager, id: Int, action: String, requestCode: Int) {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_SCHEDULE_ID, id)
            putExtra(EXTRA_ACTION, action)
        }
        val pi = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        pi?.let { am.cancel(it); it.cancel() }
    }

    private fun nextTriggerTime(hour: Int, minute: Int, repeatDays: List<Int>): Long {
        val now = Calendar.getInstance()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (repeatDays.isEmpty()) {
            if (cal.timeInMillis <= now.timeInMillis) cal.add(Calendar.DAY_OF_YEAR, 1)
            return cal.timeInMillis
        }

        // Find next matching weekday
        val todayDow = now.get(Calendar.DAY_OF_WEEK) - 1  // 0=Sun..6=Sat
        for (offset in 0..7) {
            val targetDow = (todayDow + offset) % 7
            if (targetDow in repeatDays) {
                val candidate = Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, offset)
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (candidate.timeInMillis > now.timeInMillis) return candidate.timeInMillis
            }
        }
        // Fallback: tomorrow same time
        cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }
}
