/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.model

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class Brush {
    Pen,
    Highlighter,
    Mosaic,
    Blur,
    Eraser,
    /** Marks an area for the object eraser. Never exported. */
    Mask,
    /** Mosaic cells shaped as circles. */
    RoundMosaic,
    /** Mosaic cells smudged along diagonal streaks, like a paint stroke. */
    PaintMosaic,
}

enum class LabelFont(val typeface: Typeface) {
    Modern(Typeface.create("sans-serif", Typeface.BOLD)),
    Classic(Typeface.create("serif", Typeface.BOLD)),
    Mono(Typeface.create("monospace", Typeface.BOLD)),
    Script(Typeface.create("cursive", Typeface.BOLD)),
}

sealed interface Element {
    fun isTouchedBy(x: Float, y: Float, radius: Float): Boolean
}

class Stroke(
    val brush: Brush,
    val color: Int,
    val width: Float,
    val path: Path,
    private val points: FloatArray,
    val square: Boolean = false,
) : Element {

    override fun isTouchedBy(x: Float, y: Float, radius: Float): Boolean {
        val reach = radius + width / 2f
        if (points.size == 2) return hypot(points[0] - x, points[1] - y) <= reach
        for (i in 0 until points.size - 2 step 2) {
            val distance =
                segmentDistance(x, y, points[i], points[i + 1], points[i + 2], points[i + 3])
            if (distance <= reach) return true
        }
        return false
    }

    fun covers(element: Element): Boolean {
        val radius = width / 2f
        val step = radius.coerceAtLeast(1f)
        if (element.isTouchedBy(points[0], points[1], radius)) return true
        for (i in 2 until points.size step 2) {
            val startX = points[i - 2]
            val startY = points[i - 1]
            val dx = points[i] - startX
            val dy = points[i + 1] - startY
            val count = ceil(hypot(dx, dy) / step).toInt().coerceAtLeast(1)
            for (j in 1..count) {
                val t = j / count.toFloat()
                if (element.isTouchedBy(startX + dx * t, startY + dy * t, radius)) return true
            }
        }
        return false
    }
}

class StrokeBuilder(
    val brush: Brush,
    private val color: Int,
    private val width: Float,
    startX: Float,
    startY: Float,
    private val square: Boolean = false,
) {
    private val path = Path().apply { moveTo(startX, startY) }
    private var points = FloatArray(INITIAL_CAPACITY)
    private var size = 0

    init {
        append(startX, startY)
    }

    fun add(x: Float, y: Float) {
        val lastX = points[size - 2]
        val lastY = points[size - 1]
        if (lastX == x && lastY == y) return
        path.quadTo(lastX, lastY, (lastX + x) / 2f, (lastY + y) / 2f)
        append(x, y)
    }

    fun build(): Stroke {
        val complete = Path(path).apply { lineTo(points[size - 2], points[size - 1]) }
        return Stroke(brush, color, width, complete, points.copyOf(size), square)
    }

    private fun append(x: Float, y: Float) {
        if (size + 2 > points.size) points = points.copyOf(points.size * 2)
        points[size++] = x
        points[size++] = y
    }

    private companion object {
        const val INITIAL_CAPACITY = 256
    }
}

data class Label(
    val id: Long,
    val text: String,
    val x: Float,
    val y: Float,
    val size: Float,
    val rotation: Float,
    val color: Int,
    val font: LabelFont,
    val outline: Boolean = false,
    val shadow: Boolean = false,
    val background: Boolean = false,
) : Element {

    val layout: Layout by lazy { buildLayout(filled = true) }

    /** Contour drawn under the fill, only when outline is on. */
    val outlineLayout: Layout? by lazy { if (outline) buildLayout(filled = false) else null }

    /** Black or white, whichever reads better over the fill colour. */
    val contrastColor: Int
        get() = if (Color.luminance(color) > 0.4) Color.BLACK else Color.WHITE

    private fun buildLayout(filled: Boolean): Layout {
        val paint =
            TextPaint(TextPaint.ANTI_ALIAS_FLAG).also {
                it.textSize = size
                it.typeface = font.typeface
                if (filled) {
                    it.color = color
                    if (shadow) {
                        it.setShadowLayer(size * SHADOW_RADIUS, 0f, size * SHADOW_OFFSET, SHADOW_COLOR)
                    }
                } else {
                    it.style = Paint.Style.STROKE
                    it.strokeWidth = size * OUTLINE_WIDTH
                    it.strokeJoin = Paint.Join.ROUND
                    it.color = contrastColor
                }
            }
        val width = minOf(Layout.getDesiredWidth(text, paint), size * WRAP_WIDTH_IN_EMS)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, ceil(width).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()
    }

    override fun isTouchedBy(x: Float, y: Float, radius: Float): Boolean {
        val angle = Math.toRadians(-rotation.toDouble())
        val dx = x - this.x
        val dy = y - this.y
        val localX = dx * cos(angle) - dy * sin(angle)
        val localY = dx * sin(angle) + dy * cos(angle)
        return abs(localX) <= layout.width / 2f + radius && abs(localY) <= layout.height / 2f + radius
    }

    private companion object {
        const val WRAP_WIDTH_IN_EMS = 12f
        const val SHADOW_RADIUS = 0.08f
        const val SHADOW_OFFSET = 0.04f
        const val SHADOW_COLOR = 0x80000000.toInt()
        const val OUTLINE_WIDTH = 0.1f
    }
}

private fun segmentDistance(
    x: Float,
    y: Float,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
): Float {
    val dx = endX - startX
    val dy = endY - startY
    val lengthSquared = dx * dx + dy * dy
    val t =
        if (lengthSquared == 0f) 0f
        else (((x - startX) * dx + (y - startY) * dy) / lengthSquared).coerceIn(0f, 1f)
    return hypot(x - (startX + t * dx), y - (startY + t * dy))
}
