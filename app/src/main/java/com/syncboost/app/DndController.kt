package com.syncboost.app

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

object DndController {

    private fun manager(context: Context) =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** Android makes the user grant this by hand in Settings; an app can't grant it itself. */
    fun hasAccess(context: Context): Boolean =
        manager(context).isNotificationPolicyAccessGranted

    fun openAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun isOn(context: Context): Boolean {
        val filter = manager(context).currentInterruptionFilter
        return filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    /** Returns false when access hasn't been granted yet. */
    fun set(
        context: Context,
        on: Boolean,
        filter: Int = NotificationManager.INTERRUPTION_FILTER_PRIORITY
    ): Boolean {
        if (!hasAccess(context)) return false
        manager(context).setInterruptionFilter(
            if (on) filter else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return true
    }
}
