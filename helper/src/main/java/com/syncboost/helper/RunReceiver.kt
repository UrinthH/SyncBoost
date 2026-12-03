package com.syncboost.helper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo

/**
 * Receives "force-stop these apps, then open the game" from SyncBoost. The manifest requires a
 * signature permission owned by SyncBoost, so no other app can send it. The helper also
 * refuses system apps and its own and SyncBoost's packages, whatever it is asked.
 */
class RunReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RUN) return
        val game = intent.getStringExtra(EXTRA_GAME) ?: return
        val label = intent.getStringExtra(EXTRA_LABEL) ?: game
        val open = intent.getBooleanExtra(EXTRA_OPEN, true)
        val app = context.applicationContext

        val packages = (intent.getStringArrayListExtra(EXTRA_PACKAGES) ?: arrayListOf())
            .filter { isSafeToStop(app, it, game) }

        val service = ForceStopService.instance ?: return
        if (packages.isEmpty()) return

        service.run(packages, label) {
            val target = if (open) game else MAIN_PACKAGE
            app.packageManager.getLaunchIntentForPackage(target)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.startActivity(it)
            }
        }
    }

    private fun isSafeToStop(context: Context, pkg: String, game: String): Boolean {
        if (pkg == context.packageName || pkg == MAIN_PACKAGE || pkg == game) return false
        return try {
            val info = context.packageManager.getApplicationInfo(pkg, 0)
            info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        const val ACTION_RUN = "com.syncboost.helper.RUN"
        const val EXTRA_PACKAGES = "pkgs"
        const val EXTRA_GAME = "game"
        const val EXTRA_LABEL = "label"
        const val EXTRA_OPEN = "open"
        const val MAIN_PACKAGE = "com.syncboost.app"
    }
}
