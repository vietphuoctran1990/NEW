package com.airplanescheduler.service

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import com.airplanescheduler.R
import com.airplanescheduler.ui.MainActivity
import com.airplanescheduler.util.AlarmScheduler

class AirplaneAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var pendingEnable: Boolean? = null   // null = idle
    private var retryCount = 0

    // Keywords matched against content-description/text (case-insensitive).
    // Covers AOSP, Samsung, Xiaomi, Oppo, Vietnamese system language.
    private val airplaneKeywords = listOf(
        "airplane mode", "flight mode",
        "chế độ máy bay", "máy bay",
        "airplane", "flight",
        "飞行模式", "비행기 모드",
        "flugzeugmodus", "mode avion"
    )

    // ──────────────────────────────────────────────────────────────────────
    // Broadcast receiver — receives toggle commands from AlarmReceiver
    // ──────────────────────────────────────────────────────────────────────

    private val toggleReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_TOGGLE) return
            val action = intent.getStringExtra(AlarmScheduler.EXTRA_ACTION) ?: return
            val enable = action == AlarmScheduler.ACTION_AIRPLANE_ON
            Log.d(TAG, "Toggle received: enable=$enable")
            triggerToggle(enable)
        }
    }

    // ──────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ──────────────────────────────────────────────────────────────────────

    override fun onServiceConnected() {
        createNotificationChannel()
        val filter = IntentFilter(ACTION_TOGGLE)
        registerReceiver(toggleReceiver, filter, RECEIVER_NOT_EXPORTED)
        Log.d(TAG, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Only act when we are waiting for Quick Settings to open
        if (pendingEnable == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            handler.removeCallbacks(retryRunnable)
            handler.postDelayed(retryRunnable, CLICK_DELAY_MS)
        }
    }

    override fun onInterrupt() {
        reset()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(toggleReceiver) } catch (_: Exception) {}
        reset()
    }

    // ──────────────────────────────────────────────────────────────────────
    // Core toggle logic
    // ──────────────────────────────────────────────────────────────────────

    private fun triggerToggle(enable: Boolean) {
        // Cancel any in-progress attempt
        handler.removeCallbacks(retryRunnable)
        pendingEnable = enable
        retryCount = 0
        // Open Quick Settings panel
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        // Give the panel time to animate open before first search
        handler.postDelayed(retryRunnable, PANEL_OPEN_DELAY_MS)
    }

    private val retryRunnable = Runnable { attemptClick() }

    private fun attemptClick() {
        val enable = pendingEnable ?: return

        if (retryCount >= MAX_RETRY) {
            Log.w(TAG, "Max retries reached, giving up")
            notifyResult(enable, success = false)
            collapseAndReset()
            return
        }
        retryCount++

        val root = rootInActiveWindow
        if (root == null) {
            Log.d(TAG, "Root null, retry $retryCount")
            handler.postDelayed(retryRunnable, RETRY_DELAY_MS)
            return
        }

        val tileNode = findAirplaneTile(root)
        root.recycle()

        if (tileNode != null) {
            val clicked = tileNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            tileNode.recycle()
            Log.d(TAG, "Tile click result: $clicked")
            if (clicked) {
                notifyResult(enable, success = true)
                handler.postDelayed({ collapseAndReset() }, COLLAPSE_DELAY_MS)
            } else {
                handler.postDelayed(retryRunnable, RETRY_DELAY_MS)
            }
        } else {
            Log.d(TAG, "Tile not found, retry $retryCount")
            handler.postDelayed(retryRunnable, RETRY_DELAY_MS)
        }
    }

    /**
     * BFS over the accessibility tree to find the airplane mode tile.
     * Returns the closest clickable node that contains an airplane-mode keyword.
     */
    private fun findAirplaneTile(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val text = node.text?.toString()?.lowercase().orEmpty()

            if (airplaneKeywords.any { it in desc || it in text }) {
                // Walk up to find the nearest clickable ancestor (the tile itself)
                val clickable = findClickableAncestorOrSelf(node)
                if (clickable != null && clickable !== node) node.recycle()
                return clickable
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
            // Don't recycle root; caller recycles it
            if (node !== root) node.recycle()
        }
        return null
    }

    private fun findClickableAncestorOrSelf(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) return current
            val parent = current.parent
            if (current !== node) current.recycle()
            current = parent
        }
        return null
    }

    private fun collapseAndReset() {
        performGlobalAction(GLOBAL_ACTION_BACK)
        reset()
    }

    private fun reset() {
        handler.removeCallbacks(retryRunnable)
        pendingEnable = null
        retryCount = 0
    }

    // ──────────────────────────────────────────────────────────────────────
    // Notifications
    // ──────────────────────────────────────────────────────────────────────

    private fun notifyResult(enable: Boolean, success: Boolean) {
        val modeLabel = if (enable) getString(R.string.mode_on) else getString(R.string.mode_off)
        val message = if (success)
            getString(R.string.notif_success, modeLabel)
        else
            getString(R.string.notif_failed_accessibility)

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airplane)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(RESULT_NOTIF_ID, notif)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    // ──────────────────────────────────────────────────────────────────────
    // Companion
    // ──────────────────────────────────────────────────────────────────────

    companion object {
        private const val TAG = "AirplaneA11yService"
        const val ACTION_TOGGLE = "com.airplanescheduler.ACTION_TOGGLE_AIRPLANE"

        private const val CHANNEL_ID = "airplane_scheduler_channel"
        private const val RESULT_NOTIF_ID = 1003

        private const val PANEL_OPEN_DELAY_MS = 700L  // wait for QS animation
        private const val CLICK_DELAY_MS = 200L
        private const val RETRY_DELAY_MS = 500L
        private const val COLLAPSE_DELAY_MS = 500L
        private const val MAX_RETRY = 6
    }
}
