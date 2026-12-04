package com.syncboost.app

/**
 * Apps that boosting never touches. Stopping these can make a game close or lose its login,
 * its voice chat or its downloads: the game itself, its publisher's other apps (a game can
 * hand work to a sibling app), Google Play and the services games sign in with, and Discord,
 * which many players use for voice.
 */
object Protected {

    private val ALWAYS = setOf(
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.vending",
        "com.google.android.play.games",
        "com.discord"
    )

    /** Publisher prefixes too generic to mean "same publisher". */
    private val GENERIC = setOf(
        "com.google", "com.android", "com.facebook", "com.samsung", "com.miui",
        "com.huawei", "com.oppo", "com.vivo", "com.xiaomi", "org.mozilla"
    )

    fun isProtected(pkg: String, game: String?): Boolean {
        if (pkg in ALWAYS) return true
        if (game != null) {
            val family = family(game)
            if (family != null && family(pkg) == family) return true
        }
        return false
    }

    private fun family(pkg: String): String? {
        val parts = pkg.split('.')
        if (parts.size < 3) return null
        val vendor = parts[0] + "." + parts[1]
        return if (vendor in GENERIC) null else vendor
    }
}
