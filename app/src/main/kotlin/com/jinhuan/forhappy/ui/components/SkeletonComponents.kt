package com.jinhuan.forhappy.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jinhuan.forhappy.ui.theme.ForHappyDimens
import com.jinhuan.forhappy.ui.theme.ForHappyPalette
import com.jinhuan.forhappy.ui.theme.LocalForHappyPalette
import com.jinhuan.forhappy.ui.theme.clampSafeCosmeticCycleDurationMs
import com.jinhuan.forhappy.ui.theme.lerpColor
import com.jinhuan.forhappy.ui.theme.rememberSystemReducedMotion
import com.jinhuan.forhappy.ui.theme.shouldPauseCosmeticAnimations

/**
 * Default shimmer sweep period in milliseconds. Always >= [com.jinhuan.forhappy.ui.theme.MIN_SAFE_FLASH_CYCLE_MS].
 */
const val SKELETON_SHIMMER_CYCLE_MS = 1200

fun resolveSkeletonCycleDurationMs(requestedMs: Int = SKELETON_SHIMMER_CYCLE_MS): Int = clampSafeCosmeticCycleDurationMs(requestedMs)

fun resolveSkeletonShimmerEnabled(
    systemReducedMotion: Boolean,
    pauseCosmeticAnimations: Boolean,
    localPauseOverride: Boolean = false,
): Boolean =
    !shouldPauseCosmeticAnimations(
        systemReducedMotion = systemReducedMotion,
        userPauseCosmeticAnimations = pauseCosmeticAnimations,
        localPauseOverride = localPauseOverride,
    )

internal fun resolveSkeletonBaseColor(palette: ForHappyPalette): Color =
    if (palette.isDark) {
        lerpColor(palette.surface2, palette.surfaceRaised, 0.35f)
    } else {
        lerpColor(palette.surface2, palette.line, 0.14f)
    }

internal fun resolveSkeletonHighlightColor(palette: ForHappyPalette): Color =
    if (palette.isDark) {
        lerpColor(palette.surfaceRaised, palette.text, 0.12f)
    } else {
        lerpColor(palette.surface, palette.surface2, 0.25f)
    }

/**
 * Returns a theme-aware skeleton [Brush]. When system reduced motion or
 * [LocalPauseCosmeticAnimations] is active, degrades cleanly to a static [SolidColor]
 * without starting an infinite animation.
 */
@Composable
fun rememberSkeletonBrush(
    cycleDurationMs: Int = SKELETON_SHIMMER_CYCLE_MS,
    pauseOverride: Boolean = false,
): Brush {
    val palette = LocalForHappyPalette.current
    val systemReducedMotion = rememberSystemReducedMotion()
    val pauseCosmetic = LocalPauseCosmeticAnimations.current
    val shimmerEnabled =
        resolveSkeletonShimmerEnabled(
            systemReducedMotion = systemReducedMotion,
            pauseCosmeticAnimations = pauseCosmetic,
            localPauseOverride = pauseOverride,
        )
    val baseColor = remember(palette) { resolveSkeletonBaseColor(palette) }
    val highlightColor = remember(palette) { resolveSkeletonHighlightColor(palette) }

    if (!shimmerEnabled) {
        return remember(baseColor) { SolidColor(baseColor) }
    }

    val safeCycleMs = resolveSkeletonCycleDurationMs(cycleDurationMs)
    val transition = rememberInfiniteTransition(label = "forhappy_skeleton_shimmer")
    val translateX by transition.animateFloat(
        initialValue = -320f,
        targetValue = 960f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = safeCycleMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        label = "forhappy_skeleton_shimmer_x",
    )

    return Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset(translateX, 0f),
        end = Offset(translateX + 320f, 180f),
    )
}

@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(ForHappyDimens.radiusM),
    brush: Brush = rememberSkeletonBrush(),
) {
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(brush),
    )
}

@Composable
fun SkeletonCircle(
    size: Dp,
    modifier: Modifier = Modifier,
    brush: Brush = rememberSkeletonBrush(),
) {
    Box(
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(brush),
    )
}

@Composable
fun SkeletonTextLine(
    modifier: Modifier = Modifier,
    widthFraction: Float = 1f,
    height: Dp = 14.dp,
    shape: Shape = RoundedCornerShape(6.dp),
    brush: Brush = rememberSkeletonBrush(),
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth(widthFraction.coerceIn(0.05f, 1f))
                .height(height)
                .clip(shape)
                .background(brush),
    )
}

/**
 * Standard template 1: Main feed card skeleton (single-column feed card).
 */
