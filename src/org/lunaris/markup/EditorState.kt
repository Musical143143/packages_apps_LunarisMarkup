/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.lunaris.markup.data.LoadedImage
import org.lunaris.markup.model.Brush
import org.lunaris.markup.model.CropRatio
import org.lunaris.markup.model.Document
import org.lunaris.markup.model.Element
import org.lunaris.markup.model.Grade
import org.lunaris.markup.model.Label
import org.lunaris.markup.model.LabelFont
import org.lunaris.markup.model.Stroke
import org.lunaris.markup.model.StrokeBuilder
import org.lunaris.markup.model.Tool
import org.lunaris.markup.model.centeredCrop

@Stable
class EditorState(val image: LoadedImage) {

    private val original = Document(image.width, image.height)
    private val undoStack = mutableStateListOf<Document>()
    private val redoStack = mutableStateListOf<Document>()
    private val sizes = mutableStateMapOf<Tool, Float>()
    private val colors = mutableStateMapOf<Tool, Int>()
    private var changeBase: Document? = null
    private var nextLabelId = 0L

    var document by mutableStateOf(original)
        private set

    var tool by mutableStateOf(Tool.Crop)
        private set

    var showColors by mutableStateOf(false)
        private set

    var cropRatio by mutableStateOf(CropRatio.Free)
        private set

    var blurBrush by mutableStateOf(Brush.Mosaic)

    var textOutline by mutableStateOf(false)
        private set

    var textShadow by mutableStateOf(false)
        private set

    var textBackground by mutableStateOf(false)
        private set

    var selectedLabelId by mutableStateOf<Long?>(null)

    var resizing by mutableStateOf(false)
        private set

    private var lastFont by mutableStateOf(LabelFont.Modern)

    val content by derivedStateOf { document.copy(crop = original.crop) }

    val quarterTurns by derivedStateOf { document.quarterTurns }

    val isModified by derivedStateOf { document != original }

    val canUndo by derivedStateOf { undoStack.isNotEmpty() }

    val canRedo by derivedStateOf { redoStack.isNotEmpty() }

    val selectedLabel: Label? by derivedStateOf {
        if (tool != Tool.Text) null
        else document.elements.firstNotNullOfOrNull { element ->
            (element as? Label)?.takeIf { it.id == selectedLabelId }
        }
    }

    val hasSelectedLabel by derivedStateOf { selectedLabel != null }

    val font: LabelFont by derivedStateOf { selectedLabel?.font ?: lastFont }

    private val selectedColor: Int? by derivedStateOf { selectedLabel?.color }

    private val selectedSize: Float? by derivedStateOf {
        selectedLabel?.let { Tool.Text.fractionFor(it.size, original.shortSide) }
    }

    val brushSize: Float
        get() = tool.sizeFor(sizeFractionOf(tool), original.shortSide)

    fun sizeFractionOf(tool: Tool): Float =
        selectedSize.takeIf { tool == Tool.Text } ?: sizes[tool] ?: tool.defaultSize

    fun colorOf(tool: Tool): Int =
        selectedColor.takeIf { tool == Tool.Text } ?: colors[tool] ?: tool.defaultColor ?: BLACK

    fun selectTool(next: Tool) {
        endChange()
        tool = next
        showColors = false
        selectedLabelId = null
    }

    fun toggleColors() {
        if (!tool.usesColor) {
            selectTool(Tool.Pen)
            showColors = true
        } else {
            showColors = !showColors
        }
    }

    fun undo() {
        endChange()
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack += document
        document = previous
        cropRatio = CropRatio.Free
    }

    fun redo() {
        endChange()
        val next = redoStack.removeLastOrNull() ?: return
        undoStack += document
        document = next
        cropRatio = CropRatio.Free
    }

    fun beginChange() {
        if (changeBase == null) changeBase = document
    }

    fun endChange() {
        val base = changeBase ?: return
        changeBase = null
        if (base != document) record(base)
    }

    fun cancelChange() {
        changeBase?.let { document = it }
        changeBase = null
    }

    fun updateChange(transform: (Document) -> Document) {
        if (changeBase != null) document = transform(document)
    }

    fun startStroke(point: Offset): StrokeBuilder {
        val brush =
            when (tool) {
                Tool.Highlighter -> Brush.Highlighter
                Tool.Blur -> blurBrush
                Tool.Eraser -> Brush.Eraser
                Tool.ObjectEraser -> Brush.Mask
                else -> Brush.Pen
            }
        return StrokeBuilder(
            brush,
            colorOf(tool),
            brushSize,
            point.x,
            point.y,
        )
    }

