/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.model

import androidx.annotation.StringRes
import org.lunaris.markup.R

/** A colour look applied to the whole image. Values are tuned by eye, not matched to any film stock. */
enum class FilterPreset(
    @param:StringRes val label: Int,
    val saturation: Float,
    val contrast: Float,
    val warmth: Float,
) {
    None(R.string.filter_none, 1f, 1f, 0f),
    CcFilm(R.string.filter_cc_film, 0.9f, 1.1f, 0.1f),
    Fresh(R.string.filter_fresh, 1.1f, 1.05f, 0f),
    Vintage(R.string.filter_vintage, 0.7f, 1.05f, 0.3f),
    NrFilm(R.string.filter_nr_film, 0.85f, 1.15f, 0.05f),
    Clear(R.string.filter_clear, 1.05f, 1.2f, 0f),
    Vivid(R.string.filter_vivid, 1.4f, 1.1f, 0f),
    Film2(R.string.filter_film2, 0.8f, 1.1f, 0.15f),
}

/**
 * Adjustments applied to the exported image, in the order: colour filter,
 * definition, noise reduction, vignette. Each strength is 0..1.
 */
data class Grade(
    val definition: Float = 0f,
    val noise: Float = 0f,
    val vignette: Float = 0f,
    val filter: FilterPreset = FilterPreset.None,
    /** Soft glow that lifts highlights, for portraits. Classical effect, not AI. */
    val glow: Float = 0f,
    /** One-tap boost of contrast and saturation. Classical preset, not AI. */
    val enhance: Boolean = false,
) {
    val isIdentity: Boolean
        get() =
            definition == 0f &&
                noise == 0f &&
                vignette == 0f &&
                filter == FilterPreset.None &&
                glow == 0f &&
                !enhance
}
