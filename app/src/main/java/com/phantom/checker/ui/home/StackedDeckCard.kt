package com.phantom.checker.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phantom.checker.R
import com.phantom.checker.data.MessageEntity
import com.phantom.checker.ui.AppIconImage
import com.phantom.checker.ui.LocalHighContrast
import com.phantom.checker.ui.PhantomHapticPattern
import com.phantom.checker.ui.components.GlassTier
import com.phantom.checker.ui.components.LocalActiveOverlayMessageId
import com.phantom.checker.ui.components.PhantomChevron
import com.phantom.checker.ui.components.PhantomMotion
import com.phantom.checker.ui.components.PhantomSharedKeys
import com.phantom.checker.ui.components.innerGlowBorder
import com.phantom.checker.ui.components.phantomSharedBounds
import com.phantom.checker.ui.components.phantomSharedElement
import com.phantom.checker.ui.components.pressableScale
import com.phantom.checker.ui.components.rememberMotionEnabled
import com.phantom.checker.ui.phantomSemantic
import com.phantom.checker.ui.rememberPhantomHapticPattern
import com.phantom.checker.util.PhantomPrefs

/**
 * #662 純 UI 分組結構（不動 util/NotificationFoldUtil.kt 紅線）：
 * 將同 (packageName, sender) 且連續多則未讀（≥ 2 則）折疊為一張擬真疊卡。
 */
data class MessageDeckGroup(
    val key: String,
    val primary: MessageEntity,
    val messages: List<MessageEntity>,
) {
    val isStacked: Boolean get() = messages.size >= 2
}

fun groupMessagesForStackedDeck(messages: List<MessageEntity>): List<MessageDeckGroup> {
    if (messages.isEmpty()) return emptyList()
    val result = mutableListOf<MessageDeckGroup>()
    var i = 0
    while (i < messages.size) {
        val current = messages[i]
        if (!current.isRead) {
            val bucket = mutableListOf(current)
            var j = i + 1
            while (j < messages.size) {
                val next = messages[j]
                if (!next.isRead &&
                    next.packageName == current.packageName &&
                    next.sender == current.sender &&
                    bucket.size < 10
                ) {
                    bucket.add(next)
                    j++
                } else {
                    break
                }
            }
            result.add(
                MessageDeckGroup(
                    key = "deck_${current.id}_${bucket.size}",
                    primary = current,
                    messages = bucket,
                )
            )
            i = j
        } else {
            result.add(
                MessageDeckGroup(
                    key = "single_${current.id}",
                    primary = current,
                    messages = listOf(current),
                )
            )
            i++
        }
    }
    return result
}

/**
 * #662 同人同群組 Stacked Deck 擬真疊卡：
 * - 頂層主卡：scale = 1.0f、translationY = 0dp、右上角電光藍未讀數膠囊
 * - 第 2 層背卡：scaleX = 0.96f、offsetY = 6dp、alpha = 0.72f（純輕量背景，零重組文字）
 * - 第 3 層背卡（≥3 則）：scaleX = 0.92f、offsetY = 12dp、alpha = 0.42f
 * - 點擊以 PhantomMotion.ExpandEnter 平滑展開內嵌迷你時間軸（最多 5 則＋查看完整對話）
 */
