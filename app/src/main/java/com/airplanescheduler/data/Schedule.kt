package com.airplanescheduler.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.io.Serializable

@Entity(tableName = "schedules")
data class Schedule(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val label: String,
    val hourOn: Int,
    val minuteOn: Int,
    val hourOff: Int,
    val minuteOff: Int,
    val repeatDays: String,   // comma-separated day indices 0=Sun..6=Sat, empty = one-time
    val isEnabled: Boolean = true
) : Serializable {
    val repeatDayList: List<Int>
        get() = if (repeatDays.isBlank()) emptyList()
                else repeatDays.split(",").mapNotNull { it.trim().toIntOrNull() }
}
