package com.syncboost.app

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import kotlin.math.max

/**
 * Looks for the things that make a phone stutter in a game: memory running out, heat that is
 * about to make Android slow the processor down, and a slow connection. Android doesn't let an
 * app read another app's frame rate, so these causes are what can really be watched.
 */
object LagWatch {

    enum class Level { SMOOTH, WATCH, LAG }

    data class Reading(
        val level: Level,
        val title: String,
        val lines: List<String>,
        /** True when clearing background apps again would help right now. */
        val needsClear: Boolean
    )

    private var headroomAt = 0L
    private var headroomSoon = false

    /** Android's own forecast: 1.0 means it will start throttling. Asked at most every 3 s. */
    private fun heatComingSoon(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val now = SystemClock.elapsedRealtime()
        if (now - headroomAt < 3000) return headroomSoon
        headroomAt = now
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val headroom = pm.getThermalHeadroom(10)
        headroomSoon = !headroom.isNaN() && headroom >= 0.85f
        return headroomSoon
    }

    /** [strict] (Performance mode) reacts earlier, at 18% free memory instead of 12%. */
    fun read(context: Context, ping: Int?, pingKnown: Boolean, strict: Boolean): Reading {
        val ram = DeviceStatus.ram(context)
        val floor = max(250L, ram.totalMb * (if (strict) 18 else 12) / 100)
        val low = ram.availMb < floor
        val tight = ram.availMb < floor * 3 / 2

        val temp = DeviceStatus.battery(context).tempC
        val throttling = DeviceStatus.isThrottling(context)
        val soon = heatComingSoon(context)

        val netDown = pingKnown && (ping == null || ping >= 180)
        val netSlow = pingKnown && ping != null && ping >= 120

        val (level, title) = when {
            throttling -> Level.LAG to "Phone is throttling"
            low -> Level.LAG to "Low memory"
            netDown -> Level.LAG to "Network lag"
            soon || temp >= 41f -> Level.WATCH to "Getting hot"
            tight -> Level.WATCH to "Memory getting low"
            netSlow -> Level.WATCH to "Network is slow"
            else -> Level.SMOOTH to "Smooth"
        }

        val heat = when {
            throttling -> "throttling"
            soon -> "warming up"
            temp >= 39f -> "warm"
            else -> "stable"
        }
        val pingLine = when {
            !pingKnown -> "Ping checking"
            ping == null -> "Ping offline"
            else -> "Ping $ping ms"
        }
        return Reading(
            level,
            title,
            listOf("RAM free ${ram.availMb} MB", "Heat ${temp.toInt()}°C · $heat", pingLine),
            needsClear = low || throttling || soon
        )
    }
}
