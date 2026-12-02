package com.phantom.checker.desktop

import com.google.gson.Gson
import com.phantom.checker.shared.ChatBubbleDto
import com.phantom.checker.shared.ChatContextFetchReq
import com.phantom.checker.shared.ChatContextFetchRes
import com.phantom.checker.shared.ChatContextItemDto
import com.phantom.checker.shared.ChatHistoryReq
import com.phantom.checker.shared.ChatHistoryRes
import com.phantom.checker.shared.ChatReplyRes
import com.phantom.checker.shared.ChatSendReq
import com.phantom.checker.shared.ChatSessionDeleteReq
import com.phantom.checker.shared.ChatSessionDeleteRes
import com.phantom.checker.shared.ChatSessionNewRes
import com.phantom.checker.shared.ChatSessionSummaryDto
import com.phantom.checker.shared.ChatSessionsChangedPush
import com.phantom.checker.shared.ChatSessionsListRes
import com.phantom.checker.shared.ChatSendCancelReq
import com.phantom.checker.shared.ChatStreamChunkPush
import com.phantom.checker.shared.ChatStreamEndPush
import com.phantom.checker.shared.LinkEnvelope
import com.phantom.checker.shared.LinkMsgType
import com.phantom.checker.shared.QuotePromptTemplate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * #598 桌面端聊天單一真實來源（`DesktopDeviceStatusHolder` 既有單例慣例）：
 * - 主視窗 ChatPage 與懸浮球 mini chat 共用同一份 sessions / sessionId / bubbles / sending，
 *   全桌面端僅由本 holder 的單一 `server.events` collector 消費 CHAT_* 事件，
 *   徹底消除兩處 collector 互相劫走視圖與 sending 旗標污染。
 * - sessionId = 0 代表「未選取／新對話待建立」（語義比照手機 currentSessionId = null）。
 * - 切換會話或送出前會取消前一筆逾時 job，避免舊 job 誤清 sending。
 */
object DesktopChatState {
    private const val MAX_CACHED_CHAT_BUBBLES = 120
    private const val REPLY_TIMEOUT_MS = 130_000L

    private val gson = Gson()

    private val _sessions = MutableStateFlow<List<ChatSessionSummaryDto>>(emptyList())
    val sessions: StateFlow<List<ChatSessionSummaryDto>> = _sessions.asStateFlow()

    private val _sessionId = MutableStateFlow(0L)
    val sessionId: StateFlow<Long> = _sessionId.asStateFlow()

    private val _bubbles = MutableStateFlow<List<ChatBubbleDto>>(emptyList())
    val bubbles: StateFlow<List<ChatBubbleDto>> = _bubbles.asStateFlow()

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    // ---- #612 串流輸出（打字機漸出；主視窗 Chat 頁與 orb mini chat 共用） ----
    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()
    private var activeSendReqId: String? = null

    /** 一次性錯誤回饋（送出失敗／逾時／手機端錯誤碼），由 UI 消費後呼叫 [clearFeedback] */
    private val _lastErrorFeedback = MutableStateFlow<String?>(null)
    val lastErrorFeedback: StateFlow<String?> = _lastErrorFeedback.asStateFlow()

    // ---- #608 引用至 AI 對話（主視窗 Chat 頁與 orb mini chat 共用） ----
    private val _pendingQuotes = MutableStateFlow<List<ChatContextItemDto>>(emptyList())
    val pendingQuotes: StateFlow<List<ChatContextItemDto>> = _pendingQuotes.asStateFlow()

    private val _quoteContexts = MutableStateFlow<Map<Long, ChatContextItemDto>>(emptyMap())
    val quoteContexts: StateFlow<Map<Long, ChatContextItemDto>> = _quoteContexts.asStateFlow()

    private val _replayQuote = MutableStateFlow<ChatContextItemDto?>(null)
    val replayQuote: StateFlow<ChatContextItemDto?> = _replayQuote.asStateFlow()

    private var pendingReplayId: Long? = null

    private var appScope: CoroutineScope? = null
    private var server: DesktopLinkServer? = null
    private var collectorJob: Job? = null
    private var timeoutJob: Job? = null
    private var refreshJob: Job? = null

    /** 「＋新對話」後尚未由手機建立 session（sessionId 仍為 0）；此時收到會話列表不自動接管第一個會話 */
    private var pendingNewSession = false

