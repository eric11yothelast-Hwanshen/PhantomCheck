package com.phantom.checker.util

import com.phantom.checker.data.MessageEntity
import com.phantom.checker.network.IndicatorExtractor
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * #614 本週詐騙趨勢（全本機、零 AI token）：
 * - 高風險話術 Top 10：以既有 IndicatorExtractor.SUSPICIOUS_KEYWORDS 對本週風險訊息（suspicious/scam/warning）
 *   做命中頻次統計（每則訊息每個詞僅計一次）。詞庫與閾值不改，僅作消費方。
 * - 7 日趨勢：以裝置本地時區、自然 7 日滾動（含今日）分桶，MEDIUM=suspicious+warning、HIGH=scam。
 * - 高風險訊息數與涉及 App Top 5。
 */
data class ScamKeywordCount(val keyword: String, val count: Int)

data class ScamTrendDay(val label: String, val medium: Int, val high: Int)

data class ScamTrendAppCount(val packageName: String, val appLabel: String, val count: Int)

data class ScamTrendReport(
    val topKeywords: List<ScamKeywordCount>,
    val days: List<ScamTrendDay>,
    val highRiskCount: Int,
    val topApps: List<ScamTrendAppCount>
) {
    val isEmpty: Boolean
        get() = topKeywords.isEmpty() && highRiskCount == 0 && days.all { it.medium == 0 && it.high == 0 }
}

object ScamTrendAnalyzer {
    const val TOP_KEYWORDS = 10
    const val TOP_APPS = 5
    const val DAYS = 7

    private fun isRisky(label: String): Boolean {
        val l = label.lowercase(Locale.ROOT)
        return l == "scam" || l == "suspicious" || l == "warning"
    }

    fun build(
        messages: List<MessageEntity>,
        nowMs: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault()
    ): ScamTrendReport {
        val risky = messages.filter { isRisky(it.riskLabel) }

        val keywordCounts = LinkedHashMap<String, Int>()
        risky.forEach { msg ->
            val content = msg.content
            IndicatorExtractor.SUSPICIOUS_KEYWORDS.forEach { keyword ->
                if (keyword.isNotBlank() && content.contains(keyword, ignoreCase = true)) {
                    keywordCounts[keyword] = (keywordCounts[keyword] ?: 0) + 1
                }
            }
        }
        val topKeywords = keywordCounts.entries
            .sortedByDescending { it.value }
            .take(TOP_KEYWORDS)
            .map { ScamKeywordCount(it.key, it.value) }

        val cal = Calendar.getInstance(zone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayFmt = java.text.SimpleDateFormat("MM/dd", Locale.getDefault()).apply { timeZone = zone }
        val buckets = LinkedHashMap<String, IntArray>()
        val dayOrder = ArrayList<String>()
        repeat(DAYS) { idx ->
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, idx - (DAYS - 1)) }
            val key = dayFmt.format(c.time)
            buckets[key] = IntArray(2)
            dayOrder.add(key)
        }
        risky.forEach { msg ->
            val c = Calendar.getInstance(zone).apply { timeInMillis = msg.timestamp }
            val key = dayFmt.format(c.time)
            val bucket = buckets[key] ?: return@forEach
            val l = msg.riskLabel.lowercase(Locale.ROOT)
            if (l == "scam") bucket[1]++ else bucket[0]++
        }
        val days = dayOrder.map { key ->
            val b = buckets[key] ?: IntArray(2)
            ScamTrendDay(label = key, medium = b[0], high = b[1])
        }

        val highRisk = risky.count { it.riskLabel.equals("scam", ignoreCase = true) }
        val appCounts = risky.groupBy { it.packageName }
            .map { (pkg, list) ->
                ScamTrendAppCount(
                    packageName = pkg,
                    appLabel = list.firstOrNull()?.appLabel?.ifBlank { pkg } ?: pkg,
                    count = list.size
                )
            }
            .sortedByDescending { it.count }
            .take(TOP_APPS)

        return ScamTrendReport(
            topKeywords = topKeywords,
            days = days,
            highRiskCount = highRisk,
            topApps = appCounts
        )
    }
}
