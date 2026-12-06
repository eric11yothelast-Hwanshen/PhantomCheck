package com.phantom.checker.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.phantom.checker.R
import com.phantom.checker.data.ScheduledActionEntity
import com.phantom.checker.network.AiClient
import com.phantom.checker.ui.MainActivity
import com.phantom.checker.util.AiPurpose
import com.phantom.checker.util.PhantomPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * #659 Gemini 式排程任務引擎（Scheduled Actions）：
 * - 支援 daily / weekly / monthly / once，上限 10 個。
 * - 自然語言解析僅在使用者明確表達排程意圖時觸發，且必經使用者確認卡才建立。
 * - 預設可聯網（複用 #389/#447/#455 grounding 與免費聯網引擎），設定可全域或單筆關閉；省 token 模式降級本機執行不停機。
 * - 結果統一走 ProactiveEngine.deliverProactiveMessage（受勿擾時段／每日上限／channel 三閘）；AI 故障 fail-open 記錄可重試錯誤，不靜默吞任務。
 * - 排程可靠性沿用 setAlarmClock → setExactAndAllowWhileIdle → setAndAllowWhileIdle → set fallback 鏈 + WorkManager 自癒 + Boot/TIME_SET/TIMEZONE_CHANGED/Application.onCreate 重排。
 */
object ScheduledActionEngine {
    private const val TAG = "ScheduledActions"
    const val MAX_ACTIONS = 10
    const val MAX_PROMPT_LENGTH = 2000
    const val ACTION_FIRE = "com.phantom.checker.ACTION_SCHEDULED_ACTION_FIRE"
    const val EXTRA_ACTION_ID = "extra_scheduled_action_id"
    private const val SWEEP_WORK_NAME = "phantom_scheduled_actions_sweep_6h"
    private const val REQ_CODE_BASE = 65900
    private const val REQ_SHOW_APP = 65999

    data class Draft(
        val title: String,
        val prompt: String,
        val cadence: String,
        val scheduledAt: Long,
        val useNetwork: Boolean = true
    )

    sealed interface ParseResult {
        data object NotScheduleIntent : ParseResult
        data class Parsed(val draft: Draft) : ParseResult
        data class ParseFailed(val reason: String) : ParseResult
    }

    private val SCHEDULE_TRIGGER_ZH = Regex(
        "(每天|每日|每週|每周|每個星期|每星期|每月|每個月|定時|排程|安排一個排程|幫我排程)"
    )
    private val SCHEDULE_TRIGGER_EN = Regex(
        "\\b(every\\s+day|daily|every\\s+week|weekly|every\\s+month|monthly|schedule\\s+(a\\s+)?(daily|weekly|monthly|recurring|task|action|summary|briefing|digest|report))\\b",
        RegexOption.IGNORE_CASE
    )
    private val SCHEDULE_VERB_REGEX = Regex(
        "(排程|提醒我|固定|幫我(?:查|整理|摘要|回顧|彙整|分析))|\\b(schedule|remind\\s+me|give\\s+me|briefing|digest|summary|summarize|report)\\b",
        RegexOption.IGNORE_CASE
    )
    private val ACTIONABLE_SEMANTIC_REGEX = Regex(
        "(新聞|摘要|天氣|報告|整理|彙整|分析|回顧|簡報|查)|\\b(news|weather|briefing|digest|summary|summarize|report)\\b",
        RegexOption.IGNORE_CASE
    )
    private val ONCE_SCHEDULE_TRIGGER = Regex(
        "(明天|後天|今晚|今天晚上|下週|下周|\\btomorrow\\b).*(排程|提醒我|幫我(?:查|整理|摘要|回顧|彙整|分析)|新聞|摘要|天氣|報告|整理|彙整|分析|回顧|簡報|\\b(?:schedule|remind\\s+me|briefing|digest|summary|summarize|report|news|weather)\\b)",
        RegexOption.IGNORE_CASE
    )
    private val TIME_HHMM_REGEX = Regex("(?:早上|上午|清晨|中午|下午|傍晚|晚上|晚間|凌晨)?\\s*(\\d{1,2})\\s*[:：點点時时]\\s*(\\d{1,2}|半)?\\s*(am|pm)?", RegexOption.IGNORE_CASE)
    private val WEEKDAY_ZH_REGEX = Regex("(?:每週|每周|每星期|星期|週|周)([一二三四五六日天])")
    private val WEEKDAY_EN_REGEX = Regex("\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tue|wed|thu|fri|sat|sun)\\b", RegexOption.IGNORE_CASE)
    private val MONTHDAY_ZH_REGEX = Regex("每月\\s*(\\d{1,2})\\s*[號号日]?")
    private val MONTHDAY_EN_REGEX = Regex("\\b(?:on\\s+the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+of\\s+(?:every|each)\\s+month\\b", RegexOption.IGNORE_CASE)
    private val CADENCE_MONTHLY_EN_REGEX = Regex("\\b(every\\s+month|monthly)\\b", RegexOption.IGNORE_CASE)
    private val CADENCE_WEEKLY_EN_REGEX = Regex("\\b(every\\s+week|weekly)\\b", RegexOption.IGNORE_CASE)
    private val CADENCE_DAILY_EN_REGEX = Regex("\\b(every\\s+day|daily)\\b", RegexOption.IGNORE_CASE)
    private val PROMPT_STOPWORDS_REGEX = Regex("(明天|後天|今晚|今天晚上|早上|上午|清晨|中午|下午|傍晚|晚上|晚間|凌晨|請|幫我|給我|替我)")
    private val PROMPT_LEADING_PUNCT_REGEX = Regex("^[，,。.、:：\\s]+")
    private val PROMPT_MULTI_SPACE_REGEX = Regex("\\s+")

