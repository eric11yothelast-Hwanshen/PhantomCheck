package com.phantom.checker.desktop

/**
 * #610 懸浮球 mini chat 動態建議 chips：純本機規則、零 AI token、易於單元測試。
 *
 * 規則（依 issue 規格）：
 * - 今日未讀數 > 0 → 未讀摘要
 * - 今日可疑／詐騙數 > 0 → 風險檢查
 * - 逾期待辦數 > 0 → 待辦整理
 * - 最近會話主題非空 → 接續該會話
 * - 最多 4 顆；完全無資料時 fallback 既有 3 顆固定建議
 */
enum class OrbSuggestion {
    UNREAD_SUMMARY,
    RISK_REVIEW,
    OVERDUE_TODOS,
    SESSION_FOLLOWUP,
    FALLBACK_SUMMARY,
    FALLBACK_RISK,
    FALLBACK_TODOS
}

data class OrbSuggestionInput(
    val unreadToday: Int = 0,
    val riskToday: Int = 0,
    val overdueTodos: Int = 0,
    val latestSessionTitle: String = ""
)

object OrbSuggestionRules {
    const val MAX_SUGGESTIONS = 4

    fun build(input: OrbSuggestionInput): List<OrbSuggestion> {
        val out = LinkedHashSet<OrbSuggestion>()
        if (input.unreadToday > 0) out += OrbSuggestion.UNREAD_SUMMARY
        if (input.riskToday > 0) out += OrbSuggestion.RISK_REVIEW
        if (input.overdueTodos > 0) out += OrbSuggestion.OVERDUE_TODOS
        if (input.latestSessionTitle.isNotBlank()) out += OrbSuggestion.SESSION_FOLLOWUP
        if (out.isEmpty()) {
            return listOf(
                OrbSuggestion.FALLBACK_SUMMARY,
                OrbSuggestion.FALLBACK_RISK,
                OrbSuggestion.FALLBACK_TODOS
            )
        }
        return out.take(MAX_SUGGESTIONS).toList()
    }
}
