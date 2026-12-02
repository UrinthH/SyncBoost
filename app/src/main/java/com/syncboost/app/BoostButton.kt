package com.syncboost.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat

/**
 * The main action button. At rest it is a glowing blue pill with a light sweep that glides
 * across every few seconds. While boosting it turns into a progress bar: the pill fills up
 * with the name of the current step on it.
 */
class BoostButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var idleLabel = "BOOST & PLAY"
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val pill = RectF()
    private val path = Path()
    private val icon = ContextCompat.getDrawable(context, R.drawable.ic_rocket)?.mutate()

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.12f
        color = Color.WHITE
    }

    private val shineMatrix = Matrix()
    private var fillShader: LinearGradient? = null
    private var shineShader: LinearGradient? = null
    private var bandWidth = 0f

    private var busy = false
    private var stage = ""
    private var progress = 0f
    private var progressAnim: ValueAnimator? = null

    private var shine = 0f
    private var shineAnim: ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
    }

    // ---- State -----------------------------------------------------------------------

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

    // ---- Light sweep (only runs while the button is on screen) -----------------------

    private fun startShine() {
        if (shineAnim?.isRunning == true) return
        shineAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3600
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                shine = it.animatedValue as Float
                if (!busy) invalidate()
            }
            start()
        }
    }

    private fun stopShine() {
        shineAnim?.cancel()
        shineAnim = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (windowVisibility == VISIBLE) startShine()
    }

    override fun onDetachedFromWindow() {
        stopShine()
        progressAnim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) startShine() else stopShine()
    }

    // ---- Drawing ---------------------------------------------------------------------

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        val m = GLOW_MARGIN_DP * density
        pill.set(m, m, w - m, h - m)

        fillShader = LinearGradient(
            pill.left, 0f, pill.right, 0f,
            Color.rgb(20, 78, 255), Color.rgb(0, 190, 255), Shader.TileMode.CLAMP
        )
        gloss.shader = LinearGradient(
            0f, pill.top, 0f, pill.centerY(),
            Color.argb(110, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
        )
        bandWidth = pill.height() * 1.8f
        shineShader = LinearGradient(
            0f, 0f, bandWidth, 0f,
            intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(120, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (pill.width() <= 0f) return

        val r = pill.height() / 2f
        val pressScale = if (isPressed && !busy) 0.97f else 1f
        canvas.save()
        canvas.scale(pressScale, pressScale, w / 2f, h / 2f)

        // Outer glow: a few soft, growing outlines behind the pill.
        if (isEnabled) {
            val strength = if (busy) 0.4f + 0.6f * progress else 1f
            for (k in 1..4) {
                val grow = k * 1.8f * density
                glowPaint.color = Palette.BLUE
                glowPaint.alpha = (85f / k * strength).toInt()
                canvas.drawRoundRect(
                    pill.left - grow, pill.top - grow, pill.right + grow, pill.bottom + grow,
                    r + grow, r + grow, glowPaint
                )
            }
        }

        path.reset()
        path.addRoundRect(pill, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)

        val fillX = pill.left + pill.width() * progress
        when {
            busy -> {
                fillPaint.shader = null
                fillPaint.color = Color.argb(225, 10, 20, 44)
                canvas.drawRect(pill, fillPaint)

                fillPaint.shader = fillShader
                canvas.drawRect(pill.left, pill.top, fillX, pill.bottom, fillPaint)
                canvas.drawRect(pill.left, pill.top, fillX, pill.centerY(), gloss)

                // Bright edge on the front of the fill.
                fillPaint.shader = null
                fillPaint.color = Color.argb(210, 255, 255, 255)
                canvas.drawRect(fillX - 2f * density, pill.top, fillX, pill.bottom, fillPaint)
            }
            isEnabled -> {
                fillPaint.shader = fillShader
                canvas.drawRect(pill, fillPaint)
                canvas.drawRect(pill.left, pill.top, pill.right, pill.centerY(), gloss)

                val p = shine / SHINE_PORTION
                val band = shineShader
                if (p < 1f && band != null) {
                    val x = pill.left - bandWidth + (pill.width() + bandWidth) * p
                    shineMatrix.setTranslate(x, 0f)
                    band.setLocalMatrix(shineMatrix)
                    shinePaint.shader = band
                    canvas.drawRect(pill, shinePaint)
                }
            }
            else -> {
                fillPaint.shader = null
                fillPaint.color = Color.argb(70, 100, 116, 139)
                canvas.drawRect(pill, fillPaint)
            }
        }
        canvas.restore() // end of the pill clip

        // Thin bright rim.
        strokePaint.color = if (busy) Color.argb(180, 47, 155, 255) else Color.argb(110, 200, 230, 255)
        strokePaint.strokeWidth = 1.2f * density
        val half = 0.6f * density
        canvas.drawRoundRect(
            pill.left + half, pill.top + half, pill.right - half, pill.bottom - half,
            r - half, r - half, strokePaint
        )

        drawLabel(canvas)
        canvas.restore()
    }

    private fun drawLabel(canvas: Canvas) {
        val label = if (busy) "$stage  ${(progress * 100f).toInt()}%" else idleLabel
        textPaint.textSize = pill.height() * 0.38f
        textPaint.color = if (isEnabled) Color.WHITE else Color.rgb(143, 163, 194)

        // Shrink long step names so they always fit inside the pill.
        val maxWidth = pill.width() * 0.84f
        val natural = textPaint.measureText(label)
        if (natural > maxWidth) textPaint.textSize *= maxWidth / natural

        val baseline = pill.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f
        val textWidth = textPaint.measureText(label)
        val iconSize = pill.height() * 0.46f
        val showIcon = !busy && icon != null
        val gap = if (showIcon) iconSize * 0.4f else 0f
        val total = textWidth + if (showIcon) iconSize + gap else 0f
        val left = width / 2f - total / 2f

        if (showIcon && icon != null) {
            val top = pill.centerY() - iconSize / 2f
            icon.setBounds(left.toInt(), top.toInt(), (left + iconSize).toInt(), (top + iconSize).toInt())
            icon.alpha = if (isEnabled) 255 else 120
            icon.draw(canvas)
        }
        val textCenter = left + (if (showIcon) iconSize + gap else 0f) + textWidth / 2f
        canvas.drawText(label, textCenter, baseline, textPaint)
    }

    private companion object {
        const val GLOW_MARGIN_DP = 6f
        // Share of each 3.6 second cycle spent sweeping; the rest is a pause.
        const val SHINE_PORTION = 0.30f
    }
}
