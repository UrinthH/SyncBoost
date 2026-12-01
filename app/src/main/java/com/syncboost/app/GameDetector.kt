package com.syncboost.app

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.Build

data class GameApp(val packageName: String, val label: String, val icon: Drawable)

/**
 * Finds the games installed on the phone, so nobody has to add them by hand.
 *
 * An app counts as a game when Android itself marks it as one (its category), or when it is
 * on the list of popular games below, which covers games that forget to set a category.
 */
object GameDetector {

    private val knownGames = setOf(
        // PUBG Mobile and its regional versions
        "com.tencent.ig", "com.pubg.krmobile", "com.vng.pubgmobile", "com.rekoo.pubgm",
        "com.pubg.imobile", "com.tencent.iglite",
        // Call of Duty: Mobile
        "com.activision.callofduty.shooter", "com.garena.game.codm",
        // Other popular mobile games
        "com.mojang.minecraftpe",
        "com.dts.freefireth", "com.dts.freefiremax",
        "com.mobile.legends",
        "com.miHoYo.GenshinImpact", "com.HoYoverse.hkrpgoversea",
        "com.roblox.client",
        "com.supercell.brawlstars", "com.supercell.clashofclans", "com.supercell.clashroyale",
        "com.innersloth.spacemafia",
        "com.riotgames.league.wildrift",
        "com.ea.gp.fifamobile"
    )

    /** Blocking. Call it from a background thread. */
    fun find(context: Context): List<GameApp> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val seen = HashSet<String>()
        val found = ArrayList<GameApp>()
        @Suppress("DEPRECATION")
        for (info in pm.queryIntentActivities(launcher, 0)) {
            val app = info.activityInfo?.applicationInfo ?: continue
            val pkg = app.packageName
            if (pkg == context.packageName || !seen.add(pkg)) continue
            if (!isGame(app)) continue
            found.add(GameApp(pkg, info.loadLabel(pm).toString(), info.loadIcon(pm)))
        }
        return found.sortedBy { it.label.lowercase() }
    }

    private fun isGame(app: ApplicationInfo): Boolean {
        if (app.packageName in knownGames) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            app.category == ApplicationInfo.CATEGORY_GAME
        ) return true
        @Suppress("DEPRECATION")
        return app.flags and ApplicationInfo.FLAG_IS_GAME != 0
    }
}
