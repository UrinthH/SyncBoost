package com.syncboost.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.res.ResourcesCompat

/**
 * The animated "SYNCBOOST" logo for the intro. The letters spread tight, a colour
 * sweep runs across them, and a thin line underneath fills up like a boot bar.
 *
 * Want your own font? Drop a font file named brand_font.ttf (or .otf) into
 * app/src/main/res/font/ and it is picked up automatically, no code changes.
 *
 * Call [setProgress] with 0..1 from the animator.
 */
class WordmarkView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val brandFont: Typeface? = loadBrandFont(context)

    private val heavy = textPaint(
        brandFont ?: Typeface.create("sans-serif-condensed", Typeface.BOLD)
    )
    private val light = textPaint(
        brandFont ?: Typeface.create("sans-serif-condensed-light", Typeface.NORMAL)
    )
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val sweepMatrix = Matrix()
    private var sweepShader: LinearGradient? = null
    private var bandWidth = 0f
    private var baseSize = 0f
    private var progress = 0f

    fun setProgress(t: Float) {
        progress = t
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return

        var size = h * 0.17f
        val total = measureTotal(size, FINAL_SPACING)
        val maxWidth = w * 0.56f
        if (total > maxWidth) size *= maxWidth / total
        baseSize = size

        val shadow = Color.argb(170, 0, 0, 0)
        heavy.setShadowLayer(size * 0.12f, 0f, 0f, shadow)
        light.setShadowLayer(size * 0.12f, 0f, 0f, shadow)

        bandWidth = measureTotal(size, FINAL_SPACING) * 0.30f
        sweepShader = LinearGradient(
            0f, 0f, bandWidth, 0f,
            intArrayOf(
                Color.argb(0, 34, 211, 160),
                Color.argb(255, 34, 211, 160),
                Color.argb(0, 34, 211, 160)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val enter = easeOutCubic(norm(progress, 0.14f, 0.58f))
        if (enter <= 0f || baseSize <= 0f) return

        val size = baseSize
        // Letters start spread wide and pull together as the logo settles.
        val spacing = FINAL_SPACING + (1f - enter) * 0.38f
        val total = measureTotal(size, spacing)
        val firstWidth = heavy.measureText(PART_1)
        val startX = (width - total) / 2f
        val secondX = startX + firstWidth + size * GAP
        // Slides up a few pixels while it fades in.
        val baseline = height * 0.5f + size * 0.22f + (1f - enter) * size * 0.30f
        val alpha = (enter * 255f).toInt()
        heavy.alpha = alpha
        light.alpha = alpha

        canvas.save()
        val scale = 1f + (1f - enter) * 0.05f
        canvas.scale(scale, scale, width / 2f, height / 2f)

        canvas.drawText(PART_1, startX, baseline, heavy)
        canvas.drawText(PART_2, secondX, baseline, light)

        // Colour sweep across the letters.
        val sweep = norm(progress, 0.56f, 0.90f)
        val shader = sweepShader
        if (shader != null && sweep > 0f && sweep < 1f) {
            val x = lerp(startX - bandWidth, startX + total, easeInOutCubic(sweep))
            sweepMatrix.setTranslate(x, 0f)
            shader.setLocalMatrix(sweepMatrix)
            heavy.shader = shader
            light.shader = shader
            canvas.drawText(PART_1, startX, baseline, heavy)
            canvas.drawText(PART_2, secondX, baseline, light)
            heavy.shader = null
            light.shader = null
        }

        // Thin line under the wordmark that fills up from left to right.
        val lineY = baseline + size * 0.34f
        val stroke = 1.5f * density
        linePaint.strokeWidth = stroke
        linePaint.color = Color.WHITE
        linePaint.alpha = (enter * 36f).toInt()
        canvas.drawLine(startX, lineY, startX + total, lineY, linePaint)

        val fill = easeInOutCubic(norm(progress, 0.30f, 0.95f))
        if (fill > 0f) {
            val endX = startX + total * fill
            linePaint.color = ACCENT
            linePaint.alpha = alpha
            canvas.drawLine(startX, lineY, endX, lineY, linePaint)

            dotPaint.color = Color.WHITE
            dotPaint.alpha = ((1f - fill * fill * fill) * enter * 255f).toInt()
            canvas.drawCircle(endX, lineY, stroke * 2.1f, dotPaint)
        }

        canvas.restore()
    }

    /** Sets the paints to [size] and [spacing] (in em), then measures the whole wordmark. */
    private fun measureTotal(size: Float, spacing: Float): Float {
        heavy.textSize = size
        light.textSize = size
        heavy.letterSpacing = spacing
        light.letterSpacing = spacing
        // The last letter also carries trailing spacing, so take it off to centre properly.
        return heavy.measureText(PART_1) + size * GAP + light.measureText(PART_2) - spacing * size
    }

    private companion object {
        const val PART_1 = "SYNC"
        const val PART_2 = "BOOST"
        const val GAP = 0.10f
        const val FINAL_SPACING = 0.10f

        val TEXT_COLOR = Color.rgb(238, 242, 247)
        val ACCENT = Color.rgb(34, 211, 160)

        fun textPaint(face: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            color = TEXT_COLOR
            textSkewX = -0.16f // slight lean, gives it speed
        }

        fun loadBrandFont(context: Context): Typeface? = try {
            val id = context.resources.getIdentifier("brand_font", "font", context.packageName)
            if (id != 0) ResourcesCompat.getFont(context, id) else null
        } catch (e: Exception) {
            null
        }

        fun norm(v: Float, from: Float, to: Float) = ((v - from) / (to - from)).coerceIn(0f, 1f)

        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

        fun easeOutCubic(t: Float): Float {
            val u = 1f - t
            return 1f - u * u * u
        }

        fun easeInOutCubic(t: Float): Float {
            if (t < 0.5f) return 4f * t * t * t
            val u = -2f * t + 2f
            return 1f - u * u * u / 2f
        }
    }
}
