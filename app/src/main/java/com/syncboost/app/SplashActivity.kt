package com.syncboost.app

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnCancel
import androidx.core.animation.doOnEnd
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** The 3 second intro. One animator drives both views, then it hands over to [MainActivity]. */
class SplashActivity : AppCompatActivity() {

    private var animator: ValueAnimator? = null
    private var canceled = false
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        enterFullscreen()

        val background = findViewById<BoostBackgroundView>(R.id.boostBackground)
        val wordmark = findViewById<WordmarkView>(R.id.wordmark)
        background.durationSeconds = DURATION_MS / 1000f

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                background.setProgress(t)
                wordmark.setProgress(t)
            }
            doOnCancel { canceled = true }
            doOnEnd { if (!canceled) openMain() }
        }
    }

    override fun onResume() {
        super.onResume()
        val a = animator ?: return
        if (a.isPaused) a.resume() else if (!a.isStarted && !finished) a.start()
    }

    override fun onPause() {
        // If the user leaves mid-intro, freeze it and carry on when they come back.
        animator?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        canceled = true
        animator?.cancel()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun openMain() {
        if (finished) return
        finished = true
        startActivity(Intent(this, MainActivity::class.java))
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    private fun enterFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val params = window.attributes
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = params
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private companion object {
        const val DURATION_MS = 3000L
    }
}
