package com.phantom.checker.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** #610 動態建議 chips：有資料／無資料（fallback）兩情境＋4 顆上限。 */
class OrbSuggestionRulesTest {

    @Test
    fun `no data falls back to the three legacy prompts`() {
        val list = OrbSuggestionRules.build(OrbSuggestionInput())
        assertEquals(
            listOf(
                OrbSuggestion.FALLBACK_SUMMARY,
                OrbSuggestion.FALLBACK_RISK,
                OrbSuggestion.FALLBACK_TODOS
            ),
            list
        )
    }

    @Test
    fun `data driven suggestions are ordered and capped at four`() {
        val list = OrbSuggestionRules.build(
            OrbSuggestionInput(
                unreadToday = 12,
                riskToday = 2,
                overdueTodos = 1,
                latestSessionTitle = "與小明的對話"
            )
        )
        assertEquals(4, list.size)
        assertEquals(
            listOf(
                OrbSuggestion.UNREAD_SUMMARY,
                OrbSuggestion.RISK_REVIEW,
                OrbSuggestion.OVERDUE_TODOS,
                OrbSuggestion.SESSION_FOLLOWUP
            ),
            list
        )
    }

    @Test
    fun `single signal produces only that suggestion`() {
        val list = OrbSuggestionRules.build(OrbSuggestionInput(riskToday = 3))
        assertEquals(listOf(OrbSuggestion.RISK_REVIEW), list)
        assertTrue(list.size < OrbSuggestionRules.MAX_SUGGESTIONS)
    }

    @Test
    fun `overdue todos and session follow up work without unread`() {
        val list = OrbSuggestionRules.build(OrbSuggestionInput(overdueTodos = 2, latestSessionTitle = "群組報告"))
        assertEquals(listOf(OrbSuggestion.OVERDUE_TODOS, OrbSuggestion.SESSION_FOLLOWUP), list)
    }
}
