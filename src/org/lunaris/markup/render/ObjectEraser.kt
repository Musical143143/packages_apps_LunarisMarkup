/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.render

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Removes marked areas by filling them from their surroundings. This is a classical
 * diffusion fill, not a generative model: it works best on small or smooth areas and
 * can smear across large or detailed ones.
 */
object ObjectEraser {

    private const val MAX_SIDE = 512
    private const val PASSES = 80
    private const val MASK_THRESHOLD = 32

    /**
     * Returns a new bitmap with the pixels under [mask] (alpha >= threshold) filled in.
     * [mask] must be the same size as [source]. The caller owns the returned bitmap.
     */
    fun erase(source: Bitmap, mask: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val scale = min(1f, MAX_SIDE / max(width, height).toFloat())
        val sw = max(1, (width * scale).roundToInt())
        val sh = max(1, (height * scale).roundToInt())
        val count = sw * sh

        val small = Bitmap.createScaledBitmap(source, sw, sh, true)
        val colours = IntArray(count)
        small.getPixels(colours, 0, sw, 0, 0, sw, sh)
        small.recycle()

        val smallMask = Bitmap.createScaledBitmap(mask, sw, sh, true)
        val maskPixels = IntArray(count)
        smallMask.getPixels(maskPixels, 0, sw, 0, 0, sw, sh)
        smallMask.recycle()
        val hole = BooleanArray(count) { (maskPixels[it] ushr 24) >= MASK_THRESHOLD }

        val red = FloatArray(count)
        val green = FloatArray(count)
        val blue = FloatArray(count)
        var knownR = 0f
        var knownG = 0f
        var knownB = 0f
        var known = 0
        for (i in 0 until count) {
            red[i] = ((colours[i] shr 16) and 0xFF).toFloat()
            green[i] = ((colours[i] shr 8) and 0xFF).toFloat()
            blue[i] = (colours[i] and 0xFF).toFloat()
            if (!hole[i]) {
                knownR += red[i]
                knownG += green[i]
                knownB += blue[i]
                known++
            }
        }
        if (known > 0) {
            // Start holes at the mean of the known pixels so the fill converges faster.
            val meanR = knownR / known
            val meanG = knownG / known
            val meanB = knownB / known
            for (i in 0 until count) {
                if (hole[i]) {
                    red[i] = meanR
                    green[i] = meanG
                    blue[i] = meanB
                }
            }
        }

        repeat(PASSES) {
            for (y in 0 until sh) {
                for (x in 0 until sw) {
                    val idx = y * sw + x
                    if (!hole[idx]) continue
                    var sr = 0f
                    var sg = 0f
                    var sb = 0f
                    var n = 0
                    if (x > 0) { sr += red[idx - 1]; sg += green[idx - 1]; sb += blue[idx - 1]; n++ }
                    if (x < sw - 1) { sr += red[idx + 1]; sg += green[idx + 1]; sb += blue[idx + 1]; n++ }
                    if (y > 0) { sr += red[idx - sw]; sg += green[idx - sw]; sb += blue[idx - sw]; n++ }
                    if (y < sh - 1) { sr += red[idx + sw]; sg += green[idx + sw]; sb += blue[idx + sw]; n++ }
                    if (n > 0) {
                        red[idx] = sr / n
                        green[idx] = sg / n
                        blue[idx] = sb / n
                    }
                }
            }
        }

        val filled = IntArray(count) { i ->
            if (hole[i]) pack(red[i], green[i], blue[i]) else colours[i]
        }
        val filledSmall = Bitmap.createBitmap(filled, sw, sh, Bitmap.Config.ARGB_8888)
        val upscaled = Bitmap.createScaledBitmap(filledSmall, width, height, true)
        filledSmall.recycle()

        val fullCount = width * height
        val fillPixels = IntArray(fullCount)
        upscaled.getPixels(fillPixels, 0, width, 0, 0, width, height)
        upscaled.recycle()
        val maskFull = IntArray(fullCount)
        mask.getPixels(maskFull, 0, width, 0, 0, width, height)
        val result = source.copy(Bitmap.Config.ARGB_8888, true)
        val outPixels = IntArray(fullCount)
        result.getPixels(outPixels, 0, width, 0, 0, width, height)
        for (i in 0 until fullCount) {
            if ((maskFull[i] ushr 24) >= MASK_THRESHOLD) outPixels[i] = fillPixels[i]
        }
        result.setPixels(outPixels, 0, width, 0, 0, width, height)
        return result
    }

    private fun pack(r: Float, g: Float, b: Float): Int =
        (0xFF shl 24) or
            (r.roundToInt().coerceIn(0, 255) shl 16) or
            (g.roundToInt().coerceIn(0, 255) shl 8) or
            b.roundToInt().coerceIn(0, 255)
}