    /**
     * 嚴格意圖閘門（#659 / #665）：僅使用者明確要求排程例行/定時任務時才嘗試解析；一般閒聊直接回傳 [ParseResult.NotScheduleIntent]。
     * Recurring 週期詞必須同時滿足（明確排程動詞）或（具體時刻＋可執行動作語意），僅週期詞＋泛時間詞一律 NotScheduleIntent。
     */
    fun parseNaturalScheduleIntent(
        rawQuery: String,
        nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): ParseResult {
        val query = rawQuery.trim()
        if (query.length < 4) return ParseResult.NotScheduleIntent
        val matchedRecurringKeyword = SCHEDULE_TRIGGER_ZH.containsMatchIn(query) || SCHEDULE_TRIGGER_EN.containsMatchIn(query)
        val hasExplicitTime = TIME_HHMM_REGEX.containsMatchIn(query)
        val hasScheduleVerb = SCHEDULE_VERB_REGEX.containsMatchIn(query)
        val hasActionableSemantic = ACTIONABLE_SEMANTIC_REGEX.containsMatchIn(query)
        val matchedRecurring = matchedRecurringKeyword && (hasScheduleVerb || (hasExplicitTime && hasActionableSemantic))
        val matchedOnce = ONCE_SCHEDULE_TRIGGER.containsMatchIn(query)
        if (!matchedRecurring && !matchedOnce) return ParseResult.NotScheduleIntent

        val cadence = when {
            query.contains("每月") || query.contains("每個月") || CADENCE_MONTHLY_EN_REGEX.containsMatchIn(query) ->
                ScheduledActionEntity.CADENCE_MONTHLY
            query.contains("每週") || query.contains("每周") || query.contains("每星期") || query.contains("每個星期") ||
                CADENCE_WEEKLY_EN_REGEX.containsMatchIn(query) ->
                ScheduledActionEntity.CADENCE_WEEKLY
            query.contains("每天") || query.contains("每日") ||
                CADENCE_DAILY_EN_REGEX.containsMatchIn(query) ->
                ScheduledActionEntity.CADENCE_DAILY
            else -> ScheduledActionEntity.CADENCE_ONCE
        }

        val timeMatch = TIME_HHMM_REGEX.find(query)
        val parsedTime: LocalTime = if (timeMatch != null) {
            val rawHour = timeMatch.groupValues[1].toIntOrNull() ?: return ParseResult.ParseFailed("invalid_time")
            val rawMinStr = timeMatch.groupValues[2]
            val minute = when {
                rawMinStr == "半" -> 30
                rawMinStr.isBlank() -> 0
                else -> rawMinStr.toIntOrNull() ?: return ParseResult.ParseFailed("invalid_time")
            }
            val amPm = timeMatch.groupValues[3].lowercase()
            val prefix = timeMatch.value
            var hour = rawHour
            if ((prefix.contains("下午") || prefix.contains("傍晚") || prefix.contains("晚上") || prefix.contains("晚間") || amPm == "pm") && hour in 1..11) {
                hour += 12
            } else if ((prefix.contains("凌晨") || amPm == "am") && hour == 12) {
                hour = 0
            }
            if (hour !in 0..23 || minute !in 0..59) {
                return ParseResult.ParseFailed("invalid_time")
            }
            LocalTime.of(hour, minute)
        } else {
            when {
                query.contains("早上") || query.contains("上午") || query.contains("morning", ignoreCase = true) -> LocalTime.of(8, 0)
                query.contains("中午") || query.contains("noon", ignoreCase = true) -> LocalTime.of(12, 0)
                query.contains("下午") || query.contains("afternoon", ignoreCase = true) -> LocalTime.of(15, 0)
                query.contains("晚上") || query.contains("今晚") || query.contains("evening", ignoreCase = true) -> LocalTime.of(20, 0)
                else -> return ParseResult.ParseFailed("missing_time")
            }
        }

        val nowZdt = Instant.ofEpochMilli(nowMs).atZone(zone)
        var targetDate: LocalDate = nowZdt.toLocalDate()
        when (cadence) {
            ScheduledActionEntity.CADENCE_WEEKLY -> {
                val desiredDow = parseWeekday(query) ?: nowZdt.dayOfWeek
                val diff = (desiredDow.value - targetDate.dayOfWeek.value + 7) % 7
                targetDate = targetDate.plusDays(diff.toLong())
            }
            ScheduledActionEntity.CADENCE_MONTHLY -> {
                val desiredDom = parseMonthDay(query) ?: targetDate.dayOfMonth
                val clamped = desiredDom.coerceIn(1, targetDate.lengthOfMonth())
                targetDate = targetDate.withDayOfMonth(clamped)
            }
            ScheduledActionEntity.CADENCE_ONCE -> {
                when {
                    query.contains("後天") -> targetDate = targetDate.plusDays(2)
                    query.contains("明天") || query.contains("tomorrow", ignoreCase = true) -> targetDate = targetDate.plusDays(1)
                    query.contains("下週") || query.contains("下周") -> targetDate = targetDate.plusWeeks(1)
                }
            }
        }

        var candidate = ZonedDateTime.of(targetDate, parsedTime, zone)
        if (!candidate.toInstant().isAfter(Instant.ofEpochMilli(nowMs))) {
            candidate = when (cadence) {
                ScheduledActionEntity.CADENCE_DAILY -> candidate.plusDays(1)
                ScheduledActionEntity.CADENCE_WEEKLY -> candidate.plusWeeks(1)
                ScheduledActionEntity.CADENCE_MONTHLY -> candidate.plusMonths(1)
                else -> candidate.plusDays(1)
            }
        }

        val cleanedPrompt = extractPromptFromQuery(query)
        if (cleanedPrompt.length < 2) {
            return ParseResult.ParseFailed("missing_prompt")
        }
        val title = cleanedPrompt.take(28)
        return ParseResult.Parsed(
            Draft(
                title = title,
                prompt = cleanedPrompt,
                cadence = cadence,
                scheduledAt = candidate.toInstant().toEpochMilli(),
                useNetwork = true
            )
        )
    }

