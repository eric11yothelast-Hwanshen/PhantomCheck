package com.phantom.checker.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * #662 共享骨架屏（draw-phase Shimmer，零每幀重組）：
 * - 父容器單一 [rememberShimmerProgress] 驅動所有子骨塊；
 * - [PhoneMotionProfile.POWER_SAVER] 或 [PhoneMotionProfile.OFF]（ANIMATOR_DURATION_SCALE = 0）自動退場為靜態低飽和圓角塊。
 */
@Composable
fun rememberShimmerProgress(): State<Float> {
    val profile = rememberMotionProfile()
    if (profile != PhoneMotionProfile.BALANCED) {
        return remember { mutableFloatStateOf(-1f) }
    }
    val transition = rememberInfiniteTransition(label = "phantomShimmer")
    return transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = PhantomMotion.ShimmerCycleMs,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerX",
    )
}

/**
 * Draw-phase Shimmer 修飾詞：透過 [progressProvider] 於 draw-phase 讀取平移進度，不觸發重組。
 */
@Composable
fun Modifier.phantomShimmer(
    progressProvider: () -> Float,
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    highlightColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
): Modifier = this.drawWithCache {
    onDrawBehind {
        val progress = progressProvider()
        if (!progress.isFinite() || progress < -0.55f) {
            drawRect(color = baseColor)
        } else {
            val w = size.width.coerceAtLeast(1f)
            val band = (w * 0.45f).coerceAtLeast(48f)
            val startX = progress * w - band
            val brush = Brush.linearGradient(
                colors = listOf(baseColor, highlightColor, baseColor),
                start = Offset(startX, 0f),
                end = Offset(startX + band * 2f, size.height * 0.35f),
            )
            drawRect(brush = brush)
        }
    }
}

@Composable
fun SkeletonBlock(
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .phantomShimmer(progressProvider = progressProvider),
    )
}

/**
 * 訊息清單骨架屏（預設 4 列頭像＋雙行文字條）。
 */
@Composable
fun MessageListSkeleton(
    modifier: Modifier = Modifier,
    count: Int = 4,
) {
    val shimmer = rememberShimmerProgress()
    val provider = { shimmer.value }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(count) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .phantomShimmer(progressProvider = provider),
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SkeletonBlock(
                            progressProvider = provider,
                            modifier = Modifier
                                .fillMaxWidth(0.45f)
                                .height(14.dp),
                            cornerRadius = 7.dp,
                        )
                        SkeletonBlock(
                            progressProvider = provider,
                            modifier = Modifier
                                .width(42.dp)
                                .height(12.dp),
                            cornerRadius = 6.dp,
                        )
                    }
                    SkeletonBlock(
                        progressProvider = provider,
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .height(12.dp),
                        cornerRadius = 6.dp,
                    )
                    SkeletonBlock(
                        progressProvider = provider,
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(12.dp),
                        cornerRadius = 6.dp,
                    )
                }
            }
        }
    }
}

/**
 * 2×2 Bento 摘要區骨架屏。
 */
@Composable
fun BentoGridSkeleton(
    modifier: Modifier = Modifier,
) {
    val shimmer = rememberShimmerProgress()
    val provider = { shimmer.value }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                repeat(2) {
                    SkeletonBlock(
                        progressProvider = provider,
                        modifier = Modifier
                            .weight(1f)
                            .height(84.dp),
                        cornerRadius = 20.dp,
                    )
                }
            }
        }
    }
}

/**
 * 訊息詳情骨架屏（標頭＋3 內容區塊，取代 MessageDetailActivity 之 CircularProgressIndicator）。
 */
@Composable
fun MessageDetailSkeleton(
    modifier: Modifier = Modifier,
    headerCardModifier: Modifier = Modifier,
    avatarModifier: Modifier = Modifier,
) {
    val shimmer = rememberShimmerProgress()
    val provider = { shimmer.value }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header card skeleton
        Row(
            modifier = Modifier
                .then(headerCardModifier)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .then(avatarModifier)
                    .size(48.dp)
                    .clip(CircleShape)
                    .phantomShimmer(progressProvider = provider),
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SkeletonBlock(
                    progressProvider = provider,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(16.dp),
                    cornerRadius = 8.dp,
                )
                SkeletonBlock(
                    progressProvider = provider,
                    modifier = Modifier
                        .fillMaxWidth(0.35f)
                        .height(12.dp),
                    cornerRadius = 6.dp,
                )
            }
        }
        // 3 body content cards
        SkeletonBlock(
            progressProvider = provider,
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp),
            cornerRadius = 20.dp,
        )
        SkeletonBlock(
            progressProvider = provider,
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp),
            cornerRadius = 20.dp,
        )
        SkeletonBlock(
            progressProvider = provider,
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
            cornerRadius = 20.dp,
        )
    }
}
