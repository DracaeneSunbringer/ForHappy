package com.jinhuan.forhappy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinhuan.forhappy.ui.theme.LocalForHappyPalette
import com.jinhuan.forhappy.ui.theme.TABULAR_FONT_FEATURE
import kotlin.math.roundToInt

/** WCAG 2.2 SC 2.5.8 minimum target size floor (24dp). */
val ACCESSIBLE_MIN_TARGET_DP: Dp = 24.dp

/**
 * Enforces the WCAG 2.2 SC 2.5.8 minimum interactive handle height (`>= 24.dp`).
 */
fun resolveAccessibleHandleHeight(requestedHeight: Dp): Dp = if (requestedHeight < ACCESSIBLE_MIN_TARGET_DP) ACCESSIBLE_MIN_TARGET_DP else requestedHeight

/**
 * Steps a float value by [delta] and clamps it within `[minValue, maxOf(minValue, maxValue)]`.
 */
fun stepClampedFloat(
    current: Float,
    delta: Float,
    minValue: Float,
    maxValue: Float,
): Float {
    val high = maxOf(minValue, maxValue)
    return (current + delta).coerceIn(minValue, high)
}

/**
 * Steps a [Dp] value by [delta] and clamps it within `[minValue, maxOf(minValue, maxValue)]`.
 */
fun stepClampedDp(
    current: Dp,
    delta: Dp,
    minValue: Dp,
    maxValue: Dp,
): Dp {
    val high = maxOf(minValue, maxValue)
    return (current + delta).coerceIn(minValue, high)
}

/**
 * Steps an integer value by [delta] and clamps it within `[minValue, maxOf(minValue, maxValue)]`.
 */
fun stepClampedInt(
    current: Int,
    delta: Int,
    minValue: Int,
    maxValue: Int,
): Int {
    val high = maxOf(minValue, maxValue)
    return (current + delta).coerceIn(minValue, high)
}

/**
 * Converts a pointer coordinate along a scrubber track into a normalized ratio in `0f..1f`.
 */
fun resolveTrackRatioFromPosition(
    positionPx: Float,
    trackLengthPx: Float,
): Float {
    if (trackLengthPx <= 0f) return 0f
    return (positionPx / trackLengthPx).coerceIn(0f, 1f)
}

/**
 * Swaps the element at [index] with its neighbor at `index + delta` (`-1` or `+1`),
 * returning the original list unchanged if either index is out of bounds or [delta] is 0.
 */
fun <T> swapAdjacentItem(
    items: List<T>,
    index: Int,
    delta: Int,
): List<T> {
    if (delta == 0 || index !in items.indices) return items
    val target = index + delta
    if (target !in items.indices) return items
    val copy = items.toMutableList()
    val tmp = copy[index]
    copy[index] = copy[target]
    copy[target] = tmp
    return copy
}

/**
 * Clamps zoomed-image translation offsets to stay within the scaled viewport bounds.
 */
fun clampImagePanOffsets(
    scale: Float,
    candidateX: Float,
    candidateY: Float,
    viewportWidth: Int,
    viewportHeight: Int,
): Pair<Float, Float> {
    val maxX = ((viewportWidth * (scale - 1f)) / 2f).coerceAtLeast(0f)
    val maxY = ((viewportHeight * (scale - 1f)) / 2f).coerceAtLeast(0f)
    val clampedX = if (maxX == 0f) 0f else candidateX.coerceIn(-maxX, maxX)
    val clampedY = if (maxY == 0f) 0f else candidateY.coerceIn(-maxY, maxY)
    return clampedX to clampedY
}

/**
 * Steps zoomed-image pan offsets by a fraction of the viewport in the given direction
 * and clamps the resulting translation using [clampImagePanOffsets].
 */
