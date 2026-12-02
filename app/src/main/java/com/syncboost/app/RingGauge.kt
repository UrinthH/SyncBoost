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
import kotlin.math.min

/**
 * A round gauge: a ring that fills up to [show]'s fraction, with a big value in the middle
 * and a small caption under it. The ring animates from its old value to the new one.
 */
class RingGauge @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val rect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(34, 255, 255, 255)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.rgb(241, 245, 249)
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.rgb(148, 163, 184)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = 0.08f
    }

    private var shown = 0f
    private var color = TEAL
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

        val stroke = min(w, h) * 0.085f
        val inset = stroke + density
        rect.set(inset, inset, w - inset, h - inset)

        trackPaint.strokeWidth = stroke
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)

        if (shown > 0.001f) {
            val sweep = 360f * shown
            arcPaint.color = color
            // Soft wide pass first: a cheap glow.
            arcPaint.alpha = 50
            arcPaint.strokeWidth = stroke * 1.7f
            canvas.drawArc(rect, -90f, sweep, false, arcPaint)
            arcPaint.alpha = 255
            arcPaint.strokeWidth = stroke
            canvas.drawArc(rect, -90f, sweep, false, arcPaint)
        }

        val valueSize = h * 0.24f
        val captionSize = h * 0.13f
        valuePaint.textSize = valueSize
        captionPaint.textSize = captionSize

        // Center the value + caption block in the ring.
        val block = valueSize + captionSize * 1.2f
        val valueBaseline = h / 2f - block / 2f + valueSize * 0.8f
        canvas.drawText(valueText, w / 2f, valueBaseline, valuePaint)
        canvas.drawText(caption, w / 2f, valueBaseline + captionSize * 1.35f, captionPaint)
    }

    companion object {
        val TEAL = Color.rgb(34, 211, 160)
        val AMBER = Color.rgb(251, 191, 36)
        val RED = Color.rgb(248, 113, 113)
        val GREY = Color.rgb(100, 116, 139)
    }
}
