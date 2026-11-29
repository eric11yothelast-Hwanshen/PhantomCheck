package com.phantom.checker.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.phantom.checker.data.TaskTemplateEntity
import com.phantom.checker.network.AiClient
import com.phantom.checker.util.PhantomPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * #368 定時任務模板引擎：
 * - 聚合段（100% 本地 SQL/規則，零 AI token、永不誤判）與潤飾段（AI 選配，掛省 token 模式）嚴格分離
 * - 支援三步嚮導的「所見即所得預覽」直接呼叫 runAggregation()
 * - 推送統一格式：標題＋3 條重點＋寫入專屬主動訊息聊天室（含 deep link）
 */
object TaskTemplateEngine {

    data class AggregationResult(
        val queryKey: String,
        val title: String,
        val bullets: List<String>,
        val fullText: String
    )

    fun queryKeyLabel(queryKey: String): String = when (queryKey) {
        TaskTemplateEntity.QUERY_MESSAGES_DIGEST -> "今日訊息彙整"
        TaskTemplateEntity.QUERY_NOTES_DIGEST -> "近 7 日記事彙整"
        TaskTemplateEntity.QUERY_TODOS_DIGEST -> "待辦事項盤點"
        TaskTemplateEntity.QUERY_ANTIFRAUD_DIGEST -> "近 7 日防詐安全報告"
        else -> queryKey
    }

