/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.markup.data

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lunaris.markup.model.Brush
import org.lunaris.markup.model.Document
import org.lunaris.markup.model.Stroke
import org.lunaris.markup.render.ElementRenderer
import org.lunaris.markup.render.Grader
import org.lunaris.markup.render.ObjectEraser

class SharedImage(val uri: Uri, val mimeType: String)

sealed interface DeleteResult {
    data object Deleted : DeleteResult

    data class NeedsConsent(val request: PendingIntent) : DeleteResult
}

class ImageStore(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    fun canDelete(uri: Uri): Boolean =
        uri.scheme == ContentResolver.SCHEME_CONTENT &&
            uri.authority == MediaStore.AUTHORITY &&
            uri.pathSegments.size == 4 &&
            uri.pathSegments[1] == "images" &&
            uri.lastPathSegment?.toLongOrNull() != null

    suspend fun load(uri: Uri): LoadedImage =
        withContext(Dispatchers.IO) {
            var width = 0
            var height = 0
            val preview =
                decode(uri, PREVIEW_PIXELS) { fullWidth, fullHeight ->
                    width = fullWidth
                    height = fullHeight
                }
            LoadedImage.from(preview, width, height)
        }

    suspend fun save(source: Uri, image: LoadedImage, document: Document): Uri =
        withContext(Dispatchers.IO) {
            val bitmap = render(source, image, document)
            val format = outputFormat(source, bitmap)
            val origin = readOrigin(source)
            val values =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "${origin.name}.${format.extension}")
                    put(MediaStore.MediaColumns.MIME_TYPE, format.mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, origin.folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            val collection =
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val target =
                resolver.insert(collection, values) ?: throw IOException("MediaStore insert failed")
            try {
                val stream =
                    resolver.openOutputStream(target) ?: throw IOException("No output stream")
                stream.use { format.write(bitmap, it) }
                val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(target, published, null, null)
            } catch (e: Exception) {
                resolver.delete(target, null, null)
                throw e
            } finally {
                bitmap.recycle()
            }
            target
        }

    suspend fun prepareShare(source: Uri, image: LoadedImage, document: Document): SharedImage =
        withContext(Dispatchers.IO) {
            val bitmap = render(source, image, document)
            val format = outputFormat(source, bitmap)
            val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
            val expiry = System.currentTimeMillis() - SHARE_LIFETIME_MS
            folder.listFiles()?.filter { it.lastModified() < expiry }?.forEach { it.delete() }
            val file = File(folder, "${timestampedName()}.${format.extension}")
            try {
                file.outputStream().use { format.write(bitmap, it) }
            } catch (e: Exception) {
                file.delete()
                throw e
            } finally {
                bitmap.recycle()
            }
            SharedImage(FileProvider.getUriForFile(context, FILES_AUTHORITY, file), format.mimeType)
        }

    suspend fun delete(uri: Uri): DeleteResult =
        withContext(Dispatchers.IO) {
            val writable =
                context.checkUriPermission(
                    uri,
                    Process.myPid(),
                    Process.myUid(),
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                ) == PackageManager.PERMISSION_GRANTED
            val deleted =
                try {
                    writable && resolver.delete(uri, null, null) > 0
                } catch (_: SecurityException) {
                    false
                }
            if (deleted) DeleteResult.Deleted
            else DeleteResult.NeedsConsent(MediaStore.createDeleteRequest(resolver, listOf(uri)))
        }

    private fun render(source: Uri, image: LoadedImage, document: Document): Bitmap {
        val original = decode(source, EXPORT_PIXELS)
        val scale = original.width / document.width.toFloat()
        val toPage = document.imageToPage().apply { postScale(scale, scale) }
        val crop = RectF(
            document.crop.left,
            document.crop.top,
            document.crop.right,
            document.crop.bottom,
        )
        toPage.mapRect(crop)
        val pageWidth = (document.pageWidth * scale).roundToInt()
        val pageHeight = (document.pageHeight * scale).roundToInt()
        val left = floor(crop.left + EDGE_TOLERANCE).toInt().coerceIn(0, pageWidth - 1)
        val top = floor(crop.top + EDGE_TOLERANCE).toInt().coerceIn(0, pageHeight - 1)
        val right = ceil(crop.right - EDGE_TOLERANCE).toInt().coerceIn(left + 1, pageWidth)
        val bottom = ceil(crop.bottom - EDGE_TOLERANCE).toInt().coerceIn(top + 1, pageHeight)

        val output =
            Bitmap.createBitmap(
                right - left,
                bottom - top,
                Bitmap.Config.ARGB_8888,
                original.hasAlpha(),
                original.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB),
            )
        val canvas = Canvas(output)
        val pageMatrix = Matrix(toPage).apply { postTranslate(-left.toFloat(), -top.toFloat()) }
        canvas.concat(pageMatrix)
        canvas.drawBitmap(
            original,
            null,
            RectF(0f, 0f, document.width.toFloat(), document.height.toFloat()),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        original.recycle()
        val erased =
            eraseMaskFor(document, pageMatrix, output.width, output.height)?.let { mask ->
                ObjectEraser.erase(output, mask).also {
                    mask.recycle()
                    output.recycle()
                }
            } ?: output
        val graded = Grader.apply(erased, document.grade)
        if (graded !== erased) erased.recycle()
        val renderer = ElementRenderer(image.cells, document.width, document.height)
        val visible = document.elements.filterNot { it is Stroke && it.brush == Brush.Mask }
        renderer.drawAll(Canvas(graded), visible)
        return graded
    }

    /** Rasterises the object-eraser marks into the same space as the output, or null if none. */
    private fun eraseMaskFor(
        document: Document,
        pageMatrix: Matrix,
        width: Int,
        height: Int,
    ): Bitmap? {
        val strokes = document.elements.filterIsInstance<Stroke>().filter { it.brush == Brush.Mask }
        if (strokes.isEmpty()) return null
        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(mask)
        canvas.concat(pageMatrix)
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = 0xFFFFFFFF.toInt()
            }
        strokes.forEach {
            paint.strokeWidth = it.width
            canvas.drawPath(it.path, paint)
        }
        return mask
    }

    private fun decode(
        uri: Uri,
        maxPixels: Long,
        onSize: (width: Int, height: Int) -> Unit = { _, _ -> },
    ): Bitmap {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw IOException("Unsupported source")
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            onSize(width, height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val wideGamut = info.colorSpace?.isWideGamut == true
            decoder.setTargetColorSpace(
                ColorSpace.get(
                    if (wideGamut) ColorSpace.Named.DISPLAY_P3 else ColorSpace.Named.SRGB
                )
            )
            val scale = sqrt(maxPixels / (width.toDouble() * height))
            if (scale < 1.0) {
                decoder.setTargetSize(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }

    private fun outputFormat(source: Uri, bitmap: Bitmap): OutputFormat {
        val mimeType = resolver.getType(source)
        val photo = mimeType == "image/jpeg" || mimeType == "image/heic" || mimeType == "image/heif"
        return if (photo && !bitmap.hasAlpha()) OutputFormat.Jpeg else OutputFormat.Png
    }

    private fun readOrigin(uri: Uri): Origin {
        val fallback = Origin(timestampedName(), DEFAULT_FOLDER)
        if (uri.authority != MediaStore.AUTHORITY) return fallback
        val columns =
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH)
        return try {
            resolver.query(uri, columns, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val name = cursor.getString(0)?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                val folder = cursor.getString(1)?.takeIf { path ->
                    IMAGE_FOLDERS.any { path.startsWith("$it/") }
                }
                Origin(name?.let { "${it.removeSuffix(EDITED_SUFFIX)}$EDITED_SUFFIX" } ?: fallback.name, folder ?: DEFAULT_FOLDER)
            } ?: fallback
        } catch (_: RuntimeException) {
            fallback
        }
    }

    private fun timestampedName(): String =
        "Markup_" + LocalDateTime.now().format(TIMESTAMP)

    private data class Origin(val name: String, val folder: String)

    private enum class OutputFormat(
        val mimeType: String,
        val extension: String,
        private val codec: Bitmap.CompressFormat,
        private val quality: Int,
    ) {
        Png("image/png", "png", Bitmap.CompressFormat.PNG, 100),
        Jpeg("image/jpeg", "jpg", Bitmap.CompressFormat.JPEG, 95);

        fun write(bitmap: Bitmap, stream: OutputStream) {
            if (!bitmap.compress(codec, quality, stream)) throw IOException("Encoding failed")
        }
    }

    private companion object {
        const val PREVIEW_PIXELS = 24_000_000L
        const val EXPORT_PIXELS = 64_000_000L
        const val EDGE_TOLERANCE = 0.01f
        const val SHARE_FOLDER = "shared"
        const val SHARE_LIFETIME_MS = 24 * 60 * 60 * 1000L
        const val FILES_AUTHORITY = "org.lunaris.markup.files"
        const val EDITED_SUFFIX = "_edited"
        val IMAGE_FOLDERS = listOf(Environment.DIRECTORY_PICTURES, Environment.DIRECTORY_DCIM)
        val DEFAULT_FOLDER = "${Environment.DIRECTORY_PICTURES}/Markup"
        val TIMESTAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)
    }
}
