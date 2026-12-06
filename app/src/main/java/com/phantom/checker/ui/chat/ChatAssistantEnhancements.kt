package com.phantom.checker.ui.chat

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phantom.checker.R
import com.phantom.checker.data.ChatMessageEntity
import com.phantom.checker.data.ChatSessionEntity
import com.phantom.checker.data.ScheduledActionEntity
import com.phantom.checker.network.AiClient
import com.phantom.checker.shared.QuotePromptItem
import com.phantom.checker.util.PhantomPrefs

/**
 * #689 AI 助手體驗優化與實用功能擴充（獨立新檔，避免 ChatScreen.kt 繼續膨脹）：
 * - A. 回覆氣泡動作列（複製／重新生成／引用續問＋已取代標記）
 * - B. 零 token 本地追問建議 chips（2–3 則，可於設定關閉）
 * - C. 主動聊天室排程結果「立即重跑」
 * - D. 會話抽屜本機關鍵字搜尋（SQLite LIKE，零 AI）
 * - E. 對話匯出 Markdown（ACTION_SEND，零權限零依賴）＋常用指令個人化排序
 */
internal object ChatAssistantEnhancements {

    private val SCHEDULED_HEADER_REGEX = Regex("^\\*\\*🗓️\\s*(.+?)\\*\\*")

    /** #689 C：解析主動訊息聊天室中排程任務結果對應的 actionId（優先查 PhantomPrefs 關聯，備援比對標題） */
    fun resolveScheduledActionIdForMessage(
        ctx: Context,
        msg: ChatMessageEntity,
        actions: List<ScheduledActionEntity>
    ): Long? {
        if (msg.id <= 0L || actions.isEmpty()) return null
        val linkedId = PhantomPrefs.getScheduledActionIdForMessage(ctx, msg.id)
        if (linkedId != null && actions.any { it.id == linkedId }) {
            return linkedId
        }
        val firstLine = msg.content.lineSequence().firstOrNull()?.trim().orEmpty()
        val title = SCHEDULED_HEADER_REGEX.find(firstLine)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (title.isEmpty()) return null
        return actions.firstOrNull { it.title.equals(title, ignoreCase = true) }?.id
    }

    /** #689 A：由 AI 回覆建立 #608 QuotePromptItem（經 sanitizeForPrompt 防 prompt injection） */
    fun buildAssistantQuoteItem(
        ctx: Context,
        msg: ChatMessageEntity,
        assistantName: String
    ): QuotePromptItem {
        val safeContent = AiClient.sanitizeForPrompt(msg.content)
            .replace("**", "")
            .replace("\n", " ")
            .trim()
            .take(180)
        return QuotePromptItem(
            messageId = -msg.id.coerceAtLeast(1L),
            appLabel = AiClient.sanitizeForPrompt(assistantName).take(24),
            sender = AiClient.sanitizeForPrompt(assistantName).take(24),
            timeText = PhantomPrefs.formatMessageTime(ctx, msg.createdAt, includeDate = false),
            content = safeContent
        )
    }

    /**
     * #689 B：零 token 本地追問建議生成（2–3 則）。
     * 取捨說明：採純本機規則＋關鍵詞映射而非讓模型輸出 suggestions JSON，確保零額外 token、
     * 零延遲、零 JSON 解析失敗風險，且可在設定搜尋關閉。
     */
    fun generateLocalFollowUpChips(
        ctx: Context,
        lastAssistantContent: String,
        lastUserContent: String
    ): List<String> {
        val combined = "$lastUserContent\n$lastAssistantContent".lowercase()
        val chips = LinkedHashSet<String>()

        if (combined.contains("待辦") || combined.contains("提醒") || combined.contains("todo") || combined.contains("remind")) {
            chips.add(ctx.getString(R.string.chat_followup_todo_schedule))
            chips.add(ctx.getString(R.string.chat_followup_todo_priority))
        }
        if (combined.contains("行程") || combined.contains("日曆") || combined.contains("會議") || combined.contains("calendar") || combined.contains("meeting")) {
            chips.add(ctx.getString(R.string.chat_followup_calendar_free))
            chips.add(ctx.getString(R.string.chat_followup_calendar_prep))
        }
        if (combined.contains("詐騙") || combined.contains("風險") || combined.contains("可疑") || combined.contains("scam") || combined.contains("risk")) {
            chips.add(ctx.getString(R.string.chat_followup_risk_verify))
            chips.add(ctx.getString(R.string.chat_followup_risk_reply))
        }
        if (combined.contains("健康") || combined.contains("步數") || combined.contains("睡眠") || combined.contains("心率") || combined.contains("health") || combined.contains("sleep") || combined.contains("steps")) {
            chips.add(ctx.getString(R.string.chat_followup_health_trend))
            chips.add(ctx.getString(R.string.chat_followup_health_habit))
        }
        if (lastAssistantContent.length > 220) {
            chips.add(ctx.getString(R.string.chat_followup_tldr))
        }
        // 保底通用追問，確保永遠產出 2–3 則
        chips.add(ctx.getString(R.string.chat_followup_action_steps))
        chips.add(ctx.getString(R.string.chat_followup_save_note))
        chips.add(ctx.getString(R.string.chat_followup_more_detail))

        return chips.take(3)
    }

