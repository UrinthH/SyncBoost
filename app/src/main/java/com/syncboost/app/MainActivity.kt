package com.syncboost.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The home screen. Top: a bar with live rings and readings. Middle: your games on a stage
 * (swipe to pick one), with the Start button, mode and tools on the selected card. Games are
 * detected automatically.
 */
class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("syncboost", Context.MODE_PRIVATE) }

    private lateinit var root: View
    private lateinit var content: View
    private lateinit var background: BoostBackgroundView
    private lateinit var tray: View
    private lateinit var carouselFrame: FrameLayout
    private lateinit var recycler: RecyclerView
    private lateinit var stage: StageView
    private lateinit var infoPanel: SlantFrame
    private lateinit var btnMore: View
    private lateinit var ringRam: RingStat
    private lateinit var ringHeat: RingStat
    private lateinit var ringBatt: RingStat
    private lateinit var ringStorage: RingStat
    private lateinit var tvStatRam: TextView
    private lateinit var tvStatPing: TextView
    private lateinit var tvStatNet: TextView
    private lateinit var tvStatLag: TextView
    private lateinit var dots: PageDots
    private lateinit var tvGameName: TextView
    private lateinit var tvSub: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var btnPlay: BoostButton
    private lateinit var toolLagLabel: TextView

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
    private var lag: LagWatch.Reading? = null
    private var statusUntil = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Fullscreen.enter(this)

        root = findViewById(R.id.root)
        content = findViewById(R.id.content)
        background = findViewById(R.id.boostBackground)
        tray = findViewById(R.id.tray)
        carouselFrame = findViewById(R.id.carouselFrame)
        recycler = findViewById(R.id.recycler)
        stage = findViewById(R.id.stage)
        infoPanel = findViewById(R.id.infoPanel)
        btnMore = findViewById(R.id.btnMore)
        ringRam = findViewById(R.id.ringRam)
        ringHeat = findViewById(R.id.ringHeat)
        ringBatt = findViewById(R.id.ringBatt)
        ringStorage = findViewById(R.id.ringStorage)
        tvStatRam = findViewById(R.id.tvStatRam)
        tvStatPing = findViewById(R.id.tvStatPing)
        tvStatNet = findViewById(R.id.tvStatNet)
        tvStatLag = findViewById(R.id.tvStatLag)
        dots = findViewById(R.id.dots)
        tvGameName = findViewById(R.id.tvGameName)
        tvSub = findViewById(R.id.tvSub)
        tvEmpty = findViewById(R.id.tvEmpty)
        btnPlay = findViewById(R.id.btnPlay)
        toolLagLabel = findViewById(R.id.toolLag)

        tray.background = TrayDrawable(this)
        infoPanel.showEdge = false
        infoPanel.setFill(0xF0B8281A.toInt(), 0xF0F06A1C.toInt())
        // A previous guard may have been killed with sync paused: put the setting back.
        if (!GameGuardService.active) SyncPause.restore(this)

        applyInsets()
        setUpCarousel()

        mode = BoostMode.fromKey(prefs.getString(KEY_MODE, null))

        btnPlay.isEnabled = false
        btnPlay.setOnClickListener { play() }
        btnMore.setOnClickListener { showModePicker() }
        findViewById<View>(R.id.statPing).setOnClickListener { measurePing(manual = true) }
        findViewById<View>(R.id.statLag).setOnClickListener { showLagDetails() }
        findViewById<View>(R.id.btnMinimize).setOnClickListener { moveTaskToBack(true) }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettings() }

        findViewById<View>(R.id.toolClear).setOnClickListener { toolClearRam() }
        findViewById<View>(R.id.toolNet).setOnClickListener { toolNetwork() }
        findViewById<View>(R.id.toolAudio).setOnClickListener { toolAudio() }
        findViewById<View>(R.id.toolVolume).setOnClickListener { toolVolume() }
        findViewById<View>(R.id.toolVoice).setOnClickListener { toolVoice() }
        findViewById<View>(R.id.toolPanel).setOnClickListener { toolPanel() }
        toolLagLabel.setOnClickListener { toolAntiLag() }
        findViewById<View>(R.id.toolStorage).setOnClickListener { toolStorage() }
        findViewById<View>(R.id.toolConfig).setOnClickListener { toolConfig() }

        tvSub.text = idleSub()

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

    // ---- Entrance animation ----------------------------------------------------------

    private fun prepareEntrance() {
        val d = resources.displayMetrics.density
        tray.alpha = 0f
        tray.translationY = -30f * d
        carouselFrame.alpha = 0f
        carouselFrame.translationY = 24f * d
        dots.alpha = 0f
    }

    private fun playEntrance() {
        var delay = 80L
        for (v in listOf(tray, carouselFrame, dots)) {
            v.animate()
                .alpha(1f).translationX(0f).translationY(0f)
                .setStartDelay(delay).setDuration(560)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
            delay += 110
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
        stage.visibility = if (empty) View.INVISIBLE else View.VISIBLE
        infoPanel.visibility = if (empty) View.INVISIBLE else View.VISIBLE
        btnMore.visibility = if (empty) View.INVISIBLE else View.VISIBLE
        btnPlay.isEnabled = !empty
        tvGameName.text = ""
        dots.set(found.size, 0)
        if (empty) {
            recycler.adapter = null
            return
        }

        recycler.doOnLayout {
            val d = resources.displayMetrics.density
            val frameW = it.width
            val frameH = it.height

            // One big card in the middle; its height is capped so it stays a compact size.
            var cardH = min(frameH * 0.60f, 172f * d).toInt()
            var cardW = (cardH * 1.7f).toInt()
            if (cardW > frameW * 0.5f) {
                cardW = (frameW * 0.5f).toInt()
                cardH = (cardW / 1.7f).toInt()
            }
            val panelH = (cardH * 0.44f).toInt()
            // The card plus the platform under it, centred a little above the middle.
            val groupH = cardH + (32f * d).toInt()
            val padV = ((frameH - groupH) * 0.45f).toInt().coerceAtLeast(0)
            val gap = (cardW * 0.05f).toInt()
            // Padding on both sides lets the first and last game slide into the middle.
            val pad = ((frameW - cardW) / 2 - gap).coerceAtLeast(0)
            it.setPadding(pad, padV, pad, 0)

            val cardLeft = (frameW - cardW) / 2
            stage.setCard(frameW / 2f, padV.toFloat(), cardW.toFloat(), cardH.toFloat())

            // The info panel sits on the bottom of the selected card. Its width is worked out so
            // its slanted sides continue the card's own sides.
            val panelW = (cardW - SlantFrame.SLOPE * (cardH - panelH)).toInt()
            infoPanel.layoutParams = FrameLayout.LayoutParams(
                panelW, panelH, Gravity.TOP or Gravity.START
            ).apply {
                leftMargin = cardLeft
                topMargin = padV + cardH - panelH
            }
            val moreSize = (22f * d).toInt()
            btnMore.layoutParams = FrameLayout.LayoutParams(
                moreSize, moreSize, Gravity.TOP or Gravity.START
            ).apply {
                leftMargin = cardLeft + cardW - moreSize - (12f * d).toInt()
                topMargin = padV + (9f * d).toInt()
            }

            recycler.adapter = GameAdapter(games, cardW, cardH, gap) { pos -> onGameTapped(pos) }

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

    /** The card in the middle is full size and lit; the others are smaller and turn away. */
    private fun updateCarouselLook() {
        val center = recycler.width / 2f
        for (i in 0 until recycler.childCount) {
            val child = recycler.getChildAt(i)
            val offset = (child.left + child.right) / 2f - center
            val distance = abs(offset) / (child.width * 1.1f)
            val t = (1f - distance).coerceIn(0f, 1f)
            val scale = 0.64f + 0.36f * t
            child.scaleX = scale
            child.scaleY = scale
            child.alpha = 0.55f + 0.45f * t
            // Left cards turn their right side away, right cards their left side.
            child.rotationY = (if (offset < 0f) -1f else 1f) * 30f * (1f - t)
            (child as? SlantFrame)?.setLevel(t * t)
            child.findViewById<View>(R.id.gameLabel)?.alpha = 1f - t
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

    // ---- Top bar and status ----------------------------------------------------------

    private fun refreshGauges() {
        val ram = DeviceStatus.ram(this)
        val used = if (ram.totalMb > 0) 1f - ram.availMb.toFloat() / ram.totalMb else 0f
        ringRam.show(
            used, "${(used * 100f).roundToInt()}%", "RAM",
            levelColor(used, 0.75f, 0.90f, Palette.ACCENT)
        )
        tvStatRam.text = String.format(Locale.US, "%.1f GB free", ram.availMb / 1024f)

        val battery = DeviceStatus.battery(this)
        ringHeat.show(
            (battery.tempC - 25f) / 25f,
            String.format(Locale.US, "%.0f°", battery.tempC), "HEAT",
            levelColor(battery.tempC, 39f, 43f, Palette.ACCENT)
        )

        val pct = battery.percent.coerceIn(0, 100)
        ringBatt.show(
            pct / 100f, "$pct%", "BATT",
            if (pct < 20 && !battery.charging) Palette.RED else Palette.ACCENT
        )

        val storage = ToolReports.storage()
        ringStorage.show(
            storage.usedFraction, "${(storage.usedFraction * 100f).roundToInt()}%", "DISK",
            levelColor(storage.usedFraction, 0.85f, 0.95f, Palette.ACCENT)
        )

        tvStatNet.text = ToolReports.connection(this)
        updateLagWatch()
    }

    /** Lag Watch: what could make a game stutter right now. */
    private fun updateLagWatch() {
        val r = LagWatch.read(this, lastPing, pingKnown, mode == BoostMode.PERFORMANCE)
        lag = r
        tvStatLag.text = r.title
        tvStatLag.setTextColor(
            when (r.level) {
                LagWatch.Level.SMOOTH -> Palette.GREEN
                LagWatch.Level.WATCH -> Palette.AMBER
                LagWatch.Level.LAG -> Palette.RED
            }
        )
        if (SystemClock.uptimeMillis() >= statusUntil) tvSub.text = idleSub()
    }

    private fun modeName() = when (mode) {
        BoostMode.SMART -> "Smart boost"
        BoostMode.PERFORMANCE -> "Performance"
        BoostMode.BATTERY -> "Battery saver"
    }

    private fun idleSub() = "${modeName()} · ${lag?.title ?: "Ready"}"

    private fun showPing(ping: Int?) {
        tvStatPing.text = if (ping == null) "Offline" else "$ping ms"
        tvStatPing.setTextColor(
            if (ping == null) Palette.RED else levelColor(ping.toFloat(), 100f, 150f, Palette.TEXT)
        )
    }

    /** The normal colour while the value is fine, amber when it is getting high, red when too high. */
    private fun levelColor(value: Float, warn: Float, danger: Float, ok: Int): Int = when {
        value >= danger -> Palette.RED
        value >= warn -> Palette.AMBER
        else -> ok
    }

    /** Shows [text] under the game name for a few seconds. [tone] is Palette.RED for problems. */
    private fun setStatus(text: String, tone: Int) {
        tvSub.text = text
        tvSub.setTextColor(if (tone == Palette.RED) 0xFFFFE08A.toInt() else 0xFFFFE9D6.toInt())
        statusUntil = SystemClock.uptimeMillis() + 7000
        tvSub.removeCallbacks(restoreSub)
        tvSub.postDelayed(restoreSub, 7100)
    }

    private val restoreSub = Runnable {
        if (SystemClock.uptimeMillis() >= statusUntil && !busy) {
            tvSub.setTextColor(0xFFFFE9D6.toInt())
            tvSub.text = idleSub()
        }
    }

    private fun measurePing(manual: Boolean) {
        if (pinging) return
        pinging = true
        if (manual) tvStatPing.text = "…"
        executor.execute {
            val ping = PingChecker.measure()
            runOnUiThread {
                pinging = false
                if (gone()) return@runOnUiThread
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

    private fun showLagDetails() {
        val r = LagWatch.read(this, lastPing, pingKnown, mode == BoostMode.PERFORMANCE)
        val advice = when (r.level) {
            LagWatch.Level.SMOOTH ->
                "Nothing here is likely to make the game stutter. SyncBoost keeps watching while you play."
            else ->
                "Low memory: tap Clear RAM. Heat: take the case off, stop charging while you play " +
                    "and lower the brightness. Slow network: move closer to the router."
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Lag Watch: ${r.title}")
            .setMessage(
                r.lines.joinToString("\n") + "\n\n" + advice + "\n\n" +
                    "Android doesn't let an app read a game's frame rate, so SyncBoost watches " +
                    "the things that cause stutter instead."
            )
            .setPositiveButton("Got it", null)
            .show()
    }

    // ---- Boost mode ------------------------------------------------------------------

    private fun chooseMode(m: BoostMode) {
        if (busy || m == mode) return
        mode = m
        prefs.edit().putString(KEY_MODE, m.key).apply()
        tvSub.text = idleSub()
        root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun showModePicker() {
        val modes = BoostMode.values()
        val labels = arrayOf(
            "Smart: recommended",
            "Performance: deepest cleanup",
            "Battery saver: gentle, longer play"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("Boost mode")
            .setSingleChoiceItems(labels, modes.indexOf(mode)) { dialog, which ->
                chooseMode(modes[which])
                dialog.dismiss()
            }
            .setNeutralButton("What do they do?") { _, _ -> showModeHelp() }
            .setNegativeButton("Close", null)
            .show()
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
            "Pause background sync while I play",
            "Show the game panel while I play"
        )
        val keys = arrayOf(KEY_DND, KEY_NET, KEY_OPEN, BoostFlow.KEY_GUARD, KEY_SYNC, BoostFlow.KEY_PANEL)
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
                        setStatus("Guard stopped", Palette.ACCENT)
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
            "Game panel (display over other apps): ${mark(SetupStatus.overlay(this))}",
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
                    4 -> askOverlay()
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

    private fun askOverlay() {
        if (SetupStatus.overlay(this)) {
            Toast.makeText(this, "Already allowed.", Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Game panel")
            .setMessage(
                "The game panel is a small button that floats over your game. Tap it to see " +
                    "Lag Watch and use Clear RAM, Volume and Mute without leaving the game. " +
                    "Android needs your permission to show something over other apps. " +
                    "SyncBoost only draws that one button and panel."
            )
            .setPositiveButton("Allow") { _, _ ->
                openSettings(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.fromParts("package", packageName, null)
                )
            }
            .setNegativeButton("Not now", null)
            .show()
    }

    /** Shows or hides the panel now, so you can see it without starting a game. */
    private fun toolPanel() {
        if (!SetupStatus.overlay(this)) {
            askOverlay()
            return
        }
        if (GamePanel.shown) {
            GamePanel.hide()
            setStatus("Game panel hidden", Palette.AMBER)
        } else {
            GamePanel.show(applicationContext, games.getOrNull(selected)?.packageName ?: "")
            setStatus("Game panel is floating. Open any app to see it.", Palette.GREEN)
        }
    }

    private fun radios(labels: List<String>, checked: Int, onPick: (Int) -> Unit): RadioGroup {
        val group = RadioGroup(this)
        for ((i, label) in labels.withIndex()) {
            group.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = label
                isChecked = i == checked
                setOnClickListener { onPick(i) }
            })
        }
        return group
    }

    private fun toolVolume() {
        val d = resources.displayMetrics.density
        val levels = AudioBoost.Level.values()
        val tunes = AudioBoost.Tune.values()
        var level = AudioBoost.level(this)
        var tune = AudioBoost.tune(this)

        val status = TextView(this).apply {
            setTextColor(Palette.DIM)
            textSize = 12f
            setPadding(0, (10 * d).toInt(), 0, 0)
        }
        fun commit() {
            AudioBoost.apply(this, level, tune)
            status.text = AudioBoost.statusText(this)
        }
        fun label(text: String) = TextView(this).apply {
            this.text = text
            setTextColor(Palette.ACCENT_LIGHT)
            textSize = 12f
            setPadding(0, (8 * d).toInt(), 0, (2 * d).toInt())
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * d).toInt(), (4 * d).toInt(), (24 * d).toInt(), 0)
            addView(label("VOLUME"))
            addView(radios(levels.map { it.label }, level.ordinal) { level = levels[it]; commit() })
            addView(label("SOUND"))
            addView(radios(tunes.map { it.label }, tune.ordinal) { tune = tunes[it]; commit() })
            addView(status)
        }
        status.text = AudioBoost.statusText(this)
        val scroll = android.widget.ScrollView(this).apply { addView(box) }
        MaterialAlertDialogBuilder(this)
            .setTitle("Volume and sound")
            .setView(scroll)
            .setPositiveButton("Done", null)
            .setNeutralButton("Heads up") { _, _ ->
                MaterialAlertDialogBuilder(this)
                    .setTitle("Heads up")
                    .setMessage(
                        "Start on Low. Loud sound can damage your hearing and small speakers, " +
                            "and High can crackle. Pick a level, then play music to hear it right " +
                            "away. It turns on with your game and off when the guard stops. " +
                            "Some phones and games ignore this kind of effect, and then SyncBoost " +
                            "says so instead of pretending."
                    )
                    .setPositiveButton("Got it", null)
                    .show()
            }
            .show()
    }

    private var recording: ShortArray? = null

    private fun toolVoice() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Voice changer")
            .setMessage(
                "Record 4 seconds, then pick a voice to hear it back on your phone or earphones. " +
                    "Android doesn't let one app change your voice inside another app's voice " +
                    "chat, so this can't change how teammates hear you in PUBG. It is for trying " +
                    "voices. Nothing is saved or sent anywhere."
            )
            .setPositiveButton("Record") { _, _ -> startRecording() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun startRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Recording…")
            .setMessage("Speak now (4 seconds).")
            .setCancelable(false)
            .show()
        executor.execute {
            val pcm = VoiceChanger.record(4)
            runOnUiThread {
                dialog.dismiss()
                if (gone()) return@runOnUiThread
                if (pcm == null) {
                    Toast.makeText(this, "Couldn't use the microphone.", Toast.LENGTH_LONG).show()
                } else {
                    recording = pcm
                    pickVoice()
                }
            }
        }
    }

    private fun pickVoice() {
        val effects = VoiceChanger.Effect.values()
        MaterialAlertDialogBuilder(this)
            .setTitle("Pick a voice")
            .setItems(effects.map { it.label }.toTypedArray()) { _, which ->
                val pcm = recording ?: return@setItems
                executor.execute { VoiceChanger.play(effects[which], pcm) }
                pickVoice()
            }
            .setNeutralButton("Record again") { _, _ -> startRecording() }
            .setPositiveButton("Done", null)
            .show()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startRecording()
        }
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
        toolLagLabel.setTextColor(if (on) Palette.GREEN else Palette.TEXT)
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
                if (checkNet) {
                    setStatus("Checking network…", Palette.AMBER)
                    btnPlay.showProgress("Checking network", 0.8f, 900)
                } else {
                    btnPlay.showProgress("Finishing", 0.8f, 400)
                }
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
        const val REQ_MIC = 6
        val STROKE_IDLE = 0x40FFFFFF
    }
}
