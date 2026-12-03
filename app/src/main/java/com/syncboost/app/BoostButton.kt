package com.syncboost.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator

/**
 * The main action button: a cut-corner blue plate with fine diagonal stripes. While boosting it
 * becomes a progress bar, the stripes move, and the name of the current step shows on it.
 */
class BoostButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var idleLabel = "BOOST & PLAY"
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val plate = Path()
    private val stripe = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Color.argb(34, 255, 255, 255)
    }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.16f
    }

    private var busy = false
    private var stage = ""
    private var progress = 0f
    private var progressAnim: ValueAnimator? = null
    private var shift = 0f
    private var shiftAnim: ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
    }

    /** Turns the button into a progress bar and fills it up to [target] (0..1). */
    fun showProgress(stage: String, target: Float, durationMs: Long) {
        busy = true
        this.stage = stage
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
        val c = 9f * density
        val width = w.toFloat()
        val height = h.toFloat()
        plate.reset()
        plate.moveTo(c, 0f)
        plate.lineTo(width, 0f)
        plate.lineTo(width, height - c)
        plate.lineTo(width - c, height)
        plate.lineTo(0f, height)
        plate.lineTo(0f, c)
        plate.close()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val pressed = isPressed && !busy
        canvas.save()
        canvas.clipPath(plate)

        if (busy) {
            fillPaint.color = Color.argb(255, 14, 24, 46)
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            val fillX = w * progress
            fillPaint.color = BLUE
            canvas.drawRect(0f, 0f, fillX, h, fillPaint)
            drawStripes(canvas, w, h, fillX)
            canvas.drawRect(fillX - 2f * density, 0f, fillX, h, edgePaint)
        } else {
            fillPaint.color = when {
                !isEnabled -> Color.argb(255, 38, 48, 70)
                pressed -> BLUE_PRESSED
                else -> BLUE
            }
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            if (isEnabled) drawStripes(canvas, w, h, w)
        }
        canvas.restore()

        val label = if (busy) "${stage.uppercase()}  ${(progress * 100f).toInt()}%" else idleLabel
        textPaint.textSize = h * 0.40f
        textPaint.color = if (isEnabled) Color.WHITE else Color.rgb(120, 134, 160)
        val maxWidth = w * 0.88f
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

    private companion object {
        val BLUE = Palette.BLUE
        val BLUE_PRESSED = Color.rgb(30, 120, 220)
    }
}
