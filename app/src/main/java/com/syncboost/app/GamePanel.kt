package com.syncboost.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * The in-game panel: a small round button floating over the game. Drag it anywhere; tap it to
 * open a panel with the Lag Watch state and four quick actions. It needs the "Display over other
 * apps" permission, only draws two small views, and does nothing until you tap it.
 */
object GamePanel {

    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private var app: Context? = null
    private var windowManager: WindowManager? = null
    private var params: WindowManager.LayoutParams? = null
    private var root: LinearLayout? = null
    private var bubble: FrameLayout? = null
    private var panel: LinearLayout? = null
    private var tvState: TextView? = null
    private var tvLines: TextView? = null
    private var tvNote: TextView? = null

    private var game = ""
    private var ping: Int? = null
    private var pingKnown = false
    private var pingAt = 0L
    private var pingBusy = false

    val shown: Boolean get() = root != null

    private val loop = object : Runnable {
        override fun run() {
            if (root == null) return
            refresh()
            handler.postDelayed(this, 4000)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(context: Context, gamePackage: String) {
        handler.post {
            if (root != null) return@post
            val ctx = context.applicationContext
            app = ctx
            game = gamePackage
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val d = ctx.resources.displayMetrics.density
            fun dp(v: Int) = (v * d).toInt()

            val bubbleView = FrameLayout(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xE6140C07.toInt())
                    setStroke(dp(2), Palette.GREEN)
                }
                alpha = 0.9f
                addView(
                    ImageView(ctx).apply {
                        setImageResource(R.drawable.ic_bolt)
                        setColorFilter(Palette.ACCENT_LIGHT)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
                )
                contentDescription = "SyncBoost game panel"
            }

            val state = TextView(ctx).apply {
                setTextColor(Palette.GREEN)
                textSize = 13f
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            }
            val lines = TextView(ctx).apply {
                setTextColor(Palette.TEXT)
                textSize = 10f
                typeface = Typeface.MONOSPACE
                setLineSpacing(dp(1).toFloat(), 1f)
            }
            val note = TextView(ctx).apply {
                setTextColor(Palette.DIM)
                textSize = 9f
                minHeight = dp(12)
            }
            val title = TextView(ctx).apply {
                text = "SYNCBOOST"
                setTextColor(Palette.ACCENT_LIGHT)
                textSize = 10f
                letterSpacing = 0.18f
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            }

            fun chip(label: String, onTap: () -> Unit) = TextView(ctx).apply {
                text = label
                setTextColor(Palette.TEXT)
                textSize = 10f
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
                setBackgroundResource(R.drawable.bg_chip)
                setPadding(dp(8), 0, dp(8), 0)
                setOnClickListener { onTap() }
            }
            fun row(vararg views: View) = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                for ((i, v) in views.withIndex()) {
                    addView(
                        v,
                        LinearLayout.LayoutParams(0, dp(24), 1f).apply {
                            if (i > 0) marginStart = dp(5)
                        }
                    )
                }
            }

            val panelView = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(0xF2140C07.toInt())
                    setStroke(dp(1), 0x99FF7A18.toInt())
                }
                setPadding(dp(10), dp(8), dp(10), dp(8))
                addView(title)
                addView(state)
                addView(lines)
                addView(
                    row(
                        chip("Clear RAM") { clearRam() },
                        chip("Volume") { cycleVolume() }
                    ),
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
                )
                addView(
                    row(
                        chip("Mute") { toggleMute() },
                        chip("Hide") { hide() }
                    ),
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) }
                )
                addView(note)
            }

            val container = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(bubbleView, LinearLayout.LayoutParams(dp(40), dp(40)))
                addView(
                    panelView,
                    LinearLayout.LayoutParams(dp(176), -2).apply { marginStart = dp(6) }
                )
            }

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dp(6)
                y = dp(96)
            }

            bubbleView.setOnTouchListener(dragListener(wm, lp, container))

            try {
                wm.addView(container, lp)
            } catch (e: Exception) {
                // The permission was taken away or the system refused: no panel, game unaffected.
                return@post
            }
            windowManager = wm
            params = lp
            root = container
            bubble = bubbleView
            panel = panelView
            tvState = state
            tvLines = lines
            tvNote = note
            refresh()
            handler.postDelayed(loop, 4000)
        }
    }

    fun hide() {
        handler.post {
            handler.removeCallbacks(loop)
            val view = root ?: return@post
            try {
                windowManager?.removeView(view)
            } catch (e: Exception) {
                // Already removed.
            }
            root = null
            bubble = null
            panel = null
            tvState = null
            tvLines = null
            tvNote = null
        }
    }

    private fun dragListener(
        wm: WindowManager, lp: WindowManager.LayoutParams, container: View
    ) = object : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var downX = 0f
        private var downY = 0f
        private var moved = false

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val slop = ViewConfiguration.get(v.context).scaledTouchSlop
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x
                    startY = lp.y
                    downX = e.rawX
                    downY = e.rawY
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        lp.x = startX + dx.toInt()
                        lp.y = startY + dy.toInt()
                        try {
                            wm.updateViewLayout(container, lp)
                        } catch (ex: Exception) {
                            // The view was removed while dragging.
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggle()
                }
            }
            return true
        }
    }

    private fun toggle() {
        val p = panel ?: return
        p.visibility = if (p.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        if (p.visibility == View.VISIBLE) refresh()
    }

    private fun refresh() {
        val ctx = app ?: return
        val now = SystemClock.elapsedRealtime()
        if (!pingBusy && now - pingAt > 30_000) {
            pingBusy = true
            pingAt = now
            worker.execute {
                val result = PingChecker.measure()
                handler.post {
                    ping = result
                    pingKnown = true
                    pingBusy = false
                    refresh()
                }
            }
        }
        val r = LagWatch.read(ctx, ping, pingKnown, false)
        val color = when (r.level) {
            LagWatch.Level.SMOOTH -> Palette.GREEN
            LagWatch.Level.WATCH -> Palette.AMBER
            LagWatch.Level.LAG -> Palette.RED
        }
        (bubble?.background as? GradientDrawable)?.setStroke((2 * ctx.resources.displayMetrics.density).toInt(), color)
        tvState?.text = r.title
        tvState?.setTextColor(color)
        tvLines?.text = r.lines.joinToString("\n")
    }

    private fun note(text: String) {
        tvNote?.text = text
    }

    private fun clearRam() {
        val ctx = app ?: return
        note("Clearing…")
        worker.execute {
            val result = BoostEngine.boost(ctx, game, BoostMode.SMART)
            handler.post {
                note(if (result.freedMb > 0) "Freed ${result.freedMb} MB" else "RAM already clean")
                refresh()
            }
        }
    }

    private fun cycleVolume() {
        val ctx = app ?: return
        val levels = AudioBoost.Level.values()
        val next = levels[(AudioBoost.level(ctx).ordinal + 1) % levels.size]
        worker.execute {
            val ok = AudioBoost.apply(ctx, next, AudioBoost.tune(ctx))
            handler.post {
                note(if (ok) "Volume boost: ${next.label}" else (AudioBoost.problem ?: "Not supported"))
            }
        }
    }

    private fun toggleMute() {
        val ctx = app ?: return
        if (!DndController.hasAccess(ctx)) {
            note("Allow Do Not Disturb in SyncBoost setup first")
            return
        }
        val turnOn = !DndController.isOn(ctx)
        DndController.set(ctx, turnOn, BoostMode.SMART.dndFilter)
        note(if (turnOn) "Notifications muted" else "Notifications back on")
    }
}
