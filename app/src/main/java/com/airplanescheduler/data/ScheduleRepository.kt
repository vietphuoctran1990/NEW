package com.airplanescheduler.data

import android.content.Context
import androidx.lifecycle.LiveData

class ScheduleRepository(context: Context) {
    private val dao = ScheduleDatabase.getInstance(context).scheduleDao()

    val allSchedules: LiveData<List<Schedule>> = dao.getAllSchedules()

    suspend fun getEnabledSchedules(): List<Schedule> = dao.getEnabledSchedules()

    suspend fun insert(schedule: Schedule): Long = dao.insert(schedule)

    suspend fun update(schedule: Schedule) = dao.update(schedule)

    suspend fun delete(schedule: Schedule) = dao.delete(schedule)

    suspend fun setEnabled(id: Int, enabled: Boolean) = dao.setEnabled(id, enabled)
}