    /** 純本地零 token 聚合段（永不呼叫 AI） */
    suspend fun runAggregation(ctx: Context, queryKey: String): AggregationResult = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val db = AppDatabaseHolder.db(appCtx)
        val nowMs = System.currentTimeMillis()
        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val weekAgo = nowMs - 7L * 24L * 60L * 60L * 1000L
        val timeFmt = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault())

        when (queryKey) {
            TaskTemplateEntity.QUERY_NOTES_DIGEST -> {
                val notes = runCatching { db.noteDao().all() }.getOrDefault(emptyList())
                val recent = notes.filter { it.createdAt >= weekAgo }
                val bullets = buildList {
                    add("記事庫共 ${notes.size} 筆，近 7 日新增 ${recent.size} 筆")
                    recent.take(2).forEach { n ->
                        add("📝 ${n.content.replace("\n", " ").trim()}（${timeFmt.format(Date(n.createdAt))}）")
                    }
                    if (recent.isEmpty()) add("近 7 日尚無新增記事")
                }.take(3)
                AggregationResult(
                    queryKey = queryKey,
                    title = "近 7 日記事彙整",
                    bullets = bullets,
                    fullText = formatUnifiedOutput("近 7 日記事彙整", bullets)
                )
            }
            TaskTemplateEntity.QUERY_TODOS_DIGEST -> {
                val pending = runCatching { db.todoDao().pendingTodos() }.getOrDefault(emptyList())
                val overdue = pending.count { it.dueAt < nowMs }
                val bullets = buildList {
                    add("尚有 ${pending.size} 項未完成待辦（逾期 $overdue 項）")
                    pending.sortedBy { it.dueAt }.take(2).forEach { t ->
                        add("📌 ${t.title.trim()}（到期 ${timeFmt.format(Date(t.dueAt))}）")
                    }
                    if (pending.isEmpty()) add("目前所有待辦皆已完成")
                }.take(3)
                AggregationResult(
                    queryKey = queryKey,
                    title = "待辦事項盤點",
                    bullets = bullets,
                    fullText = formatUnifiedOutput("待辦事項盤點", bullets)
                )
            }
            TaskTemplateEntity.QUERY_ANTIFRAUD_DIGEST -> {
                val endExclusive = nowMs + 1L
                val stats = try {
                    db.messageDao().statsBetween(weekAgo, endExclusive)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                val riskyMsgs = try {
                    db.messageDao().riskyBetween(weekAgo, endExclusive, limit = 50)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                val scamCount = stats?.scam ?: riskyMsgs.count { it.riskLabel == "scam" }
                val warningCount = stats?.warning ?: riskyMsgs.count { it.riskLabel == "warning" }
                val suspiciousCount = stats?.suspicious ?: riskyMsgs.count { it.riskLabel == "suspicious" }
                val alertCount = warningCount + suspiciousCount
                val topScams = riskyMsgs.filter { it.riskLabel == "scam" || it.riskScore >= 70 }.take(2)
                val bullets = buildList {
                    add("近 7 日攔截高風險詐騙 ${scamCount} 則、警示 ${warningCount} 則、疑似 ${suspiciousCount} 則")
                    topScams.forEach { m ->
                        add("🛡️ [${m.appLabel}] ${m.sender.ifBlank { "未知寄件者" }}（${m.riskScore} 分）")
                    }
                    if (scamCount == 0 && alertCount == 0) {
                        add("近 7 日無高風險或疑似詐騙命中，狀態良好")
                    } else if (topScams.isEmpty()) {
                        riskyMsgs.take(2).forEach { m ->
                            add("⚠️ [${m.appLabel}] ${m.sender.ifBlank { "未知寄件者" }}（${m.riskScore} 分）")
                        }
                    }
                }.take(3)
                AggregationResult(
                    queryKey = queryKey,
                    title = "近 7 日防詐安全報告",
                    bullets = bullets,
                    fullText = formatUnifiedOutput("近 7 日防詐安全報告", bullets)
                )
            }
            else -> {
                val stats = runCatching { db.messageDao().statsOverview(todayStart) }.getOrNull()
                val groups = runCatching { db.messageDao().groupByApp() }.getOrDefault(emptyList())
                val topApps = groups.sortedByDescending { it.cnt }.take(3)
                    .joinToString("、") { "${it.appLabel.ifBlank { it.packageName }}(${it.cnt})" }
                    .ifBlank { "尚無資料" }
                val bullets = listOf(
                    "今日收到 ${stats?.today ?: 0} 則訊息（全庫未讀 ${stats?.unread ?: 0} 則）",
                    "主要來源 App：$topApps",
                    "全庫高風險訊息：${stats?.scam ?: 0} 則"
                )
                AggregationResult(
                    queryKey = TaskTemplateEntity.QUERY_MESSAGES_DIGEST,
                    title = "今日訊息彙整",
                    bullets = bullets,
                    fullText = formatUnifiedOutput("今日訊息彙整", bullets)
                )
            }
        }
    }

    private fun formatUnifiedOutput(title: String, bullets: List<String>): String = buildString {
        appendLine("**📋 定時任務｜$title**")
        bullets.take(3).forEachIndexed { idx, line ->
            appendLine("${idx + 1}. $line")
        }
    }.trim()

    /** #633 全域聯網開關（設定中心；預設開啟） */
    fun isGlobalNetworkAllowed(ctx: Context): Boolean = PhantomPrefs.isScheduledTaskNetworkEnabled(ctx)

    /** #633 雲端 AI 是否可用：單一排程開關 × 全域開關 × Token Saver */
    fun shouldUseNetwork(template: TaskTemplateEntity, ctx: Context): Boolean =
        template.networkEnabled &&
            PhantomPrefs.isScheduledTaskNetworkEnabled(ctx) &&
            !PhantomPrefs.isTokenSaverEnabled(ctx)

    private fun offlineLabel(): String =
        if (AiClient.isZhTwLocale()) "（離線生成）" else " (offline)"

    /**
     * #633 排程任務執行（單一入口：AlarmManager 觸發、Worker 執行、立即執行一次共用）：
     * - 純本機聚合段永遠先跑（零 token、永不失敗）
     * - 只有在單排程與全域聯網開關皆開啟時才呼叫雲端 AI；失敗一律回落本機並標示「離線生成」
     * - 一次性任務執行後自動停用；週期性任務執行後排下一次鬧鐘
     */
    suspend fun executeTemplate(ctx: Context, template: TaskTemplateEntity): Long? = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val localQueryKey = template.queryKey
            .takeIf { it != TaskTemplateEntity.QUERY_AI_PROMPT }
            ?: TaskTemplateEntity.QUERY_MESSAGES_DIGEST
        val agg = runAggregation(appCtx, localQueryKey)
        val useNetwork = shouldUseNetwork(template, appCtx)
        var offline = false

        val finalBody: String = when {
            !useNetwork -> {
                offline = true
                localBodyWithLabel(template, agg, offlineLabel())
            }
            template.queryKey == TaskTemplateEntity.QUERY_AI_PROMPT -> {
                val assistantName = PhantomPrefs.getAssistantName(appCtx)
                val systemPrompt = if (AiClient.isZhTwLocale()) {
                    "你是「$assistantName」，請執行使用者的排程任務並直接給出結果（繁體中文，≤200字，不可編造事實）。"
                } else {
                    "You are \"$assistantName\". Execute the user's scheduled task and answer directly in English (≤150 words, never fabricate facts)."
                }
                val generated = AiClient.generateBriefingText(
                    context = appCtx,
                    systemPrompt = systemPrompt,
                    userPrompt = template.customPrompt.ifBlank { template.name },
                    maxTokens = 400
                )
                if (!generated.isNullOrBlank()) {
                    "**📋 ${template.name}**\n$generated"
                } else {
                    offline = true
                    localBodyWithLabel(template, agg, offlineLabel())
                }
            }
            template.polishEnabled -> {
                val assistantName = PhantomPrefs.getAssistantName(appCtx)
                val taskSystemPrompt = if (AiClient.isZhTwLocale()) {
                    "你是「$assistantName」，請將以下本地彙整的 3 點重點潤飾為簡短溫暖的繁體中文定時報告（≤160字，保留所有數字與項目，不可編造）。"
                } else {
                    "You are \"$assistantName\". Polish the 3 locally compiled bullet points below into a brief, warm scheduled report in English (locale: ${AiClient.resolveLocaleTag()}), within 120 words. Preserve all numbers and items, and never fabricate details."
                }
                val polished = AiClient.generateBriefingText(
                    context = appCtx,
                    systemPrompt = taskSystemPrompt,
                    userPrompt = agg.fullText,
                    maxTokens = 240
                )
                if (!polished.isNullOrBlank()) "**📋 ${template.name}**\n$polished"
                else {
                    offline = true
                    localBodyWithLabel(template, agg, offlineLabel())
                }
            }
            else -> localBodyWithLabel(template, agg, null)
        }

        val sendNotif = template.deliverTo == TaskTemplateEntity.DELIVER_PROACTIVE_AND_NOTIF
        val msgId = runCatching {
            ProactiveEngine.deliverProactiveMessage(
                ctx = appCtx,
                title = "📋 ${template.name}",
                body = finalBody,
                notifId = NotifIds.taskTemplate(template.id),
                sendNotif = sendNotif,
                respectDailyCap = true
            )
        }.getOrNull()

        val dao = AppDatabaseHolder.db(appCtx).taskTemplateDao()
        runCatching { dao.markLastRun(template.id, System.currentTimeMillis()) }
        if (template.triggerType == TaskTemplateEntity.TRIGGER_ONCE) {
            // 一次性任務：執行後立即停用（保留歷史紀錄）
            runCatching { dao.setEnabled(template.id, false) }
            TaskTemplateScheduler.cancel(appCtx, template.id)
        }
        if (offline) {
            android.util.Log.d("PhantomTaskTpl", "task ${template.id} executed with offline fallback")
        }
        msgId
    }

    private fun localBodyWithLabel(
        template: TaskTemplateEntity,
        agg: AggregationResult,
        label: String?
    ): String {
        val base = agg.fullText.replace("定時任務｜${agg.title}", template.name)
        return if (label.isNullOrBlank()) base else "$label\n$base"
    }

    /** #633 「立即執行一次」：不等待排程，直接走同一執行入口 */
    suspend fun executeNow(ctx: Context, templateId: Long): Long? {
        val appCtx = ctx.applicationContext
        val template = AppDatabaseHolder.db(appCtx).taskTemplateDao().byId(templateId) ?: return null
        return executeTemplate(appCtx, template)
    }
}