    /** #689 E1：將目前對話格式化為可攜式 Markdown（零權限、零依賴） */
    fun buildConversationMarkdown(
        ctx: Context,
        sessionTitle: String,
        messages: List<ChatMessageEntity>,
        assistantName: String
    ): String = buildString {
        appendLine("# ${sessionTitle.ifBlank { ctx.getString(R.string.chat_export_default_title) }}")
        appendLine()
        messages.forEach { msg ->
            val roleLabel = if (msg.role == ChatMessageEntity.ROLE_USER) {
                ctx.getString(R.string.chat_export_role_user)
            } else {
                assistantName
            }
            val timeStr = PhantomPrefs.formatMessageTime(ctx, msg.createdAt, includeDate = true)
            appendLine("### $roleLabel · $timeStr")
            appendLine()
            appendLine(msg.content.trim())
            appendLine()
            appendLine("---")
            appendLine()
        }
    }.trim()

    /** #689 E1：透過系統 ACTION_SEND 分享對話 Markdown */
    fun shareConversationMarkdown(
        ctx: Context,
        sessionTitle: String,
        messages: List<ChatMessageEntity>,
        assistantName: String
    ): Boolean {
        if (messages.isEmpty()) return false
        val md = buildConversationMarkdown(ctx, sessionTitle, messages, assistantName)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_SUBJECT, sessionTitle.ifBlank { ctx.getString(R.string.chat_export_default_title) })
            putExtra(Intent.EXTRA_TEXT, md)
        }
        val chooser = Intent.createChooser(intent, ctx.getString(R.string.chat_export_markdown_title))
        return runCatching {
            ctx.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    /** #689 E2：依本地使用次數由高到低排序常用指令（同次數維持原順序） */
    fun <T> sortQuickPromptsByUsage(
        ctx: Context,
        items: List<T>,
        keySelector: (T) -> String
    ): List<T> {
        if (items.size <= 1) return items
        return items.sortedByDescending { PhantomPrefs.getQuickPromptUsageCount(ctx, keySelector(it)) }
    }
}

/** #689 A + C：每則 AI 回覆氣泡底部的精簡動作列（複製／重新生成／引用續問／排程立即重跑＋已取代標記） */
@Composable
internal fun ChatReplyActionRow(
    isSuperseded: Boolean,
    canRegenerate: Boolean,
    scheduledActionId: Long?,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onQuoteFollowUp: () -> Unit,
    onRerunScheduled: ((Long) -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .padding(start = 4.dp, top = 2.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSuperseded) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = stringResource(R.string.chat_reply_superseded_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Text(
            text = stringResource(R.string.chat_action_copy),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onCopy)
                .padding(horizontal = 6.dp, vertical = 3.dp)
        )
        if (canRegenerate) {
            Text(
                text = stringResource(R.string.chat_action_regenerate),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onRegenerate)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
        Text(
            text = stringResource(R.string.chat_action_quote_followup),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onQuoteFollowUp)
                .padding(horizontal = 6.dp, vertical = 3.dp)
        )
        if (scheduledActionId != null && onRerunScheduled != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onRerunScheduled(scheduledActionId) }
            ) {
                Text(
                    text = stringResource(R.string.chat_action_rerun_scheduled),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

/** #689 B：AI 回覆後的零 token 追問建議 chips 列 */
@Composable
internal fun ChatFollowUpChipsRow(
    chips: List<String>,
    onChipClick: (String) -> Unit
) {
    if (chips.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        chips.forEach { label ->
            AssistChip(
                onClick = { onChipClick(label) },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

/** #689 D：會話抽屜本機關鍵字搜尋框（SQLite LIKE，零 AI） */
@Composable
internal fun SessionDrawerSearchField(
    query: String,
    onQueryChange: (String) -> Unit
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                text = stringResource(R.string.chat_drawer_search_placeholder),
                style = MaterialTheme.typography.bodySmall
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = stringResource(R.string.chat_drawer_search_placeholder),
                modifier = Modifier.size(18.dp)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.common_cancel),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

/** #689 D：會話抽屜搜尋命中列 */
@Composable
internal fun SessionSearchResultRow(
    sessionTitle: String,
    snippet: String,
    timeText: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = sessionTitle,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = snippet,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
