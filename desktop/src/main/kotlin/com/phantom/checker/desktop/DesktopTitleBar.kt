package com.phantom.checker.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Point
import java.awt.Window
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

/**
 * #662 D4：36dp 無邊框自訂標題列（預設開啟，外觀設定可回退系統原生標題列）：
 * - 左側：18dp 品牌點 ＋ PhantomCheck 標題 ＋ 手機即時連線狀態燈／裝置名膠囊
 * - 中央：240dp×24dp Ctrl+K 全域指令搜尋膠囊
 * - 右側：迷你通知中心開關 ＋ DND 快速鈕 ＋ Win11 風格最小化 / 最大化還原 / 關閉鈕（40dp×36dp）
 */
@Composable
fun WindowScope.DesktopTitleBar(
    windowState: WindowState,
    serverState: DesktopLinkUiState,
    settings: DesktopSettings,
    isDndActive: Boolean,
    onOpenSearchPalette: () -> Unit,
    onClickConnectionStatus: () -> Unit,
    onToggleMiniDock: () -> Unit,
    onToggleDnd: () -> Unit,
    onCloseRequest: () -> Unit,
) {
    val tokens = LocalDesktopTokens.current
    val isConnected = serverState.connState == LinkConnState.CONNECTED
    val deviceName = serverState.connectedPhones.firstOrNull()?.name.orEmpty()
    val statusDotColor = when (serverState.connState) {
        LinkConnState.CONNECTED -> tokens.safeArchived
        LinkConnState.WAITING_FOR_PHONE -> tokens.warning
        else -> tokens.textMuted
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .background(tokens.sidebarBg),
    ) {
        WindowDraggableArea(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left: brand icon + title + connection status pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(tokens.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "P",
                            color = tokens.onAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    Text(
                        text = DesktopStrings.appTitle,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(tokens.surfaceElevated)
                            .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
                            .clickable(onClick = onClickConnectionStatus)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor),
                        )
                        Text(
                            text = if (isConnected && deviceName.isNotBlank()) {
                                deviceName
                            } else if (isConnected) {
                                DesktopStrings.statusConnected
                            } else {
                                DesktopStrings.statusWaitingForPhone
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                // Center: Ctrl+K command palette pill
                Box(
                    modifier = Modifier
                        .width(240.dp)
                        .height(24.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tokens.surfaceElevated)
                        .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenSearchPalette)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = DesktopStrings.titleBarSearchHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.weight(1f))

                // Right: Mini Dock toggle + DND toggle + Win11 window controls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    TitleBarActionChip(
                        label = if (settings.miniDockEnabled) "Dock ●" else "Dock",
                        active = settings.miniDockEnabled,
                        onClick = onToggleMiniDock,
                    )
                    Spacer(Modifier.width(4.dp))
                    TitleBarActionChip(
                        label = if (isDndActive) "DND ●" else "DND",
                        active = isDndActive,
                        onClick = onToggleDnd,
                    )
                    Spacer(Modifier.width(6.dp))
                    WindowControlButton(
                        symbol = "—",
                        isClose = false,
                        onClick = { windowState.isMinimized = true },
                    )
                    WindowControlButton(
                        symbol = if (windowState.placement == WindowPlacement.Maximized) "❐" else "□",
                        isClose = false,
                        onClick = {
                            windowState.placement = if (windowState.placement == WindowPlacement.Maximized) {
                                WindowPlacement.Floating
                            } else {
                                WindowPlacement.Maximized
                            }
                        },
                    )
                    WindowControlButton(
                        symbol = "×",
                        isClose = true,
                        onClick = onCloseRequest,
                    )
                }
            }
        }
        HorizontalDivider(
            color = tokens.border,
            thickness = 1.dp,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun TitleBarActionChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalDesktopTokens.current
    Box(
        modifier = Modifier
            .height(22.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) tokens.selectedBg else Color.Transparent)
            .border(1.dp, if (active) tokens.accent.copy(alpha = 0.45f) else tokens.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) tokens.accentText else tokens.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun WindowControlButton(
    symbol: String,
    isClose: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bgColor = when {
        isClose && hovered -> Color(0xFFC42B1C)
        hovered -> tokens.hoverOverlay
        else -> Color.Transparent
    }
    val fgColor = when {
        isClose && hovered -> Color.White
        else -> tokens.textPrimary
    }
    Box(
        modifier = Modifier
            .width(40.dp)
            .height(36.dp)
            .hoverable(interactionSource)
            .background(bgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            color = fgColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * Installs 5px edge drag-to-resize on undecorated AWT desktop windows while respecting minimumSize.
 */
fun installBorderlessResizeSupport(window: Window, minSize: Dimension = Dimension(880, 560)) {
    val border = 6
    var dragEdge = 0
    var startScreen: Point? = null
    var startBounds = window.bounds

    val listener = object : MouseAdapter() {
        private fun computeEdge(e: MouseEvent): Int {
            var edge = 0
            if (e.x < border) edge = edge or 1 // W
            if (e.x >= window.width - border) edge = edge or 2 // E
            if (e.y < border) edge = edge or 4 // N
            if (e.y >= window.height - border) edge = edge or 8 // S
            return edge
        }

        private fun cursorForEdge(edge: Int): Int = when (edge) {
            1 -> Cursor.W_RESIZE_CURSOR
            2 -> Cursor.E_RESIZE_CURSOR
            4 -> Cursor.N_RESIZE_CURSOR
            8 -> Cursor.S_RESIZE_CURSOR
            5 -> Cursor.NW_RESIZE_CURSOR
            6 -> Cursor.NE_RESIZE_CURSOR
            9 -> Cursor.SW_RESIZE_CURSOR
            10 -> Cursor.SE_RESIZE_CURSOR
            else -> Cursor.DEFAULT_CURSOR
        }

        override fun mouseMoved(e: MouseEvent) {
            window.cursor = Cursor.getPredefinedCursor(cursorForEdge(computeEdge(e)))
        }

        override fun mousePressed(e: MouseEvent) {
            dragEdge = computeEdge(e)
            if (dragEdge != 0) {
                startScreen = e.locationOnScreen
                startBounds = window.bounds
            }
        }

        override fun mouseReleased(e: MouseEvent) {
            dragEdge = 0
            startScreen = null
        }

        override fun mouseDragged(e: MouseEvent) {
            val origin = startScreen ?: return
            if (dragEdge == 0) return
            val dx = e.xOnScreen - origin.x
            val dy = e.yOnScreen - origin.y
            var nx = startBounds.x
            var ny = startBounds.y
            var nw = startBounds.width
            var nh = startBounds.height
            if ((dragEdge and 2) != 0) nw = (startBounds.width + dx).coerceAtLeast(minSize.width)
            if ((dragEdge and 8) != 0) nh = (startBounds.height + dy).coerceAtLeast(minSize.height)
            if ((dragEdge and 1) != 0) {
                val candW = (startBounds.width - dx).coerceAtLeast(minSize.width)
                nx = startBounds.x + (startBounds.width - candW)
                nw = candW
            }
            if ((dragEdge and 4) != 0) {
                val candH = (startBounds.height - dy).coerceAtLeast(minSize.height)
                ny = startBounds.y + (startBounds.height - candH)
                nh = candH
            }
            window.setBounds(nx, ny, nw, nh)
        }
    }
    window.addMouseListener(listener)
    window.addMouseMotionListener(listener)
}
