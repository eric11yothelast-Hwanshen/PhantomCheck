package com.phantom.checker.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import com.phantom.checker.shared.LinkMsgType
import com.phantom.checker.shared.MessageSummaryDto
import com.phantom.checker.shared.TodoItemDto
import com.phantom.checker.shared.TodosListReq
import com.phantom.checker.shared.TodosListRes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val WIDGET_GSON = com.google.gson.Gson()

/**
 * #615 桌面 widget 小卡（今日待辦＋未讀摘要＋電量/連線）：
 * - 約 220×140dp、always-on-top、不搶焦點（focusable=false）。
 * - 位置記憶沿用 #611 OrbPositionStore 的 per-device JSON 介面（persistTo／resolveFrom），不另造一套。
 * - 資料全部走既有同步狀態（TODOS_LIST 一次性查詢、DEVICE_STATUS、最新訊息快取）；離線誠實顯示。
 */
@Composable
fun DesktopWidgetCardWindow(
    settings: DesktopSettings,
    server: DesktopLinkServer
) {
    if (!settings.desktopWidgetCardEnabled) return

    val tokens = remember(
        settings.surfaceOpacity,
        settings.bgScrimAlpha,
        settings.highContrastText,
        settings.bgTheme,
        settings.lightTheme,
        settings.accentPreset,
        settings.customAccentHex,
        settings.messageCardCornerDp
    ) { DesktopThemeTokens.from(settings) }
    val accentColor = tokens.accent

    val serverState by server.state.collectAsState()
    val phoneStatus by DesktopDeviceStatusHolder.status.collectAsState()
    val latestMessage by DesktopHoverDataHolder.latestMessage.collectAsState()

    val cardWDp = 220
    val cardHDp = 148
    val saved = remember { OrbPositionStore.resolveFrom(settings.desktopWidgetCardPositions) }
    val initialBounds = remember { primaryWorkAreaBounds() }
    val startX = saved?.first?.coerceIn(initialBounds.x, (initialBounds.x + initialBounds.width - cardWDp).coerceAtLeast(initialBounds.x))
        ?: (initialBounds.x + initialBounds.width - cardWDp - 24)
    val startY = saved?.second?.coerceIn(initialBounds.y, (initialBounds.y + initialBounds.height - cardHDp).coerceAtLeast(initialBounds.y))
        ?: (initialBounds.y + initialBounds.height - cardHDp - 120)

    var posX by remember { mutableIntStateOf(startX) }
    var posY by remember { mutableIntStateOf(startY) }
    var pinned by remember { mutableStateOf(true) }

    val windowState = rememberWindowState(
        position = DesktopScreenMetrics.toWindowPosition(posX, posY),
        size = DpSize(cardWDp.dp, cardHDp.dp)
    )

    var todos by remember { mutableStateOf<List<TodoItemDto>>(emptyList()) }
    var todosLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(serverState.connectedPhones.size, settings.desktopWidgetCardEnabled) {
        if (serverState.connectedPhones.isEmpty()) {
            todos = emptyList()
            todosLoaded = false
            return@LaunchedEffect
        }
        val reqId = UUID.randomUUID().toString()
        if (!server.sendCommand(LinkMsgType.TODOS_LIST, reqId, TodosListReq())) return@LaunchedEffect
        val env = withTimeoutOrNull(5_000L) {
            server.events.first { it.reqId == reqId && it.type == LinkMsgType.TODOS_LIST_RES }
        } ?: return@LaunchedEffect
        val res = runCatching {
            WIDGET_GSON.fromJson(env.payloadJson, TodosListRes::class.java)
        }.getOrNull() ?: return@LaunchedEffect
        todos = res.items
        todosLoaded = true
    }

    val nowMs = System.currentTimeMillis()
    val pending = todos.filter { !it.isDone }
    val overdue = pending.filter { it.dueAt in 1..nowMs }
    val upcoming = pending.filter { it.dueAt > nowMs }
    val topTodos = (overdue.sortedBy { it.dueAt } + upcoming.sortedBy { it.dueAt }).take(3)
    val online = serverState.connectedPhones.isNotEmpty()
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Window(
        onCloseRequest = { DesktopSettingsStore.update { it.copy(desktopWidgetCardEnabled = false) } },
        state = windowState,
        undecorated = true,
        transparent = true,
        resizable = false,
        // #615 不搶焦點（純資訊卡；釘選僅影響 alwaysOnTop）
        focusable = false,
        alwaysOnTop = pinned,
        title = DesktopStrings.widgetCardTitle
    ) {
        ProvideDesktopTheme(settings) {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    surface = tokens.surface,
                    primary = accentColor,
                    onSurface = tokens.textPrimary
                )
            ) {
                val density = LocalDensity.current
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tokens.popupBg)
                        .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragEnd = {
                                    DesktopSettingsStore.update {
                                        it.copy(
                                            desktopWidgetCardPositions = OrbPositionStore.persistTo(
                                                it.desktopWidgetCardPositions,
                                                posX,
                                                posY,
                                                cardWDp
                                            )
                                        )
                                    }
                                }
                            ) { change, drag ->
                                change.consume()
                                val dx = (drag.x / density.density).toInt()
                                val dy = (drag.y / density.density).toInt()
                                val clamped = clampToAllMonitors(posX + dx, posY + dy, cardWDp, cardHDp)
                                posX = clamped.first
                                posY = clamped.second
                                windowState.position = DesktopScreenMetrics.toWindowPosition(posX, posY)
                            }
                        },
                    color = androidx.compose.ui.graphics.Color.Transparent
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = DesktopStrings.widgetCardTitle,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (overdue.isNotEmpty()) "${overdue.size}" else "${pending.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (overdue.isNotEmpty()) tokens.error else tokens.textMuted
                            )
                            Text(
                                text = if (pinned) "📌" else "📍",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .pointerInput(Unit) {
                                        detectTapGestures {
                                            pinned = !pinned
                                        }
                                    }
                            )
                            Text(
                                text = "✕",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .pointerInput(Unit) {
                                        detectTapGestures {
                                            DesktopSettingsStore.update { it.copy(desktopWidgetCardEnabled = false) }
                                        }
                                    }
                            )
                        }

                        if (!online) {
                            Text(
                                text = DesktopStrings.widgetCardOffline,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textMuted
                            )
                        } else if (topTodos.isEmpty()) {
                            Text(
                                text = if (todosLoaded) DesktopStrings.widgetCardNoTodos else DesktopStrings.widgetCardLoading,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textMuted
                            )
                        } else {
                            topTodos.forEach { todo ->
                                val overdueItem = todo.dueAt in 1..nowMs
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "•",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (overdueItem) tokens.error else tokens.accentText
                                    )
                                    Text(
                                        text = todo.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (overdueItem) tokens.error else tokens.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (todo.dueAt > 0L) {
                                        Text(
                                            text = timeFmt.format(Date(todo.dueAt)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.textMuted
                                        )
                                    }
                                }
                            }
                        }

                        Box(modifier = Modifier.fillMaxWidth().background(tokens.border).padding(horizontal = 0.dp, vertical = 0.5.dp))

                        val latest: MessageSummaryDto? = latestMessage
                        Text(
                            text = when {
                                !online -> DesktopStrings.widgetCardOfflineShort
                                latest == null -> DesktopStrings.widgetCardNoUnread
                                else -> "${latest.sender}: ${latest.preview.take(30)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = if (online) DesktopStrings.widgetCardConnected else DesktopStrings.widgetCardDisconnected,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (online) tokens.success else tokens.textMuted
                            )
                            Text(
                                text = phoneStatus?.let { "${it.batteryLevel}%${if (it.isCharging) " ⚡" else ""}" }
                                    ?: "--%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}
