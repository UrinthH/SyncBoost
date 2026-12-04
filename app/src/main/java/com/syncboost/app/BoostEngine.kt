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
     * a launcher icon (never system apps, never SyncBoost, never [keepPackage], which is the
     * game about to be opened, and never anything in [Protected]). This is blocking: call it from a background thread.
     */
    fun boost(context: Context, keepPackage: String?, mode: BoostMode = BoostMode.SMART): Result {
        val before = DeviceStatus.ram(context).availMb
        var asked = stopBackgroundApps(context, keepPackage)
        // Performance mode goes a second time to catch apps that restarted themselves.
        for (extra in 1 until mode.passes) {
            Thread.sleep(600)
            asked = stopBackgroundApps(context, keepPackage)
        }
        // Give the system a moment to actually release the memory before measuring.
        Thread.sleep(900)
        val after = DeviceStatus.ram(context).availMb
        return Result(asked, before, after)
    }

    private fun stopBackgroundApps(context: Context, keepPackage: String?): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pm = context.packageManager
        val self = context.packageName

        var count = 0
        for (app in pm.getInstalledApplications(0)) {
            val pkg = app.packageName
            if (pkg == self || pkg == keepPackage) continue
            val isSystem = app.flags and
                (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystem) continue
            if (Protected.isProtected(pkg, keepPackage)) continue
            am.killBackgroundProcesses(pkg)
            count++
        }
        return count
    }
}