@Composable
fun FeedCardSkeleton(
    modifier: Modifier = Modifier,
    mediaAspectRatio: Float = 1.35f,
    brush: Brush = rememberSkeletonBrush(),
) {
    val palette = LocalForHappyPalette.current
    val cardShape = RoundedCornerShape(if (palette.isModernUi) 16.dp else ForHappyDimens.radiusM)
    Surface(
        color = palette.surface,
        shape = cardShape,
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (palette.isModernUi && palette.cardBorder == Color.Transparent) {
                        Modifier
                    } else {
                        Modifier.border(1.dp, if (palette.isModernUi) palette.cardBorder else palette.line.copy(alpha = 0.7f), cardShape)
                    },
                ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SkeletonCircle(size = 28.dp, brush = brush)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    SkeletonTextLine(widthFraction = 0.36f, height = 12.dp, brush = brush)
                    SkeletonTextLine(widthFraction = 0.22f, height = 10.dp, brush = brush)
                }
                SkeletonBox(
                    modifier = Modifier.width(44.dp).height(18.dp),
                    shape = CircleShape,
                    brush = brush,
                )
            }
            SkeletonBox(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(mediaAspectRatio),
                shape = RoundedCornerShape(10.dp),
                brush = brush,
            )
            SkeletonTextLine(widthFraction = 0.82f, height = 14.dp, brush = brush)
            SkeletonTextLine(widthFraction = 0.56f, height = 12.dp, brush = brush)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SkeletonBox(modifier = Modifier.width(52.dp).height(22.dp), shape = CircleShape, brush = brush)
                SkeletonBox(modifier = Modifier.width(52.dp).height(22.dp), shape = CircleShape, brush = brush)
                Spacer(Modifier.weight(1f))
                SkeletonBox(modifier = Modifier.width(44.dp).height(22.dp), shape = CircleShape, brush = brush)
            }
        }
    }
}

/**
 * Standard template 2: Dual-column grid card skeleton (gallery / profile / series / cards).
 */
@Composable
fun GridCardSkeleton(
    modifier: Modifier = Modifier,
    mediaAspectRatio: Float = 0.92f,
    brush: Brush = rememberSkeletonBrush(),
) {
    val palette = LocalForHappyPalette.current
    val cardShape = RoundedCornerShape(if (palette.isModernUi) 14.dp else ForHappyDimens.radiusM)
    Surface(
        color = palette.surface,
        shape = cardShape,
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (palette.isModernUi && palette.cardBorder == Color.Transparent) {
                        Modifier
                    } else {
                        Modifier.border(1.dp, if (palette.isModernUi) palette.cardBorder else palette.line.copy(alpha = 0.7f), cardShape)
                    },
                ),
    ) {
        Column {
            SkeletonBox(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(mediaAspectRatio),
                shape = RoundedCornerShape(topStart = if (palette.isModernUi) 14.dp else ForHappyDimens.radiusM, topEnd = if (palette.isModernUi) 14.dp else ForHappyDimens.radiusM),
                brush = brush,
            )
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SkeletonTextLine(widthFraction = 0.85f, height = 13.dp, brush = brush)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonCircle(size = 18.dp, brush = brush)
                    SkeletonTextLine(widthFraction = 0.55f, height = 10.dp, brush = brush)
                }
            }
        }
    }
}

/**
 * Main feed skeleton container supporting both single-column and dual-column gallery layouts.
 */
@Composable
fun WallFeedSkeleton(
    modifier: Modifier = Modifier,
    columns: Int = 2,
    contentPadding: PaddingValues = PaddingValues(10.dp),
) {
    val brush = rememberSkeletonBrush()
    val palette = LocalForHappyPalette.current
    val spacing = if (palette.isModernUi) 10.dp else 8.dp
    Column(
        modifier =
            modifier
                .clearAndSetSemantics { contentDescription = "正在加载内容" }
                .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        if (columns <= 1) {
            repeat(3) { idx ->
                FeedCardSkeleton(
                    mediaAspectRatio = if (idx == 0) 1.35f else 1.55f,
                    brush = brush,
                )
            }
        } else {
            val leftRatios = listOf(0.84f, 1.08f, 0.92f)
            val rightRatios = listOf(1.12f, 0.86f, 1.02f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    leftRatios.forEach { ratio ->
                        GridCardSkeleton(mediaAspectRatio = ratio, brush = brush)
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    rightRatios.forEach { ratio ->
                        GridCardSkeleton(mediaAspectRatio = ratio, brush = brush)
                    }
                }
            }
        }
    }
}

/**
 * Dual-column grid skeleton container for profile streams, series index, and 52B card albums.
 */
