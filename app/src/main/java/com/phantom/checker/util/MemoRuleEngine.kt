package com.phantom.checker.util

import com.phantom.checker.PhantomApplication
import com.phantom.checker.R
import com.phantom.checker.data.MemoRuleEntity

/**
 * #203 自動記事/待辦規則純函式匹配引擎。
 * 優先序：never > todo > note；同優先序依 id 升序第一條命中即止。
 */
object MemoRuleEngine {

    fun isValid(rule: MemoRuleEntity): Boolean =
        !rule.packageName.isNullOrBlank() ||
            !rule.sender.isNullOrBlank() ||
            !rule.keyword.isNullOrBlank()

    fun matches(
        rule: MemoRuleEntity,
        packageName: String,
        sender: String,
        content: String
    ): Boolean {
        if (!rule.isEnabled || !isValid(rule)) return false
        val pkg = rule.packageName?.trim()?.takeIf { it.isNotEmpty() }
        if (pkg != null && pkg != packageName) return false

        val snd = rule.sender?.trim()?.takeIf { it.isNotEmpty() }
        if (snd != null && !snd.equals(sender.trim(), ignoreCase = true)) return false

        val kw = rule.keyword?.trim()?.takeIf { it.isNotEmpty() }
        if (kw != null && !content.contains(kw, ignoreCase = true)) return false

        return true
    }

    private fun priority(action: String): Int = when (action) {
        MemoRuleEntity.ACTION_NEVER -> 3
        MemoRuleEntity.ACTION_TODO -> 2
        MemoRuleEntity.ACTION_NOTE -> 1
        else -> 0
    }

    /**
     * 從啟用中的規則清單中選出最高優先序的第一條命中規則（never > todo > note，同優先序按 id 升序）。
     */
    fun match(
        rules: List<MemoRuleEntity>,
        packageName: String,
        sender: String,
        content: String
    ): MemoRuleEntity? {
        if (rules.isEmpty()) return null
        return rules
            .asSequence()
            .filter { matches(it, packageName, sender, content) }
            .sortedWith(compareByDescending<MemoRuleEntity> { priority(it.action) }.thenBy { it.id })
            .firstOrNull()
    }

    fun actionLabel(action: String): String = when (action) {
        MemoRuleEntity.ACTION_NEVER -> PhantomApplication.str(R.string.memo_action_never)
        MemoRuleEntity.ACTION_TODO -> PhantomApplication.str(R.string.memo_action_todo)
        MemoRuleEntity.ACTION_NOTE -> PhantomApplication.str(R.string.memo_action_note)
        else -> action
    }

    fun formatConditionSummary(rule: MemoRuleEntity, appLabelOverride: String? = null): String {
        val parts = mutableListOf<String>()
        val pkg = rule.packageName?.trim()?.takeIf { it.isNotEmpty() }
        if (pkg != null) parts.add(PhantomApplication.str(R.string.memo_cond_app, appLabelOverride ?: pkg))
        val snd = rule.sender?.trim()?.takeIf { it.isNotEmpty() }
        if (snd != null) parts.add(PhantomApplication.str(R.string.memo_cond_sender, snd))
        val kw = rule.keyword?.trim()?.takeIf { it.isNotEmpty() }
        if (kw != null) parts.add(PhantomApplication.str(R.string.memo_cond_keyword, kw))
        return parts.joinToString(PhantomApplication.str(R.string.memo_cond_join))
            .ifBlank { PhantomApplication.str(R.string.memo_cond_none) }
    }

    // ---- #696 重複通知指紋與語意去重（純函式，無狀態）----

    const val SEMANTIC_DEDUP_THRESHOLD = 0.82

