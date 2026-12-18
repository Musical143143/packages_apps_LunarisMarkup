/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.model

import android.graphics.Matrix
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

data class Document(
    val width: Int,
    val height: Int,
    val elements: List<Element> = emptyList(),
    val crop: Rect = Rect(0f, 0f, width.toFloat(), height.toFloat()),
    val quarterTurns: Int = 0,
    val grade: Grade = Grade(),
) {
    private val sideways: Boolean
        get() = quarterTurns % 2 != 0

    val pageWidth: Float
        get() = (if (sideways) height else width).toFloat()

    val pageHeight: Float
        get() = (if (sideways) width else height).toFloat()

    val pageBounds: Rect
        get() = Rect(0f, 0f, pageWidth, pageHeight)

    val shortSide: Float
        get() = minOf(width, height).toFloat()

    val isCropped: Boolean
        get() = crop != Rect(0f, 0f, width.toFloat(), height.toFloat())

    val pageCrop: Rect
        get() = imageToPage().mapRect(crop)

    fun contains(point: Offset): Boolean =
        Rect(0f, 0f, width.toFloat(), height.toFloat()).contains(point)

    fun imageToPage(): Matrix =
        Matrix().apply {
            setRotate(90f * quarterTurns)
            when (quarterTurns) {
                1 -> postTranslate(height.toFloat(), 0f)
                2 -> postTranslate(width.toFloat(), height.toFloat())
                3 -> postTranslate(0f, width.toFloat())
            }
        }

    fun withPageCrop(pageCrop: Rect): Document {
        val mapped = imageToPage().inverted().mapRect(pageCrop)
        return copy(
            crop =
                Rect(
                    mapped.left.coerceIn(0f, width.toFloat()),
                    mapped.top.coerceIn(0f, height.toFloat()),
                    mapped.right.coerceIn(0f, width.toFloat()),
                    mapped.bottom.coerceIn(0f, height.toFloat()),
                )
        )
    }

    fun rotated(): Document = copy(quarterTurns = (quarterTurns + 1) % 4)

    fun replace(label: Label): Document =
        copy(elements = elements.map { if (it is Label && it.id == label.id) label else it })
}

fun Matrix.inverted(): Matrix = Matrix().also { invert(it) }

fun Matrix.mapRect(rect: Rect): Rect {
    val mapped = RectF(rect.left, rect.top, rect.right, rect.bottom)
    mapRect(mapped)
    return Rect(mapped.left, mapped.top, mapped.right, mapped.bottom)
}
