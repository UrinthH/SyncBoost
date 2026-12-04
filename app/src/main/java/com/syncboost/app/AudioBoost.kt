package com.syncboost.app

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer

/**
 * Louder, clearer game sound using Android's own audio effects on the main output mix:
 * a loudness gain and an equaliser. Whether it reaches a given game depends on the phone and
 * the game (some phones don't allow effects on the whole mix), so the result is reported
 * truthfully instead of assumed.
 */
object AudioBoost {

    enum class Level(val label: String, val gainMb: Int) {
        OFF("Off", 0),
        LOW("Low", 500),
        MEDIUM("Medium", 1000),
        HIGH("High (may crackle)", 1500)
    }

    enum class Tune(val label: String) {
        FLAT("Normal"),
        FOOTSTEPS("Footsteps and shots"),
        BASS("Heavy bass"),
        VOICE("Clear voices")
    }

    private const val KEY_LEVEL = "audio_level"
    private const val KEY_TUNE = "audio_tune"

    private var enhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null
    private var bass: BassBoost? = null

    @Volatile
    var active = false
        private set

    @Volatile
    var problem: String? = null
        private set

    private fun prefs(context: Context) =
        context.getSharedPreferences(BoostFlow.PREFS, Context.MODE_PRIVATE)

    fun level(context: Context): Level =
        Level.values().firstOrNull { it.name == prefs(context).getString(KEY_LEVEL, null) } ?: Level.OFF

    fun tune(context: Context): Tune =
        Tune.values().firstOrNull { it.name == prefs(context).getString(KEY_TUNE, null) } ?: Tune.FLAT

    /** Saves the choice and switches the effects on (or off). Returns false if the phone refused. */
    @Synchronized
    fun apply(context: Context, level: Level, tune: Tune): Boolean {
        prefs(context).edit().putString(KEY_LEVEL, level.name).putString(KEY_TUNE, tune.name).apply()
        return start(level, tune)
    }

    /** Switches on whatever was saved last. Used when a game session starts. */
    @Synchronized
    fun applySaved(context: Context) {
        val level = level(context)
        val tune = tune(context)
        if (level != Level.OFF || tune != Tune.FLAT) start(level, tune)
    }

    private fun start(level: Level, tune: Tune): Boolean {
        release()
        if (level == Level.OFF && tune == Tune.FLAT) {
            problem = null
            return true
        }
        return try {
            if (level != Level.OFF) {
                enhancer = LoudnessEnhancer(0).also {
                    it.setTargetGain(level.gainMb)
                    it.setEnabled(true)
                }
            }
            if (tune != Tune.FLAT) {
                equalizer = Equalizer(0, 0).also {
                    shape(it, tune)
                    it.setEnabled(true)
                }
            }
            if (tune == Tune.BASS) {
                bass = BassBoost(0, 0).also {
                    if (it.strengthSupported) it.setStrength(700.toShort())
                    it.setEnabled(true)
                }
            }
            active = true
            problem = null
            true
        } catch (e: Exception) {
            release()
            problem = "This phone doesn't allow sound effects on the whole output."
            false
        }
    }

    @Synchronized
    fun release() {
        try { enhancer?.release() } catch (e: Exception) { /* already gone */ }
        try { equalizer?.release() } catch (e: Exception) { /* already gone */ }
        try { bass?.release() } catch (e: Exception) { /* already gone */ }
        enhancer = null
        equalizer = null
        bass = null
        active = false
    }

    /** Sets each equaliser band for [tune]: positive lifts it, negative lowers it. */
    private fun shape(eq: Equalizer, tune: Tune) {
        val range = eq.bandLevelRange
        val low = range[0].toInt()
        val high = range[1].toInt()
        for (band in 0 until eq.numberOfBands.toInt()) {
            val hz = eq.getCenterFreq(band.toShort()) / 1000
            val amount = when (tune) {
                Tune.FOOTSTEPS -> when {
                    hz < 120 -> -0.35f
                    hz < 500 -> -0.10f
                    hz in 1500..7000 -> 0.90f
                    else -> 0.30f
                }
                Tune.BASS -> when {
                    hz < 300 -> 0.90f
                    hz < 1500 -> 0f
                    else -> -0.20f
                }
                Tune.VOICE -> if (hz in 250..4000) 0.70f else -0.20f
                Tune.FLAT -> 0f
            }
            val level = if (amount >= 0f) high * amount else low * -amount
            eq.setBandLevel(band.toShort(), level.toInt().toShort())
        }
    }

    fun statusText(context: Context): String {
        val level = level(context)
        val tune = tune(context)
        return when {
            level == Level.OFF && tune == Tune.FLAT -> "Sound boost is off."
            active -> "On: ${level.label} volume, ${tune.label}. Starts with your game and stops when the guard stops."
            problem != null -> problem!!
            else -> "Saved. Turns on when you press Start."
        }
    }
}
