/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.preview.imageeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.exifinterface.media.ExifInterface
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.messages.impl.attachments.preview.resolvedImageMimeType
import io.element.android.libraries.androidutils.bitmap.rotateToExifMetadataOrientation
import io.element.android.libraries.androidutils.bitmap.writeBitmap
import io.element.android.libraries.androidutils.file.createTmpFile
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeAnimatedImage
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeImage
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

private const val EDITED_MEDIA_DIR_NAME = "edited-media"

interface AttachmentImageEditor {
    suspend fun canEdit(localMedia: LocalMedia): Boolean

    suspend fun exportEdits(
        localMedia: LocalMedia,
        edits: AttachmentImageEdits,
    ): Result<EditedLocalMedia>
}

data class EditedLocalMedia(
    val localMedia: LocalMedia,
    val file: File,
)

@ContributesBinding(AppScope::class)
class DefaultAttachmentImageEditor(
    @ApplicationContext private val context: Context,
    private val dispatchers: CoroutineDispatchers,
) : AttachmentImageEditor {
    override suspend fun canEdit(localMedia: LocalMedia): Boolean = withContext(dispatchers.io) {
        localMedia.info.resolvedImageMimeType()
            ?.takeIf { it.isEditableStillImageMimeType() }
            ?.let { return@withContext true }

        val decodedMimeType = context.contentResolver.openInputStream(localMedia.uri)?.use { input ->
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(input, null, options)
            options.outMimeType
        }

        decodedMimeType.isEditableStillImageMimeType()
    }

    override suspend fun exportEdits(
        localMedia: LocalMedia,
        edits: AttachmentImageEdits,
    ): Result<EditedLocalMedia> = withContext(dispatchers.io) {
        runCatchingExceptions {
            val sourceMimeType = localMedia.info.resolvedImageMimeType() ?: localMedia.info.mimeType
            val exportedMimeType = exportedMimeTypeFor(sourceMimeType)
            val exifOrientation = context.contentResolver.openInputStream(localMedia.uri)?.let { input ->
                input.use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)
                }
            } ?: ExifInterface.ORIENTATION_UNDEFINED

            val decodedBitmap = context.contentResolver.openInputStream(localMedia.uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            } ?: error("Unable to decode image from ${localMedia.uri}")

            val normalizedBitmap = decodedBitmap.rotateToExifMetadataOrientation(exifOrientation)
            if (normalizedBitmap !== decodedBitmap) {
                decodedBitmap.recycle()
            }

            val transformedBitmap = normalizedBitmap.applyEdits(edits)
            if (transformedBitmap !== normalizedBitmap) {
                normalizedBitmap.recycle()
            }

            val transformedWidth = transformedBitmap.width
            val transformedHeight = transformedBitmap.height
            val cropRect = edits.cropRect.toPixelRect(
                imageWidth = transformedWidth,
                imageHeight = transformedHeight,
            )
            val isCropUnchanged = cropRect.left == 0 && cropRect.top == 0 &&
                cropRect.width() == transformedWidth && cropRect.height() == transformedHeight
            val croppedBitmap = if (isCropUnchanged) {
                transformedBitmap
            } else {
                Bitmap.createBitmap(
                    transformedBitmap,
                    cropRect.left,
                    cropRect.top,
                    cropRect.width(),
                    cropRect.height(),
                )
            }
            if (croppedBitmap !== transformedBitmap) {
                transformedBitmap.recycle()
            }

            // Draw the freehand annotations on top of the rotated, flipped and cropped picture.
            // Stroke points share the crop rect's frame of reference (normalized over the
            // rotated/flipped image), so they map straight onto it without a second transform.
            val finalBitmap = if (edits.strokes.isEmpty()) {
                croppedBitmap
            } else {
                drawStrokes(
                    croppedBitmap = croppedBitmap,
                    strokes = edits.strokes,
                    targetWidth = transformedWidth,
                    targetHeight = transformedHeight,
                    cropLeft = cropRect.left,
                    cropTop = cropRect.top,
                )
            }
            if (finalBitmap !== croppedBitmap) {
                croppedBitmap.recycle()
            }

            val editedMediaDir = File(context.cacheDir, EDITED_MEDIA_DIR_NAME).apply { mkdirs() }
            val outputFile = context.createTmpFile(baseDir = editedMediaDir, extension = compressFileExtension(exportedMimeType))
            outputFile.writeBitmap(
                bitmap = finalBitmap,
                format = compressFormat(exportedMimeType),
                quality = 90,
            )
            finalBitmap.recycle()

            EditedLocalMedia(
                localMedia = localMedia.copy(
                    uri = Uri.fromFile(outputFile),
                    info = localMedia.info.copy(mimeType = exportedMimeType),
                ),
                file = outputFile,
            )
        }
    }
}

internal fun exportedMimeTypeFor(sourceMimeType: String?): String {
    return if (sourceMimeType == MimeTypes.Png) {
        MimeTypes.Png
    } else {
        MimeTypes.Jpeg
    }
}

private fun Bitmap.applyEdits(edits: AttachmentImageEdits): Bitmap {
    val normalizedTurns = (edits.rotationQuarterTurns % 4 + 4) % 4
    if (normalizedTurns == 0 && !edits.isFlippedHorizontally && !edits.isFlippedVertically) {
        return this
    }
    val matrix = edits.rotationAndFlipMatrix(
        centerX = width / 2f,
        centerY = height / 2f,
    )
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
}

