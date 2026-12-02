package com.syncboost.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Environment
import android.os.StatFs
import java.util.Locale

/** Reads and wording for the small tools along the bottom of the home screen. */
object ToolReports {

    data class Storage(val freeBytes: Long, val totalBytes: Long) {
        val usedFraction: Float
            get() = if (totalBytes > 0) 1f - freeBytes.toFloat() / totalBytes else 0f
    }

    fun storage(): Storage {
        val stat = StatFs(Environment.getDataDirectory().path)
        return Storage(stat.availableBytes, stat.totalBytes)
    }

    private fun gb(bytes: Long): String =
        String.format(Locale.US, "%.1f GB", bytes / 1_073_741_824.0)

    fun connection(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return "No connection"
        val caps = cm.getNetworkCapabilities(network) ?: return "No connection"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }
    }

    fun storageText(s: Storage): String {
        val low = s.totalBytes > 0 && s.freeBytes < 3L * 1_073_741_824L
        val advice = if (low) {
            "Space is low. Games load and update slowly when the phone is nearly full, " +
                "so clear photos, videos or unused apps."
        } else {
            "Plenty of room. Keeping a few GB free helps games load and update smoothly."
        }
        return "${gb(s.freeBytes)} free of ${gb(s.totalBytes)}\n\n$advice"
    }

    fun networkText(connection: String, ping: Int?): String {
        val speed = if (ping == null) {
            "Couldn't reach the internet."
        } else {
            "Latency $ping ms (${PingChecker.label(ping)})"
        }
        val advice = when {
            ping == null -> "Check Wi-Fi or mobile data and try again."
            connection == "Mobile data" -> "Wi-Fi is usually steadier for games than mobile data."
            ping >= 100 -> "Move closer to the router and pause downloads or streaming."
            else -> "Looks good for online games."
        }
        return "$connection\n$speed\n\n$advice\n\n" +
            "This measures your general internet connection, not the game's own server."
    }

    fun coolText(tempC: Float, throttling: Boolean, freedMb: Long): String {
        val state = DeviceStatus.heatLabel(tempC)
        val head = String.format(Locale.US, "Battery %.0f°C (%s)", tempC, state)
        val throttle = if (throttling) "\nAndroid is already slowing the phone down to protect it." else ""
        val freed = if (freedMb > 0) "\nStopped background apps and freed $freedMb MB, which lowers CPU work." else ""
        return head + throttle + freed + "\n\n" +
            "SyncBoost can't cool the hardware itself. What really helps: take the case off, " +
            "stop charging while you play, lower screen brightness and play in the shade."
    }
}
