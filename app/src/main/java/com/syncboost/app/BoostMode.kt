package com.syncboost.app

import android.app.NotificationManager

/**
 * What "boost" does. All three only use what Android lets a normal app do: ask the system to
 * stop other apps' background processes, and (if the user allowed it) mute notifications.
 */
enum class BoostMode(
    val key: String,
    /** How many times background apps are cleared. A second pass catches apps that restart. */
    val passes: Int,
    /** Whether Do Not Disturb is switched on when the game opens. */
    val silences: Boolean,
    val dndFilter: Int
) {
    SMART("smart", 1, true, NotificationManager.INTERRUPTION_FILTER_PRIORITY),
    PERFORMANCE("performance", 2, true, NotificationManager.INTERRUPTION_FILTER_ALARMS),
    BATTERY("battery", 1, false, NotificationManager.INTERRUPTION_FILTER_PRIORITY);

    companion object {
        fun fromKey(key: String?): BoostMode = values().firstOrNull { it.key == key } ?: SMART
    }
}
