package com.syncboost.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The app background: a 3D tunnel you fly through.
 *
 * Real perspective, not a flat picture: a stack of octagon rings sits at different depths
 * and every point is projected onto the screen with x / depth. The rings twist and the
 * whole tunnel snakes left and right as it comes toward you, with glowing streaks flying
 * past. Pressing Boost in the app speeds the flight up and zooms the camera in a little.
 *
 * Call [startCruise] when the screen is visible and [stopCruise] when it is not, so it
 * never uses the GPU in the background (for example while the game is open).
 */
class BoostBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** 0..1: overall brightness. Kept below 1 so the buttons on top stay easy to read. */
    var intensity = 0.65f

    private val density = resources.displayMetrics.density
    private val random = Random(7)

    // Tunnel rings: every ring has SIDES projected corner points.
    private val ringPts = FloatArray(RINGS * SIDES * 2)
    private val ringS = FloatArray(RINGS)
    private val ringAlpha = FloatArray(RINGS)
    private val ringWidth = FloatArray(RINGS)
    private val ringColor = IntArray(RINGS)
    private val segs = FloatArray(SIDES * 4)

    // Streak particles, grouped into a few buckets so each bucket is a single draw call.
    private val pAngle = FloatArray(PARTICLES)
    private val pRadius = FloatArray(PARTICLES)
    private val pDepth = FloatArray(PARTICLES)
    private val pTint = BooleanArray(PARTICLES)
    private val segBuf = Array(BUCKETS) { FloatArray(PARTICLES * 4) }
    private val segCount = IntArray(BUCKETS)
    private val tmp = FloatArray(4)

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bandPaths = ArrayList<Path>()
    private val bandShaders = ArrayList<LinearGradient>()
    private val blurActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private var cx = 0f
    private var cy = 0f
    private var baseFocal = 0f
    private var focal = 0f

    private var phase = 0f
    private var clock = 0f
    private var roll = 0f
    private var speed = CRUISE_SPEED
    private var boostLevel = 0f
    private var fade = 0f

    private var running = false
    private var boosting = false
    private var surgeLeft = 0f
    private var pulseT = -1f // -1 = no shockwave; otherwise 0..1 progress of the ring
    private var lastFrameMs = 0L

    private val frameLoop = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.uptimeMillis()
            val dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
            lastFrameMs = now
            update(dt)
            invalidate()
            postOnAnimation(this)
        }
    }

    init {
        for (k in 0 until PARTICLES) respawn(k, true)
        if (blurActive) {
            // A little blur: soft glow on the lines (Android 12 and newer).
            val radius = BLUR_DP * density
            setRenderEffect(
                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
            )
        }
    }

    // ---- Control ---------------------------------------------------------------------

    fun startCruise() {
        if (running) return
        running = true
        lastFrameMs = SystemClock.uptimeMillis()
        postOnAnimation(frameLoop)
    }

    fun stopCruise() {
        running = false
        removeCallbacks(frameLoop)
    }

    /** True while the app is boosting: flies faster. When it turns off, it slows down smoothly. */
    fun setBoosting(on: Boolean) {
        boosting = on
        if (!on) surgeLeft = 0.9f
    }

    /** Sends a bright ring out from the middle of the tunnel, with a short flash. */
    fun pulse() {
        pulseT = 0f
    }

    override fun onDetachedFromWindow() {
        stopCruise()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        cx = w / 2f
        cy = h / 2f
        baseFocal = h * 0.5f
        focal = baseFocal

        // The gradient is a circle; squashing it vertically makes it fit a wide screen.
        val squash = Matrix().apply { setScale(1f, h.toFloat() / w, cx, cy) }
        glowPaint.shader = RadialGradient(
            cx, cy, w * 0.34f,
            intArrayOf(Color.argb(120, 47, 155, 255), Color.argb(0, 47, 155, 255)),
            null, Shader.TileMode.CLAMP
        ).also { it.setLocalMatrix(squash) }
        buildBands(w.toFloat(), h.toFloat())
    }

    /** Diagonal light bands in the top-left and bottom-right corners, like beams of blue light. */
    private fun buildBands(w: Float, h: Float) {
        bandPaths.clear()
        bandShaders.clear()
        val slope = 0.62f
        val spans = arrayOf(floatArrayOf(0.07f, 0.13f), floatArrayOf(0.17f, 0.20f))
        val flip = Matrix().apply { setRotate(180f, w / 2f, h / 2f) }
        for (corner in 0..1) {
            for (span in spans) {
                val d1 = span[0] * w
                val d2 = span[1] * w
                val path = Path().apply {
                    moveTo(d1, 0f)
                    lineTo(d2, 0f)
                    lineTo(0f, d2 * slope)
                    lineTo(0f, d1 * slope)
                    close()
                }
                val colors = intArrayOf(Color.argb(150, 47, 155, 255), Color.argb(0, 36, 196, 255))
                if (corner == 0) {
                    bandPaths.add(path)
                    bandShaders.add(
                        LinearGradient(0f, 0f, d2, d2 * slope, colors, null, Shader.TileMode.CLAMP)
                    )
                } else {
                    path.transform(flip)
                    bandPaths.add(path)
                    bandShaders.add(
                        LinearGradient(w, h, w - d2, h - d2 * slope, colors, null, Shader.TileMode.CLAMP)
                    )
                }
            }
        }
    }

    // ---- Simulation ------------------------------------------------------------------

    private fun update(dt: Float) {
        if (surgeLeft > 0f) surgeLeft -= dt
        val target = if (boosting || surgeLeft > 0f) SURGE_SPEED else CRUISE_SPEED
        val rate = if (target > speed) 3.5f else 1.4f
        speed += (target - speed) * (1f - exp(-dt * rate))
        boostLevel = ((speed - CRUISE_SPEED) / (SURGE_SPEED - CRUISE_SPEED)).coerceIn(0f, 1f)

        fade = min(1f, fade + dt / 0.9f)
        clock += dt
        if (pulseT >= 0f) {
            pulseT += dt / 0.8f
            if (pulseT > 1f) pulseT = -1f
        }
        roll += (0.10f + 0.45f * boostLevel) * dt
        phase = (phase + speed * dt / DEPTH) % 1f

        for (k in 0 until PARTICLES) {
            pDepth[k] -= speed * dt * 1.35f
            if (pDepth[k] < NEAR) respawn(k, false)
        }
    }

    private fun respawn(k: Int, scatter: Boolean) {
        pAngle[k] = random.nextFloat() * TWO_PI
        pRadius[k] = 0.15f + random.nextFloat() * 0.85f
        pDepth[k] = if (scatter) NEAR + random.nextFloat() * DEPTH
        else FAR * (0.85f + random.nextFloat() * 0.15f)
        pTint[k] = random.nextFloat() < 0.3f
    }

    /**
     * Puts one point of the tunnel on the screen. [scale] is how far from the middle of the
     * tunnel it is (1 = on the wall). The sine terms bend the tunnel as it goes away.
     */
    private fun project(angle: Float, scale: Float, u: Float, out: FloatArray, i: Int) {
        val a = angle + u * TWIST + roll
        val wx = cos(a) * RX * scale + sin(clock * 0.5f + u * 0.5f) * 0.16f * u
        val wy = sin(a) * RY * scale + cos(clock * 0.4f + u * 0.42f) * 0.10f * u
        out[i] = cx + wx * focal / u
        out[i + 1] = cy + wy * focal / u
    }

    // ---- Drawing ---------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(BACKGROUND)
        if (baseFocal <= 0f) return

        focal = baseFocal * (1f + 0.14f * boostLevel)
        val flash = if (pulseT >= 0f) 1f - pulseT else 0f
        val bright = fade * intensity * (1f + 0.5f * flash)

        glowPaint.alpha = (255f * (0.25f + 0.75f * boostLevel) * bright).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        // Corner light bands, breathing slowly.
        for (i in bandPaths.indices) {
            bandPaint.shader = bandShaders[i]
            val breathe = 0.65f + 0.35f * sin(clock * 0.8f + i * 1.3f)
            bandPaint.alpha = (255f * breathe * fade * (0.8f + 0.5f * boostLevel)).toInt().coerceIn(0, 255)
            canvas.drawPath(bandPaths[i], bandPaint)
        }

        // Work out where every ring is.
        for (i in 0 until RINGS) {
            var s = i.toFloat() / RINGS - phase
            s -= floor(s) // 0 = right at the camera, 1 = far away
            ringS[i] = s
            val u = NEAR + s * DEPTH
            for (j in 0 until SIDES) {
                project(j * TWO_PI / SIDES, 1f, u, ringPts, (i * SIDES + j) * 2)
            }
            val edge = min(1f, (1f - s) / 0.35f) * min(1f, s / 0.05f)
            ringAlpha[i] = edge * (0.45f + 0.55f * (1f - s)) * bright
            ringWidth[i] = (0.8f + 1.6f / (0.5f + u)) * density
            // Teal near, blue far, and the whole tunnel glows whiter the faster we fly.
            ringColor[i] = lerpColor(lerpColor(TEAL, BLUE, s), HOT, boostLevel * 0.6f)
        }

        // Ring outlines.
        for (i in 0 until RINGS) {
            val a = ringAlpha[i]
            if (a <= 0.01f) continue
            val base = i * SIDES * 2
            for (j in 0 until SIDES) {
                val n = (j + 1) % SIDES
                segs[j * 4] = ringPts[base + j * 2]
                segs[j * 4 + 1] = ringPts[base + j * 2 + 1]
                segs[j * 4 + 2] = ringPts[base + n * 2]
                segs[j * 4 + 3] = ringPts[base + n * 2 + 1]
            }
            strokeLines(canvas, segs, SIDES * 4, ringColor[i], a, ringWidth[i])
        }

        // Lines running along the tunnel, joining each ring to the next one further away.
        for (i in 0 until RINGS) {
            val next = (i + 1) % RINGS
            if (ringS[next] <= ringS[i]) continue // this ring just wrapped around
            val a = min(ringAlpha[i], ringAlpha[next]) * 0.55f
            if (a <= 0.01f) continue
            for (j in 0 until SIDES) {
                segs[j * 4] = ringPts[(i * SIDES + j) * 2]
                segs[j * 4 + 1] = ringPts[(i * SIDES + j) * 2 + 1]
                segs[j * 4 + 2] = ringPts[(next * SIDES + j) * 2]
                segs[j * 4 + 3] = ringPts[(next * SIDES + j) * 2 + 1]
            }
            strokeLines(canvas, segs, SIDES * 4, ringColor[i], a, ringWidth[next] * 0.8f)
        }

        drawParticles(canvas, bright)

        // Shockwave ring.
        if (pulseT >= 0f) {
            val e = 1f - (1f - pulseT) * (1f - pulseT)
            linePaint.color = HOT
            linePaint.alpha = (200f * (1f - pulseT) * fade).toInt().coerceIn(0, 255)
            linePaint.strokeWidth = (2f + 7f * (1f - pulseT)) * density
            canvas.drawCircle(cx, cy, e * w * 0.75f, linePaint)
        }
    }

    private fun drawParticles(canvas: Canvas, bright: Float) {
        for (b in 0 until BUCKETS) segCount[b] = 0
        // The faster we fly, the longer each streak.
        val tail = 0.10f + speed * 0.05f

        for (k in 0 until PARTICLES) {
            val u = pDepth[k]
            if (u < NEAR) continue
            project(pAngle[k], pRadius[k], u, tmp, 0)
            project(pAngle[k], pRadius[k], u + tail, tmp, 2)

            val s = (u - NEAR) / DEPTH
            val depthBucket = if (s < 0.18f) 2 else if (s < 0.5f) 1 else 0
            val b = depthBucket * 2 + (if (pTint[k]) 1 else 0)
            val buf = segBuf[b]
            val n = segCount[b]
            buf[n] = tmp[2]
            buf[n + 1] = tmp[3]
            buf[n + 2] = tmp[0]
            buf[n + 3] = tmp[1]
            segCount[b] = n + 4
        }

        for (b in 0 until BUCKETS) {
            val n = segCount[b]
            if (n == 0) continue
            val depthBucket = b / 2
            val color = if (b % 2 == 1) TEAL else STREAK
            strokeLines(
                canvas, segBuf[b], n, color,
                PARTICLE_ALPHA[depthBucket] * bright,
                PARTICLE_WIDTH[depthBucket] * density
            )
        }
    }

    /** Draws a batch of lines. Without the blur effect (older phones) it adds a soft wide pass for glow. */
    private fun strokeLines(
        canvas: Canvas, pts: FloatArray, count: Int,
        color: Int, alpha: Float, width: Float
    ) {
        if (!blurActive) {
            linePaint.color = color
            linePaint.alpha = (alpha * 55f).toInt().coerceIn(0, 255)
            linePaint.strokeWidth = width * 3.2f
            canvas.drawLines(pts, 0, count, linePaint)
        }
        linePaint.color = color
        linePaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        linePaint.strokeWidth = width
        canvas.drawLines(pts, 0, count, linePaint)
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val r = Color.red(a) + (Color.red(b) - Color.red(a)) * t
        val g = Color.green(a) + (Color.green(b) - Color.green(a)) * t
        val bl = Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t
        return Color.rgb(r.toInt(), g.toInt(), bl.toInt())
    }

    private companion object {
        const val RINGS = 14
        const val SIDES = 8
        const val PARTICLES = 70
        const val BUCKETS = 6

        // Depth of the tunnel: rings are drawn between NEAR (at the camera) and FAR.
        const val NEAR = 0.45f
        const val FAR = 7.0f
        const val DEPTH = FAR - NEAR

        // The tunnel is wider than tall, to fill a landscape screen.
        const val RX = 1.55f
        const val RY = 1.0f
        const val TWIST = 0.10f

        const val CRUISE_SPEED = 1.1f
        const val SURGE_SPEED = 7.0f
        const val BLUR_DP = 1.1f
        const val TWO_PI = 6.2831855f

        val BACKGROUND = Color.rgb(4, 8, 20)
        val TEAL = Palette.BLUE_LIGHT
        val BLUE = Palette.BLUE_DEEP
        val STREAK = Color.rgb(205, 226, 255)
        val HOT = Color.rgb(190, 232, 255)

        // Far, middle and near streaks.
        val PARTICLE_ALPHA = floatArrayOf(0.35f, 0.60f, 0.95f)
        val PARTICLE_WIDTH = floatArrayOf(1.0f, 1.5f, 2.3f)
    }
}
