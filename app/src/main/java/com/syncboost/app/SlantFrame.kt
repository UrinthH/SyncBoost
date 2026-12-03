package com.syncboost.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * A frame whose outline is a right-leaning parallelogram with rounded corners. Everything inside
 * is cut to that shape, and an orange outline with a soft glow is drawn on top. The game cards
 * and the info panel on the selected card both use it, so their edges line up.
 */
class SlantFrame @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val density = resources.displayMetrics.density
    private val path = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f * density
        color = Palette.ACCENT
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        strokeJoin = Paint.Join.ROUND
        color = Palette.ACCENT_LIGHT
    }

    private var level = 1f
    private var fillStart = 0
    private var fillEnd = 0

    /** Draws the orange outline when true. */
    var showEdge = true
        set(value) {
            field = value
            rebuild()
        }

    init {
        setWillNotDraw(false)
    }

    /** A left-to-right colour fill behind the children (0 for none). */
    fun setFill(start: Int, end: Int) {
        fillStart = start
        fillEnd = end
        rebuild()
    }

    /** 0..1: how bright the outline is. The card in the middle is 1, the others fade. */
    fun setLevel(value: Float) {
        if (value == level) return
        level = value
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuild()
    }

    private fun rebuild() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val inset = if (showEdge) 3.5f * density else 0f
        slantedPath(path, inset, inset, w - inset, h - inset, SLOPE, 9f * density)
        fillPaint.shader = if (fillStart != 0 || fillEnd != 0) {
            LinearGradient(0f, 0f, w, 0f, fillStart, fillEnd, Shader.TileMode.CLAMP)
        } else {
            null
        }
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (path.isEmpty) {
            super.dispatchDraw(canvas)
            return
        }
        if (fillPaint.shader != null) canvas.drawPath(path, fillPaint)
        val save = canvas.save()
        canvas.clipPath(path)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
        if (showEdge) {
            glowPaint.alpha = (70f * level).toInt()
            canvas.drawPath(path, glowPaint)
            linePaint.alpha = (80f + 175f * level).toInt()
            canvas.drawPath(path, linePaint)
        }
    }

    companion object {
        /** How far the top edge leans right, per unit of height. */
        const val SLOPE = 0.11f
    }
}
