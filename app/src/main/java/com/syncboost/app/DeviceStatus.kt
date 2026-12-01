package com.syncboost.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

data class RamInfo(val availMb: Long, val totalMb: Long)

data class BatteryInfo(val percent: Int, val tempC: Float, val charging: Boolean)

object DeviceStatus {

    private const val MB = 1024L * 1024L

    fun ram(context: Context): RamInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return RamInfo(info.availMem / MB, info.totalMem / MB)
    }

    fun battery(context: Context): BatteryInfo {
        // Sticky broadcast: passing a null receiver just reads the latest value.
        val intent: Intent? =
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val temp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        // The system reports battery temperature in tenths of a degree Celsius.
        return BatteryInfo(percent, temp / 10f, charging)
    }

    fun heatLabel(tempC: Float): String = when {
        tempC >= 43f -> "Hot"
        tempC >= 39f -> "Warm"
        else -> "Cool"
    }

    /** True when the system itself says the device is already throttling (Android 10+). */
    fun isThrottling(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
    }
}
