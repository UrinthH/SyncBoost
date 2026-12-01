package com.syncboost.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Intro background: a fly-through of a star tunnel that keeps accelerating, so the
 * screen feels like it is being boosted. Everything is faked 3D: each star has an
 * (x, y, z) position, z shrinks every frame, and the star is projected onto the
 * screen with simple perspective. Fast stars are drawn as long streaks.
 *
 * On top of that: a few expanding rings for depth, a soft glow at the vanishing
 * point, a slight blur (Android 12+), and a dark vignette around the edges.
 *
 * It does not run its own clock. Call [setProgress] with 0..1 from the animator.
 */
class BoostBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Star {
        var x = 0f
        var y = 0f
        var z = 1f
        var tinted = false
    }

    /** Length of the whole intro in seconds. Must match the animator that calls [setProgress]. */
    var durationSeconds = 3f

    private val density = resources.displayMetrics.density
    private val random = Random(11)
    private val stars = Array(STAR_COUNT) { Star().also { respawn(it, scatter = true) } }

    private val bgPaint = Paint().apply { color = BACKGROUND }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private var progress = 0f
    private var ringPhase = 0f
    private var cx = 0f
    private var cy = 0f
    private var focal = 0f

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // A little blur, like motion blur on the streaks.
            val radius = 2.2f * density
            setRenderEffect(
                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
            )
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        cx = w / 2f
        cy = h / 2f
        focal = h * 0.95f

        // Both gradients are circles; squashing them vertically makes them fit a wide screen.
        val squash = Matrix().apply { setScale(1f, h.toFloat() / w, cx, cy) }

        glowPaint.shader = RadialGradient(
            cx, cy, w * 0.38f,
            intArrayOf(Color.argb(110, 34, 211, 160), Color.argb(0, 34, 211, 160)),
            null, Shader.TileMode.CLAMP
        ).also { it.setLocalMatrix(squash) }

        vignettePaint.shader = RadialGradient(
            cx, cy, w / 2f,
            intArrayOf(
                Color.argb(0, 0, 0, 0),
                Color.argb(0, 0, 0, 0),
                Color.argb(110, 0, 0, 0),
                Color.argb(215, 0, 0, 0)
            ),
            floatArrayOf(0f, 0.5f, 0.8f, 1f),
            Shader.TileMode.CLAMP
        ).also { it.setLocalMatrix(squash) }
    }

    fun setProgress(t: Float) {
        val dt = ((t - progress) * durationSeconds).coerceIn(0f, 0.1f)
        progress = t
        if (focal > 0f) advance(dt)
        invalidate()
    }

    // ---- Simulation ----------------------------------------------------------------

    /** Flight speed in z-units per second. Starts slow, ends very fast. */
    private fun speed(): Float = BASE_SPEED + SPEED_GAIN * progress.pow(2.2f)

    private fun advance(dt: Float) {
        val speed = speed()
        for (s in stars) {
            s.z -= speed * dt
            val dx = abs(s.x / s.z * focal)
            val dy = abs(s.y / s.z * focal)
            if (s.z <= MIN_Z || dx > cx + 80f || dy > cy + 80f) respawn(s, scatter = false)
        }
        ringPhase += speed * dt * 0.35f
    }

    private fun respawn(s: Star, scatter: Boolean) {
        val angle = random.nextFloat() * TWO_PI
        val radius = 0.06f + random.nextFloat() * 0.80f
        s.x = cos(angle) * radius * 1.6f
        s.y = sin(angle) * radius
        s.z = if (scatter) 0.08f + random.nextFloat() * 0.92f
        else 0.85f + random.nextFloat() * 0.15f
        s.tinted = random.nextFloat() < 0.28f
    }

    // ---- Drawing -------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        if (focal <= 0f) return

        val boost = progress.pow(2.2f)
        val fadeIn = (progress / 0.12f).coerceIn(0f, 1f)

        glowPaint.alpha = (255f * (0.25f + 0.75f * boost) * fadeIn).toInt()
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        drawRings(canvas, boost, fadeIn)
        drawStreaks(canvas, fadeIn)

        canvas.drawRect(0f, 0f, w, h, vignettePaint)
    }

    private fun drawRings(canvas: Canvas, boost: Float, fadeIn: Float) {
        ringPaint.strokeWidth = 1.2f * density
        for (i in 0 until RING_COUNT) {
            var z = i.toFloat() / RING_COUNT - ringPhase
            z -= floor(z) // keep it in 0..1
            val depth = 0.08f + z * 0.92f
            val radius = focal * 0.28f / depth
            val fade = sin(Math.PI.toFloat() * z)
            val a = fade * fade * 0.20f * (0.35f + 0.65f * boost) * fadeIn
            ringPaint.color = ACCENT
            ringPaint.alpha = (a * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, radius, ringPaint)
        }
    }

    private fun drawStreaks(canvas: Canvas, fadeIn: Float) {
        // The faster we fly, the longer the streak behind each star.
        val tail = 0.03f + speed() * 0.07f
        for (s in stars) {
            val z = s.z
            val zTail = min(1f, z + tail)
            val headX = cx + s.x / z * focal
            val headY = cy + s.y / z * focal
            val tailX = cx + s.x / zTail * focal
            val tailY = cy + s.y / zTail * focal

            val near = 1f - z // 0 = far away, 1 = right at the camera
            val a = (near.pow(1.3f) * fadeIn).coerceIn(0f, 1f)
            val width = (0.6f + near * 2.6f) * density
            val color = if (s.tinted) ACCENT else STREAK

            // Wide, faint pass first: a cheap glow that also works on older phones.
            streakPaint.color = color
            streakPaint.strokeCap = Paint.Cap.ROUND
            streakPaint.alpha = (a * 60f).toInt()
            streakPaint.strokeWidth = width * 3.4f
            canvas.drawLine(tailX, tailY, headX, headY, streakPaint)

            // Sharp core on top, cut into pieces that get brighter toward the star,
            // so each streak fades out behind it instead of looking like a stick.
            streakPaint.strokeWidth = width
            for (k in 0 until TRAIL_STEPS) {
                val from = k.toFloat() / TRAIL_STEPS
                val to = (k + 1).toFloat() / TRAIL_STEPS
                streakPaint.strokeCap =
                    if (k == TRAIL_STEPS - 1) Paint.Cap.ROUND else Paint.Cap.BUTT
                streakPaint.alpha = (a * to * to * 255f).toInt()
                canvas.drawLine(
                    tailX + (headX - tailX) * from, tailY + (headY - tailY) * from,
                    tailX + (headX - tailX) * to, tailY + (headY - tailY) * to,
                    streakPaint
                )
            }
        }
    }

    private companion object {
        const val STAR_COUNT = 150
        const val RING_COUNT = 6
        const val TRAIL_STEPS = 4
        const val MIN_Z = 0.03f
        const val BASE_SPEED = 0.16f
        const val SPEED_GAIN = 2.3f
        const val TWO_PI = 6.2831855f

        val BACKGROUND = Color.rgb(5, 6, 10)
        val ACCENT = Color.rgb(34, 211, 160)
        val STREAK = Color.rgb(214, 224, 238)
    }
}
