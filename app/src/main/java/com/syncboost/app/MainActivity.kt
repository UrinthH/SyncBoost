package com.syncboost.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The home screen: live gauges on the left, a swipe row of the games found on the phone in
 * the middle, and one big Boost & Play button. Games are detected automatically.
 */
class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("syncboost", Context.MODE_PRIVATE) }

    private lateinit var root: View
    private lateinit var content: View
    private lateinit var background: BoostBackgroundView
    private lateinit var leftPanel: View
    private lateinit var carouselFrame: View
    private lateinit var selectionGlow: View
    private lateinit var recycler: RecyclerView
    private lateinit var gaugeRam: RingGauge
    private lateinit var gaugeHeat: RingGauge
    private lateinit var gaugeBattery: RingGauge
    private lateinit var gaugePing: RingGauge
    private lateinit var tvGameName: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnPlay: BoostButton
    private lateinit var btnDnd: MaterialButton

    private val layoutManager by lazy {
        LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
    }
    private val snapHelper = LinearSnapHelper()
    private var glowPulse: ObjectAnimator? = null

    private var games: List<GameApp> = emptyList()
    private var selected = 0
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Fullscreen.enter(this)

        root = findViewById(R.id.root)
        content = findViewById(R.id.content)
        background = findViewById(R.id.boostBackground)
        leftPanel = findViewById(R.id.leftPanel)
        carouselFrame = findViewById(R.id.carouselFrame)
        selectionGlow = findViewById(R.id.selectionGlow)
        recycler = findViewById(R.id.recycler)
        gaugeRam = findViewById(R.id.gaugeRam)
        gaugeHeat = findViewById(R.id.gaugeHeat)
        gaugeBattery = findViewById(R.id.gaugeBattery)
        gaugePing = findViewById(R.id.gaugePing)
        tvGameName = findViewById(R.id.tvGameName)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvStatus = findViewById(R.id.tvStatus)
        btnPlay = findViewById(R.id.btnPlay)
        btnDnd = findViewById(R.id.btnDnd)

        applyInsets()

        recycler.layoutManager = layoutManager
        recycler.overScrollMode = View.OVER_SCROLL_NEVER
        snapHelper.attachToRecyclerView(recycler)
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                updateCarouselLook()
                syncSelection()
            }

            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) syncSelection()
            }
        })
        recycler.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateCarouselLook() }

        btnPlay.isEnabled = false
        btnPlay.setOnClickListener { play() }
        btnDnd.setOnClickListener { onDndClicked() }
        gaugePing.show(0f, "--", "PING", RingGauge.GREY)

        prepareEntrance()
        root.post { playEntrance() }
    }

    override fun onResume() {
        super.onResume()
        background.startCruise()
        startGlowPulse()
        refreshGauges()
        refreshDndButton()
        loadGames()
    }

    override fun onPause() {
        // Stop drawing while the screen isn't visible (for example, while the game is open).
        background.stopCruise()
        glowPulse?.cancel()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) Fullscreen.hideBars(this)
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun gone() = isFinishing || isDestroyed

    /** The app draws under the camera cut-out, so keep the content out from behind it. */
    private fun applyInsets() {
        val base = (14 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            content.setPadding(
                max(base, bars.left), max(base, bars.top),
                max(base, bars.right), max(base, bars.bottom)
            )
            insets
        }
    }

    // ---- Entrance and idle animation ------------------------------------------------

    private fun prepareEntrance() {
        val d = resources.displayMetrics.density
        leftPanel.alpha = 0f
        leftPanel.translationX = -40f * d
        for (v in listOf(carouselFrame, btnPlay, tvStatus)) {
            v.alpha = 0f
            v.translationY = 28f * d
        }
    }

    private fun playEntrance() {
        var delay = 120L
        for (v in listOf(leftPanel, carouselFrame, btnPlay, tvStatus)) {
            v.animate()
                .alpha(1f).translationX(0f).translationY(0f)
                .setStartDelay(delay).setDuration(520)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
            delay += 90
        }
    }

    /** A slow breathing glow behind the selected game. */
    private fun startGlowPulse() {
        glowPulse?.cancel()
        glowPulse = ObjectAnimator.ofFloat(selectionGlow, View.ALPHA, 0.45f, 1f).apply {
            duration = 1700
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    // ---- Games -----------------------------------------------------------------------

    private fun loadGames() {
        executor.execute {
            val found = GameDetector.find(applicationContext)
            runOnUiThread {
                if (gone()) return@runOnUiThread
                val same = found.map { it.packageName } == games.map { it.packageName }
                if (!same || recycler.adapter == null && found.isNotEmpty()) showGames(found)
            }
        }
    }

    private fun showGames(found: List<GameApp>) {
        games = found
        val empty = found.isEmpty()
        tvEmpty.visibility = if (empty) View.VISIBLE else View.GONE
        selectionGlow.visibility = if (empty) View.INVISIBLE else View.VISIBLE
        recycler.visibility = if (empty) View.INVISIBLE else View.VISIBLE
        btnPlay.isEnabled = !empty
        tvGameName.text = ""
        if (empty) {
            recycler.adapter = null
            return
        }

        recycler.doOnLayout {
            val itemSize = (it.height * 0.64f).toInt().coerceAtLeast(1)
            val gap = (itemSize * 0.14f).toInt()
            // Padding on both sides lets the first and last game slide into the middle.
            val pad = ((it.width - itemSize) / 2 - gap).coerceAtLeast(0)
            it.setPadding(pad, 0, pad, 0)

            recycler.adapter = GameAdapter(games, itemSize, gap) { pos -> onGameTapped(pos) }

            val last = prefs.getString(KEY_LAST, null)
            val index = games.indexOfFirst { g -> g.packageName == last }
            selected = if (index >= 0) index else 0
            layoutManager.scrollToPositionWithOffset(selected, 0)
            updateSelectionUi()
        }
    }

    private fun onGameTapped(pos: Int) {
        if (pos != selected) recycler.smoothScrollToPosition(pos)
    }

    /** The game in the middle is bigger, brighter and outlined in the accent colour. */
    private fun updateCarouselLook() {
        val center = recycler.width / 2f
        for (i in 0 until recycler.childCount) {
            val child = recycler.getChildAt(i)
            val childCenter = (child.left + child.right) / 2f
            val distance = abs(childCenter - center) / (child.width * 1.4f)
            val t = (1f - distance).coerceIn(0f, 1f)
            val scale = 0.78f + 0.5f * t
            child.scaleX = scale
            child.scaleY = scale
            child.alpha = 0.45f + 0.55f * t
            (child as? MaterialCardView)?.setStrokeColor(
                ColorUtils.blendARGB(STROKE_IDLE, ACCENT, t * t)
            )
        }
    }

    private fun syncSelection() {
        val view = snapHelper.findSnapView(layoutManager) ?: return
        val pos = layoutManager.getPosition(view)
        if (pos != selected && pos in games.indices) {
            selected = pos
            updateSelectionUi()
            recycler.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun updateSelectionUi() {
        tvGameName.animate().cancel()
        tvGameName.alpha = 0f
        tvGameName.text = games.getOrNull(selected)?.label ?: ""
        tvGameName.animate().alpha(1f).setDuration(160).start()
    }

    // ---- Gauges ----------------------------------------------------------------------

    private fun refreshGauges() {
        val ram = DeviceStatus.ram(this)
        val used = if (ram.totalMb > 0) 1f - ram.availMb.toFloat() / ram.totalMb else 0f
        gaugeRam.show(
            used, "${(used * 100f).roundToInt()}%", "RAM USED",
            levelColor(used, 0.75f, 0.90f)
        )

        val battery = DeviceStatus.battery(this)
        gaugeHeat.show(
            (battery.tempC - 25f) / 25f,
            String.format(Locale.US, "%.0f°", battery.tempC), "HEAT",
            levelColor(battery.tempC, 39f, 43f)
        )

        val pct = battery.percent.coerceIn(0, 100)
        gaugeBattery.show(
            pct / 100f, "$pct%", if (battery.charging) "CHARGING" else "BATTERY",
            if (pct < 20 && !battery.charging) RingGauge.RED else RingGauge.TEAL
        )
    }

    private fun showPing(ping: Int?) {
        if (ping == null) {
            gaugePing.show(0f, "--", "OFFLINE", RingGauge.RED)
        } else {
            gaugePing.show(
                max(0.08f, 1f - ping / 200f), "$ping", "MS PING",
                levelColor(ping.toFloat(), 100f, 150f)
            )
        }
    }

    /** Teal while the value is fine, amber when it is getting high, red when it is too high. */
    private fun levelColor(value: Float, warn: Float, danger: Float): Int = when {
        value >= danger -> RingGauge.RED
        value >= warn -> RingGauge.AMBER
        else -> RingGauge.TEAL
    }

    private fun refreshDndButton() {
        btnDnd.text = when {
            !DndController.hasAccess(this) -> "DND: allow"
            DndController.isOn(this) -> "DND: on"
            else -> "DND: off"
        }
    }

    private fun onDndClicked() {
        if (!DndController.hasAccess(this)) {
            Toast.makeText(
                this, "Turn on access for SyncBoost, then come back.", Toast.LENGTH_LONG
            ).show()
            DndController.openAccessSettings(this)
            return
        }
        DndController.set(this, !DndController.isOn(this))
        refreshDndButton()
    }

    // ---- Boost & Play ----------------------------------------------------------------

    private fun play() {
        if (busy) return
        val game = games.getOrNull(selected) ?: return
        busy = true
        tvStatus.text = ""
        btnPlay.showProgress("CLEARING RAM", 0.55f, 1400)
        background.setBoosting(true)
        background.pulse()
        btnPlay.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)

        executor.execute {
            val result = BoostEngine.boost(applicationContext, game.packageName)
            runOnUiThread {
                if (gone()) return@runOnUiThread
                refreshGauges() // the RAM ring drops here
                btnPlay.showProgress("CHECKING NETWORK", 0.9f, 900)
            }

            val ping = PingChecker.measure()
            runOnUiThread {
                if (gone()) return@runOnUiThread
                showPing(ping)
                tvStatus.text = buildSummary(result, ping)
                btnPlay.showProgress("READY", 1f, 280)
                background.pulse()
                root.postDelayed({ finishPlay(game) }, 520)
            }
        }
    }

    private fun finishPlay(game: GameApp) {
        busy = false
        background.setBoosting(false)
        btnPlay.showIdle()
        if (gone()) return
        // If the user left the app while it was boosting, don't pop the game open later.
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        launch(game)
    }

    private fun buildSummary(result: BoostEngine.Result, ping: Int?): String {
        val parts = mutableListOf<String>()
        parts.add(if (result.freedMb > 0) "Freed ${result.freedMb} MB" else "RAM already clean")
        parts.add(if (ping == null) "No connection" else "Ping $ping ms (${PingChecker.label(ping)})")
        if (DeviceStatus.isThrottling(this)) parts.add("Phone is hot, let it cool")
        return parts.joinToString("   ·   ")
    }

    private fun launch(game: GameApp) {
        // Silence notifications first, if the user has already allowed it.
        if (DndController.hasAccess(this)) {
            DndController.set(this, true)
            refreshDndButton()
        }
        prefs.edit().putString(KEY_LAST, game.packageName).apply()
        if (!GameLauncher.launch(this, game.packageName)) {
            Toast.makeText(this, "Couldn't open ${game.label}.", Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val KEY_LAST = "last_game"
        val ACCENT = Color.rgb(34, 211, 160)
        val STROKE_IDLE = Color.argb(64, 255, 255, 255)
    }
}