@Composable
fun StackedDeckCard(
    group: MessageDeckGroup,
    onOpenMessage: (MessageEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val hapticPattern = rememberPhantomHapticPattern()
    val motionEnabled = rememberMotionEnabled()
    val activeOverlayMessageId = LocalActiveOverlayMessageId.current
    var expanded by remember(group.key) { mutableStateOf(false) }

    val shape = RoundedCornerShape(20.dp)
    val latest = group.primary
    val count = group.messages.size
    val highlightedPreview = remember(latest.id, latest.content, semantic) {
        highlightMessageEntities(latest.content, semantic)
    }
    var primaryHeightPx by remember(latest.id) { mutableIntStateOf(0) }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (!expanded && count >= 3) 12.dp else if (!expanded) 6.dp else 0.dp),
        ) {
            // 3rd back card (lightweight pure background, zero text recomposition)
            if (!expanded && count >= 3) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .offset(y = 12.dp)
                        .graphicsLayer {
                            scaleX = 0.92f
                            alpha = 0.42f
                        }
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            }
            // 2nd back card
            if (!expanded && count >= 2) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .offset(y = 6.dp)
                        .graphicsLayer {
                            scaleX = 0.96f
                            alpha = 0.72f
                        }
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            }
            // Top primary card with sharedBounds + avatar sharedElement
            AnimatedContent(
                targetState = activeOverlayMessageId == latest.id,
                transitionSpec = {
                    if (motionEnabled) {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    } else {
                        EnterTransition.None togetherWith ExitTransition.None
                    }
                },
                label = "stacked_primary_shared_${latest.id}",
            ) { isInOverlay ->
                if (!isInOverlay) {
                    Surface(
                        shape = shape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .phantomSharedBounds(
                                key = PhantomSharedKeys.messageCard(latest.id),
                                animatedVisibilityScope = this@AnimatedContent,
                                motionEnabled = motionEnabled,
                            )
                            .fillMaxWidth()
                            .heightIn(min = 72.dp)
                            .onSizeChanged { if (it.height > 0) primaryHeightPx = it.height }
                            .pressableScale(0.98f)
                            .clip(shape)
                            .then(
                                if (highContrast) {
                                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
                                } else {
                                    Modifier.innerGlowBorder(cornerRadius = 20.dp, isDark = isDark, tier = GlassTier.SURFACE)
                                }
                            )
                            .clickable {
                                hapticPattern(PhantomHapticPattern.TAB_SWITCH)
                                expanded = !expanded
                            },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(semantic.pendingReply),
                                    )
                                    AppIconImage(
                                        packageName = latest.packageName,
                                        contentDescription = latest.appLabel,
                                        size = 20.dp,
                                        modifier = Modifier.phantomSharedElement(
                                            key = PhantomSharedKeys.messageAvatar(latest.id),
                                            animatedVisibilityScope = this@AnimatedContent,
                                            motionEnabled = motionEnabled,
                                        ),
                                    )
                                    Text(
                                        text = latest.sender.ifBlank { latest.appLabel },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 20.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(semantic.pendingReplyContainer)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.stacked_deck_unread_count, count),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = semantic.pendingReply,
                                        )
                                    }
                                    PhantomChevron(
                                        expanded = expanded,
                                        iconSize = 18.dp,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                text = highlightedPreview,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    val placeholderHeight = with(density) { primaryHeightPx.toDp() }
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(placeholderHeight.coerceAtLeast(72.dp)),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = if (motionEnabled) PhantomMotion.ExpandEnter else EnterTransition.None,
            exit = if (motionEnabled) PhantomMotion.ExpandExit else ExitTransition.None,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 6.dp, bottom = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                group.messages.take(5).forEach { item ->
                    val timeText = remember(item.timestamp) {
                        PhantomPrefs.formatMessageTime(ctx, item.timestamp, includeDate = false)
                    }
                    val itemText = remember(item.id, item.content, semantic) {
                        highlightMessageEntities(item.content, semantic)
                    }
                    if (item.id != latest.id) {
                        var subHeightPx by remember(item.id) { mutableIntStateOf(0) }
                        AnimatedContent(
                            targetState = activeOverlayMessageId == item.id,
                            transitionSpec = {
                                if (motionEnabled) {
                                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                } else {
                                    EnterTransition.None togetherWith ExitTransition.None
                                }
                            },
                            label = "stacked_sub_shared_${item.id}",
                        ) { isSubInOverlay ->
                            if (!isSubInOverlay) {
                                Row(
                                    modifier = Modifier
                                        .phantomSharedBounds(
                                            key = PhantomSharedKeys.messageCard(item.id),
                                            animatedVisibilityScope = this@AnimatedContent,
                                            motionEnabled = motionEnabled,
                                        )
                                        .fillMaxWidth()
                                        .onSizeChanged { if (it.height > 0) subHeightPx = it.height }
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onOpenMessage(item) }
                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = timeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = itemText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            } else {
                                val h = with(density) { subHeightPx.toDp() }
                                Spacer(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(h.coerceAtLeast(28.dp)),
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenMessage(item) }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = timeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = itemText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { onOpenMessage(latest) }) {
                        Text(stringResource(R.string.stacked_deck_view_all))
                    }
                }
            }
        }
    }
}
