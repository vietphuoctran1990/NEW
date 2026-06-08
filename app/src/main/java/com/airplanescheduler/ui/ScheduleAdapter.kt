package com.airplanescheduler.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.airplanescheduler.R
import com.airplanescheduler.data.Schedule
import com.airplanescheduler.databinding.ItemScheduleBinding
import java.util.Locale

class ScheduleAdapter(
    private val onToggle: (Schedule, Boolean) -> Unit,
    private val onEdit: (Schedule) -> Unit,
    private val onDelete: (Schedule) -> Unit
) : ListAdapter<Schedule, ScheduleAdapter.ViewHolder>(DIFF) {

    inner class ViewHolder(private val b: ItemScheduleBinding) :
        RecyclerView.ViewHolder(b.root) {

        fun bind(schedule: Schedule) {
            b.tvLabel.text = schedule.label.ifBlank { b.root.context.getString(R.string.no_label) }
            b.tvTimeOn.text = formatTime(schedule.hourOn, schedule.minuteOn)
            b.tvTimeOff.text = formatTime(schedule.hourOff, schedule.minuteOff)
            b.tvDays.text = formatDays(b.root.context, schedule)
            b.switchEnabled.setOnCheckedChangeListener(null)
            b.switchEnabled.isChecked = schedule.isEnabled
            b.switchEnabled.setOnCheckedChangeListener { _, checked ->
                onToggle(schedule, checked)
            }
            b.root.setOnClickListener { onEdit(schedule) }
            b.btnDelete.setOnClickListener { onDelete(schedule) }
        }

        private fun formatTime(hour: Int, minute: Int) =
            String.format(Locale.getDefault(), "%02d:%02d", hour, minute)

        private fun formatDays(ctx: android.content.Context, s: Schedule): String {
            val days = s.repeatDayList
            if (days.isEmpty()) return ctx.getString(R.string.one_time)
            val names = ctx.resources.getStringArray(R.array.day_names_short)
            return days.sorted().joinToString(", ") { names[it] }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ViewHolder(ItemScheduleBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) =
        holder.bind(getItem(position))

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<Schedule>() {
            override fun areItemsTheSame(a: Schedule, b: Schedule) = a.id == b.id
            override fun areContentsTheSame(a: Schedule, b: Schedule) = a == b
        }
    }
}
