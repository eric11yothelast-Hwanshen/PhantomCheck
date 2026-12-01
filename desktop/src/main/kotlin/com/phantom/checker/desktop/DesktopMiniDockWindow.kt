package com.phantom.checker.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.phantom.checker.shared.LinkMsgType
import com.phantom.checker.shared.QuickReplySendReq
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.GraphicsEnvironment
import java.util.UUID

/**
 * #662 迷你通知中心（Compact Mini-Mode）：
 * - 收合態：貼齊主螢幕右緣 12dp × 128dp 窄條（focusable = false、零動畫、閒置 CPU = 0%）
 * - 懸停進入（120ms 防誤觸）展開為 340dp × 440dp Layer 2 磨砂浮窗，顯示最新 6 則通知並支援內嵌 Quick Reply
 * - 滑鼠移開（350ms 延遲）自動收合；釘選或輸入回覆時暫停自動收合
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DesktopMiniDockWindow(
    settings: DesktopSettings,
    server: DesktopLinkServer,
    onOpenMainWindow: () -> Unit,
) {
    if (!settings.miniDockEnabled) return

    val unreadCount by DesktopNotificationBus.floatingUnreadBadge.collectAsState()
    val latestToast by DesktopNotificationBus.latestToast.collectAsState()
    val recentItems = remember { mutableStateListOf<MirrorNotificationEvent>() }

    LaunchedEffect(latestToast) {
        val ev = latestToast ?: return@LaunchedEffect
        recentItems.removeAll { it.packageName == ev.packageName && it.sender == ev.sender && it.timestamp == ev.timestamp }
        recentItems.add(0, ev)
        while (recentItems.size > 6) recentItems.removeAt(recentItems.lastIndex)
    }

    var isExpanded by remember { mutableStateOf(false) }
    var isPinned by remember { mutableStateOf(false) }
    var activeReplyIndex by remember { mutableStateOf<Int?>(null) }
    var replyDraft by remember { mutableStateOf("") }
    var hoverJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    val screenBounds = remember {
        runCatching { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
            .getOrElse { java.awt.Rectangle(0, 0, 1440, 900) }
    }
    val dockW = if (isExpanded) 340 else 12
    val dockH = if (isExpanded) 440 else 128
    val dockX = (screenBounds.x + screenBounds.width - dockW).coerceAtLeast(0)
    val dockY = (screenBounds.y + (screenBounds.height - dockH) / 2).coerceAtLeast(0)

    val dockWindowState = rememberWindowState(
        position = WindowPosition(dockX.dp, dockY.dp),
        size = DpSize(dockW.dp, dockH.dp),
    )
    LaunchedEffect(dockW, dockH, dockX, dockY) {
        dockWindowState.size = DpSize(dockW.dp, dockH.dp)
        dockWindowState.position = WindowPosition(dockX.dp, dockY.dp)
    }

    Window(
        onCloseRequest = { DesktopSettingsStore.update { it.copy(miniDockEnabled = false) } },
        state = dockWindowState,
        undecorated = true,
        transparent = true,
        alwaysOnTop = true,
        resizable = false,
        focusable = isExpanded,
        title = DesktopStrings.miniDockTitle,
    ) {
        ProvideDesktopTheme(settings) {
            val tokens = LocalDesktopTokens.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onPointerEvent(PointerEventType.Enter) {
                        hoverJob?.cancel()
                        if (!isExpanded) {
                            hoverJob = scope.launch {
                                delay(120L)
                                isExpanded = true
                            }
                        }
                    }
                    .onPointerEvent(PointerEventType.Exit) {
                        if (!isPinned && activeReplyIndex == null) {
                            hoverJob?.cancel()
                            hoverJob = scope.launch {
                                delay(350L)
                                isExpanded = false
                            }
                        }
                    },
            ) {
                if (!isExpanded) {
                    // Collapsed 12dp x 128dp edge handle (zero animations, 0% idle CPU)
                    val stripShape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(stripShape)
                            .background(tokens.popupBg)
                            .border(1.dp, tokens.border, stripShape),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        if (unreadCount > 0 || recentItems.isNotEmpty()) {
                            val hasRisk = recentItems.any { it.riskLabel == "scam" || it.riskLabel == "suspicious" }
                            Box(
                                modifier = Modifier
                                    .padding(top = 12.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (hasRisk) tokens.riskAlert else tokens.pendingReply),
                            )
                        }
                    }
                } else {
                    // Expanded 340dp x 440dp Layer 2 floating glass notification dock
                    GlassCard(
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                        cornerDp = 16.dp,
                        tier = DesktopGlassTier.FLOATING,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = DesktopStrings.miniDockTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = tokens.textPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (unreadCount > 0) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(tokens.pendingReplyContainer)
                                                .padding(horizontal = 6.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = unreadCount.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.pendingReply,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { isPinned = !isPinned }) {
                                        Text(
                                            text = if (isPinned) "📌" else DesktopStrings.miniDockPin,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                    TextButton(onClick = onOpenMainWindow) {
                                        Text(
                                            text = DesktopStrings.miniDockOpenMain,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                            }

                            if (recentItems.isEmpty()) {
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = DesktopStrings.miniDockEmpty,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.textMuted,
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(recentItems.indices.toList(), key = { idx -> "dock_$idx" }) { idx ->
                                        val ev = recentItems[idx]
                                        val replying = activeReplyIndex == idx
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(tokens.surfaceElevated)
                                                .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
                                                .clickable {
                                                    activeReplyIndex = if (replying) null else idx
                                                    replyDraft = ""
                                                }
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = ev.sender.ifBlank { ev.appLabel },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = tokens.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = ev.appLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = tokens.textMuted,
                                                    maxLines = 1,
                                                )
                                            }
                                            Text(
                                                text = ev.preview,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (replying) {
                                                Spacer(Modifier.height(4.dp))
                                                OutlinedTextField(
                                                    value = replyDraft,
                                                    onValueChange = { replyDraft = it },
                                                    singleLine = true,
                                                    placeholder = {
                                                        Text(
                                                            DesktopStrings.miniDockReplyPlaceholder,
                                                            style = MaterialTheme.typography.labelSmall,
                                                        )
                                                    },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .onPreviewKeyEvent { keyEvent ->
                                                            if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Enter) {
                                                                val txt = replyDraft.trim()
                                                                if (txt.isNotEmpty()) {
                                                                    val reqId = UUID.randomUUID().toString()
                                                                    scope.launch {
                                                                        server.sendCommand(
                                                                            LinkMsgType.QUICK_REPLY_SEND,
                                                                            reqId,
                                                                            QuickReplySendReq(
                                                                                packageName = ev.packageName,
                                                                                sender = ev.sender,
                                                                                conversationKey = ev.conversationKey,
                                                                                text = txt,
                                                                            )
                                                                        )
                                                                    }
                                                                    replyDraft = ""
                                                                    activeReplyIndex = null
                                                                }
                                                                true
                                                            } else {
                                                                false
                                                            }
                                                        },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
