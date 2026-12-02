package com.phantom.checker.ui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phantom.checker.ui.LocalHighContrast
import com.phantom.checker.ui.phantomSemantic

/**
 * #662 無邊框全寬 AI 回覆工作台區塊（取代原本外層氣泡盒）：
 * - 頂部標頭列（22dp 頭像插槽 ＋ 助手名 ＋ 模型微膠囊 ＋ 時間）
 * - 內文全寬流式渲染（horizontal = 16.dp, vertical = 10.dp）
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatWorkbenchAiBlock(
    assistantName: String,
    modelBadge: String?,
    timestampText: String?,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    avatarSlot: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val highContrast = LocalHighContrast.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = {},
                onLongClick = onLongClick,
            )
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            avatarSlot()
            Text(
                text = assistantName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!modelBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            semantic.aiReasoningContainer.copy(alpha = if (highContrast) 1.0f else 0.92f)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = modelBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.aiReasoning,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!timestampText.isNullOrBlank()) {
                Text(
                    text = timestampText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}
