package com.syncboost.helper

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** The only screen of the helper: says what it is and opens the Accessibility settings. */
class HelperActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#070C18"))
            setPadding((24 * d).toInt(), (16 * d).toInt(), (24 * d).toInt(), (16 * d).toInt())
        }
        column.addView(TextView(this).apply {
            text = "SyncBoost Helper"
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
        })
        column.addView(TextView(this).apply {
            text = "Turn this on in Accessibility so SyncBoost can force-stop your running apps " +
                "when you press Boost & Play.\n\nIt only taps the Force stop button in Settings, " +
                "and only when SyncBoost asks. It reads nothing else and sends nothing anywhere.\n\n" +
                "Find \"SyncBoost Helper\" in the list and switch it on. If Android says the " +
                "setting is restricted, open this app's App info, tap the three dots, choose " +
                "\"Allow restricted settings\", then try again."
            setTextColor(Color.parseColor("#8FA3C2"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, (10 * d).toInt(), 0, (14 * d).toInt())
        })
        column.addView(Button(this).apply {
            text = "Open Accessibility settings"
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (e: ActivityNotFoundException) {
                    // Nothing else to offer.
                }
            }
        })
        setContentView(column)
    }
}