@Composable
fun DualGridSkeleton(
    modifier: Modifier = Modifier,
    rowCount: Int = 3,
    mediaAspectRatio: Float = 0.92f,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    spacing: Dp = 10.dp,
) {
    val brush = rememberSkeletonBrush()
    Column(
        modifier =
            modifier
                .clearAndSetSemantics { contentDescription = "正在加载列表" }
                .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        repeat(rowCount.coerceAtLeast(1)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                GridCardSkeleton(
                    modifier = Modifier.weight(1f),
                    mediaAspectRatio = mediaAspectRatio,
                    brush = brush,
                )
                GridCardSkeleton(
                    modifier = Modifier.weight(1f),
                    mediaAspectRatio = mediaAspectRatio,
                    brush = brush,
                )
            }
        }
    }
}

/**
 * Standard template 3: Post detail modal skeleton (media stage + author + body + action bar + comments).
 */
@Composable
fun MemeDetailSkeleton(modifier: Modifier = Modifier) {
    val palette = LocalForHappyPalette.current
    val brush = rememberSkeletonBrush()
    Column(
        modifier =
            modifier
                .clearAndSetSemantics { contentDescription = "正在加载帖子详情" }
                .verticalScroll(rememberScrollState()),
    ) {
        SkeletonBox(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(280.dp),
            shape = RoundedCornerShape(0.dp),
            brush = brush,
        )
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SkeletonCircle(size = 38.dp, brush = brush)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonTextLine(widthFraction = 0.42f, height = 14.dp, brush = brush)
                    SkeletonTextLine(widthFraction = 0.28f, height = 11.dp, brush = brush)
                }
                SkeletonBox(modifier = Modifier.width(60.dp).height(28.dp), shape = CircleShape, brush = brush)
            }
            SkeletonTextLine(widthFraction = 0.90f, height = 16.dp, brush = brush)
            SkeletonTextLine(widthFraction = 0.72f, height = 14.dp, brush = brush)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBox(modifier = Modifier.width(56.dp).height(24.dp), shape = CircleShape, brush = brush)
                SkeletonBox(modifier = Modifier.width(68.dp).height(24.dp), shape = CircleShape, brush = brush)
                SkeletonBox(modifier = Modifier.width(48.dp).height(24.dp), shape = CircleShape, brush = brush)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SkeletonBox(modifier = Modifier.weight(1f).height(36.dp), shape = RoundedCornerShape(10.dp), brush = brush)
                SkeletonBox(modifier = Modifier.weight(1f).height(36.dp), shape = RoundedCornerShape(10.dp), brush = brush)
                SkeletonBox(modifier = Modifier.weight(1f).height(36.dp), shape = RoundedCornerShape(10.dp), brush = brush)
            }
            HorizontalDivider(color = if (palette.isModernUi) palette.glassBorder else palette.line)
            SkeletonTextLine(widthFraction = 0.28f, height = 13.dp, brush = brush)
            repeat(3) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    SkeletonCircle(size = 28.dp, brush = brush)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SkeletonTextLine(widthFraction = 0.34f, height = 12.dp, brush = brush)
                        SkeletonTextLine(widthFraction = 0.88f, height = 12.dp, brush = brush)
                    }
                }
            }
        }
    }
}

/**
 * Standard template 4: Notification / wallet ledger / leaderboard / roadmap list row skeleton.
 */
@Composable
fun ListRowSkeleton(
    modifier: Modifier = Modifier,
    showAvatar: Boolean = true,
    showTrailing: Boolean = true,
    brush: Brush = rememberSkeletonBrush(),
) {
    val palette = LocalForHappyPalette.current
    val shape = RoundedCornerShape(ForHappyDimens.radiusM)
    Surface(
        color = palette.surface,
        shape = shape,
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (palette.isModernUi && palette.cardBorder == Color.Transparent) {
                        Modifier
                    } else {
                        Modifier.border(1.dp, if (palette.isModernUi) palette.cardBorder else palette.line.copy(alpha = 0.7f), shape)
                    },
                ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showAvatar) {
                SkeletonCircle(size = 36.dp, brush = brush)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SkeletonTextLine(widthFraction = 0.68f, height = 13.dp, brush = brush)
                SkeletonTextLine(widthFraction = 0.44f, height = 11.dp, brush = brush)
            }
            if (showTrailing) {
                SkeletonBox(
                    modifier = Modifier.width(48.dp).height(18.dp),
                    shape = RoundedCornerShape(6.dp),
                    brush = brush,
                )
            }
        }
    }
}

@Composable
fun ListRowsSkeleton(
    modifier: Modifier = Modifier,
    count: Int = 6,
    showAvatar: Boolean = true,
    showTrailing: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    itemSpacing: Dp = 8.dp,
) {
    val brush = rememberSkeletonBrush()
    Column(
        modifier =
            modifier
                .clearAndSetSemantics { contentDescription = "正在加载列表" }
                .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(itemSpacing),
    ) {
        repeat(count.coerceAtLeast(1)) {
            ListRowSkeleton(
                showAvatar = showAvatar,
                showTrailing = showTrailing,
                brush = brush,
            )
        }
    }
}
