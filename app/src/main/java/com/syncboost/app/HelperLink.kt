package com.syncboost.app

import android.content.Context
import android.content.Intent

/**
 * Talks to the optional SyncBoost Helper app, which holds the accessibility service that
 * force-stops apps. It lives in its own APK so this app has no accessibility service at all.
 */
object HelperLink {

    const val PACKAGE = "com.syncboost.helper"
    private const val ACTION_RUN = "com.syncboost.helper.RUN"

    fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (e: Exception) {
        false
    }

    /** Asks the helper to force-stop [packages], then open [game] (or come back to SyncBoost). */
    fun run(context: Context, packages: List<String>, game: String, label: String, openGame: Boolean) {
        val intent = Intent(ACTION_RUN)
            .setPackage(PACKAGE)
            .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            .putStringArrayListExtra("pkgs", ArrayList(packages))
            .putExtra("game", game)
            .putExtra("label", label)
            .putExtra("open", openGame)
        context.sendBroadcast(intent)
    }
}
