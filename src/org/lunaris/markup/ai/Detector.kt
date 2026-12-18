/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.ai

import android.graphics.Bitmap
import android.graphics.RectF

/** Finds rectangular regions in an image, in the image's own pixel coordinates. */
interface RegionDetector {
    suspend fun detect(bitmap: Bitmap): List<RectF>
}

/** Used when no model is installed. Never finds anything, so the feature is a safe no-op. */
object NoOpDetector : RegionDetector {
    override suspend fun detect(bitmap: Bitmap): List<RectF> = emptyList()
}

/**
 * Chooses the detector for a task. Returns [NoOpDetector] until a model is
 * bundled, so callers never need to check for model files themselves.
 */
object Detectors {
    fun forTask(task: AiTask, installed: Boolean): RegionDetector =
        when {
            !installed -> NoOpDetector
            // Real TFLite-backed detectors are wired in here once binaries ship.
            else -> NoOpDetector
        }
}

/** Keeps detected regions that are large enough to matter and inside the image bounds. */
fun List<RectF>.usableRegions(imageWidth: Int, imageHeight: Int, minSide: Float = 8f): List<RectF> {
    val bounds = RectF(0f, 0f, imageWidth.toFloat(), imageHeight.toFloat())
    return mapNotNull { region ->
        val clipped = RectF(region)
        if (!clipped.intersect(bounds)) return@mapNotNull null
        if (clipped.width() < minSide || clipped.height() < minSide) null else clipped
    }
}
