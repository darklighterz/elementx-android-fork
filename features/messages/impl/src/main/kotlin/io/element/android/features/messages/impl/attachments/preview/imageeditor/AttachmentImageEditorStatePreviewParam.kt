/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.preview.imageeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.core.net.toUri
import io.element.android.libraries.mediaviewer.api.anImageMediaInfo
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import kotlinx.collections.immutable.toImmutableList

open class AttachmentImageEditorStatePreviewParam : PreviewParameterProvider<AttachmentImageEditorState> {
    private val caterpillarCrop = NormalizedCropRect(
        left = 0.3f,
        top = 0.3f,
        right = 0.8f,
        bottom = 0.75f,
    )

    override val values: Sequence<AttachmentImageEditorState>
        get() = sequenceOf(
            anAttachmentImageEditorState(
                edits = AttachmentImageEdits(
                    // Cheat a bit so that the crop match the sample image size (1024 * 682)
                    cropRect = 0.17f.let { correction ->
                        NormalizedCropRect(
                            left = 0f,
                            top = correction,
                            right = 1f,
                            bottom = 1 - correction,
                        )
                    },
                ),
            ),
            anAttachmentImageEditorState(
                edits = AttachmentImageEdits(
                    cropRect = caterpillarCrop,
                ),
            ),
            anAttachmentImageEditorState(
                edits = AttachmentImageEdits(
                    cropRect = caterpillarCrop,
                ),
                previewDebug = true,
            ),
            anAttachmentImageEditorState(
                edits = AttachmentImageEdits(
                    cropRect = caterpillarCrop,
                ).rotateAntiClockwise(),
            ),
            // Small crop
            anAttachmentImageEditorState(
                edits = AttachmentImageEdits(
                    cropRect = NormalizedCropRect(
                        left = 0.3f,
                        top = 0.6f,
                        right = 0.4f,
                        bottom = 0.7f,
                    ),
                ),
                previewDebug = true,
            ),
            // Big crop
            anAttachmentImageEditorState(
                edits = AttachmentImageEdits(
                    cropRect = NormalizedCropRect(
                        left = 0.05f,
                        top = 0.05f,
                        right = 0.95f,
                        bottom = 0.95f,
                    ),
                ),
                previewDebug = true,
            ),
            anAttachmentImageEditorState(
                edits = AttachmentImageEdits(
                    cropRect = caterpillarCrop,
                ).flipHorizontally(),
            ),
            anAttachmentImageEditorState(
                edits = AttachmentImageEdits(
                    cropRect = caterpillarCrop,
                ).flipVertically(),
            ),
            // Free-draw annotation mode with some strokes already drawn
            anAttachmentImageEditorState(
                edits = AttachmentImageEdits(
                    strokes = listOf(
                        aSampleStroke(
                            points = listOf(Offset(0.2f, 0.3f), Offset(0.4f, 0.5f), Offset(0.6f, 0.4f)),
                            colorArgb = 0xFFE53935.toInt(),
                        ),
                        aSampleStroke(
                            points = listOf(Offset(0.6f, 0.4f), Offset(0.75f, 0.65f)),
                            widthFraction = 0.02f,
                            colorArgb = 0xFF1E88E5.toInt(),
                        ),
                    ).toImmutableList(),
                ),
                isDrawMode = true,
            ),
            // Draw mode with nothing drawn yet, so the disabled Undo/Clear states are covered
            anAttachmentImageEditorState(
                isDrawMode = true,
                brushColorArgb = 0xFF43A047.toInt(),
                brushSizeFraction = 0.02f,
            ),
        )
}

internal fun anAttachmentImageEditorState(
    localMedia: LocalMedia = LocalMedia(
        uri = "file://preview-image".toUri(),
        info = anImageMediaInfo(),
    ),
    edits: AttachmentImageEdits = AttachmentImageEdits(),
    isDrawMode: Boolean = false,
    brushColorArgb: Int = BrushDefaults.defaultColorArgb,
    brushSizeFraction: Float = BrushDefaults.defaultSizeFraction,
    previewDebug: Boolean = false,
) = AttachmentImageEditorState(
    localMedia = localMedia,
    edits = edits,
    isDrawMode = isDrawMode,
    brushColorArgb = brushColorArgb,
    brushSizeFraction = brushSizeFraction,
    previewDebug = previewDebug,
)

internal fun aSampleStroke(
    points: List<Offset> = listOf(Offset(0.2f, 0.3f), Offset(0.4f, 0.5f), Offset(0.6f, 0.4f)),
    widthFraction: Float = BrushDefaults.defaultSizeFraction,
    colorArgb: Int = BrushDefaults.defaultColorArgb,
) = AnnotationStroke(
    points = points.toImmutableList(),
    widthFraction = widthFraction,
    colorArgb = colorArgb,
)
