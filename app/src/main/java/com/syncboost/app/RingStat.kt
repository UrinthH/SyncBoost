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

/** A small ring with the value inside and a tiny label under it, for the top bar. */
class RingStat @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val box = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Color.argb(48, 255, 255, 255)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.TEXT
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.DIM
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        letterSpacing = 0.12f
    }

    private var shown = 0f
    private var valueText = "--"
    private var caption = ""
    private var animator: ValueAnimator? = null

    /** [fraction] is 0..1 of the ring. */
    fun show(fraction: Float, valueText: String, caption: String, color: Int) {
        this.valueText = valueText
        this.caption = caption
        arcPaint.color = color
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

        val captionSize = 7f * density
        val diameter = min(w, h - captionSize - 3f * density) - arcPaint.strokeWidth
        val cx = w / 2f
        val cy = arcPaint.strokeWidth / 2f + diameter / 2f + 1f * density
        box.set(cx - diameter / 2f, cy - diameter / 2f, cx + diameter / 2f, cy + diameter / 2f)
        canvas.drawOval(box, trackPaint)
        if (shown > 0.005f) canvas.drawArc(box, -90f, 360f * shown, false, arcPaint)

        valuePaint.textSize = 9f * density
        val limit = diameter * 0.78f
        val natural = valuePaint.measureText(valueText)
        if (natural > limit) valuePaint.textSize *= limit / natural
        canvas.drawText(valueText, cx, cy - (valuePaint.ascent() + valuePaint.descent()) / 2f, valuePaint)

        captionPaint.textSize = captionSize
        canvas.drawText(caption.uppercase(), cx, h - 1f * density, captionPaint)
    }
}
