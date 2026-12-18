/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.render

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.PorterDuff
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import org.lunaris.markup.model.Brush
import org.lunaris.markup.model.Element
import org.lunaris.markup.model.Label
import org.lunaris.markup.model.Stroke

class ElementRenderer(cells: Bitmap, width: Int, height: Int) {

    private val mosaic = cellShader(cells, width, height, BitmapShader.FILTER_MODE_NEAREST)
    private val roundMosaic: Shader =
        ComposeShader(
            tileShader(cells, width, height, dotTile(), CELL_TILE_SCALE),
            mosaic,
            PorterDuff.Mode.DST_IN,
        )
    private val paintMosaic: Shader =
        ComposeShader(
            tileShader(cells, width, height, streakTile(), STREAK_CELLS),
            mosaic,
            PorterDuff.Mode.DST_IN,
        )
    private val blur = cellShader(cells, width, height, BitmapShader.FILTER_MODE_LINEAR)

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
        }

    fun drawAll(canvas: Canvas, elements: List<Element>, live: Stroke? = null) {
        val erases = live?.brush == Brush.Eraser || elements.any { it.isEraser }
        val checkpoint = if (erases) canvas.saveLayer(null, null) else canvas.save()
        elements.forEach { draw(canvas, it) }
        live?.let { draw(canvas, it) }
        canvas.restoreToCount(checkpoint)
    }

    fun draw(canvas: Canvas, element: Element) {
        when (element) {
            is Stroke -> drawStroke(canvas, element)
            is Label -> drawLabel(canvas, element)
        }
    }

    private fun drawStroke(canvas: Canvas, stroke: Stroke) {
        paint.strokeWidth = stroke.width
        paint.strokeCap =
            if (stroke.brush == Brush.Highlighter || stroke.square) Paint.Cap.SQUARE
            else Paint.Cap.ROUND
        paint.shader =
            when (stroke.brush) {
                Brush.Mosaic -> mosaic
                Brush.Blur -> blur
                Brush.RoundMosaic -> roundMosaic
                Brush.PaintMosaic -> paintMosaic
                Brush.Pen,
                Brush.Highlighter,
                Brush.Mask,
                Brush.Eraser -> null
            }
        paint.blendMode =
            when (stroke.brush) {
                Brush.Eraser -> BlendMode.CLEAR
                Brush.Mosaic,
                Brush.Blur -> BlendMode.SRC
                else -> null
            }
        paint.color = if (paint.shader == null) stroke.color else OPAQUE
        if (stroke.brush == Brush.Highlighter) paint.alpha = HIGHLIGHTER_ALPHA
        canvas.drawPath(stroke.path, paint)
    }

    private fun drawLabel(canvas: Canvas, label: Label) {
        val checkpoint = canvas.save()
        canvas.translate(label.x, label.y)
        canvas.rotate(label.rotation)
        canvas.translate(-label.layout.width / 2f, -label.layout.height / 2f)
        if (label.background) {
            val pad = label.size * BACKGROUND_PADDING
            backgroundPaint.color =
                if (Color.luminance(label.color) > 0.4) BACKGROUND_DARK else BACKGROUND_LIGHT
            canvas.drawRoundRect(
                -pad,
                -pad,
                label.layout.width + pad,
                label.layout.height + pad,
                pad,
                pad,
                backgroundPaint,
            )
        }
        label.outlineLayout?.draw(canvas)
        label.layout.draw(canvas)
        canvas.restoreToCount(checkpoint)
    }

    private fun cellShader(cells: Bitmap, width: Int, height: Int, filter: Int) =
        BitmapShader(cells, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = filter
            setLocalMatrix(
                Matrix().apply {
                    setScale(width / cells.width.toFloat(), height / cells.height.toFloat())
                }
            )
        }

    /** A tile that covers one mosaic cell, repeated across the image. */
    private fun tileShader(
        cells: Bitmap,
        width: Int,
        height: Int,
        tile: Bitmap,
        cellsPerTile: Float,
    ): Shader =
        BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(
                Matrix().apply {
                    val sx = width / cells.width.toFloat() * cellsPerTile / tile.width
                    val sy = height / cells.height.toFloat() * cellsPerTile / tile.height
                    setScale(sx, sy)
                }
            )
        }

    /** Opaque inside a circle, transparent in the corners: masks mosaic cells into dots. */
    private fun dotTile(): Bitmap {
        val size = TILE_SIZE
        val tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val centre = (size - 1) / 2f
        val radius = size / 2f - 1f
        for (y in 0 until size) {
            for (x in 0 until size) {
                val dx = x - centre
                val dy = y - centre
                val inside = dx * dx + dy * dy <= radius * radius
                tile.setPixel(x, y, if (inside) Color.WHITE else Color.TRANSPARENT)
            }
        }
        return tile
    }

    /** Alternating opacity along diagonals, so the mosaic reads as streaks. */
    private fun streakTile(): Bitmap {
        val size = TILE_SIZE
        val tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val band = ((x + y) % STREAK_PERIOD) / STREAK_PERIOD.toFloat()
                val alpha = if (band < 0.5f) 255 else STREAK_LOW_ALPHA
                tile.setPixel(x, y, Color.argb(alpha, 255, 255, 255))
            }
        }
        return tile
    }

    private val Element.isEraser: Boolean
        get() = this is Stroke && brush == Brush.Eraser

    private companion object {
        const val HIGHLIGHTER_ALPHA = 110
        const val TILE_SIZE = 24
        const val CELL_TILE_SCALE = 1f
        const val STREAK_CELLS = 6f
        const val STREAK_PERIOD = 6
        const val STREAK_LOW_ALPHA = 150
        const val BACKGROUND_PADDING = 0.15f
        const val BACKGROUND_DARK = 0xA0000000.toInt()
        const val BACKGROUND_LIGHT = 0xD9FFFFFF.toInt()
        const val OPAQUE = 0xFF000000.toInt()
    }
}
