package com.phantom.checker.util

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.phantom.checker.data.MessageEntity
import com.phantom.checker.service.AppDatabaseHolder
import com.phantom.checker.shared.PendingQuoteStore
import com.phantom.checker.shared.QuotePromptItem
import com.phantom.checker.shared.QuotePromptTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * #631 引用資料流唯一工廠：一律由 MessageEntity 產生 [QuotePromptItem]，
 * 復用 #608 既有 [QuotePromptTemplate] 格式，不得另建第二套引用資料流。
 *
 * 鐵律：isOwn=1（自己發出的）訊息不可引用，於此集中過濾，所有入口自然一致。
 */
object QuoteItemFactory {
    suspend fun fromIds(ctx: Context, ids: List<Long>): List<QuotePromptItem> {
        val unique = ids.distinct().filter { it > 0L }.take(QuotePromptTemplate.MAX_QUOTES * 4)
        if (unique.isEmpty()) return emptyList()
        return fromIdsUnlimited(ctx, unique).take(QuotePromptTemplate.MAX_QUOTES)
    }

    suspend fun fromMessages(ctx: Context, messages: List<MessageEntity>): List<QuotePromptItem> {
        val eligible = messages.filter { !it.isOwn && it.id > 0L }
            .distinctBy { it.id }
            .take(QuotePromptTemplate.MAX_QUOTES)
        if (eligible.isEmpty()) return emptyList()
        return fromIdsUnlimited(ctx, eligible.map { it.id })
            .sortedBy { item -> eligible.indexOfFirst { it.id == item.messageId } }
            .take(QuotePromptTemplate.MAX_QUOTES)
    }

    private suspend fun fromIdsUnlimited(ctx: Context, ids: List<Long>): List<QuotePromptItem> =
        withContext(Dispatchers.IO) {
            val db = AppDatabaseHolder.db(ctx.applicationContext)
            val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
            val byId = db.messageDao().byIds(ids).filter { !it.isOwn }.associateBy { it.id }
            ids.mapNotNull { id -> byId[id] }.map { m ->
                val tags = runCatching { db.tagDao().tagsForMessage(m.id).map { it.name }.take(4) }
                    .getOrDefault(emptyList())
                QuotePromptItem(
                    messageId = m.id,
                    appLabel = m.appLabel.ifBlank { m.packageName },
                    sender = m.sender,
                    timeText = runCatching { fmt.format(Date(m.timestamp)) }.getOrDefault(""),
                    content = m.content,
                    riskLabel = m.riskLabel,
                    riskScore = m.riskScore,
                    tags = tags
                )
            }
        }
}
