package com.phantom.checker.ui.chat

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phantom.checker.R
import com.phantom.checker.data.TaskTemplateEntity
import com.phantom.checker.service.AppDatabaseHolder
import com.phantom.checker.service.TaskTemplateEngine
import com.phantom.checker.service.TaskTemplateScheduler
import com.phantom.checker.ui.PhantomFloatingSurface
import com.phantom.checker.ui.warning
import com.phantom.checker.util.PhantomPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale

/**
 * #633 AI 排程任務：自然語言解析（純函式，可單元測試）。
 * 支援「每天/每日、每週、每月、一次性（今天/明天/後天/下週X）」＋「HH:mm／早上八點」等常見句型。
 * 解析不到明確時間時回傳 timeResolved=false，UI 追問使用者，不得直接建立。
 */
object ScheduledTaskNlParser {
    data class Parsed(
        val name: String,
        val triggerType: String,
        val triggerTime: String,
        val fireAtMillis: Long,
        val queryKey: String,
        val customPrompt: String,
        val timeResolved: Boolean,
        val frequencyResolved: Boolean
    )

    private val TIME_REGEX = Regex("""(上午|早上|凌晨|中午|下午|晚上)?\s*(\d{1,2})\s*[:：點时時]\s*(\d{1,2})?""")
    private val HALF_REGEX = Regex("""(上午|早上|凌晨|中午|下午|晚上)?\s*(\d{1,2})\s*點半""")

