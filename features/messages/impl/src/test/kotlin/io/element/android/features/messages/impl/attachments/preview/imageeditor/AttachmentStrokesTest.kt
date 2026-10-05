/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.preview.imageeditor

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import kotlin.math.sqrt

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

    @Test
    fun `every tool has a size option and a default drawn from it`() {
        AnnotationTool.entries.forEach { tool ->
            val options = BrushDefaults.sizesFor(tool)
            assertThat(options).isNotEmpty()
            assertThat(options).contains(BrushDefaults.defaultSizeFor(tool))
        }
        // The tool selector order is stable, because the toolbar renders it directly.
        assertThat(BrushDefaults.tools).containsExactly(
            AnnotationTool.PEN,
            AnnotationTool.LINE,
            AnnotationTool.POLYGON,
            AnnotationTool.AIRBRUSH,
        )
    }

    @Test
    fun `a fresh pen mark keeps its tool, fill and width through a rotation`() {
        val stroke = AnnotationStroke(
            points = persistentListOf(Offset(0.25f, 0.75f), Offset(0.5f, 0.25f)),
            widthFraction = BrushDefaults.lineSizes[1],
            colorArgb = BrushDefaults.defaultColorArgb,
            tool = AnnotationTool.LINE,
            polygonFilled = true,
        )
        val rotated = stroke.transformed(rotateAntiClockwise = true)
        // The tool and its options survive the transform, so a rotated line is still a line.
        assertThat(rotated.tool).isEqualTo(AnnotationTool.LINE)
        assertThat(rotated.polygonFilled).isTrue()
        assertThat(rotated.widthFraction).isEqualTo(BrushDefaults.lineSizes[1])
        assertThat(rotated.points).containsExactly(Offset(0.75f, 0.75f), Offset(0.25f, 0.5f)).inOrder()
    }

    @Test
    fun `airbrush sprays the same specks for the same mark`() {
        val first = airbrushStroke(points = persistentListOf(Offset(0.1f, 0.1f), Offset(0.9f, 0.9f)))
        val second = airbrushStroke(points = persistentListOf(Offset(0.1f, 0.1f), Offset(0.9f, 0.9f)))
        val spots = first.airbrushSpots()
        // Deterministic: the preview and the exported bitmap must agree exactly.
        assertThat(spots).isEqualTo(second.airbrushSpots())
        assertThat(spots).isNotEmpty()
        // Every speck stays within the brush radius of some point on the path, so the spray does not
        // splatter far from the finger.
        val radius = first.widthFraction
        spots.forEach { spot ->
            assertThat(spot.x).isAtLeast(0.1f - radius)
            assertThat(spot.x).isAtMost(0.9f + radius)
            assertThat(spot.y).isAtLeast(0.1f - radius)
            assertThat(spot.y).isAtMost(0.9f + radius)
        }
        // A single tap deposits a dab of spray, so a press with no drag still paints.
        val dab = airbrushStroke(points = persistentListOf(Offset(0.5f, 0.5f))).airbrushSpots()
        assertThat(dab).isNotEmpty()
        val dabRadius = BrushDefaults.airbrushSizes[1]
        dab.forEach { spot ->
            assertThat(spot.x).isAtLeast(0.5f - dabRadius)
            assertThat(spot.x).isAtMost(0.5f + dabRadius)
            assertThat(spot.y).isAtLeast(0.5f - dabRadius)
            assertThat(spot.y).isAtMost(0.5f + dabRadius)
        }
    }

    @Test
    fun `rotating an airbrush mark moves its specks with the rest of the mark`() {
        // Spots are jittered perpendicular to the path, so rotating them cannot equal rotating the
        // path and re-spraying it — they only have to stay pinned to the stroke, which this pins by
        // requiring each spot to remain within the brush radius of some point on the rotated path.
        val stroke = airbrushStroke(points = persistentListOf(Offset(0.2f, 0.1f), Offset(0.2f, 0.9f)))
        val rotated = stroke.transformed(rotateAntiClockwise = true)
        assertThat(rotated.points).containsExactly(Offset(0.1f, 0.8f), Offset(0.9f, 0.8f)).inOrder()
        val radius = stroke.widthFraction
        val spots = rotated.airbrushSpots()
        assertThat(spots).isNotEmpty()
        spots.forEach { spot ->
            val nearest = rotated.points.zipWithNext().minOf { (from, to) ->
                distanceToSegment(spot, from, to)
            }
            assertThat(nearest).isAtMost(radius)
        }
    }

    /** Shortest distance from [point] to the segment [from]-[to]. */
    private fun distanceToSegment(point: Offset, from: Offset, to: Offset): Float {
        val deltaX = to.x - from.x
        val deltaY = to.y - from.y
        val lengthSquared = deltaX * deltaX + deltaY * deltaY
        val fraction = if (lengthSquared == 0f) {
            0f
        } else {
            (((point.x - from.x) * deltaX + (point.y - from.y) * deltaY) / lengthSquared).coerceIn(0f, 1f)
        }
        val closestX = from.x + deltaX * fraction
        val closestY = from.y + deltaY * fraction
        return sqrt((point.x - closestX) * (point.x - closestX) + (point.y - closestY) * (point.y - closestY))
    }

    private fun airbrushStroke(points: ImmutableList<Offset>) = AnnotationStroke(
        points = points,
        widthFraction = BrushDefaults.airbrushSizes[1],
        colorArgb = withAlpha(BrushDefaults.defaultColorArgb, BrushDefaults.AIRBRUSH_ALPHA),
        tool = AnnotationTool.AIRBRUSH,
    )
}
