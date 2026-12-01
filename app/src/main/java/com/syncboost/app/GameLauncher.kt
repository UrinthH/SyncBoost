package com.syncboost.app

import android.content.Context
import android.content.Intent

object GameLauncher {

    /** Opens the game. Returns false when it can't be opened (for example, it was just uninstalled). */
    fun launch(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }
}
