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
import kotlin.math.max
import kotlin.math.sqrt

/** The annotation tools offered while drawing on an image. */
enum class AnnotationTool {
    /** Freehand pen: a smoothed line under the finger. */
    PEN,

    /** Straight line from where the finger went down to where it lifted. */
    LINE,

    /** Polygon: tap to add a vertex, double-tap to close it. */
    POLYGON,

    /** Airbrush: a wide scatter of soft specks along the finger's path. */
    AIRBRUSH,
}

/**
 * One annotation mark. Points are normalized `0f..1f` over the *currently displayed* image
 * (the same frame of reference as [NormalizedCropRect]), so they survive crop/rotate/flip.
 *
 * The meaning of [widthFraction] depends on [tool]: the line width for [AnnotationTool.PEN] and
 * [AnnotationTool.LINE], the spot radius for [AnnotationTool.AIRBRUSH], and unused for
 * [AnnotationTool.POLYGON] (whose strength is carried by the alpha in [colorArgb]).
 */
@Immutable
data class AnnotationStroke(
    /** Points, normalized `0f..1f` over the currently displayed image. */
    val points: ImmutableList<Offset>,
    /** Mark width as a fraction of the image's shorter side. */
    val widthFraction: Float,
    /** ARGB color, e.g. `0xFFFF3B30.toInt()`. Alpha is meaningful for polygons and airbrush. */
    val colorArgb: Int,
    /** Which tool produced this mark. */
    val tool: AnnotationTool = AnnotationTool.PEN,
    /** Whether a [AnnotationTool.POLYGON] is filled or only outlined. Ignored by other tools. */
    val polygonFilled: Boolean = true,
) {
    /** True when this mark has enough points to be drawn. */
    val isDrawable: Boolean
        get() = when (tool) {
            AnnotationTool.POLYGON -> points.size >= 3
            AnnotationTool.LINE -> points.size >= 2
            // An airbrush tap deposits a dab of spray, so a single point is a complete mark.
            AnnotationTool.AIRBRUSH -> points.isNotEmpty()
            AnnotationTool.PEN -> points.size >= 2
        }
}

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

    /** The color a new mark starts with. */
    val defaultColorArgb: Int = 0xFFE53935.toInt()

    /** Default tool. */
    val defaultTool: AnnotationTool = AnnotationTool.PEN

    /** Pen widths as a fraction of the image's shorter side, in toolbar order. */
    val sizes: List<Float> = listOf(
        0.004f,
        0.010f,
        0.020f,
    )

    /** The pen width a new mark starts with. */
    val defaultSizeFraction: Float = 0.010f

    /** Line widths, thinner than pen widths because a straight line reads heavier. */
    val lineSizes: List<Float> = listOf(
        0.002f,
        0.005f,
        0.010f,
    )

    /** Airbrush spot radii. */
    val airbrushSizes: List<Float> = listOf(
        0.03f,
        0.06f,
        0.11f,
    )

    /** Alpha applied to airbrush marks so the scatter reads as soft paint. */
    const val AIRBRUSH_ALPHA: Float = 0.35f

    /** Polygon fill strengths, shown in place of a size while the polygon tool is active. */
    val polygonAlphas: List<Float> = listOf(
        0.15f,
        0.30f,
        0.55f,
    )

    /** The polygon strength a new shape starts with. */
    val defaultPolygonAlpha: Float = 0.30f

    /** Outline width used for an unfilled polygon. */
    const val POLYGON_OUTLINE_FRACTION: Float = 0.004f

    /** Toolbar order for the tool selector. */
    val tools: List<AnnotationTool> = listOf(
        AnnotationTool.PEN,
        AnnotationTool.LINE,
        AnnotationTool.POLYGON,
        AnnotationTool.AIRBRUSH,
    )

    /** Size options to show for [tool]. Polygons have no width, so they show fill strength. */
    fun sizesFor(tool: AnnotationTool): List<Float> = when (tool) {
        AnnotationTool.PEN -> sizes
        AnnotationTool.LINE -> lineSizes
        AnnotationTool.POLYGON -> polygonAlphas
        AnnotationTool.AIRBRUSH -> airbrushSizes
    }

    /** The starting size option for [tool], always a member of [sizesFor]. */
    fun defaultSizeFor(tool: AnnotationTool): Float = when (tool) {
        AnnotationTool.PEN -> defaultSizeFraction
        AnnotationTool.LINE -> lineSizes[1]
        AnnotationTool.POLYGON -> defaultPolygonAlpha
        AnnotationTool.AIRBRUSH -> airbrushSizes[1]
    }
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
 * one. Width, color, tool and fill are preserved, and with no operation requested the stroke itself
 * is returned.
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

/**
 * The specks an [AnnotationTool.AIRBRUSH] mark is made of.
 *
 * Deterministic and pure: the preview and the exported bitmap both call this, so the spray the user
 * sees while drawing is exactly the spray that gets rasterised into the sent image. Spots are jittered
 * along the path by a fixed linear congruential sequence seeded from the points themselves.
 *
 * @param spotsPerUnit how many specks per unit of normalized path length.
 */
fun AnnotationStroke.airbrushSpots(spotsPerUnit: Int = 220): List<Offset> {
    if (points.isEmpty()) return points
    val radius = widthFraction
    val spots = mutableListOf<Offset>()
    // Seeded from the geometry, so the same mark always sprays identically.
    var seed = 0x9E3779B9.toInt()
    points.forEach { point ->
        seed = seed * 31 + (point.x * 1000f).toInt()
        seed = seed * 31 + (point.y * 1000f).toInt()
    }
    fun nextJitter(): Pair<Float, Float> {
        seed = seed * 1664525 + 1013904223
        var jitterX = (((seed shr 16) and 0xFF) / 255f - 0.5f) * radius * 2f
        seed = seed * 1664525 + 1013904223
        var jitterY = (((seed shr 16) and 0xFF) / 255f - 0.5f) * radius * 2f
        // Clamp to the brush disc: a square scatter would spray further than the chosen size, and
        // the dab would read as a box.
        val distance = sqrt(jitterX * jitterX + jitterY * jitterY)
        if (distance > radius && distance > 0f) {
            val scale = radius / distance
            jitterX *= scale
            jitterY *= scale
        }
        return jitterX to jitterY
    }
    if (points.size == 1) {
        // A tap with no drag: deposit a dab so a single press puts paint on the picture.
        val point = points.first()
        repeat(max(2, spotsPerUnit / 4)) {
            val (jitterX, jitterY) = nextJitter()
            spots.add(Offset(point.x + jitterX, point.y + jitterY))
        }
        return spots
    }
    points.zipWithNext().forEach { (from, to) ->
        val deltaX = to.x - from.x
        val deltaY = to.y - from.y
        val distance = sqrt(deltaX * deltaX + deltaY * deltaY)
        val steps = max(2, (distance * spotsPerUnit).toInt())
        for (index in 0 until steps) {
            val fraction = index.toFloat() / steps
            val (jitterX, jitterY) = nextJitter()
            spots.add(
                Offset(
                    from.x + deltaX * fraction + jitterX,
                    from.y + deltaY * fraction + jitterY,
                )
            )
        }
    }
    return spots
}

/** Applies [alpha] to [colorArgb], keeping its RGB channels. */
fun withAlpha(colorArgb: Int, alpha: Float): Int {
    val clamped = alpha.coerceIn(0f, 1f)
    val alphaBits = (clamped * 255f).toInt() and 0xFF
    return (alphaBits shl 24) or (colorArgb and 0x00FFFFFF)
}
