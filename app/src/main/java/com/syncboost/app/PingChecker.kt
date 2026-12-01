package com.syncboost.app

import android.os.SystemClock
import java.net.InetSocketAddress
import java.net.Socket

object PingChecker {

    private data class Target(val host: String, val port: Int)

    // Public, always-on servers. This measures your general internet latency,
    // not the latency to PUBG's own game servers.
    private val targets = listOf(
        Target("8.8.8.8", 53),
        Target("1.1.1.1", 443)
    )

    private const val SAMPLES = 3
    private const val TIMEOUT_MS = 2000

    /** Average connect time in ms, or null when there is no connection. Blocking. */
    fun measure(): Int? {
        val results = mutableListOf<Int>()
        for (target in targets) {
            repeat(SAMPLES) {
                connectTime(target)?.let { results.add(it) }
            }
        }
        if (results.isEmpty()) return null
        return results.average().toInt()
    }

    private fun connectTime(target: Target): Int? = try {
        Socket().use { socket ->
            val start = SystemClock.elapsedRealtime()
            socket.connect(InetSocketAddress(target.host, target.port), TIMEOUT_MS)
            (SystemClock.elapsedRealtime() - start).toInt()
        }
    } catch (e: Exception) {
        null
    }

    fun label(ms: Int): String = when {
        ms < 50 -> "Excellent"
        ms < 100 -> "Good"
        ms < 150 -> "Playable"
        else -> "Laggy"
    }
}
