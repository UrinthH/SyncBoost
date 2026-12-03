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

/**
 * The main action button. A flat blue rounded rectangle; while boosting it becomes a progress
 * bar with the name of the current step on it.
 */
class BoostButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var idleLabel = "Boost & Play"
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val rect = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = 0.03f
    }

    private var busy = false
    private var stage = ""
    private var progress = 0f
    private var progressAnim: ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
    }

    /** Turns the button into a progress bar and fills it up to [target] (0..1). */
    fun showProgress(stage: String, target: Float, durationMs: Long) {
        busy = true
        this.stage = stage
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
        busy = false
        progress = 0f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        progressAnim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        rect.set(0f, 0f, w, h)
        val r = 8f * density

        if (busy) {
            fillPaint.color = Color.argb(255, 22, 34, 60)
            canvas.drawRoundRect(rect, r, r, fillPaint)
            val save = canvas.save()
            canvas.clipRect(0f, 0f, w * progress, h)
            fillPaint.color = BLUE
            canvas.drawRoundRect(rect, r, r, fillPaint)
            canvas.restoreToCount(save)
        } else {
            fillPaint.color = when {
                !isEnabled -> Color.argb(255, 38, 48, 70)
                isPressed -> BLUE_PRESSED
                else -> BLUE
            }
            canvas.drawRoundRect(rect, r, r, fillPaint)
        }

        val label = if (busy) "$stage  ${(progress * 100f).toInt()}%" else idleLabel
        textPaint.textSize = h * 0.38f
        textPaint.color = if (isEnabled) Color.WHITE else Color.rgb(120, 134, 160)
        val maxWidth = w * 0.9f
        val natural = textPaint.measureText(label)
        if (natural > maxWidth) textPaint.textSize *= maxWidth / natural
        val baseline = h / 2f - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(label, w / 2f, baseline, textPaint)
    }

    private companion object {
        val BLUE = Color.rgb(37, 99, 235)
        val BLUE_PRESSED = Color.rgb(29, 78, 216)
    }
}
