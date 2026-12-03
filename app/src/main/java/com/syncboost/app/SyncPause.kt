package com.syncboost.app

import android.content.ContentResolver
import android.content.Context

/**
 * Turns off automatic background sync while a game runs (fewer background wake-ups), and turns
 * it back on afterwards. It only turns it back on if SyncBoost was the one that turned it off.
 */
object SyncPause {

    private const val KEY = "sync_paused_by_syncboost"

    fun pause(context: Context) {
        val prefs = context.getSharedPreferences(BoostFlow.PREFS, Context.MODE_PRIVATE)
        try {
            if (!ContentResolver.getMasterSyncAutomatically()) return
            ContentResolver.setMasterSyncAutomatically(false)
            prefs.edit().putBoolean(KEY, true).apply()
        } catch (e: SecurityException) {
            // Not allowed on this phone; skip it.
        }
    }

    fun restore(context: Context) {
        val prefs = context.getSharedPreferences(BoostFlow.PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY, false)) return
        try {
            ContentResolver.setMasterSyncAutomatically(true)
        } catch (e: SecurityException) {
            // Nothing more to do.
        }
        prefs.edit().putBoolean(KEY, false).apply()
    }
}
