package com.syncboost.app

import android.graphics.Path
import kotlin.math.hypot
import kotlin.math.min

/**
 * A parallelogram that leans right: the top edge is shifted right by [slope] times the height,
 * so the shape looks like it is moving forward. Corners are rounded by [radius].
 */
internal fun slantedPath(
    path: Path, left: Float, top: Float, right: Float, bottom: Float,
    slope: Float, radius: Float
) {
    val lean = slope * (bottom - top)
    roundedPolygon(
        path,
        floatArrayOf(
            left + lean, top,
            right, top,
            right - lean, bottom,
            left, bottom
        ),
        floatArrayOf(radius, radius, radius, radius)
    )
}

/** Closed polygon through [points] (x, y pairs) with each corner rounded by its own radius. */
internal fun roundedPolygon(path: Path, points: FloatArray, radii: FloatArray) {
    path.reset()
    val n = points.size / 2
    for (i in 0 until n) {
        val cx = points[i * 2]
        val cy = points[i * 2 + 1]
        val prev = (i + n - 1) % n
        val next = (i + 1) % n
        val px = points[prev * 2]
        val py = points[prev * 2 + 1]
        val nx = points[next * 2]
        val ny = points[next * 2 + 1]
        val dp = hypot(px - cx, py - cy)
        val dn = hypot(nx - cx, ny - cy)
        val r = min(radii[i], min(dp, dn) / 2f)
        val sx = if (dp > 0f) cx + (px - cx) / dp * r else cx
        val sy = if (dp > 0f) cy + (py - cy) / dp * r else cy
        val ex = if (dn > 0f) cx + (nx - cx) / dn * r else cx
        val ey = if (dn > 0f) cy + (ny - cy) / dn * r else cy
        if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
        path.quadTo(cx, cy, ex, ey)
    }
    path.close()
}
