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

/**
 * One line of the status panel: a small label on the left, the value on the right, and a row
 * of slanted segments underneath that fill up to the level.
 */
class StatBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val segment = Path()

    private val offPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(28, 255, 255, 255) }
    private val onPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.DIM
        typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        letterSpacing = 0.14f
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.TEXT
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private var shown = 0f
    private var color = Palette.BLUE
    private var valueText = "--"
    private var caption = ""
    private var animator: ValueAnimator? = null

    /** [fraction] is 0..1 of the bar. */
    fun show(fraction: Float, valueText: String, caption: String, color: Int) {
        this.valueText = valueText
        this.caption = caption
        this.color = color
        contentDescription = "$caption $valueText"

        val to = fraction.coerceIn(0f, 1f)
        animator?.cancel()
        animator = ValueAnimator.ofFloat(shown, to).apply {
            duration = 600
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

        val barH = 4f * density
        val barTop = h - barH
        labelPaint.textSize = 9f * density / 1.0f * 0.95f
        valuePaint.textSize = 11f * density
        val baseline = barTop - 4f * density
        canvas.drawText(caption.uppercase(), 0f, baseline, labelPaint)
        canvas.drawText(valueText, w, baseline, valuePaint)

        // Slanted segments.
        val count = SEGMENTS
        val gap = 2f * density
        val slant = 2.5f * density
        val segW = (w - slant - gap * (count - 1)) / count
        val lit = shown * count
        onPaint.color = color
        for (i in 0 until count) {
            val x = i * (segW + gap)
            segment.reset()
            segment.moveTo(x + slant, barTop)
            segment.lineTo(x + slant + segW, barTop)
            segment.lineTo(x + segW, barTop + barH)
            segment.lineTo(x, barTop + barH)
            segment.close()
            val on = i + 0.5f <= lit
            canvas.drawPath(segment, if (on) onPaint else offPaint)
        }
    }

    private companion object {
        const val SEGMENTS = 12
    }
}
