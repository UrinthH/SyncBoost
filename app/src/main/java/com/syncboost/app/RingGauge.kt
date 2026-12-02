package com.syncboost.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A round gauge: a ring that fills to a fraction, with the value in the middle and a tiny
 * caption under it. The ring animates from its old value to the new one and ends in a
 * bright dot so the level is easy to read at a glance.
 */
class RingGauge @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val rect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(38, 143, 180, 255)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Palette.TEXT
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Palette.DIM
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = 0.08f
    }

    private var shown = 0f
    private var color = Palette.BLUE
    private var valueText = "--"
    private var caption = ""
    private var animator: ValueAnimator? = null

    /** Sets what the gauge shows. [fraction] is 0..1 of the ring. */
    fun show(fraction: Float, valueText: String, caption: String, color: Int) {
        this.valueText = valueText
        this.caption = caption
        this.color = color
        contentDescription = "$caption $valueText"

        val to = fraction.coerceIn(0f, 1f)
        animator?.cancel()
        animator = ValueAnimator.ofFloat(shown, to).apply {
            duration = 700
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // The gauge is a circle centred in whatever space it gets, so it grows with the panel.
        val size = min(w, h) - 2f * density
        val left = (w - size) / 2f
        val top = (h - size) / 2f

        val stroke = size * 0.085f
        val inset = stroke * 1.2f
        rect.set(left + inset, top + inset, left + size - inset, top + size - inset)

        trackPaint.strokeWidth = stroke
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)

        if (shown > 0.001f) {
            val sweep = 360f * shown
            arcPaint.color = color
            // A soft wide pass first: a cheap glow.
            arcPaint.alpha = 55
            arcPaint.strokeWidth = stroke * 1.9f
            canvas.drawArc(rect, -90f, sweep, false, arcPaint)
            arcPaint.alpha = 255
            arcPaint.strokeWidth = stroke
            canvas.drawArc(rect, -90f, sweep, false, arcPaint)

            // Bright dot at the tip of the ring.
            if (shown in 0.02f..0.985f) {
                val radius = rect.width() / 2f
                val a = Math.toRadians((-90f + sweep).toDouble())
                val x = rect.centerX() + radius * cos(a).toFloat()
                val y = rect.centerY() + radius * sin(a).toFloat()
                dotPaint.color = Color.WHITE
                canvas.drawCircle(x, y, stroke * 0.62f, dotPaint)
            }
        }

        // Value first, shrunk if needed so "100%" never touches the ring.
        val inner = rect.width() - stroke * 2.2f
        var valueSize = size * 0.27f
        valuePaint.textSize = valueSize
        val valueWidth = valuePaint.measureText(valueText)
        if (valueWidth > inner * 0.86f) valueSize *= inner * 0.86f / valueWidth
        valuePaint.textSize = valueSize
        val captionSize = size * 0.15f
        captionPaint.textSize = captionSize

        // Centre the value + caption block in the ring.
        val block = valueSize + captionSize * 1.25f
        val valueBaseline = top + size / 2f - block / 2f + valueSize * 0.8f
        canvas.drawText(valueText, left + size / 2f, valueBaseline, valuePaint)
        canvas.drawText(caption, left + size / 2f, valueBaseline + captionSize * 1.4f, captionPaint)
    }
}
