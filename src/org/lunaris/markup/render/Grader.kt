/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import org.lunaris.markup.model.Grade

/** Applies a [Grade] to a bitmap. Returns [source] unchanged when there is nothing to do. */
object Grader {

    private const val ENHANCE_BOOST = 1.1f
    private const val GLOW_STRENGTH = 0.6f

    fun apply(source: Bitmap, grade: Grade): Bitmap {
        if (grade.isIdentity) return source
        val width = source.width
        val height = source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // Colour: filter preset, then definition as extra contrast. Warmth shifts red up and blue down.
        val boost = if (grade.enhance) ENHANCE_BOOST else 1f
        val contrast = grade.filter.contrast * (1f + grade.definition * 0.5f) * boost
        val shift = (1f - contrast) * 127.5f
        val warm = grade.filter.warmth * 20f
        val tone =
            ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, shift + warm,
                    0f, contrast, 0f, 0f, shift,
                    0f, 0f, contrast, 0f, shift - warm,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
        val saturation =
            ColorMatrix().apply { setSaturation(grade.filter.saturation * boost) }
        val combined = ColorMatrix().apply { setConcat(tone, saturation) }
        val colorPaint =
            Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(combined)
            }
        canvas.drawBitmap(source, 0f, 0f, colorPaint)

        // Noise reduction: blend in a softened copy. Downscale then upscale smooths fine grain.
        if (grade.noise > 0f) {
            val small =
                Bitmap.createScaledBitmap(
                    source,
                    (width / 4).coerceAtLeast(1),
                    (height / 4).coerceAtLeast(1),
                    true,
                )
            val soft = Bitmap.createScaledBitmap(small, width, height, true)
            small.recycle()
            val softPaint =
                Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (grade.noise * 0.5f * 255f).toInt() }
            canvas.drawBitmap(soft, 0f, 0f, softPaint)
            soft.recycle()
        }

        // Glow: screen-blend a heavily softened copy, so highlights bloom.
        if (grade.glow > 0f) {
            val small =
                Bitmap.createScaledBitmap(
                    source,
                    (width / 8).coerceAtLeast(1),
                    (height / 8).coerceAtLeast(1),
                    true,
                )
            val soft = Bitmap.createScaledBitmap(small, width, height, true)
            small.recycle()
            val glowPaint =
                Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (grade.glow * GLOW_STRENGTH * 255f).toInt()
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                }
            canvas.drawBitmap(soft, 0f, 0f, glowPaint)
            soft.recycle()
        }

        // Vignette: darken the edges with a radial gradient.
        if (grade.vignette > 0f) {
            val radius = maxOf(width, height) * 0.75f
            val edge = (grade.vignette * 0.6f * 255f).toInt()
            val gradient =
                RadialGradient(
                    width / 2f,
                    height / 2f,
                    radius,
                    intArrayOf(0x00000000, 0x00000000, (edge shl 24)),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            val vignettePaint = Paint().apply { shader = gradient }
            canvas.drawRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), vignettePaint)
        }
        return output
    }
}