    private fun parseWeekday(query: String): DayOfWeek? {
        WEEKDAY_ZH_REGEX.find(query)?.groupValues?.getOrNull(1)?.let { ch ->
            return when (ch) {
                "一" -> DayOfWeek.MONDAY
                "二" -> DayOfWeek.TUESDAY
                "三" -> DayOfWeek.WEDNESDAY
                "四" -> DayOfWeek.THURSDAY
                "五" -> DayOfWeek.FRIDAY
                "六" -> DayOfWeek.SATURDAY
                "日", "天" -> DayOfWeek.SUNDAY
                else -> null
            }
        }
        WEEKDAY_EN_REGEX.find(query)?.groupValues?.getOrNull(1)?.lowercase()?.let { w ->
            return when {
                w.startsWith("mon") -> DayOfWeek.MONDAY
                w.startsWith("tue") -> DayOfWeek.TUESDAY
                w.startsWith("wed") -> DayOfWeek.WEDNESDAY
                w.startsWith("thu") -> DayOfWeek.THURSDAY
                w.startsWith("fri") -> DayOfWeek.FRIDAY
                w.startsWith("sat") -> DayOfWeek.SATURDAY
                w.startsWith("sun") -> DayOfWeek.SUNDAY
                else -> null
            }
        }
        return null
    }

