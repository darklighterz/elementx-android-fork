/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.preview.imageeditor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreviewDark
import io.element.android.libraries.designsystem.text.toPx
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.CommonDrawables
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.min

private val minHandleTouchRadius = 16.dp
private val maxHandleTouchRadius = 56.dp

/**
 * Ref: https://www.figma.com/design/zftpgS6LjiczobJZ1GUNpt/Updates-to-Media---File-Upload?node-id=51-3539
 */
@Composable
fun AttachmentImageEditorView(
    state: AttachmentImageEditorState,
    onCropRectChange: (NormalizedCropRect) -> Unit,
    onRotateClick: () -> Unit,
    onFlipHorizontallyClick: () -> Unit,
    onFlipVerticallyClick: () -> Unit,
    onResetClick: () -> Unit,
    onToggleDrawMode: () -> Unit = {},
    onStrokeFinished: (AnnotationStroke) -> Unit = {},
    onToolChange: (AnnotationTool) -> Unit = {},
    onBrushColorChange: (Int) -> Unit = {},
    onBrushSizeChange: (Float) -> Unit = {},
    onPolygonFilledChange: (Boolean) -> Unit = {},
    onUndoStroke: () -> Unit = {},
    onClearStrokes: () -> Unit = {},
    onCancelClick: () -> Unit,
    onDoneClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotateContentDescription = stringResource(R.string.screen_image_edition_a11y_rotate_to_the_left)
    val rotationStateDescription = pluralStringResource(
        R.plurals.screen_image_edition_a11y_rotation_state,
        state.edits.rotationDegrees,
        state.edits.rotationDegrees,
    )
    val flipHorizontalLabel = stringResource(R.string.screen_image_edition_a11y_flip_image_horizontally)
    val flipHorizontalState = if (state.edits.isFlippedHorizontally) {
        stringResource(R.string.screen_image_edition_a11y_flip_image_horizontally_state_flipped)
    } else {
        stringResource(R.string.screen_image_edition_a11y_flip_image_horizontally_state_original)
    }
    val flipVerticalLabel = stringResource(R.string.screen_image_edition_a11y_flip_image_vertically)
    val flipVerticalState = if (state.edits.isFlippedVertically) {
        stringResource(R.string.screen_image_edition_a11y_flip_image_vertically_state_flipped)
    } else {
        stringResource(R.string.screen_image_edition_a11y_flip_image_vertically_state_original)
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    BackButton(
                        imageVector = CompoundIcons.Close(),
                        onClick = onCancelClick,
                    )
                },
                title = {
                    Text(
                        modifier = Modifier.semantics {
                            heading()
                        },
                        text = stringResource(R.string.screen_image_edition_title),
                    )
                },
                actions = {
                    TextButton(
                        text = stringResource(
                            if (state.isDrawMode) {
                                R.string.screen_image_edition_save_drawing
                            } else {
                                R.string.screen_image_edition_draw
                            }
                        ),
                        onClick = onToggleDrawMode,
                    )
                },
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ElementTheme.colors.bgCanvasDefault)
                .padding(paddingValues)
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CropEditorCanvas(
                    state = state,
                    onCropRectChange = onCropRectChange,
                    onStrokeFinished = onStrokeFinished,
                )
            }
            if (state.isDrawMode) {
                DrawToolbar(
                    state = state,
                    onToolChange = onToolChange,
                    onBrushColorChange = onBrushColorChange,
                    onBrushSizeChange = onBrushSizeChange,
                    onPolygonFilledChange = onPolygonFilledChange,
                    onUndoStroke = onUndoStroke,
                    onClearStrokes = onClearStrokes,
                )
            } else {
                Row(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 360.dp)
                    .navigationBarsPadding()
                    .padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    TextButton(
                        text = stringResource(CommonStrings.action_reset),
                        destructive = true,
                        onClick = onResetClick,
                    )
                }
                Row(
                    modifier = Modifier.weight(2f),
                    // Center the content horizontally
                    horizontalArrangement = Arrangement.Center,
                ) {
                    IconButton(
                        onClick = onFlipHorizontallyClick,
                        modifier = Modifier
                            .clearAndSetSemantics {
                                contentDescription = flipHorizontalLabel
                                stateDescription = flipHorizontalState
                            }
                    ) {
                        Icon(
                            imageVector = CompoundIcons.FlipHorizontal(),
                            contentDescription = null,
                        )
                    }
                    IconButton(
                        onClick = onRotateClick,
                        modifier = Modifier
                            .clearAndSetSemantics {
                                contentDescription = rotateContentDescription
                                stateDescription = rotationStateDescription
                            }
                    ) {
                        Icon(
                            imageVector = CompoundIcons.RotateLeft(),
                            contentDescription = null,
                        )
                    }
                    IconButton(
                        onClick = onFlipVerticallyClick,
                        modifier = Modifier
                            .clearAndSetSemantics {
                                contentDescription = flipVerticalLabel
                                stateDescription = flipVerticalState
                            }
                    ) {
                        Icon(
                            imageVector = CompoundIcons.FlipVertical(),
                            contentDescription = null,
                        )
                    }
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    TextButton(
                        text = stringResource(CommonStrings.action_save),
                        onClick = onDoneClick,
                    )
                }
            }
            }
        }
    }
}

