package com.phantom.checker.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phantom.checker.data.MemoryEntity
import com.phantom.checker.R
import com.phantom.checker.network.AiClient
import com.phantom.checker.network.ChatMessage
import com.phantom.checker.service.AppDatabaseHolder
import com.phantom.checker.util.AiPurpose
import com.phantom.checker.util.PhantomPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * #613 聯絡人關係視圖：互動時間軸（訊息／記事待辦／AI 記憶）＋ BYOK 關係摘要（24h 快取）。
 * - 全部使用既有資料表查詢，DB schema 零變更；時間軸分頁載入（每頁 30 則訊息）。
 * - sensitive 記憶硬排除（沿用 MemoryEntity.privacyTier 閘門），僅記錄排除數量，不輸出內容。
 */
class ContactRelationshipActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.phantom.checker.util.AppLocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AiClient.init(applicationContext)
        val alias = intent.getStringExtra(EXTRA_ALIAS).orEmpty()
        val displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME).orEmpty()
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        val aliasId = intent.getLongExtra(EXTRA_ALIAS_ID, 0L)
        setContent {
            PhantomCheckTheme {
                RelationshipScreen(
                    aliasId = aliasId,
                    alias = alias,
                    displayName = displayName,
                    packageName = packageName,
                    onBack = { finish() }
                )
            }
        }
    }

    companion object {
        private const val EXTRA_ALIAS = "extra_alias"
        private const val EXTRA_DISPLAY_NAME = "extra_display_name"
        private const val EXTRA_PACKAGE_NAME = "extra_package_name"
        private const val EXTRA_ALIAS_ID = "extra_alias_id"

        fun createIntent(
            ctx: Context,
            aliasId: Long,
            alias: String,
            displayName: String,
            packageName: String?
        ): Intent = Intent(ctx, ContactRelationshipActivity::class.java).apply {
            putExtra(EXTRA_ALIAS_ID, aliasId)
            putExtra(EXTRA_ALIAS, alias)
            putExtra(EXTRA_DISPLAY_NAME, displayName)
            putExtra(EXTRA_PACKAGE_NAME, packageName.orEmpty())
        }
    }
}

private data class RelationshipEntry(
    val id: String,
    val at: Long,
    val kind: String,
    val title: String,
    val body: String
)