    fun startCollector(scope: CoroutineScope, linkServer: DesktopLinkServer) {
        appScope = scope
        server = linkServer
        if (collectorJob?.isActive == true) return
        collectorJob = scope.launch {
            linkServer.events.collect { env -> handleEvent(env) }
        }
    }

    fun clearFeedback() {
        _lastErrorFeedback.value = null
    }

    fun requestSessions() {
        launchSend(LinkMsgType.CHAT_SESSIONS_LIST, emptyMap<String, String>())
    }

    fun requestHistory(id: Long) {
        if (id <= 0L) return
        launchSend(LinkMsgType.CHAT_HISTORY, ChatHistoryReq(sessionId = id))
    }

    /** 切換會話：清空當前 bubbles 並向手機要歷史；同時取消前一筆逾時 job */
    fun selectSession(id: Long) {
        timeoutJob?.cancel()
        timeoutJob = null
        pendingNewSession = false
        _sessionId.value = id
        _bubbles.value = emptyList()
        _sending.value = false
        _streamingText.value = ""
        activeSendReqId = null
        _pendingQuotes.value = emptyList()
        requestHistory(id)
    }

    /** 「＋新對話」：延遲建立，首則訊息由手機建 session（ChatReplyRes.sessionId 回來後 adopt） */
    fun startNewSession() {
        timeoutJob?.cancel()
        timeoutJob = null
        _sessionId.value = 0L
        _bubbles.value = emptyList()
        _sending.value = false
        _streamingText.value = ""
        activeSendReqId = null
        _lastErrorFeedback.value = null
        _pendingQuotes.value = emptyList()
        pendingNewSession = true
    }

    fun deleteSession(id: Long) {
        if (id <= 0L) return
        launchSend(LinkMsgType.CHAT_SESSION_DELETE, ChatSessionDeleteReq(sessionId = id))
    }

    /** 送出訊息（optimistic user bubble；130s 逾時；失敗或斷線回饋保留既有錯誤 bubble 行為） */
    suspend fun send(rawText: String, imageDataUri: String? = null): Boolean {
        val text = rawText.trim()
        if (text.isBlank() || _sending.value) return false
        val link = server ?: return false
        val targetId = _sessionId.value
        val quoteIds = _pendingQuotes.value
            .map { it.id }
            .filter { it > 0L }
            .distinct()
            .take(QuotePromptTemplate.MAX_QUOTES)
        val ok = link.sendCommand(
            LinkMsgType.CHAT_SEND,
            UUID.randomUUID().toString().also { activeSendReqId = it },
            ChatSendReq(
                text = text,
                sessionId = targetId,
                referencedMessageIds = quoteIds,
                imageDataUri = imageDataUri.orEmpty()
            )
        )
        if (!ok) {
            appendBubble(assistantErrorBubble(DesktopStrings.commandNotSentDisconnected))
            _lastErrorFeedback.value = DesktopStrings.commandNotSentDisconnected
            return false
        }
        _sending.value = true
        _streamingText.value = ""
        val now = System.currentTimeMillis()
        appendBubble(
            ChatBubbleDto(
                now, "user", text, now,
                referencedMessageIds = quoteIds,
                imageDataUri = imageDataUri.orEmpty()
            )
        )
        _pendingQuotes.value = emptyList()
        timeoutJob?.cancel()
        timeoutJob = appScope?.launch {
            delay(REPLY_TIMEOUT_MS)
            if (_sending.value) {
                _sending.value = false
                _lastErrorFeedback.value = DesktopStrings.chatTimeoutError
            }
        }
        return true
    }

    // ---- #608 引用 chips 操作 ----
    /** 加入一則引用（重複視為已存在；上限 MAX_QUOTES，超出以提示回饋） */
    fun addPendingQuote(item: ChatContextItemDto) {
        if (item.id <= 0L) return
        val current = _pendingQuotes.value
        if (current.any { it.id == item.id }) return
        if (current.size >= QuotePromptTemplate.MAX_QUOTES) {
            _lastErrorFeedback.value = DesktopStrings.chatQuoteLimitReached
            return
        }
        _pendingQuotes.value = current + item
        _quoteContexts.value = _quoteContexts.value + (item.id to item)
    }

    fun removePendingQuote(id: Long) {
        _pendingQuotes.value = _pendingQuotes.value.filterNot { it.id == id }
    }

    fun clearPendingQuotes() {
        _pendingQuotes.value = emptyList()
    }