    fun addStroke(stroke: Stroke) {
        val erasesNothing =
            stroke.brush == Brush.Eraser &&
                document.elements.none { it.isMarkup && stroke.covers(it) }
        if (erasesNothing) return
        commit(document.copy(elements = document.elements + stroke))
    }

    fun resize(fraction: Float) {
        resizing = true
        val label = selectedLabel
        sizes[tool] = fraction
        if (label != null) {
            beginChange()
            val size = Tool.Text.sizeFor(fraction, document.shortSide)
            updateChange { it.replace(label.copy(size = size)) }
        }
    }

    fun finishResize() {
        resizing = false
        endChange()
    }

    fun pickColor(color: Int) {
        colors[tool] = color
        selectedLabel?.let { commit(document.replace(it.copy(color = color))) }
    }

    fun pickFont(font: LabelFont) {
        lastFont = font
        selectedLabel?.let { commit(document.replace(it.copy(font = font))) }
    }

    fun addLabel(text: String, center: Offset) {
        val label =
            Label(
                id = nextLabelId++,
                text = text,
                x = center.x,
                y = center.y,
                size = Tool.Text.sizeFor(sizes[Tool.Text] ?: Tool.Text.defaultSize, document.shortSide),
                rotation = -90f * document.quarterTurns,
                color = colorOf(Tool.Text),
                font = lastFont,
                outline = textOutline,
                shadow = textShadow,
                background = textBackground,
            )
        commit(document.copy(elements = document.elements + label))
        selectedLabelId = label.id
    }

    /** Updates the text style defaults and, if a label is selected, applies them to it. */
    fun setTextStyle(
        outline: Boolean = textOutline,
        shadow: Boolean = textShadow,
        background: Boolean = textBackground,
    ) {
        textOutline = outline
        textShadow = shadow
        textBackground = background
        selectedLabel?.let {
            commit(
                document.replace(
                    it.copy(outline = outline, shadow = shadow, background = background)
                )
            )
        }
    }

    fun editLabel(id: Long, text: String) {
        val label = document.elements.firstOrNull { it is Label && it.id == id } as? Label ?: return
        commit(document.replace(label.copy(text = text)))
    }

    fun removeSelectedLabel() {
        val label = selectedLabel ?: return
        commit(document.copy(elements = document.elements - label))
        selectedLabelId = null
    }

    fun labelAt(point: Offset, slop: Float): Label? =
        document.elements.lastOrNull { it is Label && it.isTouchedBy(point.x, point.y, slop) }
            as? Label

    fun applyRatio(ratio: CropRatio) {
        cropRatio = ratio
        ratio.value?.let { commit(document.withPageCrop(centeredCrop(document.pageBounds, it))) }
    }

    fun updateCrop(pageCrop: Rect) = updateChange { it.withPageCrop(pageCrop) }

    /** Commits one grade change as a single undo step. */
    fun updateGrade(transform: (Grade) -> Grade) {
        commit(document.copy(grade = transform(document.grade)))
    }

    /** Live preview while a slider moves; pair with [endChange] when it lets go. */
    fun previewGrade(transform: (Grade) -> Grade) {
        beginChange()
        updateChange { it.copy(grade = transform(it.grade)) }
    }

    fun rotate() {
        cropRatio = CropRatio.Free
        commit(document.rotated())
    }

    /** Adds a small watermark label in the bottom-right corner of the crop. */
    fun addWatermark(text: String) {
        val size = Tool.Text.sizeFor(WATERMARK_FRACTION, document.shortSide)
        val probe =
            Label(
                id = -1L,
                text = text,
                x = 0f,
                y = 0f,
                size = size,
                rotation = -90f * document.quarterTurns,
                color = WHITE,
                font = lastFont,
                shadow = true,
            )
        // Measure the rendered box so the label sits fully inside the crop.
        val sideways = document.quarterTurns % 2 != 0
        val layout = probe.layout
        val width = (if (sideways) layout.height else layout.width).toFloat()
        val height = (if (sideways) layout.width else layout.height).toFloat()
        val margin = size * WATERMARK_MARGIN
        val crop = document.crop
        val centre = Offset(crop.right - margin - width / 2f, crop.bottom - margin - height / 2f)
        val label = probe.copy(id = nextLabelId++, x = centre.x, y = centre.y)
        commit(document.copy(elements = document.elements + label))
    }

    private val Element.isMarkup: Boolean
        get() = !(this is Stroke && brush == Brush.Eraser)

    private fun commit(next: Document) {
        endChange()
        if (next == document) return
        record(document)
        document = next
    }

    private fun record(previous: Document) {
        undoStack += previous
        redoStack.clear()
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val WATERMARK_FRACTION = 0.1f
        const val WATERMARK_MARGIN = 0.5f
    }
}
