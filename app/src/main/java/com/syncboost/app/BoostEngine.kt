package com.syncboost.app

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo

object BoostEngine {

    data class Result(
        val appsAsked: Int,
        val beforeMb: Long,
        val afterMb: Long
    ) {
        val freedMb: Long get() = (afterMb - beforeMb).coerceAtLeast(0)
    }

    /**
     * Asks Android to stop the background processes of every user-installed app that has
     * a launcher icon (never system apps, never SyncBoost, never the game). This is
     * blocking: call it from a background thread.
     */
    fun boost(context: Context): Result {
        val before = DeviceStatus.ram(context).availMb
        val asked = stopBackgroundApps(context)
        // Give the system a moment to actually release the memory before measuring.
        Thread.sleep(900)
        val after = DeviceStatus.ram(context).availMb
        return Result(asked, before, after)
    }

    private fun stopBackgroundApps(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pm = context.packageManager
        val self = context.packageName
        val protectedPackages = GameLauncher.packages.toSet()

        var count = 0
        for (app in pm.getInstalledApplications(0)) {
            val pkg = app.packageName
            if (pkg == self || pkg in protectedPackages) continue
            val isSystem = app.flags and
                (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystem) continue
            am.killBackgroundProcesses(pkg)
            count++
        }
        return count
    }
}
