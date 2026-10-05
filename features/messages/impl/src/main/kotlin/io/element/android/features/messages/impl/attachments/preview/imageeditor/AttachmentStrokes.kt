/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.preview.imageeditor

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * One free-draw stroke. Points are normalized `0f..1f` over the *currently displayed* image
 * (the same frame of reference as [NormalizedCropRect]), so they survive crop/rotate/flip.
 */
@Immutable
data class AnnotationStroke(
    /** Freehand points, normalized `0f..1f` over the currently displayed image. */
    val points: ImmutableList<Offset>,
    /** Stroke width as a fraction of the image's shorter side. */
    val widthFraction: Float,
    /** ARGB color, e.g. `0xFFFF3B30.toInt()`. */
    val colorArgb: Int,
)

/**
 * Brush palette and sizes offered by the annotation mode, shared by the view, the state and the
 * export code so they can never drift apart.
 */
object BrushDefaults {
    /** ARGB palette, in toolbar order. */
    val colors: List<Int> = listOf(
        0xFFFFFFFF.toInt(),
        0xFF000000.toInt(),
        0xFFE53935.toInt(),
        0xFFFDD835.toInt(),
        0xFF43A047.toInt(),
        0xFF1E88E5.toInt(),
    )

    /** The color a new stroke starts with. */
    val defaultColorArgb: Int = 0xFFE53935.toInt()

    /** Stroke widths as a fraction of the image's shorter side, in toolbar order. */
    val sizes: List<Float> = listOf(
        0.004f,
        0.010f,
        0.020f,
    )

    /** The width a new stroke starts with. */
    val defaultSizeFraction: Float = 0.010f
}

/**
 * Mirrors the per-operation algebra of [NormalizedCropRect], but for a single point, so drawn marks
 * stay pinned to the picture: `(x, y) -> (y, 1f - x)`.
 */
fun Offset.rotateAntiClockwiseNormalized(): Offset = Offset(y, 1f - x)

/** Mirrors [NormalizedCropRect.flipHorizontally] for a single point: `(x, y) -> (1f - x, y)`. */
fun Offset.flipHorizontallyNormalized(): Offset = Offset(1f - x, y)

/** Mirrors [NormalizedCropRect.flipVertically] for a single point: `(x, y) -> (x, 1f - y)`. */
fun Offset.flipVerticallyNormalized(): Offset = Offset(x, 1f - y)

/**
 * Applies the same sequence of operations the editor's state applies to the crop rect: an
 * anticlockwise rotation first, then the flips, each operation mapping the result of the previous
 * one. Stroke width and color are preserved, and with no operation requested the stroke itself is
 * returned.
 */
fun AnnotationStroke.transformed(
    rotateAntiClockwise: Boolean = false,
    flipHorizontally: Boolean = false,
    flipVertically: Boolean = false,
): AnnotationStroke {
    if (!rotateAntiClockwise && !flipHorizontally && !flipVertically) {
        return this
    }
    val transformedPoints = points.map { point ->
        var mappedPoint = point
        if (rotateAntiClockwise) {
            mappedPoint = mappedPoint.rotateAntiClockwiseNormalized()
        }
        if (flipHorizontally) {
            mappedPoint = mappedPoint.flipHorizontallyNormalized()
        }
        if (flipVertically) {
            mappedPoint = mappedPoint.flipVerticallyNormalized()
        }
        mappedPoint
    }
    return copy(points = transformedPoints.toImmutableList())
}