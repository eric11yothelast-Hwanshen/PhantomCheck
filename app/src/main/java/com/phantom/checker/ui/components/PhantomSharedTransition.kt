package com.phantom.checker.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import com.phantom.checker.ui.LocalSharedTransitionScope

/**
 * #668 / #662 D2-A 共享元素轉場穩定鍵值：
 * 以 messageId / (messageKey, quoteId) 為基礎，確保 LazyColumn / LazyRow 捲動重用零 key 衝突。
 */
object PhantomSharedKeys {
    fun messageCard(messageId: Long): String = "msg-$messageId-card"
    fun messageAvatar(messageId: Long): String = "msg-$messageId-avatar"
    fun quoteCard(messageKey: Any, quoteId: Long): String = "quote-$messageKey-$quoteId-card"
    const val GLOBAL_SEARCH_CAPSULE: String = "global-search-capsule"
}

/**
 * 由 MainActivity 的 MessageDetailOverlay 提供給 MessageDetailScreen 使用，
 * 外部由 MessageDetailActivity 啟動時為 null（自動退場為無操作，零行為變更）。
 */
val LocalDetailAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 目前於 MainActivity 內嵌開啟之 MessageDetailOverlay 對應 messageId（null 表示未開啟）。
 */
val LocalActiveOverlayMessageId = compositionLocalOf<Long?> { null }

/**
 * 統一共享元素轉場曲線：
 * - 正常模式：PhantomMotion.SharedElementSpring（damping 0.85f, stiffness MediumLow）
 * - ANIMATOR_DURATION_SCALE = 0（motionEnabled == false）：直接 snap() 靜態跳轉，絕不遮擋操作。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun phantomBoundsTransform(motionEnabled: Boolean): BoundsTransform = BoundsTransform { _, _ ->
    if (motionEnabled) PhantomMotion.SharedElementSpring else snap()
}

/**
 * 安全套用 sharedElement：若無 LocalSharedTransitionScope 或 animatedVisibilityScope 則為無操作。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.phantomSharedElement(
    key: Any,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    motionEnabled: Boolean,
): Modifier = composed {
    val sharedScope = LocalSharedTransitionScope.current
    if (sharedScope != null && animatedVisibilityScope != null) {
        with(sharedScope) {
            this@composed.sharedElement(
                sharedContentState = rememberSharedContentState(key = key),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = phantomBoundsTransform(motionEnabled),
            )
        }
    } else {
        this
    }
}

/**
 * 安全套用 sharedBounds：若無 LocalSharedTransitionScope 或 animatedVisibilityScope 則為無操作。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.phantomSharedBounds(
    key: Any,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    motionEnabled: Boolean,
): Modifier = composed {
    val sharedScope = LocalSharedTransitionScope.current
    if (sharedScope != null && animatedVisibilityScope != null) {
        with(sharedScope) {
            this@composed.sharedBounds(
                sharedContentState = rememberSharedContentState(key = key),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = phantomBoundsTransform(motionEnabled),
            )
        }
    } else {
        this
    }
}
