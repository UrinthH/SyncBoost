package com.syncboost.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator

/**
 * What sits behind and under the selected game: a soft orange light and a round glowing
 * platform the card stands on. Drawn once per size; only the platform's glow breathes.
 */
class StageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 10, 6) }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Palette.ACCENT_LIGHT
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        color = Palette.ACCENT
    }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = Palette.ACCENT
        alpha = 110
    }
    private val rect = RectF()

    private var has = false
    private var cx = 0f
    private var top = 0f
    private var cw = 0f
    private var ch = 0f
    private var pulse = 1f
    private var animator: ValueAnimator? = null

    init {
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Tells the stage where the selected card is (x centre, top, width and height in pixels). */
    fun setCard(centerX: Float, cardTop: Float, cardWidth: Float, cardHeight: Float) {
        cx = centerX
        top = cardTop
        cw = cardWidth
        ch = cardHeight
        has = true

        val glowY = top + ch * 0.55f
        glowPaint.shader = RadialGradient(
            cx, glowY, cw * 0.85f,
            intArrayOf(Color.argb(95, 255, 122, 24), Color.argb(0, 255, 122, 24)),
            null, Shader.TileMode.CLAMP
        )
        val discY = top + ch + 6f * density
        discPaint.shader = LinearGradient(
            0f, discY - 12f * density, 0f, discY + 12f * density,
            Color.rgb(54, 30, 16), Color.rgb(10, 6, 4), Shader.TileMode.CLAMP
        )
        invalidate()
    }

    private fun start() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0.6f, 1f).apply {
            duration = 1600
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                pulse = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stop() {
        animator?.cancel()
        animator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (windowVisibility == VISIBLE) start()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) start() else stop()
    }

    override fun onDraw(canvas: Canvas) {
        if (!has) return
        val d = density
        canvas.drawCircle(cx, top + ch * 0.55f, cw * 0.85f, glowPaint)

        val discY = top + ch + 6f * d
        val half = cw * 0.48f

        // Light spilling under the platform.
        blobPaint.shader = RadialGradient(
            cx, discY + 12f * d, half * 1.25f,
            Color.argb((120f * pulse).toInt(), 255, 122, 24), Color.argb(0, 255, 122, 24),
            Shader.TileMode.CLAMP
        )
        canvas.save()
        canvas.scale(1f, 0.28f, cx, discY + 12f * d)
        canvas.drawCircle(cx, discY + 12f * d, half * 1.25f, blobPaint)
        canvas.restore()

        // The lower glowing ring.
        ringPaint.alpha = (255f * pulse).toInt()
        rect.set(cx - half * 1.04f, discY - 2f * d + 9f * d, cx + half * 1.04f, discY + 22f * d + 9f * d)
        canvas.drawOval(rect, ringPaint)

        // Side of the platform, then its top face.
        rect.set(cx - half, discY - 12f * d + 5f * d, cx + half, discY + 12f * d + 5f * d)
        canvas.drawOval(rect, bodyPaint)
        rect.set(cx - half, discY - 12f * d, cx + half, discY + 12f * d)
        canvas.drawOval(rect, discPaint)
        canvas.drawOval(rect, rimPaint)
        rect.inset(14f * d, 4f * d)
        canvas.drawOval(rect, innerPaint)
    }
}
