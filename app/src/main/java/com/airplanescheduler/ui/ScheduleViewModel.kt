package com.airplanescheduler.ui

import android.app.Application
import androidx.lifecycle.*
import com.airplanescheduler.data.Schedule
import com.airplanescheduler.data.ScheduleRepository
import com.airplanescheduler.util.AlarmScheduler
import kotlinx.coroutines.launch

class ScheduleViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ScheduleRepository(application)
    val schedules: LiveData<List<Schedule>> = repo.allSchedules

    fun saveSchedule(schedule: Schedule) = viewModelScope.launch {
        val context = getApplication<Application>()
        val id = if (schedule.id == 0) {
            repo.insert(schedule).toInt()
        } else {
            repo.update(schedule)
            schedule.id
        }
        AlarmScheduler.scheduleAlarms(context, schedule.copy(id = id))
    }

    fun deleteSchedule(schedule: Schedule) = viewModelScope.launch {
        AlarmScheduler.cancelAlarms(getApplication(), schedule)
        repo.delete(schedule)
    }

    fun toggleEnabled(schedule: Schedule, enabled: Boolean) = viewModelScope.launch {
        val context = getApplication<Application>()
        repo.setEnabled(schedule.id, enabled)
        val updated = schedule.copy(isEnabled = enabled)
        if (enabled) AlarmScheduler.scheduleAlarms(context, updated)
        else AlarmScheduler.cancelAlarms(context, updated)
    }
}