    fun parse(raw: String, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Parsed {
        val text = raw.trim()
        val freq = when {
            Regex("每天|每日|daily", RegexOption.IGNORE_CASE).containsMatchIn(text) -> TaskTemplateEntity.TRIGGER_DAILY
            Regex("每週|每周|每星期|weekly", RegexOption.IGNORE_CASE).containsMatchIn(text) -> TaskTemplateEntity.TRIGGER_WEEKLY
            Regex("每月|monthly", RegexOption.IGNORE_CASE).containsMatchIn(text) -> TaskTemplateEntity.TRIGGER_MONTHLY
            Regex("一次性|一次|明天|後天|今天|下週|下周|下星期").containsMatchIn(text) -> TaskTemplateEntity.TRIGGER_ONCE
            else -> TaskTemplateEntity.TRIGGER_DAILY
        }
        val frequencyResolved = Regex("每天|每日|每週|每周|每星期|每月|一次性|明天|後天|今天|下週|下周|下星期").containsMatchIn(text)

        var hour = -1
        var minute = 0
        var meridiem: String? = null
        val half = HALF_REGEX.find(text)
        val m = if (half != null) null else TIME_REGEX.find(text)
        if (half != null) {
            meridiem = half.groupValues[1].ifBlank { null }
            hour = half.groupValues[2].toIntOrNull() ?: -1
            minute = 30
        } else if (m != null) {
            meridiem = m.groupValues[1].ifBlank { null }
            hour = m.groupValues[2].toIntOrNull() ?: -1
            minute = m.groupValues[3].toIntOrNull() ?: 0
        }
        // 口語「八點」：阿拉伯數字優先，其次中文數字
        if (hour < 0) {
            val cn = Regex("""(上午|早上|凌晨|中午|下午|晚上)?\s*([一二兩三四五六七八九十]{1,2})\s*點""").find(text)
            if (cn != null) {
                meridiem = cn.groupValues[1].ifBlank { null }
                hour = cnNumber(cn.groupValues[2])
            }
        }
        if (hour in 0..23) {
            if ((meridiem == "下午" || meridiem == "晚上") && hour in 1..11) hour += 12
            if (meridiem == "中午" && hour in 1..10) hour += 12
            if (meridiem == "凌晨" && hour == 12) hour = 0
        }
        val timeResolved = hour in 0..23
        val safeHour = if (timeResolved) hour else 9
        val triggerTime = String.format(Locale.US, "%02d:%02d", safeHour, minute.coerceIn(0, 59))

        val nowZdt = Instant.ofEpochMilli(now).atZone(zone)
        var fireAt = 0L
        if (freq == TaskTemplateEntity.TRIGGER_ONCE) {
            val baseDate = when {
                text.contains("後天") -> nowZdt.toLocalDate().plusDays(2)
                text.contains("明天") -> nowZdt.toLocalDate().plusDays(1)
                text.contains("下週") || text.contains("下周") || text.contains("下星期") ->
                    nextWeekday(nowZdt.toLocalDate(), weekdayIndex(text))
                else -> nowZdt.toLocalDate()
            }
            var zdt: ZonedDateTime = baseDate.atTime(LocalTime.of(safeHour, minute.coerceIn(0, 59))).atZone(zone)
            if (!zdt.isAfter(nowZdt)) zdt = zdt.plusDays(1)
            fireAt = zdt.toInstant().toEpochMilli()
        }

        val queryKey = when {
            Regex("未讀|訊息|摘要|inbox|message", RegexOption.IGNORE_CASE).containsMatchIn(text) ->
                TaskTemplateEntity.QUERY_MESSAGES_DIGEST
            Regex("記事|筆記|note", RegexOption.IGNORE_CASE).containsMatchIn(text) ->
                TaskTemplateEntity.QUERY_NOTES_DIGEST
            Regex("待辦|todo", RegexOption.IGNORE_CASE).containsMatchIn(text) ->
                TaskTemplateEntity.QUERY_TODOS_DIGEST
            Regex("詐騙|防詐|scam", RegexOption.IGNORE_CASE).containsMatchIn(text) ->
                TaskTemplateEntity.QUERY_ANTIFRAUD_DIGEST
            else -> TaskTemplateEntity.QUERY_AI_PROMPT
        }
        val name = text.take(40).ifBlank { "Scheduled task" }
        return Parsed(
            name = name,
            triggerType = freq,
            triggerTime = triggerTime,
            fireAtMillis = fireAt,
            queryKey = queryKey,
            customPrompt = if (queryKey == TaskTemplateEntity.QUERY_AI_PROMPT) text else "",
            timeResolved = timeResolved,
            frequencyResolved = frequencyResolved
        )
    }

    private fun weekdayIndex(text: String): Int = when {
        text.contains("一") -> 1
        text.contains("二") -> 2
        text.contains("三") -> 3
        text.contains("四") -> 4
        text.contains("五") -> 5
        text.contains("六") -> 6
        text.contains("日") || text.contains("天") -> 7
        else -> 1
    }

    /** 下週 X：以 ISO 週一為一週起點，取「下週的第一個 X」 */
    private fun nextWeekday(today: LocalDate, isoWeekday: Int): LocalDate {
        val thisMonday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val nextMonday = thisMonday.plusWeeks(1)
        return nextMonday.plusDays((isoWeekday - 1).toLong())
    }

    private fun cnNumber(raw: String): Int = when (raw) {
        "一" -> 1; "二", "兩", "两" -> 2; "三" -> 3; "四" -> 4; "五" -> 5
        "六" -> 6; "七" -> 7; "八" -> 8; "九" -> 9; "十" -> 10
        "十一" -> 11; "十二" -> 12
        else -> -1
    }
}

/**
 * #633 排程管理 sheet：清單（啟用/停用/立即執行/刪除）＋ 自然語言快速建立（先確認卡再入庫）＋ 手動建立。
 * 上限 10 個啟用中排程（對標 Gemini Scheduled Actions）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduledTasksSheet(
    onDismiss: () -> Unit,
    onShowSnackbar: (String) -> Unit
) {
    val ctx = LocalContext.current
    val appCtx = ctx.applicationContext
    val scope = rememberCoroutineScope()

    var tasks by remember { mutableStateOf<List<TaskTemplateEntity>>(emptyList()) }
    var nlText by remember { mutableStateOf("") }
    var parsed by remember { mutableStateOf<ScheduledTaskNlParser.Parsed?>(null) }
    var showManual by remember { mutableStateOf(false) }
    var manualName by remember { mutableStateOf("") }
    var manualType by remember { mutableStateOf(TaskTemplateEntity.TRIGGER_DAILY) }
    var manualQuery by remember { mutableStateOf(TaskTemplateEntity.QUERY_MESSAGES_DIGEST) }
    var manualTime by remember { mutableStateOf("09:00") }
    var manualNetwork by remember { mutableStateOf(PhantomPrefs.isScheduledTaskNetworkEnabled(appCtx)) }
    var manualAnchorWeekday by remember { mutableStateOf(1) }
    var manualAnchorMonthDay by remember { mutableStateOf("1") }
    var globalNetwork by remember { mutableStateOf(PhantomPrefs.isScheduledTaskNetworkEnabled(appCtx)) }
    val exactAllowed = remember { TaskTemplateScheduler.canScheduleExactAlarms(appCtx) }

    suspend fun reload() {
        tasks = withContext(Dispatchers.IO) {
            runCatching { AppDatabaseHolder.db(appCtx).taskTemplateDao().all() }.getOrDefault(emptyList())
        }
    }

    LaunchedEffect(Unit) { reload() }

    fun insert(entity: TaskTemplateEntity) {
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching { AppDatabaseHolder.db(appCtx).taskTemplateDao().enabledCount() }.getOrDefault(0)
            }
            if (entity.isEnabled && count >= TaskTemplateEntity.MAX_ACTIVE_TASKS) {
                onShowSnackbar(ctx.getString(R.string.schedule_limit_reached, TaskTemplateEntity.MAX_ACTIVE_TASKS))
                return@launch
            }
            withContext(Dispatchers.IO) {
                val dao = AppDatabaseHolder.db(appCtx).taskTemplateDao()
                val id = dao.insert(entity)
                dao.byId(id)?.let { TaskTemplateScheduler.scheduleOrUpdate(appCtx, it) }
            }
            parsed = null
            nlText = ""
            showManual = false
            reload()
            onShowSnackbar(ctx.getString(R.string.schedule_created))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent
    ) {
        PhantomFloatingSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 20.dp,
            contentPadding = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 620.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.schedule_sheet_title),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.schedule_active_count, tasks.count { it.isEnabled }, TaskTemplateEntity.MAX_ACTIVE_TASKS)
                    )
                }
                if (!exactAllowed) {
                    Text(
                        text = stringResource(R.string.schedule_exact_alarm_denied),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.warning
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.schedule_global_network), modifier = Modifier.weight(1f))
                    Switch(
                        checked = globalNetwork,
                        onCheckedChange = {
                            globalNetwork = it
                            PhantomPrefs.setScheduledTaskNetworkEnabled(appCtx, it)
                        }
                    )
                }
                HorizontalDivider()
                tasks.forEach { task ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(task.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = describe(task, ctx),
                                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall
                                    )
                                }
                                Switch(
                                    checked = task.isEnabled,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            if (checked && tasks.count { it.isEnabled } >= TaskTemplateEntity.MAX_ACTIVE_TASKS) {
                                                onShowSnackbar(ctx.getString(R.string.schedule_limit_reached, TaskTemplateEntity.MAX_ACTIVE_TASKS))
                                                return@launch
                                            }
                                            withContext(Dispatchers.IO) {
                                                val dao = AppDatabaseHolder.db(appCtx).taskTemplateDao()
                                                dao.setEnabled(task.id, checked)
                                                dao.byId(task.id)?.let { TaskTemplateScheduler.scheduleOrUpdate(appCtx, it) }
                                            }
                                            reload()
                                        }
                                    }
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = {
                                    scope.launch {
                                        TaskTemplateEngine.executeNow(appCtx, task.id)
                                        onShowSnackbar(ctx.getString(R.string.schedule_run_now_done))
                                    }
                                }) { Text(stringResource(R.string.schedule_run_now)) }
                                TextButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            TaskTemplateScheduler.cancel(appCtx, task.id)
                                            AppDatabaseHolder.db(appCtx).taskTemplateDao().deleteById(task.id)
                                        }
                                        reload()
                                    }
                                }) {
                                    Text(
                                        text = stringResource(R.string.common_delete),
                                        color = androidx.compose.material3.MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()
                OutlinedTextField(
                    value = nlText,
                    onValueChange = {
                        nlText = it
                        parsed = if (it.isBlank()) null else ScheduledTaskNlParser.parse(it)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.schedule_nl_label)) },
                    placeholder = { Text(stringResource(R.string.schedule_nl_hint)) }
                )
                parsed?.let { p ->
                    // 確認卡：時間／頻率／內容／聯網，使用者確認才入庫
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.schedule_confirm_title), fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.schedule_confirm_time, describe(p)))
                            Text(stringResource(R.string.schedule_confirm_content, TaskTemplateEngine.queryKeyLabel(p.queryKey)))
                            Text(
                                stringResource(
                                    R.string.schedule_confirm_network,
                                    if (globalNetwork) ctx.getString(R.string.schedule_network_on) else ctx.getString(R.string.schedule_network_off)
                                )
                            )
                            if (!p.timeResolved) {
                                Text(
                                    text = stringResource(R.string.schedule_time_unclear),
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    Button(
                        enabled = p.timeResolved,
                        onClick = {
                            insert(
                                TaskTemplateEntity(
                                    name = p.name,
                                    triggerType = p.triggerType,
                                    triggerTime = p.triggerTime,
                                    fireAtMillis = p.fireAtMillis,
                                    queryKey = p.queryKey,
                                    customPrompt = p.customPrompt,
                                    networkEnabled = globalNetwork,
                                    polishEnabled = true
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.schedule_confirm_create)) }
                }

                TextButton(onClick = { showManual = !showManual }) {
                    Text(stringResource(R.string.schedule_manual_toggle))
                }
                if (showManual) {
                    OutlinedTextField(
                        value = manualName,
                        onValueChange = { manualName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.schedule_name_label)) }
                    )
                    Text(stringResource(R.string.schedule_frequency_label))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            TaskTemplateEntity.TRIGGER_ONCE to R.string.schedule_freq_once,
                            TaskTemplateEntity.TRIGGER_DAILY to R.string.schedule_freq_daily,
                            TaskTemplateEntity.TRIGGER_WEEKLY to R.string.schedule_freq_weekly,
                            TaskTemplateEntity.TRIGGER_MONTHLY to R.string.schedule_freq_monthly
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = manualType == value,
                                onClick = { manualType = value },
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                    Text(stringResource(R.string.schedule_content_label))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            TaskTemplateEntity.QUERY_MESSAGES_DIGEST to R.string.schedule_content_messages,
                            TaskTemplateEntity.QUERY_NOTES_DIGEST to R.string.schedule_content_notes,
                            TaskTemplateEntity.QUERY_TODOS_DIGEST to R.string.schedule_content_todos,
                            TaskTemplateEntity.QUERY_ANTIFRAUD_DIGEST to R.string.schedule_content_antifraud
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = manualQuery == value,
                                onClick = { manualQuery = value },
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = manualTime,
                        onValueChange = { manualTime = it },
                        modifier = Modifier.width(140.dp),
                        label = { Text(stringResource(R.string.schedule_time_label)) },
                        singleLine = true
                    )
                    // #641 錨定日選擇器（每週星期幾／每月幾號）
                    if (manualType == TaskTemplateEntity.TRIGGER_WEEKLY) {
                        Text(stringResource(R.string.schedule_anchor_weekday))
                        val weekdayLabels = ctx.resources.getStringArray(R.array.schedule_weekdays)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            weekdayLabels.forEachIndexed { index, name ->
                                FilterChip(
                                    selected = manualAnchorWeekday == index + 1,
                                    onClick = { manualAnchorWeekday = index + 1 },
                                    label = { Text(name) }
                                )
                            }
                        }
                    }
                    if (manualType == TaskTemplateEntity.TRIGGER_MONTHLY) {
                        OutlinedTextField(
                            value = manualAnchorMonthDay,
                            onValueChange = { manualAnchorMonthDay = it.filter { c -> c.isDigit() }.take(2) },
                            modifier = Modifier.width(160.dp),
                            label = { Text(stringResource(R.string.schedule_anchor_monthday)) },
                            singleLine = true
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.schedule_per_task_network), modifier = Modifier.weight(1f))
                        Switch(checked = manualNetwork, onCheckedChange = { manualNetwork = it })
                    }
                    Button(
                        enabled = manualName.isNotBlank(),
                        onClick = {
                            insert(
                                TaskTemplateEntity(
                                    name = manualName.trim(),
                                    triggerType = manualType,
                                    triggerTime = manualTime.ifBlank { "09:00" },
                                    fireAtMillis = if (manualType == TaskTemplateEntity.TRIGGER_ONCE) {
                                        ScheduledTaskNlParser.parse(
                                            "今天 ${manualTime.ifBlank { "09:00" }}"
                                        ).fireAtMillis
                                    } else 0L,
                                    queryKey = manualQuery,
                                    networkEnabled = manualNetwork,
                                    anchorWeekday = if (manualType == TaskTemplateEntity.TRIGGER_WEEKLY) manualAnchorWeekday else 0,
                                    anchorMonthDay = if (manualType == TaskTemplateEntity.TRIGGER_MONTHLY) {
                                        (manualAnchorMonthDay.toIntOrNull() ?: 1).coerceIn(1, 31)
                                    } else 0
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.schedule_create)) }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private fun describe(task: TaskTemplateEntity, ctx: Context): String {
    val freq = when (task.triggerType) {
        TaskTemplateEntity.TRIGGER_ONCE -> {
            val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
            ctx.getString(R.string.schedule_freq_once) + " " + runCatching { fmt.format(Date(task.fireAtMillis)) }.getOrDefault("")
        }
        TaskTemplateEntity.TRIGGER_WEEKLY -> ctx.getString(R.string.schedule_freq_weekly) + " " + task.triggerTime
        TaskTemplateEntity.TRIGGER_MONTHLY -> ctx.getString(R.string.schedule_freq_monthly) + " " + task.triggerTime
        TaskTemplateEntity.TRIGGER_INTERVAL -> "${task.intervalMinutes} min"
        else -> ctx.getString(R.string.schedule_freq_daily) + " " + task.triggerTime
    }
    val content = TaskTemplateEngine.queryKeyLabel(task.queryKey)
    val net = if (task.networkEnabled) "" else " · " + ctx.getString(R.string.schedule_offline_badge)
    return "$freq · $content$net"
}

private fun describe(p: ScheduledTaskNlParser.Parsed): String {
    val freqLabel = when (p.triggerType) {
        TaskTemplateEntity.TRIGGER_ONCE -> "once"
        TaskTemplateEntity.TRIGGER_WEEKLY -> "weekly"
        TaskTemplateEntity.TRIGGER_MONTHLY -> "monthly"
        else -> "daily"
    }
    return if (p.triggerType == TaskTemplateEntity.TRIGGER_ONCE) {
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
        "$freqLabel ${runCatching { fmt.format(Date(p.fireAtMillis)) }.getOrDefault(p.triggerTime)}"
    } else {
        "$freqLabel ${p.triggerTime}"
    }
}
