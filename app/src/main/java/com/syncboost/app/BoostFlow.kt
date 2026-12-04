package com.syncboost.app

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings

/** Things that happen around opening the game, shared by the home screen and the force-stop helper. */
object BoostFlow {

    const val PREFS = "syncboost"
    const val KEY_LAST = "last_game"
    const val KEY_DND = "opt_dnd"
    const val KEY_GUARD = "opt_guard"
    const val KEY_PANEL = "opt_panel"

    // ApplicationInfo.FLAG_STOPPED: the app is already stopped, so there is nothing to force-stop.
    private const val FLAG_STOPPED = 1 shl 21
    private const val MAX_APPS = 40
    private const val RECENT_MS = 6L * 60L * 60L * 1000L

    /** Mutes notifications if allowed and remembers the game. Call before the game opens. */
    fun prepareLaunch(context: Context, packageName: String, mode: BoostMode) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (mode.silences && prefs.getBoolean(KEY_DND, true) && DndController.hasAccess(context)) {
            DndController.set(context, true, mode.dndFilter)
        }
        prefs.edit().putString(KEY_LAST, packageName).apply()
    }

    /** Prepares and opens the game. */
    fun launchGame(context: Context, packageName: String, mode: BoostMode): Boolean {
        prepareLaunch(context, packageName, mode)
        return GameLauncher.launch(context, packageName)
    }

    /**
     * The apps worth force-stopping: user-installed (never system) apps that have a launcher icon
     * and are not already stopped. Never SyncBoost, the game, the home launcher or the keyboard.
     * When the user allowed usage access, only apps used in the last six hours are included.
     */
    fun candidates(context: Context, keepPackage: String?): List<String> {
        val pm = context.packageManager

        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val homePkg = pm.resolveActivity(launcher, 0)?.activityInfo?.packageName
        val imePkg = Settings.Secure
            .getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')

        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val launchable = pm.queryIntentActivities(main, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()

        val recent = recentlyUsed(context)

        val result = ArrayList<String>()
        @Suppress("DEPRECATION")
        for (app in pm.getInstalledApplications(0)) {
            val pkg = app.packageName
            if (pkg == context.packageName || pkg == keepPackage) continue
            if (pkg == homePkg || pkg == imePkg || pkg !in launchable) continue
            if (Protected.isProtected(pkg, keepPackage)) continue
            val isSystem = app.flags and
                (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystem) continue
            if (app.flags and FLAG_STOPPED != 0) continue
            if (recent != null && pkg !in recent) continue
            result.add(pkg)
            if (result.size >= MAX_APPS) break
        }
        return result
    }

    private fun recentlyUsed(context: Context): Set<String>? {
        if (!SetupStatus.usageAccess(context)) return null
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - RECENT_MS, now)
                .filter { it.lastTimeUsed >= now - RECENT_MS }
                .map { it.packageName }
                .toSet()
        } catch (e: Exception) {
            null
        }
    }
}
