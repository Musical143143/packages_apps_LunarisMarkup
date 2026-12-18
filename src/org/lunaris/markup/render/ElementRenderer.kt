/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.render

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import org.lunaris.markup.model.Brush
import org.lunaris.markup.model.Element
import org.lunaris.markup.model.Label
import org.lunaris.markup.model.Stroke

class ElementRenderer(cells: Bitmap, width: Int, height: Int) {

    private val mosaic = cellShader(cells, width, height, BitmapShader.FILTER_MODE_NEAREST)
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
                Brush.Pen,
                Brush.Highlighter,
                Brush.Mask,
                Brush.Eraser -> null
            }
        paint.blendMode =
            when {
                stroke.brush == Brush.Eraser -> BlendMode.CLEAR
                paint.shader == null -> null
                else -> BlendMode.SRC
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

    private val Element.isEraser: Boolean
        get() = this is Stroke && brush == Brush.Eraser

    private companion object {
        const val HIGHLIGHTER_ALPHA = 110
        const val BACKGROUND_PADDING = 0.15f
        const val BACKGROUND_DARK = 0xA0000000.toInt()
        const val BACKGROUND_LIGHT = 0xD9FFFFFF.toInt()
        const val OPAQUE = 0xFF000000.toInt()
    }
}
