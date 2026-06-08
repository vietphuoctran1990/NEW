package com.airplanescheduler.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.airplanescheduler.R
import com.airplanescheduler.data.Schedule
import com.airplanescheduler.databinding.ActivityAddEditScheduleBinding
import com.google.android.material.chip.Chip
import java.io.Serializable

class AddEditScheduleActivity : AppCompatActivity() {

    private lateinit var b: ActivityAddEditScheduleBinding
    private var existingSchedule: Schedule? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityAddEditScheduleBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        existingSchedule = intent.getSerializableExtra(EXTRA_SCHEDULE) as? Schedule
        val isEdit = existingSchedule != null
        supportActionBar?.title = getString(if (isEdit) R.string.edit_schedule else R.string.add_schedule)

        setupDayChips()
        existingSchedule?.let { prefill(it) }

        b.btnSave.setOnClickListener { saveAndReturn() }
    }

    private fun setupDayChips() {
        val dayNames = resources.getStringArray(R.array.day_names_short)
        dayNames.forEachIndexed { index, name ->
            val chip = Chip(this).apply {
                text = name
                isCheckable = true
                tag = index
                setChipBackgroundColorResource(R.color.chip_bg_selector)
                setTextColor(resources.getColorStateList(R.color.chip_text_selector, theme))
            }
            b.chipGroupDays.addView(chip)
        }
    }

    private fun prefill(s: Schedule) {
        b.etLabel.setText(s.label)
        b.timePickerOn.hour = s.hourOn
        b.timePickerOn.minute = s.minuteOn
        b.timePickerOff.hour = s.hourOff
        b.timePickerOff.minute = s.minuteOff
        val selectedDays = s.repeatDayList.toSet()
        for (i in 0 until b.chipGroupDays.childCount) {
            val chip = b.chipGroupDays.getChildAt(i) as? Chip ?: continue
            chip.isChecked = (chip.tag as Int) in selectedDays
        }
    }

    private fun saveAndReturn() {
        val label = b.etLabel.text.toString().trim()
        val hourOn = b.timePickerOn.hour
        val minOn = b.timePickerOn.minute
        val hourOff = b.timePickerOff.hour
        val minOff = b.timePickerOff.minute

        val selectedDays = mutableListOf<Int>()
        for (i in 0 until b.chipGroupDays.childCount) {
            val chip = b.chipGroupDays.getChildAt(i) as? Chip ?: continue
            if (chip.isChecked) selectedDays.add(chip.tag as Int)
        }

        val schedule = Schedule(
            id = existingSchedule?.id ?: 0,
            label = label,
            hourOn = hourOn,
            minuteOn = minOn,
            hourOff = hourOff,
            minuteOff = minOff,
            repeatDays = selectedDays.joinToString(","),
            isEnabled = existingSchedule?.isEnabled ?: true
        )

        setResult(RESULT_OK, Intent().putExtra(EXTRA_SCHEDULE, schedule as Serializable))
        finish()
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    companion object {
        const val EXTRA_SCHEDULE = "extra_schedule"
    }
}