    /** 點擊氣泡引用 chip：已有快取直接開回放卡，否則經 CHAT_CONTEXT_FETCH 拉取 */
    fun showQuoteReplay(id: Long) {
        if (id <= 0L) return
        _quoteContexts.value[id]?.let {
            _replayQuote.value = it
            return
        }
        pendingReplayId = id
        val link = server ?: return
        val scope = appScope ?: return
        scope.launch {
            link.sendCommand(
                LinkMsgType.CHAT_CONTEXT_FETCH,
                UUID.randomUUID().toString(),
                ChatContextFetchReq(ids = listOf(id))
            )
        }
    }

    fun dismissQuoteReplay() {
        _replayQuote.value = null
    }

    /** #612 中斷目前串流（送 CHAT_SEND_CANCEL；手機會保存已收部分並註記） */
    fun cancelStreaming() {
        val reqId = activeSendReqId ?: return
        launchSend(LinkMsgType.CHAT_SEND_CANCEL, ChatSendCancelReq(requestId = reqId))
    }

    /** 斷線或 ERROR/TIMEOUT 時結束送出中狀態（保留既有逾時錯誤提示行為） */
    fun abortPendingReply(showTimeoutFeedback: Boolean) {
        timeoutJob?.cancel()
        timeoutJob = null
        if (_sending.value) {
            _sending.value = false
            if (showTimeoutFeedback) _lastErrorFeedback.value = DesktopStrings.chatTimeoutError
        }
    }

    private fun handleEvent(env: LinkEnvelope) {
        when (env.type) {
            LinkMsgType.CHAT_SESSIONS_LIST_RES -> {
                val res = runCatching { gson.fromJson(env.payloadJson, ChatSessionsListRes::class.java) }.getOrNull() ?: return
                applySessions(res.sessions)
            }

            LinkMsgType.CHAT_SESSION_NEW_RES -> {
                val res = runCatching { gson.fromJson(env.payloadJson, ChatSessionNewRes::class.java) }.getOrNull() ?: return
                val created = res.session
                if (res.ok && created != null) {
                    pendingNewSession = false
                    _sessionId.value = created.id
                    _bubbles.value = emptyList()
                    _sessions.value = listOf(created) + _sessions.value.filterNot { it.id == created.id }
                } else if (!res.ok) {
                    _lastErrorFeedback.value = res.errorMessage
                }
            }

            LinkMsgType.CHAT_HISTORY_RES -> {
                val res = runCatching { gson.fromJson(env.payloadJson, ChatHistoryRes::class.java) }.getOrNull() ?: return
                val current = _sessionId.value
                // #598 A3 只套用到當前視圖，避免另一邊切會話時劫走本視圖
                if (current == 0L || res.sessionId == current) {
                    if (res.sessionId > 0L) _sessionId.value = res.sessionId
                    _bubbles.value = res.messages.takeLast(MAX_CACHED_CHAT_BUBBLES)
                }
            }

            LinkMsgType.CHAT_REPLY -> {
                val res = runCatching { gson.fromJson(env.payloadJson, ChatReplyRes::class.java) }.getOrNull() ?: return
                timeoutJob?.cancel()
                timeoutJob = null
                _sending.value = false
                _streamingText.value = ""
                activeSendReqId = null
                val current = _sessionId.value
                // 非當前會話的回覆（含新對話 adopt 前的 0）只刷新列表，不注入當前視圖
                if (current != 0L && res.sessionId > 0L && res.sessionId != current) {
                    requestSessions()
                    return
                }
                if (res.sessionId > 0L) {
                    pendingNewSession = false
                    _sessionId.value = res.sessionId
                }
                if (res.ok) {
                    val now = System.currentTimeMillis()
                    // #612 STREAM_END 可能已先落地最終氣泡：同內容不重複追加
                    val last = _bubbles.value.lastOrNull()
                    if (!(last?.role == "assistant" && last.content == res.content)) {
                        appendBubble(ChatBubbleDto(now, "assistant", res.content, now))
                    }
                    // 新對話首則回覆要讓列表立刻出現該會話
                    refreshJob?.cancel()
                    refreshJob = appScope?.launch { delay(150L); requestSessions() }
                } else {
                    _lastErrorFeedback.value = "${res.errorCode}: ${res.errorMessage}"
                    appendBubble(assistantErrorBubble("${res.errorCode}: ${res.errorMessage}"))
                }
            }

            // #612 串流增量／結束（#681 C1 補齊會話隔離，與 CHAT_REPLY 一致）
            LinkMsgType.CHAT_STREAM_CHUNK -> {
                val push = runCatching { gson.fromJson(env.payloadJson, ChatStreamChunkPush::class.java) }.getOrNull() ?: return
                val current = _sessionId.value
                if (current != 0L && push.sessionId > 0L && push.sessionId != current) return
                if (push.sessionId > 0L) {
                    pendingNewSession = false
                    _sessionId.value = push.sessionId
                }
                _streamingText.value = _streamingText.value + push.delta
            }

            LinkMsgType.CHAT_STREAM_END -> {
                val push = runCatching { gson.fromJson(env.payloadJson, ChatStreamEndPush::class.java) }.getOrNull() ?: return
                val current = _sessionId.value
                if (current != 0L && push.sessionId > 0L && push.sessionId != current) return
                _streamingText.value = ""
                if (push.content.isNotBlank()) {
                    val last = _bubbles.value.lastOrNull()
                    if (!(last?.role == "assistant" && last.content == push.content)) {
                        appendBubble(assistantBubble(push.content))
                    }
                }
            }

            LinkMsgType.CHAT_SESSION_DELETE_RES -> {
                val res = runCatching { gson.fromJson(env.payloadJson, ChatSessionDeleteRes::class.java) }.getOrNull() ?: return
                if (res.ok) {
                    requestSessions()
                } else {
                    _lastErrorFeedback.value = res.errorMessage
                }
            }

            LinkMsgType.CHAT_SESSIONS_CHANGED -> {
                val push = runCatching { gson.fromJson(env.payloadJson, ChatSessionsChangedPush::class.java) }.getOrNull() ?: return
                // #598 B5 事件驅動：列表刷新；當前會話有新活動則補抓歷史（零輪詢）
                requestSessions()
                if (push.sessionId > 0L && push.sessionId == _sessionId.value) {
                    requestHistory(push.sessionId)
                }
            }

            // #608 引用回放卡內容：補快取，若為使用者當下點擊的 chip 則直接開啟回放卡
            LinkMsgType.CHAT_CONTEXT_FETCH_RES -> {
                val res = runCatching { gson.fromJson(env.payloadJson, ChatContextFetchRes::class.java) }.getOrNull() ?: return
                if (res.items.isNotEmpty()) {
                    _quoteContexts.value = _quoteContexts.value + res.items.associateBy { it.id }
                }
                val wanted = pendingReplayId
                if (wanted != null) {
                    pendingReplayId = null
                    val item = res.items.firstOrNull { it.id == wanted } ?: _quoteContexts.value[wanted]
                    if (item != null) {
                        _replayQuote.value = item
                    } else {
                        _lastErrorFeedback.value = DesktopStrings.chatQuoteMissing
                    }
                }
            }

            LinkMsgType.ERROR -> {
                // 拉取超時等錯誤：結束回放等待，避免 chip 永久無反應
                pendingReplayId = null
            }
        }
    }

