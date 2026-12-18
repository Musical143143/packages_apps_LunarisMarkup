/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.lunaris.markup.R

enum class Tool(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    private val minSize: Float,
    private val maxSize: Float,
    val defaultSize: Float,
    val defaultColor: Int?,
) {
    // Declaration order is the toolbar order.
    Crop(R.string.tool_crop, R.drawable.ic_crop, 0f, 0f, 0f, null),
    Text(R.string.tool_text, R.drawable.ic_text, 0.03f, 0.28f, 0.2f, 0xFFF23B50.toInt()),
    Pen(R.string.tool_pen, R.drawable.ic_pen, 0.004f, 0.06f, 0.22f, 0xFFF23B50.toInt()),
    Highlighter(
        R.string.tool_highlighter,
        R.drawable.ic_highlighter,
        0.02f,
        0.14f,
        0.3f,
        0xFFFFD600.toInt(),
    ),
    Blur(R.string.tool_blur, R.drawable.ic_blur, 0.04f, 0.26f, 0.25f, null),
    Eraser(R.string.tool_eraser, R.drawable.ic_eraser, 0.02f, 0.16f, 0.25f, null),
    Adjust(R.string.tool_adjust, R.drawable.ic_edit, 0f, 0f, 0f, null),
    Filter(R.string.tool_filter, R.drawable.ic_palette, 0f, 0f, 0f, null),
    Watermark(R.string.tool_watermark, R.drawable.ic_markup_mono, 0f, 0f, 0f, null),
    Sticker(R.string.tool_sticker, R.drawable.ic_add, 0f, 0f, 0f, null),
    ObjectEraser(
        R.string.tool_object_eraser,
        R.drawable.ic_eraser,
        0.02f,
        0.16f,
        0.25f,
        0x99FF3B30.toInt(),
    );

    val usesColor: Boolean
        get() = defaultColor != null

    fun sizeFor(fraction: Float, shortSide: Float): Float =
        shortSide * (minSize + (maxSize - minSize) * fraction)

    fun fractionFor(size: Float, shortSide: Float): Float =
        ((size / shortSide - minSize) / (maxSize - minSize)).coerceIn(0f, 1f)
}
