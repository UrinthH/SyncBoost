package com.syncboost.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * Panel background with two cut corners (top-left and bottom-right), a thin outline and a short
 * accent tick in the top-left corner.
 */
class HudDrawable(context: Context, private val tick: Boolean = true) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val cut = 8f * density
    private val path = Path()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xE0070D1C.toInt()
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = 0x4778AAFF
    }
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = Palette.BLUE
    }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        val half = density / 2f
        val l = bounds.left + half
        val t = bounds.top + half
        val r = bounds.right - half
        val b = bounds.bottom - half
        path.reset()
        path.moveTo(l + cut, t)
        path.lineTo(r, t)
        path.lineTo(r, b - cut)
        path.lineTo(r - cut, b)
        path.lineTo(l, b)
        path.lineTo(l, t + cut)
        path.close()
    }

    override fun draw(canvas: Canvas) {
        canvas.drawPath(path, fill)
        canvas.drawPath(path, line)
        if (tick) {
            val l = bounds.left + density
            val t = bounds.top + density
            canvas.drawLine(l + cut, t, l + cut + 12f * density, t, accent)
        }
    }

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
