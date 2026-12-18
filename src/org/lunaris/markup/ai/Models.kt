/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.ai

import android.content.Context
import java.io.File

/** What a model is for. Each task maps to one detector or generator. */
enum class AiTask {
    /** Finds faces, text and other regions that should be blurred. */
    SensitiveRegions,

    /** Paints over a selected area and fills it in. */
    ObjectRemoval,

    /** Reads text out of the image. */
    TextRecognition,
}

/**
 * Describes an on-device model. The model file is looked up under the app's
 * `assets/models/` directory and is optional: when it is missing, the task
 * falls back to a no-op implementation, so the app works without any binaries.
 */
data class ModelSpec(
    val id: String,
    val task: AiTask,
    val fileName: String,
    val inputSize: Int,
)

object ModelRegistry {
    /** Every model the app knows how to load. Add entries here when binaries ship. */
    val specs: List<ModelSpec> =
        listOf(
            ModelSpec(
                id = "sensitive-regions-v1",
                task = AiTask.SensitiveRegions,
                fileName = "sensitive_regions.tflite",
                inputSize = 320,
            ),
            ModelSpec(
                id = "inpaint-v1",
                task = AiTask.ObjectRemoval,
                fileName = "inpaint.tflite",
                inputSize = 512,
            ),
            ModelSpec(
                id = "ocr-v1",
                task = AiTask.TextRecognition,
                fileName = "ocr.tflite",
                inputSize = 480,
            ),
        )

    fun specFor(task: AiTask): ModelSpec? = specs.firstOrNull { it.task == task }

    /** True when the model file for [task] is bundled with the app. */
    fun isInstalled(context: Context, task: AiTask): Boolean {
        val spec = specFor(task) ?: return false
        return assetExists(context, "models/${spec.fileName}")
    }

    private fun assetExists(context: Context, path: String): Boolean =
        try {
            context.assets.open(path).use { true }
        } catch (_: java.io.IOException) {
            false
        }

    /** Copies a bundled model into the cache directory and returns the file, or null if absent. */
    fun extract(context: Context, task: AiTask): File? {
        val spec = specFor(task) ?: return null
        val target = File(context.cacheDir, "models/${spec.fileName}")
        if (target.exists()) return target
        return try {
            target.parentFile?.mkdirs()
            context.assets.open("models/${spec.fileName}").use { input ->
                target.outputStream().use { input.copyTo(it) }
            }
            target
        } catch (_: java.io.IOException) {
            null
        }
    }
}
