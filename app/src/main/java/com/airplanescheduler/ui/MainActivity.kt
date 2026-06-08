package com.airplanescheduler.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.airplanescheduler.R
import com.airplanescheduler.data.Schedule
import com.airplanescheduler.databinding.ActivityMainBinding
import com.airplanescheduler.util.AirplaneModeHelper
import com.google.android.material.snackbar.Snackbar

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private val vm: ScheduleViewModel by viewModels()
    private lateinit var adapter: ScheduleAdapter

    private val addScheduleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val schedule = result.data?.getSerializableExtra(AddEditScheduleActivity.EXTRA_SCHEDULE) as? Schedule
            schedule?.let { vm.saveSchedule(it) }
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* proceed regardless */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)

        adapter = ScheduleAdapter(
            onToggle = { schedule, enabled -> vm.toggleEnabled(schedule, enabled) },
            onEdit = { openEditor(it) },
            onDelete = { confirmDelete(it) }
        )
        b.recyclerView.adapter = adapter

        vm.schedules.observe(this) { list ->
            adapter.submitList(list)
            b.emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }

        b.fab.setOnClickListener { openEditor(null) }
        b.btnEnableAccessibility.setOnClickListener { openAccessibilitySettings() }

        requestPermissions()
        checkExactAlarmPermission()
    }

    override fun onResume() {
        super.onResume()
        // Refresh banner every time user comes back (they might have just enabled the service)
        updateAccessibilityBanner()
    }

    private fun updateAccessibilityBanner() {
        val enabled = AirplaneModeHelper.isAccessibilityServiceEnabled(this)
        b.cardAccessibilitySetup.visibility = if (enabled) View.GONE else View.VISIBLE
    }

    private fun openEditor(schedule: Schedule?) {
        val intent = Intent(this, AddEditScheduleActivity::class.java).apply {
            schedule?.let { putExtra(AddEditScheduleActivity.EXTRA_SCHEDULE, it) }
        }
        addScheduleLauncher.launch(intent)
    }

    private fun confirmDelete(schedule: Schedule) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_message, schedule.label))
            .setPositiveButton(R.string.delete) { _, _ ->
                vm.deleteSchedule(schedule)
                Snackbar.make(b.root, R.string.deleted, Snackbar.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openAccessibilitySettings() {
        AlertDialog.Builder(this)
            .setTitle(R.string.accessibility_setup_title)
            .setMessage(R.string.accessibility_setup_message)
            .setPositiveButton(R.string.go_to_settings) { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun requestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun checkExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!am.canScheduleExactAlarms()) {
                AlertDialog.Builder(this)
                    .setTitle(R.string.perm_alarm_title)
                    .setMessage(R.string.perm_alarm_message)
                    .setPositiveButton(R.string.go_to_settings) { _, _ ->
                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:$packageName")))
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }
}
