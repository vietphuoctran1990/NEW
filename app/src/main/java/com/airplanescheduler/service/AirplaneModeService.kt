package com.airplanescheduler.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.airplanescheduler.R
import com.airplanescheduler.data.ScheduleRepository
import com.airplanescheduler.ui.MainActivity
import com.airplanescheduler.util.AirplaneModeHelper
import com.airplanescheduler.util.AlarmScheduler
import kotlinx.coroutines.*

class AirplaneModeService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val scheduleId = intent?.getIntExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1) ?: -1
        val rescheduleOnly = intent?.getBooleanExtra(EXTRA_RESCHEDULE_ONLY, false) ?: false

        if (rescheduleOnly) {
            // Accessibility service is handling the actual toggle;
            // we only need to reschedule the next alarm for repeating schedules.
            startForeground(NOTIF_ID, buildSilentNotification())
            scope.launch {
                rescheduleIfRepeating(scheduleId)
                withContext(Dispatchers.Main) { stopSelf(startId) }
            }
            return START_NOT_STICKY
        }

        val action = intent?.getStringExtra(AlarmScheduler.EXTRA_ACTION) ?: run {
            stopSelf(startId); return START_NOT_STICKY
        }
        val enable = action == AlarmScheduler.ACTION_AIRPLANE_ON
        val modeLabel = if (enable) getString(R.string.mode_on) else getString(R.string.mode_off)

        startForeground(NOTIF_ID, buildNotification(modeLabel))

        scope.launch {
            val success = AirplaneModeHelper.setAirplaneMode(this@AirplaneModeService, enable)
            rescheduleIfRepeating(scheduleId)
            withContext(Dispatchers.Main) {
                showResultNotification(enable, success)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun rescheduleIfRepeating(scheduleId: Int) {
        if (scheduleId == -1) return
        val repo = ScheduleRepository(this)
        repo.getEnabledSchedules()
            .find { it.id == scheduleId }
            ?.takeIf { it.repeatDays.isNotBlank() }
            ?.let { AlarmScheduler.scheduleAlarms(this, it) }
    }

    private fun showResultNotification(enable: Boolean, success: Boolean) {
        val modeLabel = if (enable) getString(R.string.mode_on) else getString(R.string.mode_off)
        val message = if (success)
            getString(R.string.notif_success, modeLabel)
        else
            getString(R.string.notif_failed)

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airplane)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(mainActivityIntent())
            .build()
        nm.notify(RESULT_NOTIF_ID, notif)
    }

    private fun buildNotification(modeLabel: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airplane)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_running, modeLabel))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(mainActivityIntent())
            .build()

    private fun buildSilentNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airplane)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_rescheduling))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(mainActivityIntent())
            .build()

    private fun mainActivityIntent() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        const val EXTRA_RESCHEDULE_ONLY = "reschedule_only"
        private const val CHANNEL_ID = "airplane_scheduler_channel"
        private const val NOTIF_ID = 1001
        private const val RESULT_NOTIF_ID = 1002
    }
}
