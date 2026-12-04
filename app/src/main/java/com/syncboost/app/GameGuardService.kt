package com.syncboost.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.concurrent.Executors

/**
 * Runs in the background while you play, so Android doesn't close SyncBoost when you leave it.
 * Every few seconds it checks the usual causes of stutter: low free memory, a hot phone and a
 * slow connection. When memory runs low it clears background apps again.
 *
 * It cannot read the game's frame rate (Android doesn't allow that), and it cannot cool the
 * hardware, so heat and network problems are reported, not fixed.
 */
class GameGuardService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private var game = ""
    private var label = ""
    private var startedAt = 0L
    private var lastClear = 0L
    private var lastPingAt = 0L
    private var freedTotal = 0L
    private var lastText = ""
    private var alive = false
    private var strict = false
    private var pausedSync = false
    private var autoClears = 0

    @Volatile private var busy = false
    @Volatile private var ping: Int? = null
    @Volatile private var pingKnown = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        game = intent.getStringExtra(EXTRA_PKG) ?: ""
        label = intent.getStringExtra(EXTRA_LABEL) ?: game
        strict = intent.getBooleanExtra(EXTRA_STRICT, false)
        if (game.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }

        createChannel()
        startedAt = SystemClock.elapsedRealtime()
        lastClear = 0L
        lastPingAt = 0L
        freedTotal = 0L
        autoClears = 0
        lastText = ""
        ServiceCompat.startForeground(
            this, NOTIF_ID, notification("Starting…"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        if (intent.getBooleanExtra(EXTRA_PAUSE_SYNC, false)) {
            SyncPause.pause(this)
            pausedSync = true
        }
        AudioBoost.applySaved(this)
        val prefs = getSharedPreferences(BoostFlow.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(BoostFlow.KEY_PANEL, true) && SetupStatus.overlay(this)) {
            GamePanel.show(applicationContext, game)
        }
        active = true
        alive = true
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_NOT_STICKY
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!alive) return
            val now = SystemClock.elapsedRealtime()
            if (now - startedAt > MAX_RUN_MS) {
                stopSelf()
                return
            }

            val reading = LagWatch.read(this@GameGuardService, ping, pingKnown, strict)
            val gap = if (strict) CLEAR_GAP_STRICT_MS else CLEAR_GAP_MS

            val loaded = now - startedAt > GRACE_MS
            if (reading.needsClear && loaded && autoClears < MAX_AUTO_CLEARS &&
                !busy && now - lastClear > gap
            ) {
                busy = true
                autoClears++
                lastClear = now
                worker.execute {
                    try {
                        val r = BoostEngine.boost(applicationContext, game, BoostMode.SMART)
                        freedTotal += r.freedMb
                    } finally {
                        busy = false
                    }
                }
            }
            if (!busy && now - lastPingAt > PING_EVERY_MS) {
                lastPingAt = now
                worker.execute {
                    ping = PingChecker.measure()
                    pingKnown = true
                }
            }

            val text = if (busy) {
                "${reading.title}. Clearing background apps…"
            } else {
                reading.title + ". " + reading.lines[0] + ", " + reading.lines[2] +
                    if (freedTotal > 0) ", freed $freedTotal MB" else ""
            }
            if (text != lastText) {
                lastText = text
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIF_ID, notification(text))
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onDestroy() {
        if (pausedSync) SyncPause.restore(this)
        GamePanel.hide()
        AudioBoost.release()
        alive = false
        active = false
        handler.removeCallbacks(tick)
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID, "Game guard", NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shown while SyncBoost watches your game."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, GameGuardService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle("SyncBoost is watching $label")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .build()
    }

    companion object {
        @Volatile
        var active = false

        private const val ACTION_STOP = "com.syncboost.app.STOP_GUARD"
        private const val EXTRA_PKG = "pkg"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_STRICT = "strict"
        private const val EXTRA_PAUSE_SYNC = "pause_sync"
        private const val CHANNEL_ID = "guard"
        private const val NOTIF_ID = 17

        private const val TICK_MS = 4000L
        // The game is still loading for the first minute, and clearing apps over and over made
        // some phones close the game, so in-game clears are rare: at most three, well apart.
        private const val GRACE_MS = 60_000L
        private const val CLEAR_GAP_MS = 120_000L
        private const val CLEAR_GAP_STRICT_MS = 90_000L
        private const val MAX_AUTO_CLEARS = 3
        private const val PING_EVERY_MS = 30_000L
        private const val MAX_RUN_MS = 3L * 60L * 60L * 1000L

        fun start(
            context: Context, packageName: String, label: String,
            strict: Boolean, pauseSync: Boolean
        ) {
            val intent = Intent(context, GameGuardService::class.java)
                .putExtra(EXTRA_PKG, packageName)
                .putExtra(EXTRA_LABEL, label)
                .putExtra(EXTRA_STRICT, strict)
                .putExtra(EXTRA_PAUSE_SYNC, pauseSync)
            try {
                androidx.core.content.ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // Android refused to start it from here; the boost itself still works.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GameGuardService::class.java))
        }
    }
}