/** Toolbar shown while the annotation tools are active: tool, colour, size, undo and clear. */
@Composable
private fun ColumnScope.DrawToolbar(
    state: AttachmentImageEditorState,
    onToolChange: (AnnotationTool) -> Unit,
    onBrushColorChange: (Int) -> Unit,
    onBrushSizeChange: (Float) -> Unit,
    onPolygonFilledChange: (Boolean) -> Unit,
    onUndoStroke: () -> Unit,
    onClearStrokes: () -> Unit,
) {
    val hasStrokes = state.edits.strokes.isNotEmpty()
    val selectedStateLabel = stringResource(R.string.screen_image_edition_a11y_brush_swatch_state_selected)
    val notSelectedStateLabel = stringResource(R.string.screen_image_edition_a11y_brush_swatch_state_not_selected)
    val iconColor = ElementTheme.colors.iconPrimary
    val selectedColor = ElementTheme.colors.iconPrimary
    val unselectedColor = ElementTheme.colors.borderInteractivePrimary
    val tool = state.activeTool
    Column(
        modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .widthIn(max = 360.dp)
            .navigationBarsPadding()
            .padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AnnotationTool.entries.forEach { candidate ->
                val label = stringResource(toolLabelRes(candidate))
                val isSelected = tool == candidate
                IconButton(
                    onClick = { onToolChange(candidate) },
                    modifier = Modifier
                        .size(48.dp)
                        .clearAndSetSemantics {
                            contentDescription = label
                            stateDescription = if (isSelected) selectedStateLabel else notSelectedStateLabel
                        }
                ) {
                    ToolGlyph(
                        tool = candidate,
                        tint = if (isSelected) selectedColor else iconColor,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BrushDefaults.sizesFor(tool).forEach { size ->
                val label = when (tool) {
                    AnnotationTool.POLYGON -> stringResource(
                        R.string.screen_image_edition_a11y_polygon_alpha,
                        (size * 100).toInt().toString(),
                    )
                    AnnotationTool.AIRBRUSH -> stringResource(
                        R.string.screen_image_edition_a11y_airbrush_size,
                        (size * 1000).toInt().toString(),
                    )
                    else -> stringResource(R.string.screen_image_edition_a11y_brush_size, (size * 1000).toInt().toString())
                }
                val isSelected = state.brushSizeFraction == size
                IconButton(
                    onClick = { onBrushSizeChange(size) },
                    modifier = Modifier
                        .size(44.dp)
                        .clearAndSetSemantics {
                            contentDescription = label
                            stateDescription = if (isSelected) selectedStateLabel else notSelectedStateLabel
                        }
                ) {
                    Canvas(modifier = Modifier.size(28.dp)) {
                        val radius = when (tool) {
                            AnnotationTool.AIRBRUSH -> (size * 260f).coerceIn(4f, 13f)
                            else -> (size * 1600f).coerceIn(3f, 13f)
                        }
                        drawCircle(color = iconColor, radius = radius)
                    }
                }
            }
            if (tool == AnnotationTool.POLYGON) {
                val fillLabel = stringResource(R.string.screen_image_edition_a11y_polygon_fill)
                val isFilled = state.polygonFilled
                IconButton(
                    onClick = { onPolygonFilledChange(!isFilled) },
                    modifier = Modifier
                        .size(44.dp)
                        .clearAndSetSemantics {
                            contentDescription = fillLabel
                            stateDescription = if (isFilled) selectedStateLabel else notSelectedStateLabel
                        }
                ) {
                    Canvas(modifier = Modifier.size(28.dp)) {
                        if (isFilled) {
                            drawCircle(color = iconColor, radius = 11f)
                        } else {
                            drawCircle(
                                color = iconColor,
                                radius = 11f,
                                style = Stroke(width = 4f),
                            )
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BrushDefaults.colors.forEach { colorArgb ->
                val label = stringResource(R.string.screen_image_edition_a11y_brush_color, "#%06X".format(colorArgb and 0xFFFFFF))
                val isSelected = state.brushColorArgb == colorArgb
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clearAndSetSemantics {
                            contentDescription = label
                            stateDescription = if (isSelected) selectedStateLabel else notSelectedStateLabel
                        }
                        .clickable { onBrushColorChange(colorArgb) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(colorArgb))
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) selectedColor else unselectedColor,
                                shape = CircleShape,
                            )
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                text = stringResource(R.string.screen_image_edition_a11y_undo_last_stroke),
                enabled = hasStrokes,
                onClick = onUndoStroke,
            )
            TextButton(
                text = stringResource(R.string.screen_image_edition_a11y_clear_strokes),
                destructive = true,
                enabled = hasStrokes,
                onClick = onClearStrokes,
            )
        }
        if (tool == AnnotationTool.POLYGON) {
            Text(
                text = stringResource(R.string.screen_image_edition_hint_double_tap_to_close),
                color = ElementTheme.colors.textSecondary,
                style = ElementTheme.typography.fontBodySmRegular,
            )
        }
    }
}

/** The resource holding the accessibility label for [tool]. */
private fun toolLabelRes(tool: AnnotationTool): Int = when (tool) {
    AnnotationTool.PEN -> R.string.screen_image_edition_a11y_tool_pen
    AnnotationTool.LINE -> R.string.screen_image_edition_a11y_tool_line
    AnnotationTool.POLYGON -> R.string.screen_image_edition_a11y_tool_polygon
    AnnotationTool.AIRBRUSH -> R.string.screen_image_edition_a11y_tool_airbrush
}

/**
 * Draws the tool's glyph. Compound has no pen/brush/line/polygon icons, so the glyphs are drawn as
 * paths that hint at what each tool does.
 */
@Composable
private fun ToolGlyph(
    tool: AnnotationTool,
    tint: Color,
) {
    Canvas(modifier = Modifier.size(24.dp)) {
        val width = size.width
        val height = size.height
        val strokeWidth = 2.5f
        when (tool) {
            AnnotationTool.PEN -> {
                drawLine(
                    color = tint,
                    start = Offset(width * 0.62f, height * 0.14f),
                    end = Offset(width * 0.86f, height * 0.38f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
                val nib = Path().apply {
                    moveTo(width * 0.62f, height * 0.14f)
                    lineTo(width * 0.30f, height * 0.62f)
                    lineTo(width * 0.14f, height * 0.86f)
                    lineTo(width * 0.38f, height * 0.70f)
                    close()
                }
                drawPath(path = nib, color = tint)
            }
            AnnotationTool.LINE -> {
                drawLine(
                    color = tint,
                    start = Offset(width * 0.16f, height * 0.84f),
                    end = Offset(width * 0.84f, height * 0.16f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
            }
            AnnotationTool.POLYGON -> {
                val path = Path().apply {
                    moveTo(width * 0.50f, height * 0.14f)
                    lineTo(width * 0.86f, height * 0.60f)
                    lineTo(width * 0.22f, height * 0.86f)
                    close()
                }
                drawPath(
                    path = path,
                    color = tint,
                    style = Stroke(width = strokeWidth, join = StrokeJoin.Round),
                )
            }
            AnnotationTool.AIRBRUSH -> {
                drawCircle(color = tint, radius = 3.2f, center = Offset(width * 0.26f, height * 0.30f))
                drawCircle(color = tint, radius = 2.4f, center = Offset(width * 0.46f, height * 0.22f))
                drawCircle(color = tint, radius = 4.0f, center = Offset(width * 0.62f, height * 0.44f))
                drawCircle(color = tint, radius = 3.0f, center = Offset(width * 0.78f, height * 0.66f))
                drawCircle(color = tint, radius = 4.4f, center = Offset(width * 0.40f, height * 0.72f))
            }
        }
    }
}

@Composable
private fun BoxScope.CropEditorCanvas(
    state: AttachmentImageEditorState,
    onCropRectChange: (NormalizedCropRect) -> Unit,
    onStrokeFinished: (AnnotationStroke) -> Unit,
) {
    var imageSize by remember(state.localMedia.uri) { mutableStateOf(IntSize.Zero) }
    val rotationQuarterTurns = state.edits.normalizedRotationQuarterTurns
    val flipScaleX = if (state.edits.isFlippedHorizontally) -1f else 1f
    val flipScaleY = if (state.edits.isFlippedVertically) -1f else 1f

    var imageRect by remember { mutableStateOf(Rect.Zero) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
    ) {
        val displayedSize = remember(maxWidth, maxHeight, imageSize, rotationQuarterTurns) {
            val sourceWidth = imageSize.width.takeIf { it > 0 } ?: 1
            val sourceHeight = imageSize.height.takeIf { it > 0 } ?: 1
            val aspectRatio = if (rotationQuarterTurns % 2 == 0) {
                sourceWidth.toFloat() / sourceHeight.toFloat()
            } else {
                sourceHeight.toFloat() / sourceWidth.toFloat()
            }
            fitSize(
                containerWidth = constraints.maxWidth.toFloat(),
                containerHeight = constraints.maxHeight.toFloat(),
                aspectRatio = aspectRatio,
            )
        }
        val density = LocalDensity.current
        val displayedWidthDp = with(density) { displayedSize.width.toDp() }
        val displayedHeightDp = with(density) { displayedSize.height.toDp() }
        val imageLayoutSize = remember(displayedSize, rotationQuarterTurns) {
            if (rotationQuarterTurns % 2 == 0) {
                displayedSize
            } else {
                Size(
                    width = displayedSize.height,
                    height = displayedSize.width,
                )
            }
        }
        val imageLayoutWidthDp = with(density) { imageLayoutSize.width.toDp() }
        val imageLayoutHeightDp = with(density) { imageLayoutSize.height.toDp() }

        Box(
            modifier = Modifier
                .size(displayedWidthDp, displayedHeightDp)
                .align(Alignment.Center)
                .onPlaced {
                    imageRect = it.boundsInParent()
                },
            contentAlignment = Alignment.Center,
        ) {
            if (LocalInspectionMode.current) {
                Image(
                    painter = painterResource(id = CommonDrawables.sample_background),
                    contentDescription = null,
                    modifier = Modifier
                        .requiredSize(imageLayoutWidthDp, imageLayoutHeightDp)
                        .graphicsLayer {
                            scaleX = flipScaleX
                            scaleY = flipScaleY
                        }
                        .graphicsLayer { rotationZ = rotationQuarterTurns * 90f },
                    contentScale = ContentScale.Fit,
                )
            } else {
                AsyncImage(
                    model = state.localMedia.uri,
                    contentDescription = stringResource(CommonStrings.common_image),
                    modifier = Modifier
                        .requiredSize(imageLayoutWidthDp, imageLayoutHeightDp)
                        .graphicsLayer {
                            scaleX = flipScaleX
                            scaleY = flipScaleY
                        }
                        .graphicsLayer { rotationZ = rotationQuarterTurns * 90f },
                    contentScale = ContentScale.Fit,
                    onState = { painterState ->
                        if (painterState is AsyncImagePainter.State.Success) {
                            imageSize = IntSize(
                                width = painterState.result.image.width,
                                height = painterState.result.image.height,
                            )
                        }
                    }
                )
            }
        }
        val minHandleTouchRadiusPx = minHandleTouchRadius.toPx()
        val maxHandleTouchRadiusPx = maxHandleTouchRadius.toPx()
        val touchRadiusPx by rememberUpdatedState(
            (min(
                state.edits.cropRect.width * imageRect.width,
                state.edits.cropRect.height * imageRect.height,
            ) / 4f).coerceIn(
                minHandleTouchRadiusPx,
                maxHandleTouchRadiusPx,
            )
        )
        var dragTarget by remember { mutableStateOf<CropDragTarget?>(null) }
        val latestCropRect by rememberUpdatedState(state.edits.cropRect)
        val drawGuidelines = dragTarget == CropDragTarget.Move || state.previewDebug
        val isDrawMode = state.isDrawMode
        val activeTool = state.activeTool
        val latestBrushColorArgb by rememberUpdatedState(state.brushColorArgb)
        val latestBrushSizeFraction by rememberUpdatedState(state.brushSizeFraction)
        val latestPolygonFilled by rememberUpdatedState(state.polygonFilled)
        // Read through these inside the gesture loops: pointerInput only restarts on a key change, so
        // a closure over the composable's current values would go stale as corners are committed.
        val latestImageRect by rememberUpdatedState(imageRect)
        val latestStrokes by rememberUpdatedState(state.edits.strokes)
        // The in-progress mark is only rendered under the finger; its committed copy is appended to
        // the state when the gesture ends.
        var inProgressStroke by remember { mutableStateOf<AnnotationStroke?>(null) }
        val latestOnStrokeFinished by rememberUpdatedState(onStrokeFinished)
        // Leaving the annotation tools drops the mark still under the finger, which would otherwise
        // stay painted on screen while the crop handles come back.
        LaunchedEffect(isDrawMode) {
            if (!isDrawMode) {
                inProgressStroke = null
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isDrawMode, activeTool) {
                    if (isDrawMode) {
                        fun toNormalized(position: Offset): Offset {
                            val rect = latestImageRect
                            val width = rect.width.takeIf { it > 0f } ?: size.width.toFloat()
                            val height = rect.height.takeIf { it > 0f } ?: size.height.toFloat()
                            return Offset(
                                ((position.x - rect.left) / width).coerceIn(0f, 1f),
                                ((position.y - rect.top) / height).coerceIn(0f, 1f),
                            )
                        }

                        fun makeMark(points: List<Offset>) = AnnotationStroke(
                            points = points.toImmutableList(),
                            widthFraction = latestBrushSizeFraction,
                            colorArgb = when (activeTool) {
                                AnnotationTool.AIRBRUSH -> withAlpha(latestBrushColorArgb, BrushDefaults.AIRBRUSH_ALPHA)
                                AnnotationTool.POLYGON -> if (latestPolygonFilled) {
                                    withAlpha(latestBrushColorArgb, latestBrushSizeFraction)
                                } else {
                                    latestBrushColorArgb
                                }
                                else -> latestBrushColorArgb
                            },
                            tool = activeTool,
                            polygonFilled = latestPolygonFilled,
                        )

                        if (activeTool == AnnotationTool.POLYGON) {
                            // Tap to add a corner; double-tap to close the shape. Corners that are
                            // tapped faster than a double-tap gesture do not register, because the
                            // gesture detector holds the first tap to see whether a second follows.
                            awaitEachGesture {
                                var current = latestStrokes.lastOrNull()
                                    ?.takeIf { it.tool == AnnotationTool.POLYGON && it.points.size >= 3 }
                                val down = awaitFirstDown()
                                down.consume()
                                val tapped = toNormalized(down.position)
                                val existing = current?.points.orEmpty()
                                val newPoints = existing + tapped
                                inProgressStroke = makeMark(newPoints).copy(
                                    colorArgb = withAlpha(latestBrushColorArgb, latestBrushSizeFraction),
                                )
                                val secondDown = waitForUpOrCancellation()
                                var closed = false
                                if (secondDown != null) {
                                    secondDown.consume()
                                    val event = awaitPointerEvent()
                                    if (event.changes.any { it.pressed }) {
                                        // A second tap arrived: close the polygon.
                                        closed = true
                                    }
                                }
                                inProgressStroke = null
                                val finished = makeMark(newPoints)
                                if (closed) {
                                    if (newPoints.size >= 3) {
                                        latestOnStrokeFinished(finished)
                                    }
                                } else {
                                    // Committing each corner immediately makes undo step back one
                                    // corner at a time, which is what a mistake needs.
                                    latestOnStrokeFinished(finished)
                                }
                            }
                        } else {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                val points = mutableListOf(toNormalized(down.position))
                                var active = makeMark(points)
                                inProgressStroke = active
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.none { it.pressed }) break
                                    event.changes.forEach { change ->
                                        if (change.pressed) {
                                            change.consume()
                                            points.add(toNormalized(change.position))
                                        }
                                    }
                                    active = makeMark(points)
                                    inProgressStroke = active
                                }
                                inProgressStroke = null
                                if (active.isDrawable) {
                                    latestOnStrokeFinished(active)
                                }
                            }
                        }
                    } else {
                        detectDragGestures(
                            onDragStart = { offset ->
                                dragTarget = detectDragTarget(
                                    touchPoint = offset,
                                    imageOffset = imageRect.topLeft,
                                    cropRect = latestCropRect,
                                    canvasSize = Size(imageRect.width, imageRect.height),
                                    handleTouchRadius = touchRadiusPx,
                                )
                            },
                            onDragCancel = {
                                dragTarget = null
                            },
                            onDragEnd = {
                                dragTarget = null
                            },
                        ) { change, dragAmount ->
                            val activeTarget = dragTarget ?: return@detectDragGestures
                            change.consume()
                            val gestureAreaWidth = imageRect.width.takeIf { it > 0f } ?: size.width.toFloat()
                            val gestureAreaHeight = imageRect.height.takeIf { it > 0f } ?: size.height.toFloat()
                            onCropRectChange(
                                latestCropRect.applyChange(
                                    dragTarget = activeTarget,
                                    deltaX = dragAmount.x / gestureAreaWidth,
                                    deltaY = dragAmount.y / gestureAreaHeight,
                                )
                            )
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // Strokes are drawn in both modes: the marks must stay visible when the user leaves
            // draw mode to crop or save, otherwise the annotations appear to vanish.
            StrokesOverlay(
                imageSize = DpSize(displayedWidthDp, displayedHeightDp),
                strokes = state.edits.strokes,
                inProgressStroke = inProgressStroke,
            )
            if (!state.isDrawMode) {
                CropOverlay(
                    imageSize = DpSize(displayedWidthDp, displayedHeightDp),
                    cropRect = state.edits.cropRect,
                    drawGuidelines = drawGuidelines,
                    previewDebug = state.previewDebug,
                    touchRadiusPx = touchRadiusPx,
                    dragTarget = dragTarget,
                )
            }
        }
    }
}

/**
 * Renders the free-draw strokes on a canvas sized and aligned exactly like the crop overlay, so
 * the marks line up with the picture while drawing and after the export.
 */
@Composable
private fun StrokesOverlay(
    imageSize: DpSize,
    strokes: List<AnnotationStroke>,
    inProgressStroke: AnnotationStroke?,
) {
    Canvas(
        modifier = Modifier.size(imageSize.width, imageSize.height)
    ) {
        strokes.forEach { stroke ->
            drawAnnotationStroke(stroke, size.width, size.height)
        }
        inProgressStroke?.let { stroke ->
            drawAnnotationStroke(stroke, size.width, size.height)
        }
    }
}

private fun DrawScope.drawAnnotationStroke(
    stroke: AnnotationStroke,
    canvasWidth: Float,
    canvasHeight: Float,
) {
    if (stroke.points.isEmpty()) return
    val shorterSide = min(canvasWidth, canvasHeight)
    when (stroke.tool) {
        AnnotationTool.PEN, AnnotationTool.LINE -> {
            val path = Path()
            stroke.points.forEachIndexed { index, point ->
                val x = point.x * canvasWidth
                val y = point.y * canvasHeight
                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }
            drawPath(
                path = path,
                // No alpha override: an in-progress mark and a committed one must look identical,
                // otherwise the mark appears to change/disappear the moment the finger lifts.
                color = Color(stroke.colorArgb),
                style = Stroke(
                    width = stroke.widthFraction * shorterSide,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }

        AnnotationTool.POLYGON -> {
            val path = Path()
            stroke.points.forEachIndexed { index, point ->
                val x = point.x * canvasWidth
                val y = point.y * canvasHeight
                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }
            if (stroke.points.size >= 3) {
                path.close()
            }
            drawPath(
                path = path,
                color = Color(stroke.colorArgb),
                style = if (stroke.polygonFilled) {
                    Fill
                } else {
                    Stroke(
                        width = BrushDefaults.POLYGON_OUTLINE_FRACTION * shorterSide,
                        join = StrokeJoin.Round,
                    )
                },
            )
        }

        AnnotationTool.AIRBRUSH -> {
            val radius = stroke.widthFraction * shorterSide
            stroke.airbrushSpots().forEach { spot ->
                drawCircle(
                    color = Color(stroke.colorArgb),
                    radius = radius,
                    center = Offset(spot.x * canvasWidth, spot.y * canvasHeight),
                )
            }
        }
    }
}

@Composable
private fun CropOverlay(
    imageSize: DpSize,
    cropRect: NormalizedCropRect,
    drawGuidelines: Boolean,
    previewDebug: Boolean,
    touchRadiusPx: Float,
    dragTarget: CropDragTarget?,
) {
    val borderColor = ElementTheme.colors.iconPrimary
    val guideColor = ElementTheme.colors.iconPrimary

    Canvas(
        modifier = Modifier.size(imageSize.width, imageSize.height)
    ) {
        val cropLeft = cropRect.left * size.width
        val cropTop = cropRect.top * size.height
        val cropRight = cropRect.right * size.width
        val cropBottom = cropRect.bottom * size.height
        // Hardcoded black: the crop overlay must always darken the image regardless of theme.
        // No semantic token exists for this use case in the Compound design system.
        val overlayColor = Color.Black.copy(alpha = 0.48f)
        // Overlay above the crop area
        drawRect(
            color = overlayColor,
            topLeft = Offset.Zero,
            size = Size(width = size.width, height = cropTop),
        )
        // Overlay on the left of the crop area
        drawRect(
            color = overlayColor,
            topLeft = Offset(0f, cropTop),
            size = Size(width = cropLeft, height = cropBottom - cropTop),
        )
        // Overlay on the right of the crop area
        drawRect(
            color = overlayColor,
            topLeft = Offset(cropRight, cropTop),
            size = Size(width = size.width - cropRight, height = cropBottom - cropTop),
        )
        // Overlay below the crop area
        drawRect(
            color = overlayColor,
            topLeft = Offset(0f, cropBottom),
            size = Size(width = size.width, height = size.height - cropBottom),
        )
        // Main frame of the crop area
        drawRect(
            color = borderColor,
            topLeft = Offset(cropLeft, cropTop),
            size = Size(width = cropRight - cropLeft, height = cropBottom - cropTop),
            style = Stroke(width = 1.dp.toPx()),
        )
        // Guidelines dividing the crop area into 9 equal parts
        if (drawGuidelines) {
            val thirdWidth = (cropRight - cropLeft) / 3f
            val thirdHeight = (cropBottom - cropTop) / 3f
            for (index in 1..2) {
                val offsetX = cropLeft + thirdWidth * index
                val offsetY = cropTop + thirdHeight * index
                // Vertical guide line
                drawLine(
                    color = guideColor,
                    start = Offset(offsetX, cropTop),
                    end = Offset(offsetX, cropBottom),
                    strokeWidth = 1.dp.toPx(),
                )
                // Horizontal guide line
                drawLine(
                    color = guideColor,
                    start = Offset(cropLeft, offsetY),
                    end = Offset(cropRight, offsetY),
                    strokeWidth = 1.dp.toPx(),
                )
            }
        }
        // Corner handles
        val handleLength = 18.dp.toPx()
        val handleOffset = 2.dp.toPx()
        // Top left corner
        drawCornerHandle(
            x = cropLeft - handleOffset,
            y = cropTop - handleOffset,
            handleLength = handleLength,
            color = borderColor,
            position = CropDragTarget.Corner.TopLeft,
        )
        // Top right corner
        drawCornerHandle(
            x = cropRight + handleOffset,
            y = cropTop - handleOffset,
            handleLength = handleLength,
            color = borderColor,
            position = CropDragTarget.Corner.TopRight,
        )
        // Bottom left corner
        drawCornerHandle(
            x = cropLeft - handleOffset,
            y = cropBottom + handleOffset,
            handleLength = handleLength,
            color = borderColor,
            position = CropDragTarget.Corner.BottomLeft,
        )
        // Bottom right corner
        drawCornerHandle(
            x = cropRight + handleOffset,
            y = cropBottom + handleOffset,
            handleLength = handleLength,
            color = borderColor,
            position = CropDragTarget.Corner.BottomRight,
        )
        val handleColor = borderColor
        // Top handle
        drawEdgeHandle(
            center = Offset((cropLeft + cropRight) / 2f, cropTop - handleOffset),
            horizontal = true,
            handleLength = handleLength,
            color = handleColor,
        )
        // Right handle
        drawEdgeHandle(
            center = Offset(cropRight + handleOffset, (cropTop + cropBottom) / 2f),
            horizontal = false,
            handleLength = handleLength,
            color = handleColor,
        )
        // Bottom handle
        drawEdgeHandle(
            center = Offset((cropLeft + cropRight) / 2f, cropBottom + handleOffset),
            horizontal = true,
            handleLength = handleLength,
            color = handleColor,
        )
        // Left handle
        drawEdgeHandle(
            center = Offset(cropLeft - handleOffset, (cropTop + cropBottom) / 2f),
            horizontal = false,
            handleLength = handleLength,
            color = handleColor,
        )

        if (previewDebug) {
            // Draw disk around touchable area
            listOf(
                CropDragTarget.Edge.Top,
                CropDragTarget.Edge.Right,
                CropDragTarget.Edge.Bottom,
                CropDragTarget.Edge.Left,
                CropDragTarget.Corner.TopLeft,
                CropDragTarget.Corner.TopRight,
                CropDragTarget.Corner.BottomRight,
                CropDragTarget.Corner.BottomLeft,
                CropDragTarget.Move,
            ).forEach { target ->
                val color = when (target) {
                    is CropDragTarget.Move -> Color.Red
                    is CropDragTarget.Corner -> Color.Blue
                    is CropDragTarget.Edge -> Color.Green
                }.copy(alpha = if (dragTarget == target) 9f else 0.5f)
                drawCircle(
                    color = color,
                    radius = touchRadiusPx,
                    center = computeOffset(target, cropRect, Size(size.width, size.height)),
                )
            }
        }
    }
}

private fun fitSize(
    containerWidth: Float,
    containerHeight: Float,
    aspectRatio: Float,
): Size {
    val widthBasedHeight = containerWidth / aspectRatio
    return if (widthBasedHeight <= containerHeight) {
        Size(width = containerWidth, height = widthBasedHeight)
    } else {
        Size(width = containerHeight * aspectRatio, height = containerHeight)
    }
}

private fun detectDragTarget(
    touchPoint: Offset,
    imageOffset: Offset,
    cropRect: NormalizedCropRect,
    canvasSize: Size,
    handleTouchRadius: Float,
): CropDragTarget? {
    // Give priority on Move (extra detection of the center of crop area)
    // to ensure that user can move a small crop, then to corners and at last to edges.
    val handlesArea = mapOf(
        CropDragTarget.Move to computeOffset(CropDragTarget.Move, cropRect, canvasSize),
        CropDragTarget.Corner.TopLeft to computeOffset(CropDragTarget.Corner.TopLeft, cropRect, canvasSize),
        CropDragTarget.Corner.TopRight to computeOffset(CropDragTarget.Corner.TopRight, cropRect, canvasSize),
        CropDragTarget.Corner.BottomRight to computeOffset(CropDragTarget.Corner.BottomRight, cropRect, canvasSize),
        CropDragTarget.Corner.BottomLeft to computeOffset(CropDragTarget.Corner.BottomLeft, cropRect, canvasSize),
        CropDragTarget.Edge.Top to computeOffset(CropDragTarget.Edge.Top, cropRect, canvasSize),
        CropDragTarget.Edge.Right to computeOffset(CropDragTarget.Edge.Right, cropRect, canvasSize),
        CropDragTarget.Edge.Bottom to computeOffset(CropDragTarget.Edge.Bottom, cropRect, canvasSize),
        CropDragTarget.Edge.Left to computeOffset(CropDragTarget.Edge.Left, cropRect, canvasSize),
    )
    handlesArea.forEach { (target, corner) ->
        if ((corner - touchPoint + imageOffset).getDistance() <= handleTouchRadius) {
            return target
        }
    }
    val cropLeft = imageOffset.x + cropRect.left * canvasSize.width
    val cropTop = imageOffset.y + cropRect.top * canvasSize.height
    val cropRight = imageOffset.x + cropRect.right * canvasSize.width
    val cropBottom = imageOffset.y + cropRect.bottom * canvasSize.height
    return if (touchPoint.x in cropLeft..cropRight && touchPoint.y in cropTop..cropBottom) {
        CropDragTarget.Move
    } else {
        null
    }
}

private fun computeOffset(
    target: CropDragTarget,
    cropRect: NormalizedCropRect,
    canvasSize: Size,
) = when (target) {
    CropDragTarget.Move -> Offset((cropRect.left + cropRect.right) * canvasSize.width / 2f, (cropRect.top + cropRect.bottom) * canvasSize.height / 2f)
    CropDragTarget.Corner.TopLeft -> Offset(cropRect.left * canvasSize.width, cropRect.top * canvasSize.height)
    CropDragTarget.Edge.Top -> Offset((cropRect.left + cropRect.right) * canvasSize.width / 2f, cropRect.top * canvasSize.height)
    CropDragTarget.Corner.TopRight -> Offset(cropRect.right * canvasSize.width, cropRect.top * canvasSize.height)
    CropDragTarget.Edge.Right -> Offset(cropRect.right * canvasSize.width, (cropRect.top + cropRect.bottom) * canvasSize.height / 2f)
    CropDragTarget.Corner.BottomRight -> Offset(cropRect.right * canvasSize.width, cropRect.bottom * canvasSize.height)
    CropDragTarget.Edge.Bottom -> Offset((cropRect.left + cropRect.right) * canvasSize.width / 2f, cropRect.bottom * canvasSize.height)
    CropDragTarget.Corner.BottomLeft -> Offset(cropRect.left * canvasSize.width, cropRect.bottom * canvasSize.height)
    CropDragTarget.Edge.Left -> Offset(cropRect.left * canvasSize.width, (cropRect.top + cropRect.bottom) * canvasSize.height / 2f)
}

// x and y are the coordinates of the corner
private fun DrawScope.drawCornerHandle(
    x: Float,
    y: Float,
    handleLength: Float,
    color: Color,
    position: CropDragTarget.Corner,
) {
    val strokeWidth = 4.dp.toPx()
    val correction = strokeWidth / 2
    val horizontalCorrection = if (position.isLeft()) -correction else correction
    val horizontalEndX = if (position.isLeft()) x + handleLength else x - handleLength
    val verticalEndY = if (position.isTop()) y + handleLength else y - handleLength
    val verticalCorrection = if (position.isTop()) -correction else correction
    // Horizontal line
    drawLine(
        color = color,
        start = Offset(x + horizontalCorrection, y),
        end = Offset(horizontalEndX + horizontalCorrection, y),
        strokeWidth = strokeWidth,
    )
    // Vertical line
    drawLine(
        color = color,
        start = Offset(x, y + verticalCorrection),
        end = Offset(x, verticalEndY + verticalCorrection),
        strokeWidth = strokeWidth,
    )
}

private fun CropDragTarget.Corner.isLeft() = this == CropDragTarget.Corner.TopLeft || this == CropDragTarget.Corner.BottomLeft
private fun CropDragTarget.Corner.isTop() = this == CropDragTarget.Corner.TopLeft || this == CropDragTarget.Corner.TopRight

private fun DrawScope.drawEdgeHandle(
    center: Offset,
    horizontal: Boolean,
    handleLength: Float,
    color: Color,
) {
    val start = if (horizontal) {
        Offset(center.x - handleLength / 2f, center.y)
    } else {
        Offset(center.x, center.y - handleLength / 2f)
    }
    val end = if (horizontal) {
        Offset(center.x + handleLength / 2f, center.y)
    } else {
        Offset(center.x, center.y + handleLength / 2f)
    }
    drawLine(
        color = color,
        start = start,
        end = end,
        strokeWidth = 4.dp.toPx(),
    )
}

// Only preview in dark, dark theme is forced on the Node.
@Preview
@Composable
internal fun AttachmentImageEditorViewPreview(
    @PreviewParameter(AttachmentImageEditorStatePreviewParam::class) state: AttachmentImageEditorState,
) = ElementPreviewDark {
    AttachmentImageEditorView(
        state = state,
        onCropRectChange = {},
        onRotateClick = {},
        onFlipHorizontallyClick = {},
        onFlipVerticallyClick = {},
        onResetClick = {},
        onCancelClick = {},
        onDoneClick = {},
    )
}
