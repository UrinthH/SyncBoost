package com.syncboost.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** A small live wave of the last few RAM readings, drawn as a smooth line over a soft fill. */
class SparkView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val values = FloatArray(SAMPLES)
    private var filled = 0

    private val line = Path()
    private val area = Path()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Palette.BLUE
    }
    private val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val xs = FloatArray(SAMPLES)
    private val ys = FloatArray(SAMPLES)

    /** Adds a new reading (0..1). The oldest one falls off the left side. */
    fun push(value: Float) {
        System.arraycopy(values, 1, values, 0, SAMPLES - 1)
        values[SAMPLES - 1] = value.coerceIn(0f, 1f)
        filled = min(SAMPLES, filled + 1)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        areaPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            Color.argb(110, 47, 155, 255), Color.argb(0, 47, 155, 255), Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (filled < 2) return
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = 2f * density

        // Zoom to the recent range so small changes are still visible, like a heart-rate trace.
        var lo = 1f
        var hi = 0f
        for (i in SAMPLES - filled until SAMPLES) {
            lo = min(lo, values[i])
            hi = max(hi, values[i])
        }
        val range = max(hi - lo, 0.08f)
        val mid = (hi + lo) / 2f

        val step = (w - 2f * pad) / (SAMPLES - 1)
        var count = 0
        for (i in SAMPLES - filled until SAMPLES) {
            xs[count] = pad + i * step
            val norm = ((values[i] - mid) / range + 0.5f).coerceIn(0f, 1f)
            ys[count] = h - pad - norm * (h - 2f * pad)
            count++
        }

        line.reset()
        line.moveTo(xs[0], ys[0])
        for (i in 1 until count) {
            val mx = (xs[i - 1] + xs[i]) / 2f
            val my = (ys[i - 1] + ys[i]) / 2f
            line.quadTo(xs[i - 1], ys[i - 1], mx, my)
        }
        line.lineTo(xs[count - 1], ys[count - 1])

        area.set(line)
        area.lineTo(xs[count - 1], h)
        area.lineTo(xs[0], h)
        area.close()
        canvas.drawPath(area, areaPaint)

        linePaint.alpha = 60
        linePaint.strokeWidth = 3.6f * density
        canvas.drawPath(line, linePaint)
        linePaint.alpha = 255
        linePaint.strokeWidth = 1.5f * density
        canvas.drawPath(line, linePaint)
    }

    private companion object {
        const val SAMPLES = 36
    }
}
