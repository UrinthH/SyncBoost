package com.syncboost.app

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

/**
 * The home screen: swipe through the games found on the phone, then tap Boost & Play.
 * Games are detected automatically, nothing to add by hand.
 */
class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("syncboost", Context.MODE_PRIVATE) }

    private lateinit var root: View
    private lateinit var content: View
    private lateinit var background: BoostBackgroundView
    private lateinit var recycler: RecyclerView
    private lateinit var tvStats: TextView
    private lateinit var tvGameName: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnPlay: MaterialButton
    private lateinit var btnDnd: MaterialButton

    private val layoutManager by lazy {
        LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
    }
    private val snapHelper = LinearSnapHelper()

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
        recycler = findViewById(R.id.recycler)
        tvStats = findViewById(R.id.tvStats)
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
    }

    override fun onResume() {
        super.onResume()
        background.startCruise()
        refreshStats()
        refreshDndButton()
        loadGames()
    }

    override fun onPause() {
        // Stop drawing while the screen isn't visible (for example, while the game is open).
        background.stopCruise()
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

    /** The app draws under the camera cut-out, so keep the content out from behind it. */
    private fun applyInsets() {
        val base = (16 * resources.displayMetrics.density).toInt()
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

    // ---- Games -----------------------------------------------------------------------

    private fun loadGames() {
        executor.execute {
            val found = GameDetector.find(applicationContext)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val same = found.map { it.packageName } == games.map { it.packageName }
                if (!same || recycler.adapter == null && found.isNotEmpty()) showGames(found)
            }
        }
    }

    private fun showGames(found: List<GameApp>) {
        games = found
        val empty = found.isEmpty()
        tvEmpty.visibility = if (empty) View.VISIBLE else View.GONE
        recycler.visibility = if (empty) View.INVISIBLE else View.VISIBLE
        btnPlay.isEnabled = !empty && !busy
        tvGameName.text = ""
        if (empty) {
            recycler.adapter = null
            return
        }

        recycler.doOnLayout {
            val itemSize = (it.height * 0.6f).toInt().coerceAtLeast(1)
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

    /** The game in the middle is bigger and brighter, the others shrink and fade. */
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
        }
    }

    private fun syncSelection() {
        val view = snapHelper.findSnapView(layoutManager) ?: return
        val pos = layoutManager.getPosition(view)
        if (pos != selected && pos in games.indices) {
            selected = pos
            updateSelectionUi()
        }
    }

    private fun updateSelectionUi() {
        tvGameName.text = games.getOrNull(selected)?.label ?: ""
    }

    // ---- Status ----------------------------------------------------------------------

    private fun refreshStats() {
        val ram = DeviceStatus.ram(this)
        val battery = DeviceStatus.battery(this)
        tvStats.text = String.format(
            Locale.US, "RAM %.1f / %.1f GB   %.0f°C   %d%%",
            ram.availMb / 1024f, ram.totalMb / 1024f, battery.tempC, battery.percent
        )
    }

    private fun refreshDndButton() {
        btnDnd.text = when {
            !DndController.hasAccess(this) -> "Do Not Disturb: allow"
            DndController.isOn(this) -> "Do Not Disturb: on"
            else -> "Do Not Disturb: off"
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
        btnPlay.isEnabled = false
        tvStatus.text = "Boosting…"
        background.setBoosting(true)

        executor.execute {
            val result = BoostEngine.boost(applicationContext, game.packageName)
            val ping = PingChecker.measure()

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                busy = false
                background.setBoosting(false)
                btnPlay.isEnabled = games.isNotEmpty()
                refreshStats()
                tvStatus.text = buildSummary(result, ping)
                launch(game)
            }
        }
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
    }
}
