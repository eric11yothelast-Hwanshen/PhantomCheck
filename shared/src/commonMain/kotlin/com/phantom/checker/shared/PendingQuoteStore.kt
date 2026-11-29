package com.phantom.checker.shared

/**
 * #631 跨 Activity 引用暫存（唯一入口）。
 *
 * 所有「引用至 AI」入口（ConversationScreen 長按／多選、App 群組選單、中央堆疊卡、
 * MessageDetailActivity、GlobalSearchOverlay）都在自己的 Activity 先呼叫 [offer]，
 * 再用既有 `EXTRA_OPEN_TAB = TAB_ASSISTANT` deep link 回到 MainActivity。
 * MainActivity 以 [drain] 原子取出並交給 ChatScreen.initialQuotes；ChatScreen 消費後清除，
 * 因此不會重複注入，也不會在旋轉／程序重建後丟失（持久化由 app 端 PendingQuoteInbox 負責）。
 *
 * 上限一律沿用 [QuotePromptTemplate.MAX_QUOTES]，與 #608 既有 pendingQuotes chips 行為一致。
 */
object PendingQuoteStore {
    private val lock = Any()
    private var items: List<QuotePromptItem> = emptyList()

    /** 合併新引用（同 messageId 去重、維持既有上限），回傳合併後結果。 */
    fun offer(newItems: List<QuotePromptItem>): List<QuotePromptItem> = synchronized(lock) {
        val merged = (items + newItems)
            .filter { it.messageId > 0L }
            .distinctBy { it.messageId }
            .take(QuotePromptTemplate.MAX_QUOTES)
        items = merged
        merged
    }

    fun peek(): List<QuotePromptItem> = synchronized(lock) { items }

    /** 取出並清空（MainActivity 專用）。 */
    fun drain(): List<QuotePromptItem> = synchronized(lock) {
        val out = items
        items = emptyList()
        out
    }

    fun clear() = synchronized(lock) { items = emptyList() }
}