    private fun applySessions(list: List<ChatSessionSummaryDto>) {
        _sessions.value = list
        val current = _sessionId.value
        when {
            current > 0L && list.any { it.id == current } -> Unit
            current > 0L -> {
                // 當前會話已被手機刪除：fallback 到列表第一個，否則回到空白新對話狀態
                val fallback = list.firstOrNull()?.id ?: 0L
                _sessionId.value = fallback
                _bubbles.value = emptyList()
                if (fallback > 0L) {
                    pendingNewSession = false
                    requestHistory(fallback)
                } else {
                    pendingNewSession = true
                }
            }
            !pendingNewSession && list.isNotEmpty() -> {
                // 初次開啟（尚未點「＋新對話」）延續最後一次會話，維持既有使用體驗
                _sessionId.value = list.first().id
                requestHistory(list.first().id)
            }
        }
    }

    private fun appendBubble(bubble: ChatBubbleDto) {
        _bubbles.value = (_bubbles.value + bubble).takeLast(MAX_CACHED_CHAT_BUBBLES)
    }

    private fun assistantErrorBubble(content: String): ChatBubbleDto {
        val now = System.currentTimeMillis()
        return ChatBubbleDto(now, "assistant", content, now)
    }

    private fun assistantBubble(content: String): ChatBubbleDto {
        val now = System.currentTimeMillis()
        return ChatBubbleDto(now, "assistant", content, now)
    }

    private fun launchSend(type: String, payload: Any) {
        val link = server ?: return
        val scope = appScope ?: return
        scope.launch {
            link.sendCommand(type, UUID.randomUUID().toString(), payload)
        }
    }
}
