package com.syncboost.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator

/**
 * The main action button: a glossy orange plate that leans right, like the cards. While boosting
 * it becomes a progress bar, the stripes move, and the percentage shows on it.
 */
class BoostButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var idleLabel = "START"
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val plate = Path()
    private val stripe = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 255, 255) }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f * density
        color = Palette.ACCENT_LIGHT
        alpha = 70
    }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = Color.argb(200, 255, 226, 180)
    }
    private val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Color.argb(40, 255, 255, 255)
    }
    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.14f
        setShadowLayer(2f * density, 0f, 1f * density, Color.argb(90, 80, 20, 0))
    }

    private var busy = false
    private var progress = 0f
    private var progressAnim: ValueAnimator? = null
    private var shift = 0f
    private var shiftAnim: ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
    }

    /** Turns the button into a progress bar and fills it up to [target] (0..1). */
    @Suppress("UNUSED_PARAMETER")
    fun showProgress(stage: String, target: Float, durationMs: Long) {
        busy = true
        contentDescription = stage
        startShift()
        progressAnim?.cancel()
        progressAnim = ValueAnimator.ofFloat(progress, target.coerceIn(0f, 1f)).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        invalidate()
    }

    fun showIdle() {
        progressAnim?.cancel()
        stopShift()
        busy = false
        progress = 0f
        contentDescription = null
        invalidate()
    }

    /** Moves the stripes while the button is busy. */
    private fun startShift() {
        if (shiftAnim?.isRunning == true) return
        shiftAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                shift = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopShift() {
        shiftAnim?.cancel()
        shiftAnim = null
    }

    override fun onDetachedFromWindow() {
        progressAnim?.cancel()
        stopShift()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val inset = 3f * density
        slantedPath(plate, inset, inset, w - inset, h - inset, 0.22f, 7f * density)
    }

    private fun gradient(top: Int, bottom: Int) =
        LinearGradient(0f, 0f, 0f, height.toFloat(), top, bottom, Shader.TileMode.CLAMP)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val active = isEnabled
        if (active) canvas.drawPath(plate, glowPaint)

        canvas.save()
        canvas.clipPath(plate)
        if (busy) {
            fillPaint.shader = null
            fillPaint.color = Color.argb(255, 40, 22, 12)
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            val fillX = w * progress
            fillPaint.shader = gradient(Palette.ACCENT_LIGHT, Palette.ACCENT)
            canvas.drawRect(0f, 0f, fillX, h, fillPaint)
            drawStripes(canvas, w, h, fillX)
            canvas.drawRect(fillX - 2f * density, 0f, fillX, h, headPaint)
        } else {
            fillPaint.shader = when {
                !active -> gradient(Color.rgb(70, 58, 50), Color.rgb(46, 38, 32))
                isPressed -> gradient(Palette.ACCENT, Palette.ACCENT_DEEP)
                else -> gradient(Palette.ACCENT_LIGHT, Palette.ACCENT)
            }
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            if (active) canvas.drawRect(0f, 0f, w, h * 0.46f, glossPaint)
        }
        canvas.restore()
        edgePaint.alpha = if (active) 200 else 60
        canvas.drawPath(plate, edgePaint)

        val label = if (busy) "${(progress * 100f).toInt()}%" else idleLabel
        textPaint.textSize = h * 0.42f
        textPaint.color = if (active) Color.WHITE else Color.rgb(140, 126, 114)
        val maxWidth = w * 0.80f
        val natural = textPaint.measureText(label)
        if (natural > maxWidth) textPaint.textSize *= maxWidth / natural
        val baseline = h / 2f - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(label, w / 2f, baseline, textPaint)
    }

    /** Fine diagonal stripes, drawn only up to [limit] on the x axis. */
    private fun drawStripes(canvas: Canvas, w: Float, h: Float, limit: Float) {
        val step = 12f * density
        val save = canvas.save()
        canvas.clipRect(0f, 0f, limit, h)
        stripe.reset()
        var x = -h + shift * step
        while (x < w + h) {
            stripe.moveTo(x, h)
            stripe.lineTo(x + h, 0f)
            x += step
        }
        canvas.drawPath(stripe, stripePaint)
        canvas.restoreToCount(save)
    }
}
