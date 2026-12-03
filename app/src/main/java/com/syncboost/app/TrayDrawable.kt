package com.syncboost.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * The top bar: a dark tray hanging from the top edge of the screen. Its sides slope inwards,
 * the bottom corners are rounded, and an orange line with a soft glow runs along its lower edge.
 */
class TrayDrawable(context: Context) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val path = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f * density
        color = Palette.ACCENT
        alpha = 55
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = Palette.ACCENT_LIGHT
    }

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat() - 3f * density
        val slope = 16f * density
        val r = 14f * density
        roundedPolygon(
            path,
            floatArrayOf(0f, -4f * density, w, -4f * density, w - slope, h, slope, h),
            floatArrayOf(0f, 0f, r, r)
        )
        path.offset(bounds.left.toFloat(), bounds.top.toFloat())
        fill.shader = LinearGradient(
            0f, bounds.top.toFloat(), 0f, bounds.bottom.toFloat(),
            0xF21F130A.toInt(), 0xF2060302.toInt(), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        canvas.drawPath(path, fill)
        canvas.drawPath(path, glow)
        canvas.drawPath(path, line)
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
