package com.phantom.checker.util

import android.content.Context
import android.content.Intent
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.phantom.checker.service.BriefingScheduler
import com.phantom.checker.service.DailySummaryPolicy
import com.phantom.checker.shared.PendingQuoteStore
import com.phantom.checker.shared.QuotePromptItem
import com.phantom.checker.shared.QuotePromptTemplate
import com.phantom.checker.ui.MainActivity

/**
 * #631 引用暫存的持久化外殼。
 *
 * 記憶體佇列本體在 shared 模組 [PendingQuoteStore]；本物件只負責：
 * 1. 每次 offer／drain 時同步寫入 SharedPreferences（旋轉或程序被殺後可重建）。
 * 2. 第一次讀取時把持久化內容回填到 [PendingQuoteStore]。
 * 3. 以既有 `EXTRA_OPEN_TAB` deep link 回到 MainActivity 的 ASSISTANT 分頁（不另開新常數）。
 */
object PendingQuoteInbox {
    private const val PREFS_NAME = "phantom_pending_quotes"
    private const val KEY_ITEMS = "items_json"

    private val gson = Gson()
    private val listType = object : TypeToken<List<QuotePromptItem>>() {}.type

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun load(ctx: Context): List<QuotePromptItem> = runCatching {
        val raw = prefs(ctx).getString(KEY_ITEMS, null) ?: return emptyList()
        gson.fromJson<List<QuotePromptItem>>(raw, listType) ?: emptyList()
    }.getOrDefault(emptyList())

    private fun save(ctx: Context, items: List<QuotePromptItem>) {
        runCatching {
            prefs(ctx).edit().putString(KEY_ITEMS, gson.toJson(items)).apply()
        }
    }

    /** 將持久化內容回填記憶體佇列（僅在記憶體為空時）。 */
    fun rehydrate(ctx: Context) {
        if (PendingQuoteStore.peek().isNotEmpty()) return
        val persisted = load(ctx)
        if (persisted.isNotEmpty()) PendingQuoteStore.offer(persisted)
    }

    fun offer(ctx: Context, items: List<QuotePromptItem>): List<QuotePromptItem> {
        val merged = PendingQuoteStore.offer(items)
        save(ctx, merged)
        return merged
    }

    fun peek(ctx: Context): List<QuotePromptItem> {
        rehydrate(ctx)
        return PendingQuoteStore.peek()
    }

    fun drain(ctx: Context): List<QuotePromptItem> {
        rehydrate(ctx)
        val out = PendingQuoteStore.drain()
        save(ctx, emptyList())
        return out
    }

    fun clear(ctx: Context) {
        PendingQuoteStore.clear()
        save(ctx, emptyList())
    }

    /**
     * 以既有 EXTRA_OPEN_TAB deep link 回到 MainActivity 的 AI 助手分頁。
     * 使用 CLEAR_TOP + SINGLE_TOP，避免堆疊出第二個 MainActivity。
     */
    fun openAssistant(ctx: Context) {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(DailySummaryPolicy.EXTRA_OPEN_TAB, BriefingScheduler.TAB_ASSISTANT)
        }
        if (ctx !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }

    /** 便利函式：寫入引用 → 回主頁 AI 助手分頁。 */
    fun sendToAssistant(ctx: Context, items: List<QuotePromptItem>): Boolean {
        if (items.isEmpty()) return false
        offer(ctx, items.take(QuotePromptTemplate.MAX_QUOTES))
        openAssistant(ctx)
        return true
    }
}
