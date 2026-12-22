// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** AppIcons 系列共享的矢量构建辅助函数。 */
internal fun icon(name: String, autoMirror: Boolean = false, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = "AppIcons.$name",
        defaultWidth = AppIcons.VIEWPORT.dp,
        defaultHeight = AppIcons.VIEWPORT.dp,
        viewportWidth = AppIcons.VIEWPORT,
        viewportHeight = AppIcons.VIEWPORT,
        autoMirror = autoMirror,
    ).apply(block).build()

internal fun ImageVector.Builder.strokePath(width: Float = AppIcons.STROKE, block: PathBuilder.() -> Unit) {
    path(
        stroke = AppIcons.InkBrush,
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}

internal fun ImageVector.Builder.fillPath(evenOdd: Boolean = false, block: PathBuilder.() -> Unit) {
    path(
        fill = AppIcons.InkBrush,
        pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
        pathBuilder = block,
    )
}

internal fun PathBuilder.roundRect(left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
    val r = radius.coerceAtMost(minOf(right - left, bottom - top) / 2f)
    moveTo(left + r, top)
    lineTo(right - r, top)
    arcTo(r, r, 0f, false, true, right, top + r)
    lineTo(right, bottom - r)
    arcTo(r, r, 0f, false, true, right - r, bottom)
    lineTo(left + r, bottom)
    arcTo(r, r, 0f, false, true, left, bottom - r)
    lineTo(left, top + r)
    arcTo(r, r, 0f, false, true, left + r, top)
    close()
}

internal fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx + r, cy)
    arcTo(r, r, 0f, false, true, cx - r, cy)
    arcTo(r, r, 0f, false, true, cx + r, cy)
    close()
}

internal fun PathBuilder.roundedStar(cx: Float, cy: Float, outerR: Float, innerR: Float) {
    val pts = List(10) { i ->
        val r = if (i % 2 == 0) outerR else innerR
        val angle = Math.toRadians(-90.0 + i * 36.0)
        (cx + (r * cos(angle)).toFloat()) to (cy + (r * sin(angle)).toFloat())
    }
    for (i in pts.indices) {
        val prev = pts[(i + 9) % 10]
        val curr = pts[i]
        val next = pts[(i + 1) % 10]
        val cut = if (i % 2 == 0) 0.28f else 0.22f
        val sx = curr.first + (prev.first - curr.first) * cut
        val sy = curr.second + (prev.second - curr.second) * cut
        val ex = curr.first + (next.first - curr.first) * cut
        val ey = curr.second + (next.second - curr.second) * cut
        if (i == 0) moveTo(sx, sy) else lineTo(sx, sy)
        quadTo(curr.first, curr.second, ex, ey)
    }
    close()
}

internal fun PathBuilder.roundedPolygon(points: List<Pair<Float, Float>>, cornerRadius: (Int) -> Float) {
    val n = points.size
    for (i in 0 until n) {
        val prev = points[(i + n - 1) % n]
        val curr = points[i]
        val next = points[(i + 1) % n]
        val dPrev = hypot(prev.first - curr.first, prev.second - curr.second)
        val dNext = hypot(next.first - curr.first, next.second - curr.second)
        val r = cornerRadius(i).coerceAtMost(minOf(dPrev, dNext) * 0.46f)
        val sx = curr.first + (prev.first - curr.first) / dPrev * r
        val sy = curr.second + (prev.second - curr.second) / dPrev * r
        val ex = curr.first + (next.first - curr.first) / dNext * r
        val ey = curr.second + (next.second - curr.second) / dNext * r
        if (i == 0) moveTo(sx, sy) else lineTo(sx, sy)
        quadTo(curr.first, curr.second, ex, ey)
    }
    close()
}

internal fun PathBuilder.cloudOutline(yOffset: Float = 0f) {
    moveTo(7.4f, 18.2f + yOffset)
    lineTo(16.8f, 18.2f + yOffset)
    arcTo(3.7f, 3.7f, 0f, false, false, 17.5f, 10.9f + yOffset)
    arcTo(5.3f, 5.3f, 0f, false, false, 7.2f, 9.7f + yOffset)
    arcTo(4.3f, 4.3f, 0f, false, false, 7.4f, 18.2f + yOffset)
    close()
}