    private val PUNCT_SYMBOL_REGEX = Regex("[\\p{P}\\p{S}]")
    private val DIGIT_RUN_REGEX = Regex("\\d+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val CJK_CHAR_REGEX = Regex("[\\u4E00-\\u9FFF\\u3400-\\u4DBF]")

    // 事件實體抽取：日期（支援西元/民國年與月日）、時間（HH:mm）、房號/教室/地點
    private val DATE_FULL_REGEX = Regex("(?:\\d{2,4})[/\\-年](\\d{1,2})[/\\-月](\\d{1,2})日?")
    private val DATE_MD_REGEX = Regex("(?<!\\d)(\\d{1,2})[/\\-月](\\d{1,2})日?(?!\\d)")
    private val TIME_HM_REGEX = Regex("(?<!\\d)(\\d{1,2})[:：](\\d{2})(?!\\d)")
    private val ROOM_CODE_REGEX = Regex("\\b([A-Za-z]{1,2}\\d{3,4})\\b")
    private val ROOM_CJK_REGEX = Regex("([A-Za-z]?\\d{3,4})\\s*(?:教室|會議室|會議廳|演講廳|室|廳)")

    data class EventEntities(
        val dates: Set<String>,
        val times: Set<String>,
        val locations: Set<String>
    )

    /** NFKC 正規化＋小寫＋數字變異歸一（\d+ → #）＋去標點符號＋壓縮空白 */
    fun normalizeRepeatText(raw: String): String {
        if (raw.isBlank()) return ""
        val nfkc = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFKC)
        return nfkc
            .lowercase(java.util.Locale.ROOT)
            .replace(DIGIT_RUN_REGEX, "#")
            .replace(PUNCT_SYMBOL_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    /** 72h 重複偵測簽名：pkg + normalizedTitle + normalizedContent */
    fun buildRepeatSignature(packageName: String, title: String, content: String): String {
        val pkg = packageName.trim()
        val normTitle = normalizeRepeatText(title).take(80)
        val normContent = normalizeRepeatText(content).take(120)
        return "$pkg|$normTitle|$normContent"
    }

    /** 自動不分析白名單簽名：pkg + normalizedTitle */
    fun buildSkipWhitelistSignature(packageName: String, title: String): String {
        val pkg = packageName.trim()
        val normTitle = normalizeRepeatText(title).take(80)
        return "$pkg|$normTitle"
    }

    /** 語意去重用正規化（NFKC＋小寫＋去標點＋壓縮空白，保留數字供時間/房號比對） */
    fun normalizeForMemoSimilarity(raw: String): String {
        if (raw.isBlank()) return ""
        val nfkc = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFKC)
        return nfkc
            .lowercase(java.util.Locale.ROOT)
            .replace(PUNCT_SYMBOL_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    fun extractEventEntities(text: String): EventEntities {
        if (text.isBlank()) return EventEntities(emptySet(), emptySet(), emptySet())
        val nfkc = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
        val dates = LinkedHashSet<String>()
        DATE_FULL_REGEX.findAll(nfkc).forEach { m ->
            val mo = m.groupValues[1].toIntOrNull()
            val d = m.groupValues[2].toIntOrNull()
            if (mo != null && d != null && mo in 1..12 && d in 1..31) {
                dates.add("$mo/$d")
            }
        }
        DATE_MD_REGEX.findAll(nfkc).forEach { m ->
            val mo = m.groupValues[1].toIntOrNull()
            val d = m.groupValues[2].toIntOrNull()
            if (mo != null && d != null && mo in 1..12 && d in 1..31) {
                dates.add("$mo/$d")
            }
        }
        val times = LinkedHashSet<String>()
        TIME_HM_REGEX.findAll(nfkc).forEach { m ->
            val h = m.groupValues[1].toIntOrNull()
            val min = m.groupValues[2].toIntOrNull()
            if (h != null && min != null && h in 0..23 && min in 0..59) {
                times.add("%02d:%02d".format(java.util.Locale.ROOT, h, min))
            }
        }
        val locations = LinkedHashSet<String>()
        ROOM_CODE_REGEX.findAll(nfkc).forEach { m ->
            locations.add(m.groupValues[1].uppercase(java.util.Locale.ROOT))
        }
        ROOM_CJK_REGEX.findAll(nfkc).forEach { m ->
            locations.add(m.groupValues[1].uppercase(java.util.Locale.ROOT))
        }
        return EventEntities(dates = dates, times = times, locations = locations)
    }

    /** 至少命中兩項事件實體（日期＋時間、日期＋地點/房號、或時間＋地點/房號）即判定為同一事件 */
    fun hasMatchingEventEntities(a: EventEntities, b: EventEntities): Boolean {
        val dateHit = a.dates.isNotEmpty() && a.dates.any { it in b.dates }
        val timeHit = a.times.isNotEmpty() && a.times.any { it in b.times }
        val locHit = a.locations.isNotEmpty() && a.locations.any { it in b.locations }
        val hits = (if (dateHit) 1 else 0) + (if (timeHit) 1 else 0) + (if (locHit) 1 else 0)
        return hits >= 2
    }

    fun diceNgramSimilarity(a: String, b: String, n: Int): Double {
        if (a == b) return 1.0
        if (n <= 0 || a.length < n || b.length < n) return 0.0
        val aNgrams = HashMap<String, Int>(a.length)
        val aCount = a.length - n + 1
        for (i in 0 until aCount) {
            val ng = a.substring(i, i + n)
            aNgrams[ng] = (aNgrams[ng] ?: 0) + 1
        }
        var intersection = 0
        val bCount = b.length - n + 1
        for (i in 0 until bCount) {
            val ng = b.substring(i, i + n)
            val rem = aNgrams[ng] ?: 0
            if (rem > 0) {
                intersection++
                aNgrams[ng] = rem - 1
            }
        }
        return (2.0 * intersection) / (aCount + bCount)
    }

    /** CJK 核心字元重疊率（防同事件短標題如「社政系討論堂演講報名」與帶時間地點的長標題漏判） */
    fun cjkCoreOverlap(a: String, b: String): Double {
        val cjkA = buildString {
            CJK_CHAR_REGEX.findAll(a).forEach { append(it.value) }
        }
        val cjkB = buildString {
            CJK_CHAR_REGEX.findAll(b).forEach { append(it.value) }
        }
        val minLen = minOf(cjkA.length, cjkB.length)
        if (minLen < 6) return 0.0
        val aBigrams = HashMap<String, Int>(cjkA.length)
        for (i in 0 until cjkA.length - 1) {
            val bg = cjkA.substring(i, i + 2)
            aBigrams[bg] = (aBigrams[bg] ?: 0) + 1
        }
        var intersection = 0
        for (i in 0 until cjkB.length - 1) {
            val bg = cjkB.substring(i, i + 2)
            val rem = aBigrams[bg] ?: 0
            if (rem > 0) {
                intersection++
                aBigrams[bg] = rem - 1
            }
        }
        val minBigrams = minLen - 1
        return intersection.toDouble() / minBigrams.toDouble()
    }

    /**
     * #696 強化自動待辦/記事語意去重：
     * 1) 優先比對事件實體（日期＋時間＋地點/房號，命中 ≥2 維度即視為同事件）；
     * 2) 次之比對正規化完全相同、Dice bigram ≥0.82、CJK 3-gram ≥0.82 或 CJK 核心重疊 ≥0.82。
     */
    fun isSemanticMemoDuplicate(
        candTitle: String,
        newTitle: String,
        newMsgContent: String = ""
    ): Boolean {
        val normCand = normalizeForMemoSimilarity(candTitle)
        val normNew = normalizeForMemoSimilarity(newTitle)
        if (normCand.isEmpty() || normNew.isEmpty()) return false
        if (normCand == normNew) return true

        val candEntities = extractEventEntities(candTitle)
        val newEntities = extractEventEntities(
            if (newMsgContent.isNotBlank()) "$newTitle $newMsgContent" else newTitle
        )
        if (hasMatchingEventEntities(candEntities, newEntities)) return true

        if (diceNgramSimilarity(normCand, normNew, 2) >= SEMANTIC_DEDUP_THRESHOLD) return true
        val compactCand = normCand.replace(" ", "")
        val compactNew = normNew.replace(" ", "")
        if (compactCand.length >= 3 && compactNew.length >= 3 &&
            diceNgramSimilarity(compactCand, compactNew, 3) >= SEMANTIC_DEDUP_THRESHOLD
        ) {
            return true
        }
        if (cjkCoreOverlap(compactCand, compactNew) >= SEMANTIC_DEDUP_THRESHOLD) return true
        return false
    }
}
