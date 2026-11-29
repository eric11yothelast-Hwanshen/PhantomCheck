package com.phantom.checker.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phantom.checker.shared.ChatContextItemDto
import com.phantom.checker.shared.QuotePromptTemplate

/**
 * #608 桌面端引用至 AI 對話：輸入區 chips、氣泡引用 chips 與回放卡。
 * 主視窗 Chat 頁與 orb mini chat 共用同一組元件，UI 語意與手機 chips 一致。
 */
private fun quoteChipLabel(item: ChatContextItemDto): String = buildString {
    if (item.appLabel.isNotBlank()) {
        append('[')
        append(item.appLabel)
        append("] ")
    }
    append(QuotePromptTemplate.singleLine(item.snippet, 24))
}

@Composable
internal fun ChatQuoteChipsRow(
    quotes: List<ChatContextItemDto>,
    tokens: DesktopThemeTokens,
    accentColor: Color,
    onRemove: (Long) -> Unit,
    compact: Boolean = false
) {
    if (quotes.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = if (compact) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = DesktopStrings.chatQuoteChipsTitle,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textMuted
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            quotes.forEach { quote ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accentColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.32f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = quoteChipLabel(quote),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = if (compact) 160.dp else 240.dp)
                        )
                        Text(
                            text = "✕",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                            modifier = Modifier
                                .clickable { onRemove(quote.id) }
                                .padding(horizontal = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatBubbleQuoteChips(
    ids: List<Long>,
    contexts: Map<Long, ChatContextItemDto>,
    tokens: DesktopThemeTokens,
    accentColor: Color,
    onOpen: (Long) -> Unit,
    compact: Boolean = false
) {
    if (ids.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ids.forEach { id ->
            val label = contexts[id]?.let { quoteChipLabel(it) } ?: "#$id"
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = accentColor.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.26f))
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.accentText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clickable { onOpen(id) }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .widthIn(max = if (compact) 180.dp else 260.dp)
                )
            }
        }
    }
}

@Composable
internal fun ChatQuoteReplayDialog(
    item: ChatContextItemDto?,
    onDismiss: () -> Unit
) {
    val target = item ?: return
    PhantomDialog(
        onDismissRequest = onDismiss,
        title = DesktopStrings.chatQuoteReplayTitle,
        subtitle = buildString {
            val app = target.appLabel.ifBlank { "?" }
            val sender = target.sender.ifBlank { "?" }
            append(app)
            append(" · ")
            append(sender)
            if (target.time > 0L) {
                append(" · ")
                append(
                    runCatching {
                        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                            .format(java.util.Date(target.time))
                    }.getOrDefault("")
                )
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(DesktopStrings.chatQuoteClose)
            }
        }
    ) {
        val tokens = LocalDesktopTokens.current
        Text(
            text = QuotePromptTemplate.riskText(target.riskLabel, 0),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (target.riskLabel.equals("scam", ignoreCase = true)) {
                tokens.error
            } else {
                tokens.textSecondary
            }
        )
        if (target.tags.isNotEmpty()) {
            Text(
                text = target.tags.joinToString("、"),
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textMuted
            )
        }
        Text(
            text = target.snippet,
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.textPrimary
        )
    }
}
