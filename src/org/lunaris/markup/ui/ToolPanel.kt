/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package org.lunaris.markup.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.lunaris.markup.EditorState
import org.lunaris.markup.R
import org.lunaris.markup.model.Brush
import org.lunaris.markup.model.CropRatio
import org.lunaris.markup.model.FilterPreset
import org.lunaris.markup.model.Label
import org.lunaris.markup.model.LabelFont
import org.lunaris.markup.model.Tool

private data class PanelPage(val tool: Tool, val colors: Boolean)

private class Swatch(val color: Int, @param:StringRes val label: Int)

private val Swatches =
    listOf(
        Swatch(0xFFF23B50.toInt(), R.string.color_red),
        Swatch(0xFFFF8A00.toInt(), R.string.color_orange),
        Swatch(0xFFFFD600.toInt(), R.string.color_yellow),
        Swatch(0xFF2EBD59.toInt(), R.string.color_green),
        Swatch(0xFF0FB5F4.toInt(), R.string.color_blue),
        Swatch(0xFF8B5CF6.toInt(), R.string.color_purple),
        Swatch(0xFFFF5FA2.toInt(), R.string.color_pink),
        Swatch(0xFFFFFFFF.toInt(), R.string.color_white),
        Swatch(0xFF000000.toInt(), R.string.color_black),
    )

@Composable
fun ToolPanel(
    editor: EditorState,
    onCustomColor: () -> Unit,
    onAddText: () -> Unit,
    onEditText: (Label) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val page = PanelPage(editor.tool, editor.showColors)
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            (fadeIn(motion.defaultEffectsSpec()) +
                scaleIn(motion.defaultSpatialSpec(), initialScale = 0.94f)) togetherWith
                fadeOut(motion.fastEffectsSpec())
        },
        contentAlignment = Alignment.Center,
        modifier = modifier.widthIn(max = 520.dp).fillMaxWidth(),
        label = "toolPanel",
    ) { shown ->
        Box(
            Modifier.fillMaxWidth().heightIn(min = 80.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                shown.colors -> ColorPanel(editor, shown.tool, onCustomColor)
                shown.tool == Tool.Crop -> CropPanel(editor)
                shown.tool == Tool.Blur -> BlurPanel(editor)
                shown.tool == Tool.Text -> TextPanel(editor, onAddText, onEditText)
                shown.tool == Tool.Adjust -> AdjustPanel(editor)
                shown.tool == Tool.Filter -> FilterPanel(editor)
                shown.tool == Tool.Watermark -> WatermarkPanel(editor)
                shown.tool == Tool.Sticker -> StickerPanel(editor)
                else -> SizeSlider(editor, shown.tool)
            }
        }
    }
}

@Composable
private fun SizeSlider(editor: EditorState, tool: Tool, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.tool_size, stringResource(tool.label))
    Slider(
        value = editor.sizeFractionOf(tool),
        onValueChange = editor::resize,
        onValueChangeFinished = editor::finishResize,
        modifier =
            modifier.fillMaxWidth().padding(horizontal = 12.dp).semantics {
                contentDescription = description
            },
    )
}

@Composable
private fun BlurPanel(editor: EditorState) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.padding(start = 12.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            BlurOption(editor, Brush.Mosaic, R.drawable.ic_mosaic, R.string.blur_mosaic)
            BlurOption(editor, Brush.Blur, R.drawable.ic_blur, R.string.blur_smooth)
        }
        FilterChip(
            selected = editor.blurSquare,
            onClick = { editor.blurSquare = !editor.blurSquare },
            label = { Text(stringResource(R.string.blur_square)) },
            modifier = Modifier.padding(start = 4.dp),
        )
        SizeSlider(editor, Tool.Blur, Modifier.weight(1f))
    }
}

@Composable
private fun BlurOption(editor: EditorState, brush: Brush, icon: Int, label: Int) {
    val view = LocalView.current
    val chosen = editor.blurBrush == brush
    ToggleButton(
        checked = chosen,
        onCheckedChange = {
            view.tick()
            editor.blurBrush = brush
        },
        modifier =
            Modifier.semantics {
                role = Role.RadioButton
                selected = chosen
            },
        shapes =
            if (brush == Brush.Mosaic) ButtonGroupDefaults.connectedLeadingButtonShapes()
            else ButtonGroupDefaults.connectedTrailingButtonShapes(),
    ) {
        ActionIcon(icon, label)
    }
}