    private fun parseMonthDay(query: String): Int? {
        MONTHDAY_ZH_REGEX.find(query)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
            if (it in 1..31) return it
        }
        MONTHDAY_EN_REGEX.find(query)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
            if (it in 1..31) return it
        }
        return null
    }

    private fun extractPromptFromQuery(query: String): String {
        var s = query
        s = s.replace(SCHEDULE_TRIGGER_ZH, " ")
        s = s.replace(SCHEDULE_TRIGGER_EN, " ")
        s = s.replace(WEEKDAY_ZH_REGEX, " ")
        s = s.replace(MONTHDAY_ZH_REGEX, " ")
        s = s.replace(TIME_HHMM_REGEX, " ")
        s = s.replace(PROMPT_STOPWORDS_REGEX, " ")
        s = s.replace(PROMPT_LEADING_PUNCT_REGEX, "").replace(PROMPT_MULTI_SPACE_REGEX, " ").trim()
        return s.ifBlank { query.trim() }
    }

    /** 計算下一次執行時間（嚴格大於 afterMs，使用 java.time 避免 DST 偏移與 SimpleDateFormat）。 */
    fun computeNextRunAt(
        cadence: String,
        scheduledAt: Long,
        afterMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        if (cadence == ScheduledActionEntity.CADENCE_ONCE) {
            return scheduledAt
        }
        var zdt = Instant.ofEpochMilli(scheduledAt).atZone(zone)
        var guard = 0
        while (zdt.toInstant().toEpochMilli() <= afterMs && guard < 1000) {
            zdt = when (cadence) {
                ScheduledActionEntity.CADENCE_DAILY -> zdt.plusDays(1)
                ScheduledActionEntity.CADENCE_WEEKLY -> zdt.plusWeeks(1)
                ScheduledActionEntity.CADENCE_MONTHLY -> zdt.plusMonths(1)
                else -> zdt.plusDays(1)
            }
            guard++
        }
        return zdt.toInstant().toEpochMilli()
    }

    suspend fun createAction(ctx: Context, draft: Draft): Result<ScheduledActionEntity> = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val db = AppDatabaseHolder.db(appCtx)
        val dao = db.scheduledActionDao()
        if (dao.count() >= MAX_ACTIONS) {
            return@withContext Result.failure(IllegalStateException("max_limit_reached"))
        }
        val now = System.currentTimeMillis()
        val nextRun = if (draft.cadence == ScheduledActionEntity.CADENCE_ONCE) {
            draft.scheduledAt.coerceAtLeast(now + 60_000L)
        } else {
            computeNextRunAt(draft.cadence, draft.scheduledAt, now)
        }
        val entity = ScheduledActionEntity(
            title = draft.title.trim().take(48).ifBlank { draft.prompt.trim().take(28) },
            prompt = draft.prompt.trim().take(MAX_PROMPT_LENGTH),
            cadence = draft.cadence,
            scheduledAt = draft.scheduledAt,
            nextRunAt = nextRun,
            isEnabled = true,
            lastRunAt = 0L,
            lastResultDigest = "",
            useNetwork = draft.useNetwork
        )
        val id = dao.insert(entity)
        val saved = entity.copy(id = id)
        scheduleAlarm(appCtx, id, nextRun)
        ensureSweepWorker(appCtx)
        Result.success(saved)
    }

    suspend fun updateAction(ctx: Context, updated: ScheduledActionEntity): ScheduledActionEntity = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val now = System.currentTimeMillis()
        val nextRun = if (updated.isEnabled) {
            computeNextRunAt(updated.cadence, updated.scheduledAt, now)
        } else {
            updated.nextRunAt
        }
        val saved = updated.copy(
            title = updated.title.trim().take(48).ifBlank { updated.prompt.trim().take(28) },
            prompt = updated.prompt.trim().take(MAX_PROMPT_LENGTH),
            nextRunAt = nextRun
        )
        AppDatabaseHolder.db(appCtx).scheduledActionDao().update(saved)
        if (saved.isEnabled && saved.nextRunAt > now) {
            scheduleAlarm(appCtx, saved.id, saved.nextRunAt)
            ensureSweepWorker(appCtx)
        } else {
            cancelAlarm(appCtx, saved.id)
        }
        saved
    }

    suspend fun setEnabled(ctx: Context, id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val dao = AppDatabaseHolder.db(appCtx).scheduledActionDao()
        val existing = dao.byId(id) ?: return@withContext
        val now = System.currentTimeMillis()
        val nextRun = if (enabled) {
            if (existing.cadence == ScheduledActionEntity.CADENCE_ONCE && existing.scheduledAt <= now) {
                now + 60_000L
            } else {
                computeNextRunAt(existing.cadence, existing.scheduledAt, now)
            }
        } else {
            existing.nextRunAt
        }
        dao.setEnabled(id, enabled, nextRun)
        if (enabled) {
            scheduleAlarm(appCtx, id, nextRun)
            ensureSweepWorker(appCtx)
        } else {
            cancelAlarm(appCtx, id)
        }
    }

    suspend fun deleteAction(ctx: Context, id: Long) = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        cancelAlarm(appCtx, id)
        AppDatabaseHolder.db(appCtx).scheduledActionDao().deleteById(id)
    }

    /** Boot / TIME_SET / TIMEZONE_CHANGED / PhantomApplication.onCreate 自癒重排。 */
    suspend fun syncAll(ctx: Context) = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val dao = AppDatabaseHolder.db(appCtx).scheduledActionDao()
        val enabledList = dao.enabled()
        if (enabledList.isEmpty()) {
            WorkManager.getInstance(appCtx).cancelUniqueWork(SWEEP_WORK_NAME)
            return@withContext
        }
        val now = System.currentTimeMillis()
        val catchUpWindowMs = 2L * 60L * 60L * 1000L
        enabledList.forEach { action ->
            if (action.nextRunAt <= now) {
                if (now - action.nextRunAt <= catchUpWindowMs && action.lastRunAt < action.nextRunAt) {
                    enqueueExecution(appCtx, action.id)
                } else if (action.cadence != ScheduledActionEntity.CADENCE_ONCE) {
                    val nextRun = computeNextRunAt(action.cadence, action.scheduledAt, now)
                    dao.setEnabled(action.id, true, nextRun)
                    scheduleAlarm(appCtx, action.id, nextRun)
                }
            } else {
                scheduleAlarm(appCtx, action.id, action.nextRunAt)
            }
        }
        ensureSweepWorker(appCtx)
    }

    fun ensureSweepWorker(ctx: Context) {
        val appCtx = ctx.applicationContext
        val req = PeriodicWorkRequestBuilder<ScheduledActionSweepWorker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
            SWEEP_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            req
        )
    }

    fun enqueueExecution(ctx: Context, actionId: Long) {
        val appCtx = ctx.applicationContext
        val req = OneTimeWorkRequestBuilder<ScheduledActionWorker>()
            .setInputData(workDataOf(EXTRA_ACTION_ID to actionId))
            .build()
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
            "phantom_scheduled_action_run_$actionId",
            ExistingWorkPolicy.KEEP,
            req
        )
    }

    /** Fallback 鏈：setAlarmClock → setExactAndAllowWhileIdle → setAndAllowWhileIdle → set */
    fun scheduleAlarm(ctx: Context, actionId: Long, triggerAtMillis: Long) {
        val appCtx = ctx.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(appCtx, actionId)
        am.cancel(pi)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            try {
                val showIntent = PendingIntent.getActivity(
                    appCtx,
                    REQ_SHOW_APP,
                    Intent(appCtx, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(DailySummaryPolicy.EXTRA_OPEN_TAB, BriefingScheduler.TAB_ASSISTANT)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent), pi)
                return
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                return
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } catch (_: Exception) {
            runCatching { am.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi) }
        }
    }

    fun cancelAlarm(ctx: Context, actionId: Long) {
        val appCtx = ctx.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(appCtx, actionId)
        am.cancel(pi)
        pi.cancel()
    }

    private fun buildPendingIntent(ctx: Context, actionId: Long): PendingIntent {
        val intent = Intent(ctx, ScheduledActionReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra(EXTRA_ACTION_ID, actionId)
        }
        val reqCode = REQ_CODE_BASE + Math.floorMod(actionId, 900L).toInt()
        return PendingIntent.getBroadcast(
            ctx,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    internal fun buildGroundedSystemPrompt(
        assistantName: String,
        title: String,
        isZhTw: Boolean
    ): String {
        val safeAssistant = AiClient.sanitizeForPrompt(assistantName).trim().ifBlank { "Phantom" }
        val safeTitle = AiClient.sanitizeForPrompt(title).trim()
        return if (isZhTw) {
            "你是「$safeAssistant」，正在執行使用者排程任務「$safeTitle」。請先直接回答使用者任務的問題本體，結合即時聯網搜尋結果與必要本機摘要，以精簡繁體中文回覆（≤500字），附關鍵事實與來源。"
        } else {
            "You are \"$safeAssistant\" running scheduled action \"$safeTitle\". Answer the core question of the user's task directly using live grounded search results and relevant local context concisely (<=380 words) with key facts and sources."
        }
    }

    internal fun buildLocalSystemPrompt(
        assistantName: String,
        title: String,
        offlineDirective: String,
        isZhTw: Boolean
    ): String {
        val safeAssistant = AiClient.sanitizeForPrompt(assistantName).trim().ifBlank { "Phantom" }
        val safeTitle = AiClient.sanitizeForPrompt(title).trim()
        val safeDirective = AiClient.sanitizeForPrompt(offlineDirective).trim()
        return if (isZhTw) {
            "你是「$safeAssistant」，正在執行使用者排程任務「$safeTitle」。先直接回答使用者任務的問題本體，本機資料僅為輔助；與任務無關的建議不要寫。$safeDirective"
        } else {
            "You are \"$safeAssistant\" running scheduled action \"$safeTitle\". First answer the core question of the user's scheduled task directly; treat local data strictly as supplementary context and omit unrelated suggestions. $safeDirective"
        }
    }

    internal fun formatGroundedResultMessage(
        title: String,
        body: String,
        sources: List<String>,
        modeLineNoSources: String,
        modeLineWithSources: (String) -> String
    ): String {
        val cleanedSources = sources.map { it.trim() }.filter { it.isNotBlank() }.take(3)
        val modeLine = if (cleanedSources.isNotEmpty()) {
            modeLineWithSources(cleanedSources.joinToString(" · "))
        } else {
            modeLineNoSources
        }
        return "**🗓️ $title**\n${body.trim()}\n\n$modeLine"
    }

    internal fun formatLocalResultMessage(
        title: String,
        body: String,
        modeLine: String
    ): String = "**🗓️ $title**\n${body.trim()}\n\n$modeLine"

    internal fun formatResultDigest(modePrefix: String, body: String): String {
        val flat = body.replace("**", "").replace("\n", " ").trim()
        return (modePrefix + flat).take(120)
    }

    /**
     * 實際執行一筆排程任務：
     * - 聯網：全域開關 + 單筆開關均開啟且非省 token 模式 → 走 AiClient.runGroundedQuery（複用 #389/#447/#455）。
     * - 離線／關閉聯網／省 token 降級：僅以本機資料誠實作答，絕不假裝有網，並於結果尾端明確標示「📴 本機模式（原因）」。
     * - Fail-open（#597 精神）：AI 故障時寫入可重試提示至主動聊天室，不靜默吞任務。
     */
    suspend fun executeAction(ctx: Context, actionId: Long): Boolean = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val db = AppDatabaseHolder.db(appCtx)
        val dao = db.scheduledActionDao()
        val action = dao.byId(actionId) ?: return@withContext false
        if (!action.isEnabled) return@withContext false

        val now = System.currentTimeMillis()
        val tokenSaver = PhantomPrefs.isTokenSaverEnabled(appCtx)
        val globalNetworkEnabled = PhantomPrefs.isScheduledActionsNetworkEnabled(appCtx)
        val allowNetwork = action.useNetwork && globalNetworkEnabled && !tokenSaver
        val assistantName = PhantomPrefs.getAssistantName(appCtx)
        val isZhTw = AiClient.isZhTwLocale()

        val localContext = buildLocalContextSnippet(db, now)
        val safePrompt = AiClient.sanitizeForPrompt(action.prompt).trim()
        val safeLocalContext = AiClient.sanitizeForPrompt(localContext).trim()
        var resultText: String? = null
        var failureNote: String? = null
        var usedGrounded = false

        if (allowNetwork) {
            val sysPrompt = buildGroundedSystemPrompt(assistantName, action.title, isZhTw)
            val grounded = AiClient.runGroundedQuery(
                context = appCtx,
                systemPrompt = sysPrompt,
                userQuery = safePrompt,
                maxTokens = 600,
                purpose = AiPurpose.PROACTIVE
            )
            grounded.onSuccess { res ->
                usedGrounded = true
                resultText = formatGroundedResultMessage(
                    title = action.title,
                    body = res.text,
                    sources = res.sources,
                    modeLineNoSources = com.phantom.checker.PhantomApplication.str(R.string.scheduled_mode_grounded),
                    modeLineWithSources = { joined ->
                        com.phantom.checker.PhantomApplication.str(R.string.scheduled_mode_grounded_with_sources, joined)
                    }
                )
            }.onFailure { err ->
                failureNote = err.message?.trim()?.take(80)?.ifBlank { err.javaClass.simpleName }
                    ?: err.javaClass.simpleName
                Log.w(TAG, "Grounded query failed for action=$actionId: $failureNote")
            }
        }

        if (resultText == null) {
            val offlineReason = when {
                !action.useNetwork -> com.phantom.checker.PhantomApplication.str(R.string.scheduled_offline_reason_action_disabled)
                !globalNetworkEnabled -> com.phantom.checker.PhantomApplication.str(R.string.scheduled_offline_reason_global_disabled)
                tokenSaver -> com.phantom.checker.PhantomApplication.str(R.string.scheduled_offline_reason_token_saver)
                else -> failureNote ?: com.phantom.checker.PhantomApplication.str(R.string.common_unknown_error)
            }
            val offlineDirective = if (!action.useNetwork || !globalNetworkEnabled) {
                if (isZhTw) {
                    "（目前排程聯網已關閉，僅能依據下方本機資料誠實作答，不可編造或假裝已聯網查詢即時新聞／天氣。）"
                } else {
                    "(Network access is disabled for scheduled actions. Answer honestly using only the local context below; do not fabricate live web info.)"
                }
            } else if (tokenSaver) {
                if (isZhTw) {
                    "（目前為省 token 降級模式，請以精簡重點回答，不進行聯網搜尋。）"
                } else {
                    "(Token Saver downgrade mode active: reply concisely without web search.)"
                }
            } else {
                if (isZhTw) {
                    "（聯網暫時不可用，請誠實說明並就本機資料提供可行協助。）"
                } else {
                    "(Live web search is temporarily unavailable; state this honestly and assist using local data.)"
                }
            }
            val sysPrompt = buildLocalSystemPrompt(assistantName, action.title, offlineDirective, isZhTw)
            val userPrompt = buildString {
                appendLine(safePrompt)
                if (safeLocalContext.isNotBlank()) {
                    appendLine()
                    appendLine(safeLocalContext)
                }
            }.trim()
            val localReply = AiClient.generateBriefingText(
                context = appCtx,
                systemPrompt = sysPrompt,
                userPrompt = userPrompt,
                maxTokens = if (tokenSaver) 180 else 420
            )
            if (!localReply.isNullOrBlank()) {
                val modeLine = com.phantom.checker.PhantomApplication.str(
                    R.string.scheduled_mode_local_with_reason,
                    offlineReason
                )
                resultText = formatLocalResultMessage(action.title, localReply, modeLine)
            }
        }

        val succeeded = !resultText.isNullOrBlank()
        val finalBody = resultText ?: com.phantom.checker.PhantomApplication.str(
            R.string.scheduled_action_exec_failed_body,
            action.title,
            failureNote ?: com.phantom.checker.PhantomApplication.str(R.string.common_unknown_error)
        )

        val dayKey = Instant.ofEpochMilli(now)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
        val runEpochMinutes = now / 60_000L
        val milestoneKey = "scheduled_action:${action.id}:$dayKey:$runEpochMinutes"

        val deliveredMsgId = ProactiveEngine.deliverProactiveMessage(
            ctx = appCtx,
            title = "🗓️ ${action.title}",
            body = finalBody,
            notifId = NotifIds.scheduledAction(action.id),
            sendNotif = true,
            respectDailyCap = true,
            nowMs = now,
            milestoneKeys = listOf(milestoneKey),
            bypassActiveChatGuard = true,
            alwaysWriteToChat = true
        )
        if (deliveredMsgId == null) {
            Log.w(TAG, "deliverProactiveMessage returned null for action=${action.id}, milestone=$milestoneKey")
        } else {
            PhantomPrefs.recordScheduledActionMessageLink(appCtx, deliveredMsgId, action.id)
        }

        val isRecurring = action.cadence != ScheduledActionEntity.CADENCE_ONCE
        val nextEnabled = isRecurring || !succeeded // Fail-open: 一次性任務若失敗保留啟用供使用者重試
        val nextRun = when {
            isRecurring -> computeNextRunAt(action.cadence, action.scheduledAt, now)
            !succeeded -> now + 30L * 60L * 1000L
            else -> action.nextRunAt
        }
        val modePrefix = if (usedGrounded) {
            com.phantom.checker.PhantomApplication.str(R.string.scheduled_digest_mode_grounded)
        } else {
            com.phantom.checker.PhantomApplication.str(R.string.scheduled_digest_mode_local)
        }
        val digest = formatResultDigest(modePrefix, finalBody)
        dao.markRun(
            id = action.id,
            lastRunAt = now,
            nextRunAt = nextRun,
            isEnabled = nextEnabled,
            lastResultDigest = digest
        )
        if (nextEnabled && nextRun > now) {
            scheduleAlarm(appCtx, action.id, nextRun)
        } else {
            cancelAlarm(appCtx, action.id)
        }
        succeeded
    }

    private suspend fun buildLocalContextSnippet(db: com.phantom.checker.data.AppDatabase, nowMs: Long): String {
        return runCatching {
            val todayStart = NotificationCollectorService.startOfTodayMillis()
            val stats = db.messageDao().statsOverview(todayStart)
            val pendingTodos = db.todoDao().pendingTodos().take(3)
            buildString {
                appendLine("[Local Context]")
                appendLine("Today messages: ${stats.today}, Unread: ${stats.unread}, High-risk: ${stats.scam}")
                if (pendingTodos.isNotEmpty()) {
                    appendLine("Pending todos: " + pendingTodos.joinToString("; ") { it.title.take(40) })
                }
            }.trim()
        }.getOrDefault("")
    }
}

class ScheduledActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appCtx = context.applicationContext
        when (intent.action) {
            ScheduledActionEngine.ACTION_FIRE -> {
                val actionId = intent.getLongExtra(ScheduledActionEngine.EXTRA_ACTION_ID, -1L)
                if (actionId > 0L) {
                    ScheduledActionEngine.enqueueExecution(appCtx, actionId)
                }
            }
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        ScheduledActionEngine.syncAll(appCtx)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("ScheduledActions", "syncAll on time change failed", e)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}

class ScheduledActionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val actionId = inputData.getLong(ScheduledActionEngine.EXTRA_ACTION_ID, -1L)
        if (actionId <= 0L) return Result.success()
        return try {
            ScheduledActionEngine.executeAction(applicationContext, actionId)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ScheduledActions", "Worker failed for action=$actionId", e)
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

class ScheduledActionSweepWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            ScheduledActionEngine.syncAll(applicationContext)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ScheduledActions", "Sweep worker failed", e)
            Result.success()
        }
    }
}
