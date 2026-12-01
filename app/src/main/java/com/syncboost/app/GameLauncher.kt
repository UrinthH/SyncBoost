package com.syncboost.app

import android.content.Context
import android.content.Intent

object GameLauncher {

    /** Every PUBG Mobile regional build we know about. The first one installed wins. */
    val packages = listOf(
        "com.tencent.ig",       // PUBG MOBILE (Global)
        "com.pubg.krmobile",    // PUBG MOBILE (Korea)
        "com.vng.pubgmobile",   // PUBG MOBILE (Vietnam)
        "com.rekoo.pubgm",      // PUBG MOBILE (Taiwan)
        "com.pubg.imobile",     // Battlegrounds Mobile India
        "com.tencent.iglite"    // PUBG MOBILE LITE
    )

    fun findInstalled(context: Context): String? =
        packages.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }

    fun label(context: Context, packageName: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: Exception) {
        packageName
    }

    fun launch(context: Context): Boolean {
        val pkg = findInstalled(context) ?: return false
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }
}
