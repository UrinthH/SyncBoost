package com.syncboost.helper

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Force-stops apps the way a person would: opens each app's App info page in Settings and taps
 * the system's own "Force stop" button, then confirms. Android does not let a normal app do
 * this directly, so this is the only way.
 *
 * It does nothing until SyncBoost calls [run] (after the user presses Boost & Play), it only
 * touches screens that belong to Settings, and while it works a full-screen notice shows what
 * is happening, with a Cancel button.
 */
class ForceStopService : AccessibilityService() {

    private enum class Phase { OPEN_PAGE, CONFIRM }

    private val handler = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<String>()
    private var running = false
    private var phase = Phase.OPEN_PAGE
    private var attempts = 0
    private var total = 0
    private var handled = 0
    private var finished: (() -> Unit)? = null

    private var overlay: View? = null
    private var overlayStatus: TextView? = null
    private var overlayBar: ProgressBar? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        stopRun(callFinished = false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        stopRun(callFinished = false)
        super.onDestroy()
    }

    // ---- Public ----------------------------------------------------------------------

    /** Force-stops [packages] one by one, then calls [onFinished]. Returns false if already busy. */
    fun run(packages: List<String>, gameLabel: String, onFinished: () -> Unit): Boolean {
        if (running) return false
        queue.clear()
        queue.addAll(packages)
        total = packages.size
        handled = 0
        finished = onFinished
        running = true
        showOverlay(gameLabel)
        handler.postDelayed({ stopRun(callFinished = true) }, WATCHDOG_MS)
        next()
        return true
    }

    // ---- Step machine ----------------------------------------------------------------

    private fun next() {
        if (!running) return
        val pkg = queue.removeFirstOrNull()
        if (pkg == null) {
            stopRun(callFinished = true)
            return
        }
        handled++
        updateOverlay(pkg)
        phase = Phase.OPEN_PAGE
        attempts = 0
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", pkg, null)
        ).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or
                Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        )
        try {
            startActivity(intent)
        } catch (e: Exception) {
            handler.post { next() }
            return
        }
        handler.postDelayed(poll, POLL_MS * 2)
    }

    private val poll = object : Runnable {
        override fun run() {
            if (!running) return
            attempts++
            val root = rootInActiveWindow
            if (root != null && isSettingsWindow(root.packageName?.toString())) {
                when (phase) {
                    Phase.OPEN_PAGE -> {
                        val button = findClickable(root, FORCE_STOP_LABELS)
                        if (button != null) {
                            if (button.isEnabled) {
                                button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                phase = Phase.CONFIRM
                                attempts = 0
                            } else {
                                // Greyed out: the app isn't running. Nothing to do.
                                handler.postDelayed({ next() }, 120)
                                return
                            }
                        }
                    }
                    Phase.CONFIRM -> {
                        val ok = findById(root, "android:id/button1")
                            ?: findClickableExact(root, CONFIRM_LABELS)
                        if (ok != null) {
                            ok.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            handler.postDelayed({ next() }, 320)
                            return
                        }
                    }
                }
            }
            val limit = if (phase == Phase.OPEN_PAGE) 14 else 10
            if (attempts > limit) {
                // Couldn't find the button on this page. Skip the app.
                next()
                return
            }
            handler.postDelayed(this, POLL_MS)
        }
    }

    private fun isSettingsWindow(pkg: String?): Boolean {
        if (pkg == null) return false
        return pkg == "android" || pkg.contains("settings") || pkg.contains("securitycenter") ||
            pkg.contains("packageinstaller")
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        while (current != null && hops < 5) {
            if (current.isClickable) return current
            current = current.parent
            hops++
        }
        return null
    }

    private fun findClickable(root: AccessibilityNodeInfo, labels: List<String>): AccessibilityNodeInfo? {
        for (label in labels) {
            val nodes = root.findAccessibilityNodeInfosByText(label) ?: continue
            for (node in nodes) {
                val target = clickableAncestor(node)
                if (target != null) return target
            }
        }
        return null
    }

    private fun findClickableExact(root: AccessibilityNodeInfo, labels: List<String>): AccessibilityNodeInfo? {
        for (label in labels) {
            val nodes = root.findAccessibilityNodeInfosByText(label) ?: continue
            for (node in nodes) {
                val text = node.text?.toString() ?: continue
                if (text.equals(label, ignoreCase = true)) {
                    val target = clickableAncestor(node)
                    if (target != null) return target
                }
            }
        }
        return null
    }

    private fun findById(root: AccessibilityNodeInfo, id: String): AccessibilityNodeInfo? {
        val nodes = root.findAccessibilityNodeInfosByViewId(id)
        return nodes?.firstOrNull { it.isClickable && it.isEnabled }
    }

    // ---- Overlay: full-screen notice while we work ----------------------------------

    private fun showOverlay(gameLabel: String) {
        val d = resources.displayMetrics.density
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#F2070C18")) }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val title = TextView(this).apply {
            text = "Getting ready for $gameLabel"
            setTextColor(Color.WHITE)
            textSize = 15f
        }
        val status = TextView(this).apply {
            text = "Starting…"
            setTextColor(Color.parseColor("#8FA3C2"))
            textSize = 12f
            setPadding(0, (6 * d).toInt(), 0, (10 * d).toInt())
        }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        val cancel = TextView(this).apply {
            text = "Skip"
            setTextColor(Color.parseColor("#8FA3C2"))
            textSize = 12f
            setPadding((18 * d).toInt(), (12 * d).toInt(), (18 * d).toInt(), (6 * d).toInt())
            setOnClickListener { stopRun(callFinished = true) }
        }
        column.addView(title)
        column.addView(status)
        column.addView(bar, LinearLayout.LayoutParams((220 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(cancel)
        frame.addView(
            column,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
            )
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).addView(frame, params)
            overlay = frame
            overlayStatus = status
            overlayBar = bar
        } catch (e: Exception) {
            overlay = null
        }
    }

    private fun updateOverlay(pkg: String) {
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
        overlayStatus?.text = "Stopping $label  ($handled of $total)"
        overlayBar?.progress = if (total > 0) (handled - 1) * 100 / total else 0
    }

    private fun removeOverlay() {
        overlay?.let {
            try {
                (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)
            } catch (e: Exception) {
                // Already gone.
            }
        }
        overlay = null
        overlayStatus = null
        overlayBar = null
    }

    private fun stopRun(callFinished: Boolean) {
        val wasRunning = running
        running = false
        handler.removeCallbacksAndMessages(null)
        queue.clear()
        val done = finished
        finished = null
        if (wasRunning && callFinished && done != null) {
            // The notice stays up for the moment the game takes to open, so there's no flash of Settings.
            handler.postDelayed({ removeOverlay() }, 1500)
            done()
        } else {
            removeOverlay()
        }
    }

    companion object {
        @Volatile
        var instance: ForceStopService? = null

        private const val POLL_MS = 200L
        private const val WATCHDOG_MS = 120_000L

        private val FORCE_STOP_LABELS = listOf(
            "Force stop", "Force close", "Paksa berhenti", "Paksa hentikan", "Forzar detención",
            "Forçar paragem", "Forçar parada"
        )
        private val CONFIRM_LABELS = listOf("OK", "Force stop", "Force close", "Okay", "Yes", "Oo")
    }
}
