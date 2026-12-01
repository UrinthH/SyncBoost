package com.syncboost.app

import android.os.Build
import android.os.Bundle
import android.view.Choreographer
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Timing of the opening, shared by the views. */
object IntroTiming {
    /** The logo animation: it builds up over this long. */
    const val INTRO_SECONDS = 3f

    /** After the intro the logo fades away over this long and only the background is left. */
    const val EXIT_SECONDS = 0.7f
}

/**
 * The only screen. Fullscreen, landscape. One clock drives both views so the logo and
 * the 3D background always stay in sync.
 */
class MainActivity : AppCompatActivity(), Choreographer.FrameCallback {

    private lateinit var background: BoostBackgroundView
    private lateinit var wordmark: WordmarkView

    private var running = false
    private var lastFrameNanos = 0L
    private var elapsed = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterFullscreen()
        setContentView(R.layout.activity_main)
        background = findViewById(R.id.boostBackground)
        wordmark = findViewById(R.id.wordmark)
    }

    override fun onResume() {
        super.onResume()
        running = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onPause() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return

        val dt = if (lastFrameNanos == 0L) {
            0f
        } else {
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
        }
        lastFrameNanos = frameTimeNanos
        elapsed += dt

        background.update(dt, elapsed)
        wordmark.setProgress((elapsed / IntroTiming.INTRO_SECONDS).coerceIn(0f, 1f))
        wordmark.setExit(
            ((elapsed - IntroTiming.INTRO_SECONDS) / IntroTiming.EXIT_SECONDS).coerceIn(0f, 1f)
        )

        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun enterFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Draw under the camera notch / cut-out too, so nothing is left black.
            val params = window.attributes
            params.layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            window.attributes = params
        }
        hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