object TaskTemplateScheduler {
    const val ACTION_TASK_TEMPLATE_FIRE = "com.phantom.checker.ACTION_TASK_TEMPLATE_FIRE"
    const val KEY_TEMPLATE_ID = "template_id"
    private const val ALARM_REQUEST_BASE = 0x21000000

    private fun workName(templateId: Long) = "phantom_task_template_$templateId"

    private fun alarmRequestCode(templateId: Long): Int =
        ALARM_REQUEST_BASE xor (templateId xor (templateId ushr 32)).toInt()

    private fun buildPendingIntent(ctx: Context, templateId: Long): PendingIntent {
        val intent = Intent(ctx, TaskTemplateAlarmReceiver::class.java).apply {
            action = ACTION_TASK_TEMPLATE_FIRE
            putExtra(KEY_TEMPLATE_ID, templateId)
        }
        return PendingIntent.getBroadcast(
            ctx,
            alarmRequestCode(templateId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * #633 單一觸發路徑：
     * - interval → WorkManager periodic（唯一路徑）
     * - once/daily/weekly/monthly → AlarmManager 精確鬧鐘（拒絕時降級 setAndAllowWhileIdle），
     *   不與 WorkManager 重複建立同一排程。觸發後由 TaskTemplateAlarmReceiver 執行並重排下一次。
     */
    fun scheduleOrUpdate(ctx: Context, template: TaskTemplateEntity) {
        val appCtx = ctx.applicationContext
        cancelAlarm(appCtx, template.id)
        WorkManager.getInstance(appCtx).cancelUniqueWork(workName(template.id))
        if (!template.isEnabled) return

        if (template.triggerType == TaskTemplateEntity.TRIGGER_INTERVAL) {
            val periodMinutes = template.intervalMinutes.coerceIn(15, 1440).toLong()
            val input = Data.Builder().putLong(KEY_TEMPLATE_ID, template.id).build()
            val req = PeriodicWorkRequestBuilder<TaskTemplateWorker>(periodMinutes, TimeUnit.MINUTES)
                .setInputData(input)
                .build()
            WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                workName(template.id),
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
            return
        }

        val now = System.currentTimeMillis()
        val at = nextFireAt(template, now) ?: return
        if (at <= now) {
            // 逾期（例如裝置關機錯過）：立即補跑一次，維持單一觸發路徑
            CoroutineScope(Dispatchers.IO).launch { runCatching { fire(appCtx, template.id) } }
            return
        }
        scheduleAlarm(appCtx, template.id, at)
    }

    /** 依「絕對時間 + 重複規則」計算下一次觸發（ZonedDateTime 計算，跨日／跨時區／DST 皆正確） */
    fun nextFireAt(
        template: TaskTemplateEntity,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (template.triggerType == TaskTemplateEntity.TRIGGER_ONCE) {
            return template.fireAtMillis.takeIf { it > 0L }
        }
        if (template.triggerType == TaskTemplateEntity.TRIGGER_INTERVAL) return null
        val nowZdt = Instant.ofEpochMilli(now).atZone(zone)
        val target = BriefingScheduler.parseHHmm(template.triggerTime, fallback = LocalTime.of(9, 0))

        fun at(date: java.time.LocalDate): ZonedDateTime = date.atTime(target).atZone(zone)

        return when (template.triggerType) {
            TaskTemplateEntity.TRIGGER_WEEKLY -> {
                val wantedWeekday = template.anchorWeekday.takeIf { it in 1..7 }
                var date = nowZdt.toLocalDate()
                var guard = 0
                var candidate = at(date)
                while (guard++ < 400) {
                    if ((wantedWeekday == null || date.dayOfWeek.value == wantedWeekday) && candidate.isAfter(nowZdt)) break
                    date = date.plusDays(1)
                    candidate = at(date)
                }
                candidate.toInstant().toEpochMilli()
            }
            TaskTemplateEntity.TRIGGER_MONTHLY -> {
                val wantedDay = template.anchorMonthDay.takeIf { it in 1..31 }
                var monthStart = nowZdt.toLocalDate().withDayOfMonth(1)
                var guard = 0
                var candidate = at(clampMonthDay(monthStart, wantedDay ?: nowZdt.dayOfMonth))
                while (guard++ < 36) {
                    if (candidate.isAfter(nowZdt)) break
                    monthStart = monthStart.plusMonths(1)
                    candidate = at(clampMonthDay(monthStart, wantedDay ?: nowZdt.dayOfMonth))
                }
                candidate.toInstant().toEpochMilli()
            }
            else -> {
                var candidate = at(nowZdt.toLocalDate())
                if (!candidate.isAfter(nowZdt)) candidate = at(nowZdt.toLocalDate().plusDays(1))
                candidate.toInstant().toEpochMilli()
            }
        }
    }

    /** 短月（2/4/6/9/11）把錨定日夾到月底，避免 31 號排程整月消失 */
    private fun clampMonthDay(monthStart: java.time.LocalDate, day: Int): java.time.LocalDate {
        val maxDay = monthStart.lengthOfMonth()
        return monthStart.withDayOfMonth(day.coerceIn(1, maxDay))
    }

    /** Android 14+ 精確鬧鐘權限是否可用（UI 據此提示誤差） */
    fun canScheduleExactAlarms(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return am.canScheduleExactAlarms()
    }

    private fun scheduleAlarm(ctx: Context, templateId: Long, at: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(ctx, templateId)
        if (canScheduleExactAlarms(ctx)) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                return
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (_: SecurityException) {
            runCatching { am.set(AlarmManager.RTC_WAKEUP, at, pi) }
        } catch (_: Exception) {
            runCatching { am.set(AlarmManager.RTC_WAKEUP, at, pi) }
        }
    }

    fun cancelAlarm(ctx: Context, templateId: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(ctx, templateId)
        am.cancel(pi)
        pi.cancel()
    }

    /** 鬧鐘觸發後的執行：失敗先走本機路徑重試一次，仍失敗則通知使用者（不靜默） */
    suspend fun fire(ctx: Context, templateId: Long) = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val dao = AppDatabaseHolder.db(appCtx).taskTemplateDao()
        val template = dao.byId(templateId) ?: return@withContext
        if (!template.isEnabled) return@withContext
        if (template.triggerType == TaskTemplateEntity.TRIGGER_ONCE &&
            template.fireAtMillis > System.currentTimeMillis() + 60_000L
        ) {
            scheduleOrUpdate(appCtx, template)
            return@withContext
        }
        val first = runCatching { TaskTemplateEngine.executeTemplate(appCtx, template) }
        if (first.isFailure) {
            val retry = runCatching {
                TaskTemplateEngine.executeTemplate(appCtx, template.copy(networkEnabled = false))
            }
            if (retry.isFailure) notifyFailure(appCtx, template.name)
        }
        if (template.triggerType != TaskTemplateEntity.TRIGGER_ONCE) {
            dao.byId(templateId)?.let { scheduleOrUpdate(appCtx, it) }
        }
    }

    private suspend fun notifyFailure(ctx: Context, name: String) {
        runCatching {
            ProactiveEngine.deliverProactiveMessage(
                ctx = ctx,
                title = "📋 $name",
                body = if (AiClient.isZhTwLocale()) {
                    "排程任務執行失敗（已重試本機路徑仍未成功），請進入排程管理檢查設定。"
                } else {
                    "Scheduled task failed after local retry. Please check its settings."
                },
                notifId = NotifIds.taskTemplate(-1L),
                sendNotif = true,
                respectDailyCap = false
            )
        }
    }

    suspend fun rescheduleAllEnabled(ctx: Context) = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val all = try {
            AppDatabaseHolder.db(appCtx).taskTemplateDao().all()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        all.forEach { t -> scheduleOrUpdate(appCtx, t) }
    }

    fun cancel(ctx: Context, templateId: Long) {
        cancelAlarm(ctx, templateId)
        WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork(workName(templateId))
    }
}

/** #633 排程任務鬧鐘接收器（AlarmManager → 單次 Worker 執行，不常駐） */
class TaskTemplateAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != TaskTemplateScheduler.ACTION_TASK_TEMPLATE_FIRE) return
        val id = intent.getLongExtra(TaskTemplateScheduler.KEY_TEMPLATE_ID, -1L)
        if (id <= 0L) return
        val appCtx = ctx.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                TaskTemplateScheduler.fire(appCtx, id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("TaskTemplateAlarm", "fire failed: ${e.javaClass.simpleName}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class TaskTemplateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val id = inputData.getLong(TaskTemplateScheduler.KEY_TEMPLATE_ID, -1L)
            if (id <= 0L) return@withContext Result.success()
            val template = AppDatabaseHolder.db(applicationContext).taskTemplateDao().byId(id)
                ?: return@withContext Result.success()
            if (!template.isEnabled) return@withContext Result.success()
            TaskTemplateEngine.executeTemplate(applicationContext, template)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("PhantomTaskTpl", "TaskTemplateWorker failed: ${e.javaClass.simpleName}")
            Result.success()
        }
    }
}
