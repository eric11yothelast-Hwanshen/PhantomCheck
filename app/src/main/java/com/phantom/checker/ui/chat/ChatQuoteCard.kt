package com.phantom.checker.ui.chat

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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phantom.checker.R
import com.phantom.checker.data.MessageEntity
import com.phantom.checker.service.AppDatabaseHolder
import com.phantom.checker.ui.LocalHighContrast
import com.phantom.checker.ui.MessageDetailActivity
import com.phantom.checker.ui.components.GlassTier
import com.phantom.checker.ui.components.PhantomChevron
import com.phantom.checker.ui.components.PhantomMotion
import com.phantom.checker.ui.components.PhantomSharedKeys
import com.phantom.checker.ui.components.innerGlowBorder
import com.phantom.checker.ui.components.phantomSharedBounds
import com.phantom.checker.ui.components.pressableScale
import com.phantom.checker.ui.components.rememberMotionEnabled
import com.phantom.checker.ui.phantomSemantic
import com.phantom.checker.util.PhantomPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Collapsible thumbnail quote strip for AI chat messages referencing local MessageEntity IDs.
 * Supports sharedBounds expansion from a compact quote thumbnail card into an inline preview card.
 */
@Composable
fun ChatReferencedQuotesStrip(
    referencedIdsRaw: String?,
    messageKey: Any,
    modifier: Modifier = Modifier,
) {
    val ids = remember(referencedIdsRaw) {
        referencedIdsRaw
            ?.split(",")
            ?.mapNotNull { it.trim().toLongOrNull() }
            ?.filter { it > 0L }
            ?.distinct()
            .orEmpty()
    }
    if (ids.isEmpty()) return

    val ctx = LocalContext.current
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val motionEnabled = rememberMotionEnabled()

    var expanded by remember(messageKey) { mutableStateOf(false) }
    var previewQuoteId by remember(messageKey) { mutableStateOf<Long?>(null) }
    var messages by remember(ids) { mutableStateOf<List<MessageEntity>>(emptyList()) }

    LaunchedEffect(expanded, ids) {
        if (!expanded) {
            previewQuoteId = null
        } else if (messages.isEmpty()) {
            messages = withContext(Dispatchers.IO) {
                runCatching {
                    val byId = AppDatabaseHolder.db(ctx.applicationContext)
                        .messageDao()
                        .byIds(ids)
                        .associateBy { it.id }
                    ids.mapNotNull { byId[it] }
                }.getOrDefault(emptyList())
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = semantic.pendingReplyContainer.copy(alpha = 0.75f),
            modifier = Modifier
                .heightIn(min = 30.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = !expanded },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(semantic.pendingReply),
                )
                Text(
                    text = stringResource(R.string.chat_quotes_collapsed, ids.size),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = semantic.pendingReply,
                )
                PhantomChevron(
                    expanded = expanded,
                    tint = semantic.pendingReply,
                    iconSize = 16.dp,
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = if (motionEnabled) PhantomMotion.ExpandEnter else EnterTransition.None,
            exit = if (motionEnabled) PhantomMotion.ExpandExit else ExitTransition.None,
        ) {
            val previewMsg = remember(previewQuoteId, messages) {
                previewQuoteId?.let { targetId -> messages.firstOrNull { it.id == targetId } }
            }
            AnimatedContent(
                targetState = previewMsg,
                transitionSpec = {
                    if (motionEnabled) {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    } else {
                        EnterTransition.None togetherWith ExitTransition.None
                    }
                },
                label = "chat_quote_preview_$messageKey",
            ) { activePreview ->
                if (activePreview == null) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            val cardShape = RoundedCornerShape(14.dp)
                            Surface(
                                shape = cardShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .phantomSharedBounds(
                                        key = PhantomSharedKeys.quoteCard(messageKey, msg.id),
                                        animatedVisibilityScope = this@AnimatedContent,
                                        motionEnabled = motionEnabled,
                                    )
                                    .width(200.dp)
                                    .height(64.dp)
                                    .pressableScale(0.96f)
                                    .clip(cardShape)
                                    .then(
                                        if (highContrast) {
                                            Modifier.border(1.dp, MaterialTheme.colorScheme.outline, cardShape)
                                        } else {
                                            Modifier.innerGlowBorder(cornerRadius = 14.dp, isDark = isDark, tier = GlassTier.SURFACE)
                                        }
                                    )
                                    .clickable {
                                        previewQuoteId = msg.id
                                    },
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(semantic.brandPrimaryContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = msg.appLabel.take(1).uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.brandPrimary,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        Text(
                                            text = msg.sender.ifBlank { msg.appLabel },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = msg.content,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val expandedShape = RoundedCornerShape(16.dp)
                    val timeStr = remember(activePreview.timestamp) {
                        PhantomPrefs.formatMessageTime(ctx, activePreview.timestamp, includeDate = true)
                    }
                    Surface(
                        shape = expandedShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .phantomSharedBounds(
                                key = PhantomSharedKeys.quoteCard(messageKey, activePreview.id),
                                animatedVisibilityScope = this@AnimatedContent,
                                motionEnabled = motionEnabled,
                            )
                            .fillMaxWidth()
                            .clip(expandedShape)
                            .then(
                                if (highContrast) {
                                    Modifier.border(1.dp, MaterialTheme.colorScheme.outline, expandedShape)
                                } else {
                                    Modifier.innerGlowBorder(cornerRadius = 16.dp, isDark = isDark, tier = GlassTier.SURFACE)
                                }
                            )
                            .clickable { previewQuoteId = null },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(semantic.brandPrimaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = activePreview.appLabel.take(1).uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = semantic.brandPrimary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    Text(
                                        text = activePreview.sender.ifBlank { activePreview.appLabel },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = timeStr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = activePreview.content,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = { previewQuoteId = null }) {
                                    Text(stringResource(R.string.common_close))
                                }
                                TextButton(
                                    onClick = {
                                        ctx.startActivity(MessageDetailActivity.createIntent(ctx, activePreview.id))
                                    }
                                ) {
                                    Text(stringResource(R.string.detail_s_0c5f2b))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

