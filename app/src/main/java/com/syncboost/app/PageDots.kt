package com.syncboost.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.min

/**
 * Page dots under the game row. The active dot is a stretched pill that slides from one dot
 * to the next. With many games only a window of dots is shown, fading out at both ends.
 */
class PageDots @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.ACCENT }
    private val pill = RectF()

    private var count = 0
    private var target = 0
    private var pos = 0f
    private var animator: ValueAnimator? = null

    fun set(count: Int, selected: Int) {
        this.count = count
        val to = selected.coerceIn(0, (count - 1).coerceAtLeast(0))
        if (to == target && animator?.isRunning == true) return
        target = to
        animator?.cancel()
        animator = ValueAnimator.ofFloat(pos, to.toFloat()).apply {
            duration = 240
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                pos = it.animatedValue as Float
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
        if (count <= 0) return
        val w = width.toFloat()
        val cy = height / 2f
        val step = 9f * density
        val half = MAX_VISIBLE / 2f * step

        // With few games the dots are centred as a group; with many, the active one stays centred.
        val centreIndex = if (count > MAX_VISIBLE) {
            pos.coerceIn((MAX_VISIBLE - 1) / 2f, count - 1 - (MAX_VISIBLE - 1) / 2f)
        } else {
            (count - 1) / 2f
        }

        for (i in 0 until count) {
            val x = w / 2f + (i - centreIndex) * step
            val d = abs(x - w / 2f)
            if (d > half) continue
            val fade = 1f - min(1f, d / half) * 0.85f
            dotPaint.color = Color.argb((90f * fade).toInt(), 160, 190, 255)
            canvas.drawCircle(x, cy, 2f * density, dotPaint)
        }

        val px = w / 2f + (pos - centreIndex) * step
        val halfW = 6f * density
        val halfH = 2.2f * density
        pill.set(px - halfW, cy - halfH, px + halfW, cy + halfH)
        canvas.drawRoundRect(pill, halfH, halfH, pillPaint)
    }

    private companion object {
        const val MAX_VISIBLE = 9
    }
}