@Composable
private fun GradeSlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        )
    }
}

@Composable
private fun AdjustPanel(editor: EditorState) {
    val grade = editor.document.grade
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        GradeSlider(
            label = stringResource(R.string.adjust_definition),
            value = grade.definition,
            onChange = { v -> editor.previewGrade { it.copy(definition = v) } },
            onFinished = editor::endChange,
        )
        GradeSlider(
            label = stringResource(R.string.adjust_noise),
            value = grade.noise,
            onChange = { v -> editor.previewGrade { it.copy(noise = v) } },
            onFinished = editor::endChange,
        )
        GradeSlider(
            label = stringResource(R.string.adjust_vignette),
            value = grade.vignette,
            onChange = { v -> editor.previewGrade { it.copy(vignette = v) } },
            onFinished = editor::endChange,
        )
        GradeSlider(
            label = stringResource(R.string.adjust_glow),
            value = grade.glow,
            onChange = { v -> editor.previewGrade { it.copy(glow = v) } },
            onFinished = editor::endChange,
        )
        FilterChip(
            selected = grade.enhance,
            onClick = { editor.updateGrade { it.copy(enhance = !it.enhance) } },
            label = { Text(stringResource(R.string.adjust_perfect)) },
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
private fun FilterPanel(editor: EditorState) {
    ConnectedChoices(
        options = FilterPreset.entries,
        chosen = editor.document.grade.filter,
        label = { stringResource(it.label) },
        onChoose = { preset -> editor.updateGrade { it.copy(filter = preset) } },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun WatermarkPanel(editor: EditorState) {
    FilledTonalIconButton(
        onClick = {
            editor.addLabel(
                stringResource(R.string.watermark_text),
                editor.document.crop.center,
            )
        },
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.padding(start = 12.dp),
    ) {
        ActionIcon(R.drawable.ic_add, R.string.action_add_watermark)
    }
}

private val Stickers = listOf("❤️", "⭐", "✨", "🔥", "😀", "🎉", "📌", "✅", "🌸", "🐶")

@Composable
private fun StickerPanel(editor: EditorState) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Stickers.forEach { emoji ->
            FilledTonalButton(onClick = { editor.addLabel(emoji, editor.document.crop.center) }) {
                Text(emoji)
            }
        }
    }
}

@Composable
private fun CropPanel(editor: EditorState) {
    val view = LocalView.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(
            onClick = {
                view.tick()
                editor.rotate()
            },
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.padding(start = 12.dp),
        ) {
            ActionIcon(R.drawable.ic_rotate, R.string.action_rotate)
        }
        ConnectedChoices(
            options = CropRatio.entries,
            chosen = editor.cropRatio,
            label = { ratioLabel(it) },
            onChoose = editor::applyRatio,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ratioLabel(ratio: CropRatio): String =
    when (ratio) {
        CropRatio.Free -> stringResource(R.string.ratio_free)
        CropRatio.Square -> stringResource(R.string.ratio_square)
        CropRatio.Portrait4x3 -> "3:4"
        CropRatio.Landscape4x3 -> "4:3"
        CropRatio.Portrait16x9 -> "9:16"
        CropRatio.Landscape16x9 -> "16:9"
    }

@Composable
private fun TextPanel(
    editor: EditorState,
    onAddText: () -> Unit,
    onEditText: (Label) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ConnectedChoices(
                options = LabelFont.entries,
                chosen = editor.font,
                label = { fontLabel(it) },
                onChoose = editor::pickFont,
                modifier = Modifier.weight(1f),
            )
            Row(Modifier.padding(start = 8.dp, end = 12.dp)) {
                if (editor.hasSelectedLabel) {
                    IconButton(
                        onClick = { editor.selectedLabel?.let(onEditText) },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        ActionIcon(R.drawable.ic_edit, R.string.action_edit_text)
                    }
                    IconButton(
                        onClick = editor::removeSelectedLabel,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        ActionIcon(R.drawable.ic_delete, R.string.action_remove_text)
                    }
                } else {
                    FilledTonalIconButton(onAddText, shapes = IconButtonDefaults.shapes()) {
                        ActionIcon(R.drawable.ic_add, R.string.action_add_text)
                    }
                }
            }
        }
        Row(
            Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = editor.textOutline,
                onClick = { editor.setTextStyle(outline = !editor.textOutline) },
                label = { Text(stringResource(R.string.text_stroke)) },
            )
            FilterChip(
                selected = editor.textShadow,
                onClick = { editor.setTextStyle(shadow = !editor.textShadow) },
                label = { Text(stringResource(R.string.text_shadow)) },
            )
            FilterChip(
                selected = editor.textBackground,
                onClick = { editor.setTextStyle(background = !editor.textBackground) },
                label = { Text(stringResource(R.string.text_background)) },
            )
        }
        SizeSlider(editor, Tool.Text)
    }
}

@Composable
private fun fontLabel(font: LabelFont): String =
    stringResource(
        when (font) {
            LabelFont.Modern -> R.string.font_modern
            LabelFont.Classic -> R.string.font_classic
            LabelFont.Mono -> R.string.font_mono
            LabelFont.Script -> R.string.font_script
        }
    )

@Composable
private fun <T> ConnectedChoices(
    options: List<T>,
    chosen: T,
    label: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scroll = rememberScrollState()
    Row(
        modifier
            .fadeScrollEdges(scroll)
            .horizontalScroll(scroll)
            .padding(horizontal = 12.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val active = option == chosen
            ToggleButton(
                checked = active,
                onCheckedChange = {
                    view.tick()
                    onChoose(option)
                },
                modifier =
                    Modifier.semantics {
                        role = Role.RadioButton
                        selected = active
                    },
                shapes =
                    when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
            ) {
                Text(label(option), maxLines = 1)
            }
        }
    }
}

private val FadeWidth = 32.dp

/** Fades whichever edge of a horizontal scroller still has content beyond it. */
private fun Modifier.fadeScrollEdges(scroll: ScrollState): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        val fade = minOf(FadeWidth.toPx(), size.width / 2f)
        val rtl = layoutDirection == LayoutDirection.Rtl
        val fadeLeft = if (rtl) scroll.canScrollForward else scroll.canScrollBackward
        val fadeRight = if (rtl) scroll.canScrollBackward else scroll.canScrollForward
        if (fadeLeft) {
            drawRect(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.Black),
                    startX = 0f,
                    endX = fade,
                ),
                size = size.copy(width = fade),
                blendMode = BlendMode.DstIn,
            )
        }
        if (fadeRight) {
            drawRect(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(Color.Black, Color.Transparent),
                    startX = size.width - fade,
                    endX = size.width,
                ),
                topLeft = androidx.compose.ui.geometry.Offset(size.width - fade, 0f),
                size = size.copy(width = fade),
                blendMode = BlendMode.DstIn,
            )
        }
    }

@Composable
private fun ColorPanel(editor: EditorState, tool: Tool, onCustomColor: () -> Unit) {
    val view = LocalView.current
    val current = editor.colorOf(tool)
    Row(
        Modifier.horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Swatches.forEach { swatch ->
            ColorSwatch(swatch, current == swatch.color) {
                view.tick()
                editor.pickColor(swatch.color)
            }
        }
        FilledTonalIconButton(onCustomColor, shapes = IconButtonDefaults.shapes()) {
            ActionIcon(R.drawable.ic_add, R.string.action_custom_color)
        }
    }
}

@Composable
private fun ColorSwatch(swatch: Swatch, chosen: Boolean, onClick: () -> Unit) {
    val description = stringResource(swatch.label)
    val color = Color(swatch.color)
    val corner by
        animateIntAsState(
            if (chosen) 30 else 50,
            MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "swatchCorner",
        )
    val shape = RoundedCornerShape(percent = corner.coerceIn(0, 50))
    Box(
        Modifier.size(48.dp)
            .clip(shape)
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(4.dp)
            .background(color, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (chosen) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = if (color.luminance() > 0.4f) Color.Black else Color.White,
            )
        }
    }
}