/**
 * The matrix mapping the original bitmap onto the rotated/flipped one, reused to move the freehand
 * annotations to the same place as the pixels they were drawn over.
 */
private fun AttachmentImageEdits.rotationAndFlipMatrix(
    centerX: Float,
    centerY: Float,
): Matrix {
    val normalizedTurns = (rotationQuarterTurns % 4 + 4) % 4
    return Matrix().apply {
        val scaleX = if (isFlippedHorizontally) -1f else 1f
        val scaleY = if (isFlippedVertically) -1f else 1f
        if (scaleX < 0f || scaleY < 0f) {
            postScale(scaleX, scaleY, centerX, centerY)
        }
        if (normalizedTurns != 0) {
            postRotate(normalizedTurns * 90f, centerX, centerY)
        }
    }
}

/**
 * Draws [strokes] onto a mutable copy of [croppedBitmap] and returns it.
 *
 * Stroke points are normalized `0f..1f` over the rotated/flipped image (the same frame of
 * reference as `cropRect`), so they scale onto the rotated/flipped bitmap and then need only the
 * crop origin subtracted to land exactly on the pixels they were drawn over.
 *
 * @param targetWidth width of the rotated/flipped bitmap the points are normalized against.
 * @param targetHeight height of the rotated/flipped bitmap the points are normalized against.
 */
private fun drawStrokes(
    croppedBitmap: Bitmap,
    strokes: List<AnnotationStroke>,
    targetWidth: Int,
    targetHeight: Int,
    cropLeft: Int,
    cropTop: Int,
): Bitmap {
    val width = croppedBitmap.width
    val height = croppedBitmap.height
    val mutableBitmap = croppedBitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return croppedBitmap
    val canvas = Canvas(mutableBitmap)
    val paint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }
    val shorterSide = min(width, height).toFloat()
    // Maps a normalized point onto the cropped bitmap's coordinate space.
    fun pointToPixels(point: Offset) = floatArrayOf(
        point.x.coerceIn(0f, 1f) * targetWidth - cropLeft,
        point.y.coerceIn(0f, 1f) * targetHeight - cropTop,
    )

    strokes.forEach forEachStroke@ { stroke ->
        if (!stroke.isDrawable) return@forEachStroke
        when (stroke.tool) {
            AnnotationTool.PEN, AnnotationTool.LINE -> {
                paint.style = Paint.Style.STROKE
                paint.color = stroke.colorArgb
                paint.strokeWidth = (stroke.widthFraction * shorterSide).coerceAtLeast(1f)
                val path = Path()
                stroke.points.forEachIndexed { index, point ->
                    val mapped = pointToPixels(point)
                    if (index == 0) {
                        path.moveTo(mapped[0], mapped[1])
                    } else {
                        path.lineTo(mapped[0], mapped[1])
                    }
                }
                canvas.drawPath(path, paint)
            }

            AnnotationTool.POLYGON -> {
                val path = Path()
                stroke.points.forEachIndexed { index, point ->
                    val mapped = pointToPixels(point)
                    if (index == 0) {
                        path.moveTo(mapped[0], mapped[1])
                    } else {
                        path.lineTo(mapped[0], mapped[1])
                    }
                }
                path.close()
                if (stroke.polygonFilled) {
                    paint.style = Paint.Style.FILL
                    paint.color = stroke.colorArgb
                } else {
                    paint.style = Paint.Style.STROKE
                    paint.color = stroke.colorArgb
                    paint.strokeWidth = (BrushDefaults.POLYGON_OUTLINE_FRACTION * shorterSide).coerceAtLeast(1f)
                }
                canvas.drawPath(path, paint)
            }

            AnnotationTool.AIRBRUSH -> {
                paint.style = Paint.Style.FILL
                paint.color = stroke.colorArgb
                val spotRadius = (stroke.widthFraction * shorterSide).coerceAtLeast(1f)
                stroke.airbrushSpots().forEach { spot ->
                    val mapped = pointToPixels(spot)
                    canvas.drawCircle(mapped[0], mapped[1], spotRadius, paint)
                }
            }
        }
    }
    return mutableBitmap
}

private data class PixelCropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    fun width() = right - left
    fun height() = bottom - top
}

private fun NormalizedCropRect.toPixelRect(imageWidth: Int, imageHeight: Int): PixelCropRect {
    val leftPx = (left * imageWidth).roundToInt().coerceIn(0, imageWidth - 1)
    val topPx = (top * imageHeight).roundToInt().coerceIn(0, imageHeight - 1)
    val rightPx = (right * imageWidth).roundToInt().coerceIn(leftPx + 1, imageWidth)
    val bottomPx = (bottom * imageHeight).roundToInt().coerceIn(topPx + 1, imageHeight)
    return PixelCropRect(
        left = leftPx,
        top = topPx,
        right = rightPx,
        bottom = bottomPx,
    )
}

private fun compressFormat(mimeType: String) = when (mimeType) {
    MimeTypes.Png -> Bitmap.CompressFormat.PNG
    else -> Bitmap.CompressFormat.JPEG
}

private fun compressFileExtension(mimeType: String) = when (mimeType) {
    MimeTypes.Png -> "png"
    else -> "jpeg"
}

private fun String?.isEditableStillImageMimeType(): Boolean {
    return this != null &&
        this.isMimeTypeImage() &&
        !this.isMimeTypeAnimatedImage() &&
        this != MimeTypes.Svg
}
