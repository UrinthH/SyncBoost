package com.syncboost.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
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
    private lateinit var carouselFrame: View
    private lateinit var recycler: RecyclerView
    private lateinit var gaugeRam: StatBar
    private lateinit var gaugeHeat: StatBar
    private lateinit var gaugeBattery: StatBar
    private lateinit var gaugePing: StatBar
    private lateinit var spark: SparkView
    private lateinit var dots: PageDots
    private lateinit var tvGameName: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvDevice: TextView
    private lateinit var tvRamDetail: TextView
    private lateinit var tvModeInfo: TextView
    private lateinit var statusDot: View
    private lateinit var bracket: BracketView
    private lateinit var lagDot: View
    private lateinit var tvLagState: TextView
    private lateinit var tvLagInfo: TextView
    private lateinit var deviceDot: View
    private lateinit var btnPlay: BoostButton
    private lateinit var btnPing: MaterialButton
    private lateinit var toolLagLabel: TextView
    private lateinit var modeViews: Map<BoostMode, View>

    private val layoutManager by lazy {
        LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
    }
    private val snapHelper = LinearSnapHelper()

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
    private var lastPing: Int? = null
    private var pingKnown = false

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
        carouselFrame = findViewById(R.id.carouselFrame)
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
        bracket = findViewById(R.id.bracket)
        lagDot = findViewById(R.id.lagDot)
        tvLagState = findViewById(R.id.tvLagState)
        tvLagInfo = findViewById(R.id.tvLagInfo)
        btnPlay = findViewById(R.id.btnPlay)
        btnPing = findViewById(R.id.btnPing)
        modeViews = mapOf(
            BoostMode.SMART to findViewById<View>(R.id.modeSmart),
            BoostMode.PERFORMANCE to findViewById<View>(R.id.modePerformance),
            BoostMode.BATTERY to findViewById<View>(R.id.modeBattery)
        )
        toolLagLabel = (findViewById<ViewGroup>(R.id.toolLag).getChildAt(1)) as TextView

        leftPanel.background = HudDrawable(this)
        rightPanel.background = HudDrawable(this)
        toolbar.background = HudDrawable(this, tick = false)
        // A previous guard may have been killed with sync paused: put the setting back.
        if (!GameGuardService.active) SyncPause.restore(this)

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
        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettings() }
        findViewById<View>(R.id.btnModeHelp).setOnClickListener { showModeHelp() }

        findViewById<View>(R.id.toolClear).setOnClickListener { toolClearRam() }
        findViewById<View>(R.id.toolNet).setOnClickListener { toolNetwork() }
        findViewById<View>(R.id.toolAudio).setOnClickListener { toolAudio() }
        findViewById<View>(R.id.toolLag).setOnClickListener { toolAntiLag() }
        findViewById<View>(R.id.toolStorage).setOnClickListener { toolStorage() }
        findViewById<View>(R.id.toolConfig).setOnClickListener { toolConfig() }

        gaugePing.show(0f, "--", "PING", Palette.GREY)
        setStatus("Ready to boost", Palette.BLUE)

        prepareEntrance()
        root.post { playEntrance() }
    }

    override fun onResume() {
        super.onResume()
        background.startCruise()
        root.removeCallbacks(ticker)
        ticker.run()
        refreshToolStates()
        loadGames()
        measurePing(manual = false)
    }

    override fun onPause() {
        // Stop drawing while the screen isn't visible (for example, while the game is open).
        background.stopCruise()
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

    /** The UI stays compact on big screens: the game row never grows past a fixed height. */
    private fun sizePanels() {
        val cap = (150 * resources.displayMetrics.density).toInt()
        carouselFrame.doOnLayout {
            if (it.height > cap) {
                val lp = it.layoutParams as android.widget.LinearLayout.LayoutParams
                lp.height = cap
                lp.weight = 0f
                it.layoutParams = lp
            }
        }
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
        recycler.visibility = if (empty) View.INVISIBLE else View.VISIBLE
        btnPlay.isEnabled = !empty
        tvGameName.text = ""
        dots.set(found.size, 0)
        bracket.visibility = if (empty) View.GONE else bracket.visibility
        if (empty) {
            recycler.adapter = null
            return
        }

        recycler.doOnLayout {
            val maxItem = (84 * resources.displayMetrics.density).toInt()
            val itemSize = (it.height * 0.62f).toInt().coerceIn(1, maxItem)
            val gap = (itemSize * 0.16f).toInt()
            // Padding on both sides lets the first and last game slide into the middle.
            val pad = ((it.width - itemSize) / 2 - gap).coerceAtLeast(0)
            // Top and bottom padding keeps the cards in the middle of the row, with room to grow.
            val padV = ((it.height - itemSize) / 2).coerceAtLeast(0)
            it.setPadding(pad, padV, pad, padV)

            // The target-lock brackets frame the game in the middle (it is scaled up to 1.22x).
            val box = (itemSize * 1.22f + 10 * resources.displayMetrics.density).toInt()
            bracket.layoutParams = (bracket.layoutParams as ViewGroup.LayoutParams).also { lp ->
                lp.width = box
                lp.height = box
            }
            bracket.visibility = View.VISIBLE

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

    /** The game in the middle is bigger, brighter, outlined in blue and is outlined in blue. */
    private fun updateCarouselLook() {
        val center = recycler.width / 2f
        for (i in 0 until recycler.childCount) {
            val child = recycler.getChildAt(i)
            val childCenter = (child.left + child.right) / 2f
            val distance = abs(childCenter - center) / (child.width * 1.4f)
            val t = (1f - distance).coerceIn(0f, 1f)
            val scale = 0.78f + 0.44f * t
            child.scaleX = scale
            child.scaleY = scale
            child.alpha = 0.42f + 0.58f * t
            (child as? MaterialCardView)?.setStrokeColor(
                ColorUtils.blendARGB(STROKE_IDLE, Palette.BLUE, t * t)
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
            String.format(Locale.US, "%.0f°C", battery.tempC), "HEAT",
            levelColor(battery.tempC, 39f, 43f, Palette.GREEN)
        )

        val pct = battery.percent.coerceIn(0, 100)
        gaugeBattery.show(
            pct / 100f, "$pct%", "BATTERY",
            if (pct < 20 && !battery.charging) Palette.RED else Palette.GREEN
        )

        updateDeviceState(used, battery.tempC)
        updateLagWatch()
    }

    /** The Lag Watch panel: what could make a game stutter right now. */
    private fun updateLagWatch() {
        val r = LagWatch.read(this, lastPing, pingKnown, mode == BoostMode.PERFORMANCE)
        val color = when (r.level) {
            LagWatch.Level.SMOOTH -> Palette.GREEN
            LagWatch.Level.WATCH -> Palette.AMBER
            LagWatch.Level.LAG -> Palette.RED
        }
        tvLagState.text = r.title
        lagDot.backgroundTintList = ColorStateList.valueOf(color)
        tvLagInfo.text = r.lines.joinToString("\n")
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
            gaugePing.show(0f, "--", "PING", Palette.RED)
        } else {
            gaugePing.show(
                max(0.08f, 1f - ping / 200f), "$ping ms", "PING",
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
                lastPing = ping
                pingKnown = true
                showPing(ping)
                updateLagWatch()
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
            val group = view as ViewGroup
            val title = group.getChildAt(0) as TextView
            val sub = group.getChildAt(1) as TextView
            title.setTextColor(if (on) Palette.TEXT else Palette.DIM)
            sub.setTextColor(if (on) 0xFFD6ECFF.toInt() else Palette.GREY)
        }
        tvModeInfo.text = when (mode) {
            BoostMode.SMART -> "Clears once · mutes all but priority"
            BoostMode.PERFORMANCE -> "Clears twice · alarms only · strict Lag Watch"
            BoostMode.BATTERY -> "Clears once · keeps notifications"
        }
    }

    private fun showModeHelp() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Boost modes")
            .setMessage(
                "Smart: clears background apps and, with the force-stop helper on, force-stops " +
                    "your running apps, then opens your game.\n\n" +
                    "Performance: does it twice (catches apps that restart) and mutes " +
                    "everything except alarms. A second slower.\n\n" +
                    "Battery Saver: one gentle clear, no force-stop, notifications left alone.\n\n" +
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
            "Open the game when boost finishes",
            "Keep SyncBoost running while I play (guard)",
            "Pause background sync while I play"
        )
        val keys = arrayOf(KEY_DND, KEY_NET, KEY_OPEN, BoostFlow.KEY_GUARD, KEY_SYNC)
        val checked = BooleanArray(keys.size) { prefs.getBoolean(keys[it], true) }
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Advanced")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                prefs.edit().putBoolean(keys[which], isChecked).apply()
            }
            .setPositiveButton("Done", null)
        builder.setNeutralButton("Setup") { _, _ -> showSetup() }
        builder.show()
    }

    private fun showSettings() {
        val items = mutableListOf("Setup and permissions", "Options", "About")
        if (GameGuardService.active) items.add(0, "Stop the game guard")
        MaterialAlertDialogBuilder(this)
            .setTitle("Settings")
            .setItems(items.toTypedArray()) { _, which ->
                when (items[which]) {
                    "Stop the game guard" -> {
                        GameGuardService.stop(this)
                        setStatus("Guard stopped", Palette.BLUE)
                    }
                    "Setup and permissions" -> showSetup()
                    "Options" -> showAdvanced()
                    else -> showAbout()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun mark(on: Boolean) = if (on) "On" else "Off"

    /** One list for every permission SyncBoost can use, with its state. Tap a row to change it. */
    private fun showSetup() {
        val rows = listOf(
            "Force-stop helper: " + when {
                !HelperLink.installed(this) -> "Not installed"
                SetupStatus.forceStopHelper(this) -> "On"
                else -> "Installed, turned off"
            },
            "Usage access: ${mark(SetupStatus.usageAccess(this))}",
            "Keep running in background: ${mark(SetupStatus.batteryUnrestricted(this))}",
            "Notifications: ${mark(SetupStatus.notifications(this))}",
            "Mute notifications while playing: ${mark(DndController.hasAccess(this))}"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("Setup and permissions")
            .setItems(rows.toTypedArray()) { _, which ->
                when (which) {
                    0 -> explainHelper()
                    1 -> openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                    2 -> askBatteryExemption()
                    3 -> askNotifications()
                    else -> DndController.openAccessSettings(this)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun explainHelper() {
        if (!HelperLink.installed(this)) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Force-stop helper")
                .setMessage(
                    "Android doesn't let an app force-stop other apps, and Google Play Protect " +
                        "blocks any app that asks to do it by itself. So it lives in a small " +
                        "separate app, SyncBoost Helper, and SyncBoost works fine without it.\n\n" +
                        "To add it, install helper-debug.apk from the same download as this app. " +
                        "Play Protect may block it. If it does, turn off \"Scan apps with Play " +
                        "Protect\" in the Play Store (profile picture, Play Protect, the gear), " +
                        "install it, then turn Play Protect back on."
                )
                .setPositiveButton("Got it", null)
                .show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Force-stop helper")
            .setMessage(
                "When you press Boost & Play, the helper opens each running app's App info page " +
                    "and taps the system's Force stop button, then opens your game. It only " +
                    "touches Settings screens and does nothing else.\n\n" +
                    "Turn on \"SyncBoost Helper\" in Accessibility. If Android says the setting " +
                    "is restricted, open the helper's App info, tap the three dots at the top " +
                    "right, choose \"Allow restricted settings\", then try again."
            )
            .setPositiveButton("Open Accessibility") { _, _ ->
                openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            }
            .setNeutralButton("Helper App info") { _, _ ->
                openSettings(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", HelperLink.PACKAGE, null)
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openSettings(action: String, data: android.net.Uri? = null) {
        try {
            val intent = Intent(action)
            if (data != null) intent.data = data
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "This screen isn't available on your phone.", Toast.LENGTH_LONG).show()
        }
    }

    private fun askBatteryExemption() {
        if (SetupStatus.batteryUnrestricted(this)) {
            Toast.makeText(this, "Already allowed.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.fromParts("package", packageName, null)
                )
            )
        } catch (e: ActivityNotFoundException) {
            openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !SetupStatus.notifications(this)) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 5)
        } else {
            try {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(this, "This screen isn't available on your phone.", Toast.LENGTH_LONG).show()
            }
        }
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
                    "Always on: Internet and network state (ping test), stopping background " +
                    "apps, and a notification while the game guard runs.\n\n" +
                    "Only if you turn them on in Settings: usage access " +
                    "(to know which apps ran recently), unrestricted battery, and muting " +
                    "notifications.\n\n" +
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

    private fun toolAudio() {
        val route = AudioReport.route(this)
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Earphone delay")
            .setMessage(AudioReport.text(this, route))
            .setPositiveButton("Got it", null)
        if (route.kind == AudioReport.Kind.BLUETOOTH) {
            builder.setNeutralButton("Developer options") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(
                        this,
                        "Turn on Developer options first: Settings, About phone, tap Build number 7 times.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            builder.setNegativeButton("Bluetooth") { _, _ -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
        }
        builder.show()
    }

    private fun toolConfig() {
        val game = games.getOrNull(selected)
        if (game == null) {
            Toast.makeText(this, "Pick a game first.", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent(this, ConfigActivity::class.java)
                .putExtra(ConfigActivity.EXTRA_PKG, game.packageName)
                .putExtra(ConfigActivity.EXTRA_LABEL, game.label)
        )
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
        toolLagLabel.setTextColor(if (on) Palette.GREEN else Palette.DIM)
    }

    // ---- Boost & Play ----------------------------------------------------------------

    private fun play() {
        if (busy) return
        val game = games.getOrNull(selected) ?: return

        // First time: offer the one-time setup that lets Boost & Play force-stop running apps.
        if (!SetupStatus.forceStopHelper(this) && !prefs.getBoolean(KEY_SETUP_ASKED, false)) {
            prefs.edit().putBoolean(KEY_SETUP_ASKED, true).apply()
            MaterialAlertDialogBuilder(this)
                .setTitle("Force-stop running apps?")
                .setMessage(
                    "Boost & Play can force-stop the apps you have open before it starts your " +
                        "game. That needs the optional SyncBoost Helper app. Without it, SyncBoost " +
                        "still clears background apps, just less thoroughly."
                )
                .setPositiveButton("Set up") { _, _ -> showSetup() }
                .setNegativeButton("Skip") { _, _ -> play() }
                .show()
            return
        }

        busy = true
        val boostMode = mode
        val checkNet = prefs.getBoolean(KEY_NET, true)
        val openGame = prefs.getBoolean(KEY_OPEN, true)
        val useHelper = boostMode != BoostMode.BATTERY && SetupStatus.forceStopHelper(this)

        // Keeps SyncBoost alive in the background while the game runs, and watches for stutter.
        if (prefs.getBoolean(BoostFlow.KEY_GUARD, true)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !SetupStatus.notifications(this)) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 5)
            }
            GameGuardService.start(
                this, game.packageName, game.label,
                strict = boostMode == BoostMode.PERFORMANCE,
                pauseSync = boostMode != BoostMode.BATTERY && prefs.getBoolean(KEY_SYNC, true)
            )
        }

        setStatus("Boosting ${game.label}…", Palette.AMBER)
        btnPlay.showProgress("Clearing RAM", 0.5f, 1400)
        background.setBoosting(true)
        background.pulse()
        btnPlay.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)

        executor.execute {
            val result = BoostEngine.boost(applicationContext, game.packageName, boostMode)
            runOnUiThread {
                if (gone()) return@runOnUiThread
                refreshGauges() // the RAM ring drops here
                if (checkNet) btnPlay.showProgress("Checking network", 0.8f, 900)
                else btnPlay.showProgress("Finishing", 0.8f, 400)
            }

            val ping = if (checkNet) PingChecker.measure() else null
            val toStop = if (useHelper) BoostFlow.candidates(applicationContext, game.packageName) else emptyList()
            runOnUiThread {
                if (gone()) return@runOnUiThread
                if (checkNet) showPing(ping)
                setStatus(buildSummary(result, ping, checkNet), Palette.GREEN)
                btnPlay.showProgress("Ready", 1f, 280)
                background.pulse()
                root.postDelayed({ finishPlay(game, boostMode, toStop, openGame) }, 520)
            }
        }
    }

    private fun finishPlay(game: GameApp, boostMode: BoostMode, toStop: List<String>, openGame: Boolean) {
        busy = false
        background.setBoosting(false)
        btnPlay.showIdle()
        if (gone()) return
        // If the user left the app while it was boosting, don't pop the game open later.
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return

        if (toStop.isNotEmpty() && SetupStatus.forceStopHelper(this)) {
            setStatus("Stopping ${toStop.size} apps…", Palette.AMBER)
            // The helper force-stops the apps, then opens the game (or brings SyncBoost back).
            BoostFlow.prepareLaunch(applicationContext, game.packageName, boostMode)
            HelperLink.run(applicationContext, toStop, game.packageName, game.label, openGame)
            return
        }
        if (openGame) launch(game, boostMode)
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
        if (!BoostFlow.launchGame(this, game.packageName, boostMode)) {
            Toast.makeText(this, "Couldn't open ${game.label}.", Toast.LENGTH_LONG).show()
        }
        refreshToolStates()
    }

    private companion object {
        const val TICK_MS = 3000L
        const val KEY_LAST = "last_game"
        const val KEY_MODE = "mode"
        const val KEY_DND = "opt_dnd"
        const val KEY_NET = "opt_net"
        const val KEY_SYNC = "opt_sync"
        const val KEY_OPEN = "opt_open"
        const val KEY_SETUP_ASKED = "setup_asked"
        val STROKE_IDLE = 0x40FFFFFF
    }
}
