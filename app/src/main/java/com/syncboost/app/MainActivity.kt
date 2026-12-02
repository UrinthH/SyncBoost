package com.syncboost.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The home screen. Left: live gauges and a RAM wave. Middle: the games found on the phone
 * (swipe to pick one) and the Boost & Play button. Right: the boost mode. Bottom: small tools.
 * Games are detected automatically.
 */
class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("syncboost", Context.MODE_PRIVATE) }

    private lateinit var root: View
    private lateinit var content: View
    private lateinit var background: BoostBackgroundView
    private lateinit var header: View
    private lateinit var leftPanel: View
    private lateinit var centerColumn: View
    private lateinit var rightPanel: View
    private lateinit var toolbar: View
    private lateinit var selectionGlow: View
    private lateinit var recycler: RecyclerView
    private lateinit var gaugeRam: RingGauge
    private lateinit var gaugeHeat: RingGauge
    private lateinit var gaugeBattery: RingGauge
    private lateinit var gaugePing: RingGauge
    private lateinit var spark: SparkView
    private lateinit var dots: PageDots
    private lateinit var tvGameName: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvDevice: TextView
    private lateinit var tvRamDetail: TextView
    private lateinit var tvModeInfo: TextView
    private lateinit var statusDot: View
    private lateinit var deviceDot: View
    private lateinit var btnPlay: BoostButton
    private lateinit var btnPing: MaterialButton
    private lateinit var toolLagLabel: TextView
    private lateinit var modeViews: Map<BoostMode, View>

    private val layoutManager by lazy {
        LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
    }
    private val snapHelper = LinearSnapHelper()
    private var glowPulse: ObjectAnimator? = null

    private val ticker = object : Runnable {
        override fun run() {
            refreshGauges()
            root.postDelayed(this, TICK_MS)
        }
    }

    private var games: List<GameApp> = emptyList()
    private var selected = 0
    private var busy = false
    private var pinging = false
    private var mode = BoostMode.SMART

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Fullscreen.enter(this)

        root = findViewById(R.id.root)
        content = findViewById(R.id.content)
        background = findViewById(R.id.boostBackground)
        header = findViewById(R.id.header)
        leftPanel = findViewById(R.id.leftPanel)
        centerColumn = findViewById(R.id.centerColumn)
        rightPanel = findViewById(R.id.rightPanel)
        toolbar = findViewById(R.id.toolbar)
        selectionGlow = findViewById(R.id.selectionGlow)
        recycler = findViewById(R.id.recycler)
        gaugeRam = findViewById(R.id.gaugeRam)
        gaugeHeat = findViewById(R.id.gaugeHeat)
        gaugeBattery = findViewById(R.id.gaugeBattery)
        gaugePing = findViewById(R.id.gaugePing)
        spark = findViewById(R.id.spark)
        dots = findViewById(R.id.dots)
        tvGameName = findViewById(R.id.tvGameName)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvStatus = findViewById(R.id.tvStatus)
        tvDevice = findViewById(R.id.tvDevice)
        tvRamDetail = findViewById(R.id.tvRamDetail)
        tvModeInfo = findViewById(R.id.tvModeInfo)
        statusDot = findViewById(R.id.statusDot)
        deviceDot = findViewById(R.id.deviceDot)
        btnPlay = findViewById(R.id.btnPlay)
        btnPing = findViewById(R.id.btnPing)
        modeViews = mapOf(
            BoostMode.SMART to findViewById<View>(R.id.modeSmart),
            BoostMode.PERFORMANCE to findViewById<View>(R.id.modePerformance),
            BoostMode.BATTERY to findViewById<View>(R.id.modeBattery)
        )
        toolLagLabel = (findViewById<ViewGroup>(R.id.toolLag).getChildAt(1)) as TextView

        sizePanels()
        applyInsets()
        setUpCarousel()

        mode = BoostMode.fromKey(prefs.getString(KEY_MODE, null))
        for ((m, view) in modeViews) view.setOnClickListener { chooseMode(m) }
        styleModes()

        btnPlay.isEnabled = false
        btnPlay.setOnClickListener { play() }
        findViewById<View>(R.id.btnAdvanced).setOnClickListener { showAdvanced() }
        btnPing.setOnClickListener { measurePing(manual = true) }
        findViewById<View>(R.id.btnPrev).setOnClickListener { step(-1) }
        findViewById<View>(R.id.btnNext).setOnClickListener { step(1) }
        findViewById<View>(R.id.btnMinimize).setOnClickListener { moveTaskToBack(true) }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showAbout() }
        findViewById<View>(R.id.btnModeHelp).setOnClickListener { showModeHelp() }

        findViewById<View>(R.id.toolClear).setOnClickListener { toolClearRam() }
        findViewById<View>(R.id.toolCool).setOnClickListener { toolCoolDown() }
        findViewById<View>(R.id.toolNet).setOnClickListener { toolNetwork() }
        findViewById<View>(R.id.toolLag).setOnClickListener { toolAntiLag() }
        findViewById<View>(R.id.toolStorage).setOnClickListener { toolStorage() }

        gaugePing.show(0f, "--", "PING", Palette.GREY)
        setStatus("Ready to boost", Palette.BLUE)

        prepareEntrance()
        root.post { playEntrance() }
    }

    override fun onResume() {
        super.onResume()
        background.startCruise()
        startGlowPulse()
        root.removeCallbacks(ticker)
        ticker.run()
        refreshToolStates()
        loadGames()
        measurePing(manual = false)
    }

    override fun onPause() {
        // Stop drawing while the screen isn't visible (for example, while the game is open).
        background.stopCruise()
        glowPulse?.cancel()
        root.removeCallbacks(ticker)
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
        val base = (8 * resources.displayMetrics.density).toInt()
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

    /** Side panels take about a fifth of the screen each, so big screens get bigger gauges and buttons. */
    private fun sizePanels() {
        val d = resources.displayMetrics
        val widthDp = max(d.widthPixels, d.heightPixels) / d.density
        val left = (widthDp * 0.22f).coerceIn(120f, 210f)
        val right = (widthDp * 0.22f).coerceIn(150f, 220f)
        leftPanel.layoutParams = leftPanel.layoutParams.apply { width = (left * d.density).toInt() }
        rightPanel.layoutParams = rightPanel.layoutParams.apply { width = (right * d.density).toInt() }
        // Only show the RAM figures when the panel is wide enough for them.
        tvRamDetail.visibility = if (left >= 165f) View.VISIBLE else View.GONE
    }

    private fun setUpCarousel() {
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
    }

    // ---- Entrance and idle animation ------------------------------------------------

    private fun prepareEntrance() {
        val d = resources.displayMetrics.density
        header.alpha = 0f
        header.translationY = -14f * d
        leftPanel.alpha = 0f
        leftPanel.translationX = -40f * d
        rightPanel.alpha = 0f
        rightPanel.translationX = 40f * d
        centerColumn.alpha = 0f
        centerColumn.translationY = 20f * d
        toolbar.alpha = 0f
        toolbar.translationY = 28f * d
    }

    private fun playEntrance() {
        var delay = 80L
        for (v in listOf(header, leftPanel, rightPanel, centerColumn, toolbar)) {
            v.animate()
                .alpha(1f).translationX(0f).translationY(0f)
                .setStartDelay(delay).setDuration(520)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
            delay += 80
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
                if (!same || (recycler.adapter == null && found.isNotEmpty())) showGames(found)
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
        dots.set(found.size, 0)
        if (empty) {
            recycler.adapter = null
            return
        }

        recycler.doOnLayout {
            val itemSize = (it.height * 0.62f).toInt().coerceAtLeast(1)
            val gap = (itemSize * 0.16f).toInt()
            // Padding on both sides lets the first and last game slide into the middle.
            val pad = ((it.width - itemSize) / 2 - gap).coerceAtLeast(0)
            // Top and bottom padding keeps the cards in the middle of the row, with room to grow.
            val padV = ((it.height - itemSize) / 2).coerceAtLeast(0)
            it.setPadding(pad, padV, pad, padV)

            recycler.adapter = GameAdapter(games, itemSize, gap) { pos -> onGameTapped(pos) }

            val last = prefs.getString(KEY_LAST, null)
            val index = games.indexOfFirst { g -> g.packageName == last }
            selected = if (index >= 0) index else 0
            layoutManager.scrollToPositionWithOffset(selected, 0)
            updateSelectionUi()
            it.post { updateCarouselLook() }
        }
    }

    private fun onGameTapped(pos: Int) {
        if (pos != selected) recycler.smoothScrollToPosition(pos)
    }

    private fun step(by: Int) {
        val to = (selected + by).coerceIn(0, (games.size - 1).coerceAtLeast(0))
        if (games.isNotEmpty() && to != selected) recycler.smoothScrollToPosition(to)
    }

    /** The game in the middle is bigger, brighter, outlined in blue and carries a check badge. */
    private fun updateCarouselLook() {
        val center = recycler.width / 2f
        for (i in 0 until recycler.childCount) {
            val child = recycler.getChildAt(i)
            val childCenter = (child.left + child.right) / 2f
            val distance = abs(childCenter - center) / (child.width * 1.4f)
            val t = (1f - distance).coerceIn(0f, 1f)
            val scale = 0.76f + 0.54f * t
            child.scaleX = scale
            child.scaleY = scale
            child.alpha = 0.42f + 0.58f * t
            (child as? MaterialCardView)?.setStrokeColor(
                ColorUtils.blendARGB(STROKE_IDLE, Palette.BLUE, t * t)
            )
            child.findViewById<View>(R.id.badge)?.alpha = t * t * t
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
        dots.set(games.size, selected)
    }

    // ---- Gauges and status -----------------------------------------------------------

    private fun refreshGauges() {
        val ram = DeviceStatus.ram(this)
        val used = if (ram.totalMb > 0) 1f - ram.availMb.toFloat() / ram.totalMb else 0f
        gaugeRam.show(
            used, "${(used * 100f).roundToInt()}%", "RAM",
            levelColor(used, 0.75f, 0.90f, Palette.BLUE)
        )
        spark.push(used)
        tvRamDetail.text = String.format(
            Locale.US, "%.1f/%.1f GB",
            (ram.totalMb - ram.availMb) / 1024f, ram.totalMb / 1024f
        )

        val battery = DeviceStatus.battery(this)
        gaugeHeat.show(
            (battery.tempC - 25f) / 25f,
            String.format(Locale.US, "%.0f°", battery.tempC), "TEMP",
            levelColor(battery.tempC, 39f, 43f, Palette.GREEN)
        )

        val pct = battery.percent.coerceIn(0, 100)
        gaugeBattery.show(
            pct / 100f, "$pct%", "BATT",
            if (pct < 20 && !battery.charging) Palette.RED else Palette.GREEN
        )

        updateDeviceState(used, battery.tempC)
    }

    private fun updateDeviceState(ramUsed: Float, tempC: Float) {
        val (text, color) = when {
            tempC >= 43f || DeviceStatus.isThrottling(this) -> "Running hot" to Palette.RED
            ramUsed >= 0.85f -> "Memory is full" to Palette.AMBER
            ramUsed >= 0.75f -> "Boost recommended" to Palette.AMBER
            else -> "Device optimized" to Palette.GREEN
        }
        tvDevice.text = text
        deviceDot.backgroundTintList = ColorStateList.valueOf(color)
    }

    private fun showPing(ping: Int?) {
        if (ping == null) {
            gaugePing.show(0f, "--", "OFFLINE", Palette.RED)
        } else {
            gaugePing.show(
                max(0.08f, 1f - ping / 200f), "$ping", "MS",
                levelColor(ping.toFloat(), 100f, 150f, Palette.CYAN)
            )
        }
    }

    /** The normal colour while the value is fine, amber when it is getting high, red when too high. */
    private fun levelColor(value: Float, warn: Float, danger: Float, ok: Int): Int = when {
        value >= danger -> Palette.RED
        value >= warn -> Palette.AMBER
        else -> ok
    }

    private fun setStatus(text: String, dot: Int) {
        tvStatus.text = text
        statusDot.backgroundTintList = ColorStateList.valueOf(dot)
    }

    private fun measurePing(manual: Boolean) {
        if (pinging) return
        pinging = true
        if (manual) btnPing.text = "…"
        executor.execute {
            val ping = PingChecker.measure()
            runOnUiThread {
                pinging = false
                if (gone()) return@runOnUiThread
                btnPing.text = "Ping"
                showPing(ping)
                if (manual && !busy) {
                    setStatus(
                        if (ping == null) "No connection"
                        else "Ping $ping ms (${PingChecker.label(ping)})",
                        if (ping == null) Palette.RED else Palette.GREEN
                    )
                }
            }
        }
    }

    // ---- Boost mode ------------------------------------------------------------------

    private fun chooseMode(m: BoostMode) {
        if (busy || m == mode) return
        mode = m
        prefs.edit().putString(KEY_MODE, m.key).apply()
        styleModes()
        root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun styleModes() {
        for ((m, view) in modeViews) {
            val on = m == mode
            view.setBackgroundResource(if (on) R.drawable.bg_mode_selected else R.drawable.bg_mode_idle)
            val icon = (view as ViewGroup).getChildAt(0) as ImageView
            val texts = view.getChildAt(1) as ViewGroup
            val title = texts.getChildAt(0) as TextView
            val sub = texts.getChildAt(1) as TextView
            icon.imageTintList = ColorStateList.valueOf(if (on) Palette.TEXT else Palette.DIM)
            title.setTextColor(Palette.TEXT)
            sub.setTextColor(if (on) 0xFFD6ECFF.toInt() else Palette.DIM)
        }
        tvModeInfo.text = when (mode) {
            BoostMode.SMART -> "Clears once · mutes all but priority"
            BoostMode.PERFORMANCE -> "Clears twice · alarms only"
            BoostMode.BATTERY -> "Clears once · keeps notifications"
        }
    }

    private fun showModeHelp() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Boost modes")
            .setMessage(
                "Smart: stops background apps, then opens your game. Best for most phones.\n\n" +
                    "Performance: stops them twice (catches apps that restart) and mutes " +
                    "everything except alarms. A second slower.\n\n" +
                    "Battery Saver: one gentle clear, and leaves your notifications alone.\n\n" +
                    "SyncBoost frees memory so the game has more room. It can't raise FPS " +
                    "or cool the hardware, and no app can promise that."
            )
            .setPositiveButton("Got it", null)
            .show()
    }

    // ---- Advanced and About ----------------------------------------------------------

    private fun showAdvanced() {
        val labels = arrayOf(
            "Mute notifications while playing",
            "Check network before launch",
            "Open the game when boost finishes"
        )
        val keys = arrayOf(KEY_DND, KEY_NET, KEY_OPEN)
        val checked = BooleanArray(keys.size) { prefs.getBoolean(keys[it], true) }
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Advanced")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                prefs.edit().putBoolean(keys[which], isChecked).apply()
            }
            .setPositiveButton("Done", null)
        if (!DndController.hasAccess(this)) {
            builder.setNeutralButton("Allow muting") { _, _ -> DndController.openAccessSettings(this) }
        }
        builder.show()
    }

    private fun showAbout() {
        @Suppress("DEPRECATION")
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            ""
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("SyncBoost $version")
            .setMessage(
                "Finds your games automatically and frees memory before you play.\n\n" +
                    "Permissions it asks for: Internet and network state (for the ping " +
                    "test) and stopping background apps. Muting notifications only works " +
                    "if you allow it in Settings.\n\n" +
                    "No account, no ads, no tracking, nothing is uploaded."
            )
            .setPositiveButton("Close", null)
            .show()
    }

    // ---- Tools -----------------------------------------------------------------------

    private fun <T> runTask(label: String, work: () -> T, done: (T) -> String) {
        if (busy) return
        busy = true
        setStatus(label, Palette.AMBER)
        background.pulse()
        executor.execute {
            val value = work()
            runOnUiThread {
                if (gone()) return@runOnUiThread
                busy = false
                refreshGauges()
                setStatus(done(value), Palette.GREEN)
            }
        }
    }

    private fun toolClearRam() {
        runTask(
            "Clearing RAM…",
            { BoostEngine.boost(applicationContext, null, BoostMode.SMART) },
            { r ->
                if (r.freedMb > 0) "Freed ${r.freedMb} MB" else "RAM already clean"
            }
        )
    }

    private fun toolCoolDown() {
        runTask(
            "Easing the load…",
            { BoostEngine.boost(applicationContext, null, BoostMode.SMART) },
            { r ->
                val battery = DeviceStatus.battery(this)
                MaterialAlertDialogBuilder(this)
                    .setTitle("Cool down")
                    .setMessage(
                        ToolReports.coolText(
                            battery.tempC, DeviceStatus.isThrottling(this), r.freedMb
                        )
                    )
                    .setPositiveButton("Got it", null)
                    .show()
                String.format(Locale.US, "Battery %.0f°C", battery.tempC)
            }
        )
    }

    private fun toolNetwork() {
        runTask(
            "Testing network…",
            { PingChecker.measure() },
            { ping ->
                showPing(ping)
                MaterialAlertDialogBuilder(this)
                    .setTitle("Network")
                    .setMessage(ToolReports.networkText(ToolReports.connection(this), ping))
                    .setPositiveButton("Got it", null)
                    .show()
                if (ping == null) "No connection" else "Ping $ping ms (${PingChecker.label(ping)})"
            }
        )
    }

    private fun toolAntiLag() {
        if (!DndController.hasAccess(this)) {
            Toast.makeText(
                this, "Allow SyncBoost to mute notifications, then come back.", Toast.LENGTH_LONG
            ).show()
            DndController.openAccessSettings(this)
            return
        }
        DndController.set(this, !DndController.isOn(this), mode.dndFilter)
        refreshToolStates()
    }

    private fun toolStorage() {
        val info = ToolReports.storage()
        MaterialAlertDialogBuilder(this)
            .setTitle("Storage")
            .setMessage(ToolReports.storageText(info))
            .setPositiveButton("Got it", null)
            .setNeutralButton("Open storage") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(this, "Storage settings not available.", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun refreshToolStates() {
        val on = DndController.hasAccess(this) && DndController.isOn(this)
        toolLagLabel.text = if (on) "Anti-Lag on" else "Anti-Lag"
        toolLagLabel.setTextColor(if (on) Palette.GREEN else Palette.TEXT)
    }

    // ---- Boost & Play ----------------------------------------------------------------

    private fun play() {
        if (busy) return
        val game = games.getOrNull(selected) ?: return
        busy = true
        val boostMode = mode
        val checkNet = prefs.getBoolean(KEY_NET, true)

        setStatus("Boosting ${game.label}…", Palette.AMBER)
        btnPlay.showProgress("CLEARING RAM", 0.55f, 1400)
        background.setBoosting(true)
        background.pulse()
        btnPlay.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)

        executor.execute {
            val result = BoostEngine.boost(applicationContext, game.packageName, boostMode)
            runOnUiThread {
                if (gone()) return@runOnUiThread
                refreshGauges() // the RAM ring drops here
                if (checkNet) btnPlay.showProgress("CHECKING NETWORK", 0.9f, 900)
                else btnPlay.showProgress("FINISHING", 0.9f, 400)
            }

            val ping = if (checkNet) PingChecker.measure() else null
            runOnUiThread {
                if (gone()) return@runOnUiThread
                if (checkNet) showPing(ping)
                setStatus(buildSummary(result, ping, checkNet), Palette.GREEN)
                btnPlay.showProgress("READY", 1f, 280)
                background.pulse()
                root.postDelayed({ finishPlay(game, boostMode) }, 520)
            }
        }
    }

    private fun finishPlay(game: GameApp, boostMode: BoostMode) {
        busy = false
        background.setBoosting(false)
        btnPlay.showIdle()
        if (gone()) return
        if (!prefs.getBoolean(KEY_OPEN, true)) return
        // If the user left the app while it was boosting, don't pop the game open later.
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        launch(game, boostMode)
    }

    private fun buildSummary(result: BoostEngine.Result, ping: Int?, checkedNet: Boolean): String {
        val parts = mutableListOf<String>()
        parts.add(if (result.freedMb > 0) "Freed ${result.freedMb} MB" else "RAM already clean")
        if (checkedNet) {
            parts.add(if (ping == null) "No connection" else "Ping $ping ms (${PingChecker.label(ping)})")
        }
        if (DeviceStatus.isThrottling(this)) parts.add("Phone is hot")
        return parts.joinToString(" · ")
    }

    private fun launch(game: GameApp, boostMode: BoostMode) {
        // Mute notifications first, if the user allowed it and it is switched on.
        if (boostMode.silences && prefs.getBoolean(KEY_DND, true) && DndController.hasAccess(this)) {
            DndController.set(this, true, boostMode.dndFilter)
            refreshToolStates()
        }
        prefs.edit().putString(KEY_LAST, game.packageName).apply()
        if (!GameLauncher.launch(this, game.packageName)) {
            Toast.makeText(this, "Couldn't open ${game.label}.", Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val TICK_MS = 3000L
        const val KEY_LAST = "last_game"
        const val KEY_MODE = "mode"
        const val KEY_DND = "opt_dnd"
        const val KEY_NET = "opt_net"
        const val KEY_OPEN = "opt_open"
        val STROKE_IDLE = 0x40FFFFFF
    }
}
