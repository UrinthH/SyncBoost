package com.syncboost.app

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()

    private lateinit var tvGame: TextView
    private lateinit var tvRam: TextView
    private lateinit var tvTemp: TextView
    private lateinit var tvBattery: TextView
    private lateinit var tvPing: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnPlay: MaterialButton
    private lateinit var btnBoost: MaterialButton
    private lateinit var btnDnd: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvGame = findViewById(R.id.tvGame)
        tvRam = findViewById(R.id.tvRam)
        tvTemp = findViewById(R.id.tvTemp)
        tvBattery = findViewById(R.id.tvBattery)
        tvPing = findViewById(R.id.tvPing)
        tvLog = findViewById(R.id.tvLog)
        btnPlay = findViewById(R.id.btnPlay)
        btnBoost = findViewById(R.id.btnBoost)
        btnDnd = findViewById(R.id.btnDnd)

        btnPlay.setOnClickListener { runBoost(launchAfter = true) }
        btnBoost.setOnClickListener { runBoost(launchAfter = false) }
        btnDnd.setOnClickListener { onDndClicked() }

        tvPing.text = "Ping: tap Boost to test"
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        refreshDndButton()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    // ---- Status card -------------------------------------------------------------

    private fun refreshStatus() {
        val installed = GameLauncher.findInstalled(this)
        tvGame.text = if (installed != null) {
            "Game: ${GameLauncher.label(this, installed)}"
        } else {
            "Game: PUBG Mobile not found"
        }

        val ram = DeviceStatus.ram(this)
        tvRam.text = String.format(
            Locale.US, "Free RAM: %.1f GB of %.1f GB",
            ram.availMb / 1024f, ram.totalMb / 1024f
        )

        val battery = DeviceStatus.battery(this)
        tvTemp.text = String.format(
            Locale.US, "Temperature: %.1f°C (%s)",
            battery.tempC, DeviceStatus.heatLabel(battery.tempC)
        )
        val chargingNote = if (battery.charging) " (charging)" else ""
        tvBattery.text = "Battery: ${battery.percent}%$chargingNote"
    }

    private fun refreshDndButton() {
        btnDnd.text = when {
            !DndController.hasAccess(this) -> "Allow Do Not Disturb access"
            DndController.isOn(this) -> "Turn Do Not Disturb off"
            else -> "Turn Do Not Disturb on"
        }
    }

    private fun setBusy(busy: Boolean) {
        btnPlay.isEnabled = !busy
        btnBoost.isEnabled = !busy
    }

    // ---- Actions -----------------------------------------------------------------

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

    private fun runBoost(launchAfter: Boolean) {
        setBusy(true)
        tvLog.text = "Boosting…"
        tvPing.text = "Ping: testing…"

        executor.execute {
            val result = BoostEngine.boost(applicationContext)
            val ping = PingChecker.measure()

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                setBusy(false)
                refreshStatus()
                showPing(ping)
                tvLog.text = buildSummary(result, ping)
                if (launchAfter) launchGame()
            }
        }
    }

    private fun showPing(ping: Int?) {
        tvPing.text = if (ping == null) {
            "Ping: no connection"
        } else {
            "Ping: $ping ms (${PingChecker.label(ping)})"
        }
    }

    private fun buildSummary(result: BoostEngine.Result, ping: Int?): String {
        val lines = mutableListOf<String>()
        lines.add("Asked ${result.appsAsked} background apps to stop.")
        if (result.freedMb > 0) {
            lines.add(
                "Free RAM went from ${result.beforeMb} MB to ${result.afterMb} MB " +
                    "(+${result.freedMb} MB)."
            )
        } else {
            lines.add(
                "Free RAM stayed at about ${result.afterMb} MB. " +
                    "Android had probably already freed most of it."
            )
        }
        if (ping == null) lines.add("No internet connection detected.")
        if (DeviceStatus.isThrottling(this)) {
            lines.add("Warning: your phone is already throttling from heat. Let it cool down.")
        }
        return lines.joinToString("\n")
    }

    private fun launchGame() {
        // Silence notifications first, if the user has already allowed it.
        val dndNote = if (DndController.hasAccess(this)) {
            DndController.set(this, true)
            refreshDndButton()
            null
        } else {
            "Do Not Disturb is off. Tap the button below to allow it."
        }
        if (dndNote != null) tvLog.append("\n$dndNote")

        if (!GameLauncher.launch(this)) {
            Toast.makeText(this, "PUBG Mobile isn't installed.", Toast.LENGTH_LONG).show()
        }
    }
}
