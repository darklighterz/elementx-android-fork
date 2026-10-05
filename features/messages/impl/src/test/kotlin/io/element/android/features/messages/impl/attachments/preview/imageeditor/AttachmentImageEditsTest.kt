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

class AttachmentImageEditsTest {
    @Test
    fun `rotate normalizes after a full turn`() {
        var edits = AttachmentImageEdits()
        repeat(4) {
            edits = edits.rotateAntiClockwise()
        }
        assertThat(edits.normalizedRotationQuarterTurns).isEqualTo(0)
        assertThat(edits.rotationDegrees).isEqualTo(0)
        assertThat(edits.hasChanges).isFalse()
    }

    @Test
    fun `rotate updates rotation and crop`() {
        val sut = AttachmentImageEdits(
            cropRect = NormalizedCropRect(
                left = 0.2f,
                top = 0.3f,
                right = 0.8f,
                bottom = 0.9f,
            ),
            rotationQuarterTurns = 0,
        )
        val result = sut.rotateAntiClockwise()
        assertThat(result.normalizedRotationQuarterTurns).isEqualTo(3)
        assertThat(result.rotationDegrees).isEqualTo(270)
        assertThat(result.cropRect.left).isWithin(0.0001f).of(0.3f)
        assertThat(result.cropRect.top).isWithin(0.0001f).of(0.2f)
        assertThat(result.cropRect.right).isWithin(0.0001f).of(0.9f)
        assertThat(result.cropRect.bottom).isWithin(0.0001f).of(0.8f)
        assertThat(result.hasChanges).isTrue()
    }

    @Test
    fun `flip horizontally updates crop and change tracking`() {
        val sut = AttachmentImageEdits(
            cropRect = NormalizedCropRect(
                left = 0.1f,
                top = 0.3f,
                right = 0.6f,
                bottom = 0.9f,
            )
        )
        val result = sut.flipHorizontally()
        assertThat(result.isFlippedHorizontally).isTrue()
        assertThat(result.cropRect.left).isWithin(0.0001f).of(0.4f)
        assertThat(result.cropRect.right).isWithin(0.0001f).of(0.9f)
        assertThat(result.cropRect.top).isWithin(0.0001f).of(0.3f)
        assertThat(result.cropRect.bottom).isWithin(0.0001f).of(0.9f)
        assertThat(result.hasChanges).isTrue()
    }

    @Test
    fun `flip vertical twice resets to default state`() {
        val edits = AttachmentImageEdits().flipVertically().flipVertically()
        assertThat(edits.isFlippedVertically).isFalse()
        assertThat(edits.hasChanges).isFalse()
    }

    @Test
    fun `flip horizontally twice resets to default state`() {
        val edits = AttachmentImageEdits().flipHorizontally().flipHorizontally()
        assertThat(edits.isFlippedVertically).isFalse()
        assertThat(edits.hasChanges).isFalse()
    }

    @Test
    fun `a stroke alone counts as a change`() {
        val edits = AttachmentImageEdits().addStroke(aStroke())
        assertThat(edits.strokes).hasSize(1)
        assertThat(edits.hasChanges).isTrue()
    }

    @Test
    fun `clear strokes returns to no changes when nothing else was edited`() {
        val edits = AttachmentImageEdits()
            .addStroke(aStroke())
            .addStroke(aStroke())
            .clearStrokes()
        assertThat(edits.strokes).isEmpty()
        assertThat(edits.hasChanges).isFalse()
    }

    @Test
    fun `undo removes only the most recent stroke`() {
        val first = aStroke(colorArgb = 0xFFFFFFFF.toInt())
        val second = aStroke(colorArgb = 0xFF000000.toInt())
        val edits = AttachmentImageEdits().addStroke(first).addStroke(second)
        assertThat(edits.strokes).hasSize(2)
        val undone = edits.undoLastStroke()
        assertThat(undone.strokes).hasSize(1)
        assertThat(undone.strokes.first().colorArgb).isEqualTo(0xFFFFFFFF.toInt())
        // Undoing an empty list must be harmless, not throw.
        assertThat(AttachmentImageEdits().undoLastStroke().strokes).isEmpty()
    }

    @Test
    fun `rotate anti clockwise maps the strokes along with the crop`() {
        val edits = AttachmentImageEdits().addStroke(
            aStroke(points = persistentListOf(Offset(0.2f, 0.3f)))
        )
        val rotated = edits.rotateAntiClockwise()
        val moved = rotated.strokes.single().points.single()
        assertThat(moved.x).isWithin(0.0001f).of(0.3f)
        assertThat(moved.y).isWithin(0.0001f).of(0.8f)
    }

    @Test
    fun `flips map the strokes along with the crop`() {
        val edits = AttachmentImageEdits().addStroke(
            aStroke(points = persistentListOf(Offset(0.2f, 0.3f)))
        )
        val flippedHorizontally = edits.flipHorizontally().strokes.single().points.single()
        assertThat(flippedHorizontally.x).isWithin(0.0001f).of(0.8f)
        assertThat(flippedHorizontally.y).isWithin(0.0001f).of(0.3f)
        val flippedVertically = edits.flipVertically().strokes.single().points.single()
        assertThat(flippedVertically.x).isWithin(0.0001f).of(0.2f)
        assertThat(flippedVertically.y).isWithin(0.0001f).of(0.7f)
    }

    @Test
    fun `rotate maps strokes and crop by the same amount`() {
        // A stroke sitting exactly on the crop rect's top-left corner must land on the SAME
        // physical corner after the rotation — which is the new rect's bottom-left, because an
        // anticlockwise turn moves top-left -> bottom-left.
        val edits = AttachmentImageEdits(
            cropRect = NormalizedCropRect(left = 0.2f, top = 0.3f, right = 0.8f, bottom = 0.9f),
        ).addStroke(aStroke(points = persistentListOf(Offset(0.2f, 0.3f))))
        val rotated = edits.rotateAntiClockwise()
        val stroke = rotated.strokes.single().points.single()
        assertThat(stroke.x).isWithin(0.0001f).of(rotated.cropRect.left)
        assertThat(stroke.y).isWithin(0.0001f).of(rotated.cropRect.bottom)
    }

    private fun aStroke(
        points: ImmutableList<Offset> = persistentListOf(Offset(0.1f, 0.1f), Offset(0.5f, 0.5f)),
        colorArgb: Int = BrushDefaults.defaultColorArgb,
    ) = AnnotationStroke(
        points = points,
        widthFraction = BrushDefaults.defaultSizeFraction,
        colorArgb = colorArgb,
    )
}
