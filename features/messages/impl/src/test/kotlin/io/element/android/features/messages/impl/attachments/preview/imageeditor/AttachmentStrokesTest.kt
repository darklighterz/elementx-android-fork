/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.preview.imageeditor

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

/**
 * Independent checks on the per-point algebra used to keep drawn strokes pinned to the image
 * when the editor crops/rotates/flips it.
 *
 * The anchor case is [rotateAntiClockwiseMatchesCropRectMapping]: a point must land where the
 * equivalent [NormalizedCropRect] mapping would put it, otherwise marks drift off the feature
 * they were drawn over.
 */
class AttachmentStrokesTest {
    private fun assertOffset(actual: Offset, expectedX: Float, expectedY: Float) {
        assertThat(actual.x).isWithin(0.0001f).of(expectedX)
        assertThat(actual.y).isWithin(0.0001f).of(expectedY)
    }

    @Test
    fun `rotate anticlockwise maps a point to (y, 1 - x)`() {
        assertOffset(Offset(0f, 0f).rotateAntiClockwiseNormalized(), 0f, 1f)
        assertOffset(Offset(1f, 0f).rotateAntiClockwiseNormalized(), 0f, 0f)
        assertOffset(Offset(1f, 1f).rotateAntiClockwiseNormalized(), 1f, 0f)
        assertOffset(Offset(0f, 1f).rotateAntiClockwiseNormalized(), 1f, 1f)
        assertOffset(Offset(0.25f, 0.75f).rotateAntiClockwiseNormalized(), 0.75f, 0.75f)
    }

    @Test
    fun `rotate anticlockwise agrees with the crop rect corner mapping`() {
        // NormalizedCropRect.rotateAntiClockwise() maps left=top, top=1-right, right=bottom, bottom=1-left.
        // A point inside the rect must move the same way, or strokes drift relative to the crop.
        val point = Offset(0.2f, 0.3f)
        val rotated = point.rotateAntiClockwiseNormalized()
        // The rect's topLeft corner (left, top) = (0.2, 0.3) becomes (left=top, top=1-right) = (0.3, 1-0.2)
        assertOffset(rotated, 0.3f, 0.8f)
        assertOffset(Offset(0.2f, 0.3f).flipHorizontallyNormalized(), 0.8f, 0.3f)
        assertOffset(Offset(0.2f, 0.3f).flipVerticallyNormalized(), 0.2f, 0.7f)
    }

    @Test
    fun `four rotations return a point to where it started`() {
        val start = Offset(0.17f, 0.61f)
        var current = start
        repeat(4) { current = current.rotateAntiClockwiseNormalized() }
        assertOffset(current, start.x, start.y)
    }

    @Test
    fun `flipping twice returns a point to where it started`() {
        val start = Offset(0.17f, 0.61f)
        assertOffset(start.flipHorizontallyNormalized().flipHorizontallyNormalized(), start.x, start.y)
        assertOffset(start.flipVerticallyNormalized().flipVerticallyNormalized(), start.x, start.y)
    }

    @Test
    fun `a stroke with no operations applied is unchanged`() {
        val stroke = AnnotationStroke(
            points = persistentListOf(Offset(0.1f, 0.2f), Offset(0.3f, 0.4f)),
            widthFraction = BrushDefaults.defaultSizeFraction,
            colorArgb = BrushDefaults.defaultColorArgb,
        )
        val result = stroke.transformed()
        assertThat(result).isEqualTo(stroke)
    }

    @Test
    fun `transformed maps every point and preserves width and colour`() {
        val stroke = AnnotationStroke(
            points = persistentListOf(Offset(0.25f, 0.75f), Offset(0.5f, 0.5f)),
            widthFraction = 0.02f,
            colorArgb = 0xFF1E88E5.toInt(),
        )
        val rotated = stroke.transformed(rotateAntiClockwise = true)
        assertThat(rotated.widthFraction).isEqualTo(0.02f)
        assertThat(rotated.colorArgb).isEqualTo(0xFF1E88E5.toInt())
        assertThat(rotated.points.size).isEqualTo(2)
        // Each point must move exactly as the single-operation point mapping does, whatever
        // order the implementation composes operations in.
        assertOffset(rotated.points[0], 0.75f, 0.75f)
        assertOffset(rotated.points[1], 0.5f, 0.5f)
        val flipped = stroke.transformed(flipVertically = true)
        assertOffset(flipped.points[0], 0.25f, 0.25f)
        assertOffset(flipped.points[1], 0.5f, 0.5f)
    }

    @Test
    fun `brush defaults match the documented palette and sizes`() {
        assertThat(BrushDefaults.colors).containsExactly(
            0xFFFFFFFF.toInt(),
            0xFF000000.toInt(),
            0xFFE53935.toInt(),
            0xFFFDD835.toInt(),
            0xFF43A047.toInt(),
            0xFF1E88E5.toInt(),
        )
        assertThat(BrushDefaults.colors).contains(BrushDefaults.defaultColorArgb)
        assertThat(BrushDefaults.sizes).containsExactly(0.004f, 0.010f, 0.020f)
        assertThat(BrushDefaults.sizes).contains(BrushDefaults.defaultSizeFraction)
    }
}