fun stepImagePanOffsets(
    scale: Float,
    currentX: Float,
    currentY: Float,
    directionX: Float,
    directionY: Float,
    viewportWidth: Int,
    viewportHeight: Int,
    stepFraction: Float = 0.22f,
): Pair<Float, Float> {
    if (scale <= 1.02f || viewportWidth <= 0 || viewportHeight <= 0) return 0f to 0f
    val deltaX = directionX * viewportWidth * stepFraction
    val deltaY = directionY * viewportHeight * stepFraction
    return clampImagePanOffsets(
        scale = scale,
        candidateX = currentX + deltaX,
        candidateY = currentY + deltaY,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
    )
}

/**
 * Computes a single-pointer floor navigation step size (~1 screen) for long threads.
 */
fun resolveFloorStepSize(totalFloors: Int): Int {
    if (totalFloors <= 1) return 1
    return maxOf(1, (totalFloors / 8).coerceAtMost(10))
}

/**
 * Shared single-pointer stepper control group (decrement / optional reset / increment)
 * enforcing WCAG 2.2 SC 2.5.8 minimum target sizes via [resolveIconActionTargetSize]
 * and merged button semantics via [forHappyMergedButtonSemantics].
 */
@Composable
fun AccessibleStepperControls(
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decrementLabel: String,
    incrementLabel: String,
    modifier: Modifier = Modifier,
    canDecrement: Boolean = true,
    canIncrement: Boolean = true,
    decrementIcon: ImageVector = Icons.Rounded.Remove,
    incrementIcon: ImageVector = Icons.Rounded.Add,
    valueLabel: String? = null,
    onReset: (() -> Unit)? = null,
    resetLabel: String = "复位",
    canReset: Boolean = true,
    compact: Boolean = false,
    minTargetSize: Dp? = null,
    containerColor: Color = LocalForHappyPalette.current.surface2,
    contentColor: Color = LocalForHappyPalette.current.text,
    disabledContentColor: Color = contentColor.copy(alpha = 0.38f),
    borderColor: Color = LocalForHappyPalette.current.line.copy(alpha = 0.7f),
    iconSize: Dp = if (compact) 15.dp else 19.dp,
    spacing: Dp = if (compact) 4.dp else 6.dp,
) {
    val targetSize = resolveIconActionTargetSize(compact = compact, minTargetSize = minTargetSize)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        AccessibleStepperIconButton(
            icon = decrementIcon,
            contentDescription = decrementLabel,
            enabled = canDecrement,
            targetSize = targetSize,
            iconSize = iconSize,
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContentColor = disabledContentColor,
            borderColor = borderColor,
            onClick = onDecrement,
        )

        if (onReset != null) {
            val resetText = valueLabel?.takeIf { it.isNotBlank() } ?: resetLabel
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .defaultMinSize(minWidth = targetSize, minHeight = targetSize)
                        .clip(RoundedCornerShape(999.dp))
                        .background(containerColor)
                        .let { if (borderColor != Color.Transparent) it.border(1.dp, borderColor, RoundedCornerShape(999.dp)) else it }
                        .forHappyMergedButtonSemantics(
                            contentDescription = resetLabel,
                            stateDescription = valueLabel,
                        ).clickable(enabled = canReset, role = Role.Button, onClick = onReset)
                        .padding(horizontal = if (compact) 8.dp else 10.dp),
            ) {
                Text(
                    text = resetText,
                    color = if (canReset) contentColor else disabledContentColor,
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = TABULAR_FONT_FEATURE),
                )
            }
        } else if (!valueLabel.isNullOrBlank()) {
            Text(
                text = valueLabel,
                color = contentColor,
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                style = TextStyle(fontFeatureSettings = TABULAR_FONT_FEATURE),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        AccessibleStepperIconButton(
            icon = incrementIcon,
            contentDescription = incrementLabel,
            enabled = canIncrement,
            targetSize = targetSize,
            iconSize = iconSize,
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContentColor = disabledContentColor,
            borderColor = borderColor,
            onClick = onIncrement,
        )
    }
}

