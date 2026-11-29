package com.phantom.checker.shared

/**
 * #608 訊息引用至 AI 對話：引用提示詞的「唯一模板來源」。
 *
 * 手機端（AiClient / DesktopLinkClient）與桌面端（DesktopChatState）都必須經由本物件渲染，
 * 確保同一則引用在兩端產生完全一致的提示詞區塊。所有外部內容（App 名稱、寄件人、內文、標籤）
 * 一律先經 [sanitizeForPrompt]，避免引用內容逃脫包裝或注入系統指令。
 */
data class QuotePromptItem(
    val messageId: Long = 0L,
    val appLabel: String = "",
    val sender: String = "",
    val timeText: String = "",
    val content: String = "",
    val riskLabel: String = "safe",
    val riskScore: Int = 0,
    val tags: List<String> = emptyList()
)

object QuotePromptTemplate {
    /** 單次引用上限（手機多選與桌面 chips 共用） */
    const val MAX_QUOTES = 3

    /** 回放卡／協定 snippet 長度上限 */
    const val SNIPPET_MAX_CHARS = 120

    /** Token Saver 模式下每則引用壓縮為單行摘要的字數上限 */
    const val TOKEN_SAVER_LINE_MAX_CHARS = 40

    private const val OPEN_BRACKET = "＜"

    private val PROMPT_TAG_REGEX = Regex(
        """<\s*/?\s*(?:message_[a-z_]*|user_[a-z_]*|system|msg)\b""",
        RegexOption.IGNORE_CASE
    )
    private val WHITESPACE_REGEX = Regex("\\s+")

    /** 與 AiClient.sanitizeForPrompt 相同語意：把提示詞隔離標籤的 `<` 轉為全形，防止 prompt injection 逃脫 */
    fun sanitizeForPrompt(input: String): String =
        PROMPT_TAG_REGEX.replace(input) { match -> match.value.replace('<', OPEN_BRACKET.first()) }

    /** 單行摘要：去除換行與多餘空白，超過上限截斷並加省略號（已消毒） */
    fun singleLine(input: String, maxChars: Int = SNIPPET_MAX_CHARS): String {
        val cleaned = sanitizeForPrompt(input).replace(WHITESPACE_REGEX, " ").trim()
        return if (cleaned.length > maxChars) cleaned.take(maxChars).trimEnd() + "…" else cleaned
    }

    /** 風險文字（含既有詐騙分；未分析時誠實標示） */
    fun riskText(riskLabel: String, riskScore: Int): String {
        val label = sanitizeForPrompt(riskLabel).trim().lowercase()
        val named = when (label) {
            "scam" -> "詐騙"
            "suspicious", "warning" -> "可疑"
            "safe" -> "安全"
            "" -> "未分析"
            else -> sanitizeForPrompt(riskLabel).trim()
        }
        return if (riskScore > 0) "$named（$riskScore）" else named
    }

    /**
     * 渲染引用區塊；[items] 為已解析成功的引用訊息，[missingCount] 為已刪除／不存在的引用數量。
     * 沒有任何可用引用且沒有缺漏時回傳空字串（呼叫端據此維持「無引用時零差異」）。
     */
    fun renderBlock(
        items: List<QuotePromptItem>,
        tokenSaver: Boolean = false,
        missingCount: Int = 0
    ): String {
        val usable = items.take(MAX_QUOTES)
        if (usable.isEmpty() && missingCount <= 0) return ""
        val sb = StringBuilder()
        if (tokenSaver) {
            sb.appendLine("<引用訊息（精簡）>")
            usable.forEachIndexed { index, item ->
                val head = buildString {
                    append('[')
                    append(singleLine(item.appLabel, 20))
                    append('／')
                    append(singleLine(item.sender, 24))
                    append("] ")
                    append(singleLine(item.content, TOKEN_SAVER_LINE_MAX_CHARS))
                }
                sb.appendLine("${index + 1}. $head")
            }
        } else {
            sb.appendLine("<引用訊息>")
            usable.forEachIndexed { index, item ->
                val meta = buildString {
                    append('[')
                    append(singleLine(item.appLabel, 20))
                    append('／')
                    append(singleLine(item.sender, 24))
                    if (item.timeText.isNotBlank()) {
                        append('／')
                        append(singleLine(item.timeText, 24))
                    }
                    append("] 風險：")
                    append(riskText(item.riskLabel, item.riskScore))
                    val tags = item.tags.map { sanitizeForPrompt(it).trim() }.filter { it.isNotEmpty() }.take(4)
                    if (tags.isNotEmpty()) {
                        append("；標籤：")
                        append(tags.joinToString("、"))
                    }
                }
                sb.appendLine("${index + 1}. $meta")
                sb.appendLine("內文：${singleLine(item.content, SNIPPET_MAX_CHARS * 4)}")
            }
        }
        if (missingCount > 0) {
            sb.appendLine("（另有 $missingCount 則引用訊息已不存在，已略過）")
        }
        sb.append("</引用訊息>")
        return sb.toString()
    }

    /** 注入 user message 前綴的完整文字（區塊＋使用者原始問題） */
    fun buildUserMessage(
        items: List<QuotePromptItem>,
        userText: String,
        tokenSaver: Boolean = false,
        missingCount: Int = 0
    ): String {
        val block = renderBlock(items, tokenSaver, missingCount)
        if (block.isBlank()) return userText
        return "$block\n\n$userText"
    }
}