private const val RELATIONSHIP_PAGE_SIZE = 30
private const val SUMMARY_CACHE_MS = 24L * 60L * 60L * 1000L
private const val SUMMARY_PREFS = "phantom_relationship_summary"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RelationshipScreen(
    aliasId: Long,
    alias: String,
    displayName: String,
    packageName: String,
    onBack: () -> Unit
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val appCtx = ctx.applicationContext
    val scope = rememberCoroutineScope()
    val title = displayName.ifBlank { alias }.ifBlank { "?" }
    val names = remember(alias, displayName) {
        listOf(alias.trim(), displayName.trim()).filter { it.isNotBlank() }.distinct()
    }

    var entries by remember { mutableStateOf<List<RelationshipEntry>>(emptyList()) }
    var offset by remember { mutableStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var summary by remember { mutableStateOf<String?>(null) }
    var summaryAt by remember { mutableStateOf(0L) }
    var generating by remember { mutableStateOf(false) }
    var hasKey by remember { mutableStateOf(false) }

    fun summaryPrefs() = appCtx.getSharedPreferences(SUMMARY_PREFS, Context.MODE_PRIVATE)
    fun cacheKeySuffix() = "${aliasId}_${title.hashCode()}"

    suspend fun loadPage(reset: Boolean) {
        if (names.isEmpty()) {
            entries = emptyList()
            hasMore = false
            loading = false
            return
        }
        val db = AppDatabaseHolder.db(appCtx)
        val pageOffset = if (reset) 0 else offset
        val msgs = withContext(Dispatchers.IO) {
            db.messageDao().byContactNamesPaged(names, RELATIONSHIP_PAGE_SIZE, pageOffset)
        }
        val msgIds = msgs.map { it.id }.toSet()
        val newEntries = withContext(Dispatchers.IO) {
            val list = ArrayList<RelationshipEntry>()
            msgs.forEach { m ->
                list.add(
                    RelationshipEntry(
                        id = "message_${m.id}",
                        at = m.timestamp,
                        kind = "message",
                        title = "${m.appLabel.ifBlank { m.packageName }} · ${m.sender}",
                        body = m.content
                    )
                )
            }
            val notes = db.noteDao().all().filter { it.relatedMessageId in msgIds }.take(20)
            notes.forEach { n ->
                list.add(RelationshipEntry("note_${n.id}", n.updatedAt, "note", ctx.getString(R.string.relationship_entry_note), n.content))
            }
            val todos = db.todoDao().all().filter { it.relatedMessageId in msgIds }.take(20)
            todos.forEach { t ->
                list.add(RelationshipEntry("todo_${t.id}", t.createdAt, "todo", if (t.isDone) ctx.getString(R.string.relationship_entry_todo_done) else ctx.getString(R.string.relationship_entry_todo), t.title))
            }
            if (reset) {
                val memories = db.memoryDao().all()
                    .filter { it.status == MemoryEntity.STATUS_ACTIVE }
                    .filter { it.privacyTier != MemoryEntity.PRIVACY_SENSITIVE }
                    .filter { m -> names.any { n -> m.subject.contains(n, true) || m.content.contains(n, true) } }
                    .take(20)
                val sensitiveExcluded = db.memoryDao().all().count {
                    it.privacyTier == MemoryEntity.PRIVACY_SENSITIVE &&
                        names.any { n -> it.subject.contains(n, true) || it.content.contains(n, true) }
                }
                android.util.Log.d("PhantomRelationship", "timeline reset: entries=${msgs.size}, sensitiveExcluded=$sensitiveExcluded")
                memories.forEach { m ->
                    list.add(RelationshipEntry("memory_${m.id}", m.updatedAt, "memory", ctx.getString(R.string.relationship_entry_memory), "${m.subject}：${m.content}"))
                }
            }
            list
        }
        entries = if (reset) newEntries else entries + newEntries
        offset = pageOffset + msgs.size
        hasMore = msgs.size >= RELATIONSHIP_PAGE_SIZE
        loading = false
        loadingMore = false
    }

    LaunchedEffect(aliasId, title) {
        hasKey = AiClient.getProfileForPurpose(appCtx, AiPurpose.CHAT) != null
        val cached = summaryPrefs().getString("text_${cacheKeySuffix()}", null)
        val at = summaryPrefs().getLong("at_${cacheKeySuffix()}", 0L)
        if (!cached.isNullOrBlank() && System.currentTimeMillis() - at < SUMMARY_CACHE_MS) {
            summary = cached
            summaryAt = at
        }
        loadPage(reset = true)
    }

    fun generateSummary() {
        if (generating) return
        generating = true
        error = null
        scope.launch {
            if (!PhantomPrefs.canUseAiTodayAndIncrement(appCtx)) {
                generating = false
                error = ctx.getString(R.string.relationship_quota_exceeded)
                return@launch
            }
            val digest = entries.take(60).joinToString("\n") { e ->
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(e.at))
                "- [$day][${e.kind}] ${e.title}: ${AiClient.sanitizeForPrompt(e.body).replace("\n", " ").take(80)}"
            }
            val system = "你是私人關係摘要助手。請依使用者提供的互動時間軸，用繁體中文輸出 3～5 點 Markdown 摘要：" +
                "互動頻率與最近動態、主要話題、風險或需注意事項、建議下一步。不得捏造時間軸以外的內容。"
            val result = AiClient.chatAssistant(
                systemPrompt = system,
                history = emptyList<ChatMessage>(),
                userMessage = if (digest.isBlank()) "（尚無互動紀錄）" else digest,
                context = appCtx
            )
            result.onSuccess { outcome ->
                summary = outcome.replyText.trim()
                summaryAt = System.currentTimeMillis()
                summaryPrefs().edit()
                    .putString("text_${cacheKeySuffix()}", summary)
                    .putLong("at_${cacheKeySuffix()}", summaryAt)
                    .apply()
            }.onFailure { err ->
                PhantomPrefs.refundTodayAiUsage(appCtx)
                error = err.message ?: ctx.getString(R.string.relationship_summary_failed)
            }
            generating = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(ctx.getString(R.string.relationship_back)) }
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))

        if (hasKey) {
            Surface(shape = RoundedCornerShape(14.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ctx.getString(R.string.relationship_summary_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (summary != null) {
                            val fresh = System.currentTimeMillis() - summaryAt < SUMMARY_CACHE_MS
                            Text(
                                text = if (fresh) ctx.getString(R.string.relationship_summary_cached) else ctx.getString(R.string.relationship_summary_stale),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = summary ?: ctx.getString(R.string.relationship_summary_empty_hint),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { generateSummary() }, enabled = !generating) {
                            Text(if (summary == null) ctx.getString(R.string.relationship_summary_generate) else ctx.getString(R.string.relationship_summary_refresh))
                        }
                        if (generating) {
                            CircularProgressIndicator(modifier = Modifier.width(20.dp).height(20.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
        }

        if (loading) {
            CircularProgressIndicator()
            return@Column
        }
        if (entries.isEmpty()) {
            Text(ctx.getString(R.string.relationship_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }

        val dayFmt = remember { SimpleDateFormat("yyyy/MM/dd (EEE)", Locale.getDefault()) }
        val grouped = remember(entries) {
            entries.sortedByDescending { it.at }.groupBy { dayFmt.format(Date(it.at)) }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            grouped.forEach { (day, dayEntries) ->
                item(key = "day_$day") {
                    Text(
                        day,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(dayEntries, key = { it.id }) { e ->
                    Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                "${e.title} · ${e.kind}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(e.body, style = MaterialTheme.typography.bodySmall, maxLines = 4)
                        }
                    }
                }
            }
            if (hasMore) {
                item(key = "more") {
                    OutlinedButton(
                        onClick = {
                            if (loadingMore) return@OutlinedButton
                            loadingMore = true
                            scope.launch { loadPage(reset = false) }
                        },
                        enabled = !loadingMore,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (loadingMore) ctx.getString(R.string.relationship_loading) else ctx.getString(R.string.relationship_load_more)) }
                }
            }
        }
    }
}