@Composable
private fun AccessibleStepperIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    targetSize: Dp,
    iconSize: Dp,
    containerColor: Color,
    contentColor: Color,
    disabledContentColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .defaultMinSize(minWidth = targetSize, minHeight = targetSize)
                .clip(CircleShape)
                .background(containerColor)
                .let { if (borderColor != Color.Transparent) it.border(1.dp, borderColor, CircleShape) else it }
                .forHappyMergedButtonSemantics(contentDescription = contentDescription)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) contentColor else disabledContentColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Shared vertical scrubber track supporting single-pointer tap-to-jump ([detectTapGestures]),
 * continuous vertical drag ([detectVerticalDragGestures]), TalkBack slider semantics
 * ([progressBarRangeInfo] + [setProgress]), and hardware keyboard arrow stepping.
 */
@Composable
fun AccessibleVerticalScrubberTrack(
    progress: Float,
    onRatioChange: (Float) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    stateDescription: String? = null,
    steps: Int = 0,
    keyboardStepRatio: Float = 0.1f,
    trackColor: Color = LocalForHappyPalette.current.primary.copy(alpha = 0.25f),
    trackWidth: Dp = 3.dp,
    thumbHeight: Dp = 22.dp,
    thumbContent: @Composable () -> Unit,
) {
    val coercedProgress = progress.coerceIn(0f, 1f)
    val latestOnRatioChange by rememberUpdatedState(onRatioChange)
    val latestProgress by rememberUpdatedState(coercedProgress)
    val latestKeyboardStep by rememberUpdatedState(keyboardStepRatio.coerceIn(0.01f, 0.5f))
    var trackHeightPx by remember { mutableIntStateOf(1) }
    val thumbHeightPx = with(LocalDensity.current) { thumbHeight.roundToPx() }

    Box(
        modifier =
            modifier
                .defaultMinSize(minWidth = ACCESSIBLE_MIN_TARGET_DP)
                .onSizeChanged { trackHeightPx = maxOf(1, it.height) }
                .focusable()
                .onKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (keyEvent.key) {
                        Key.DirectionUp -> {
                            latestOnRatioChange(stepClampedFloat(latestProgress, -latestKeyboardStep, 0f, 1f))
                            true
                        }
                        Key.DirectionDown -> {
                            latestOnRatioChange(stepClampedFloat(latestProgress, latestKeyboardStep, 0f, 1f))
                            true
                        }
                        Key.PageUp -> {
                            latestOnRatioChange(stepClampedFloat(latestProgress, -latestKeyboardStep * 2f, 0f, 1f))
                            true
                        }
                        Key.PageDown -> {
                            latestOnRatioChange(stepClampedFloat(latestProgress, latestKeyboardStep * 2f, 0f, 1f))
                            true
                        }
                        Key.MoveHome -> {
                            latestOnRatioChange(0f)
                            true
                        }
                        Key.MoveEnd -> {
                            latestOnRatioChange(1f)
                            true
                        }
                        else -> false
                    }
                }.semantics {
                    this.contentDescription = contentDescription
                    if (!stateDescription.isNullOrBlank()) {
                        this.stateDescription = stateDescription
                    }
                    this.progressBarRangeInfo =
                        ProgressBarRangeInfo(
                            current = coercedProgress,
                            range = 0f..1f,
                            steps = steps.coerceAtLeast(0),
                        )
                    this.setProgress { target ->
                        latestOnRatioChange(target.coerceIn(0f, 1f))
                        true
                    }
                }.pointerInput(Unit) {
                    detectTapGestures { offset ->
                        latestOnRatioChange(resolveTrackRatioFromPosition(offset.y, trackHeightPx.toFloat()))
                    }
                }.pointerInput(Unit) {
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        latestOnRatioChange(resolveTrackRatioFromPosition(change.position.y, trackHeightPx.toFloat()))
                    }
                },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier =
                Modifier
                    .width(trackWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(trackColor),
        )
        val travelPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(0)
        val thumbY = (coercedProgress * travelPx).roundToInt()
        Box(
            modifier = Modifier.offset { IntOffset(0, thumbY) },
            contentAlignment = Alignment.Center,
        ) {
            thumbContent()
        }
    }
}
