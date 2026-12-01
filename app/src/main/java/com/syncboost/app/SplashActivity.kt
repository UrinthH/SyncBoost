package com.syncboost.app

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.animation.LinearInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnCancel
import androidx.core.animation.doOnEnd

/** The 3 second intro: just the animated logo on a plain dark screen. Then it opens [MainActivity]. */
class SplashActivity : AppCompatActivity() {

    private var animator: ValueAnimator? = null
    private var canceled = false
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        Fullscreen.enter(this)

        val wordmark = findViewById<WordmarkView>(R.id.wordmark)

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener { wordmark.setProgress(it.animatedValue as Float) }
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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) Fullscreen.hideBars(this)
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

    private companion object {
        const val DURATION_MS = 3000L
    }
}
