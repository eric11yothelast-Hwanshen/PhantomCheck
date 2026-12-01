package com.phantom.checker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phantom.checker.R
import com.phantom.checker.service.DesktopLinkClient
import com.phantom.checker.service.PhoneLinkConnState
import com.phantom.checker.ui.LinkDevicesIcon
import com.phantom.checker.ui.LocalHighContrast
import com.phantom.checker.ui.MemoryIcon
import com.phantom.checker.ui.PhantomHapticPattern
import com.phantom.checker.ui.components.GlassTier
import com.phantom.checker.ui.components.innerGlowBorder
import com.phantom.checker.ui.components.pressableScale
import com.phantom.checker.ui.phantomSemantic
import com.phantom.checker.ui.rememberPhantomHapticPattern
import com.phantom.checker.ui.warning

/**
 * #662 首頁頂部動態狀態膠囊列（height = 36.dp，橫向捲動 LazyRow，間距 8.dp）：
 * - 跨端連線膠囊（即時顯示 DesktopLinkClient 狀態燈與裝置名）
 * - 詐騙防護膠囊（今日有風險/攔截時以琥珀紅顯示計數）
 * - 權限體檢膠囊（通知監聽／保活有異常時動態浮現）
 * - 行動中心按鈕膠囊（開啟 ActionCenterBottomSheet）
 */
@Composable
fun ActionCenterStrip(
    riskCountToday: Int,
    hasPermissionIssue: Boolean,
    onOpenLinkHub: () -> Unit,
    onOpenScamCenter: () -> Unit,
    onOpenPermissionHub: () -> Unit,
    onOpenActionCenter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val linkStatus by DesktopLinkClient.status.collectAsState()
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val hapticPattern = rememberPhantomHapticPattern()

    val (linkDotColor, linkLabel) = when (linkStatus.connState) {
        PhoneLinkConnState.CONNECTED -> {
            val name = linkStatus.connectedDesktopName.ifBlank { "PC" }
            semantic.safeArchived to stringResource(R.string.action_center_link_connected, name)
        }
        PhoneLinkConnState.CONNECTING, PhoneLinkConnState.RECONNECTING -> {
            MaterialTheme.colorScheme.warning to stringResource(R.string.action_center_link_connecting)
        }
        PhoneLinkConnState.DISCONNECTED -> {
            MaterialTheme.colorScheme.outline to stringResource(R.string.action_center_link_offline)
        }
    }

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "strip_link") {
            ActionStripCapsule(
                label = linkLabel,
                dotColor = linkDotColor,
                icon = LinkDevicesIcon,
                containerColor = if (linkStatus.connState == PhoneLinkConnState.CONNECTED) {
                    semantic.safeArchivedContainer.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                },
                contentColor = if (linkStatus.connState == PhoneLinkConnState.CONNECTED) {
                    semantic.safeArchived
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                onClick = {
                    hapticPattern(PhantomHapticPattern.TAB_SWITCH)
                    onOpenLinkHub()
                },
            )
        }

        if (riskCountToday > 0) {
            item(key = "strip_scam") {
                ActionStripCapsule(
                    label = stringResource(R.string.action_center_scam_badge, riskCountToday),
                    dotColor = semantic.riskAlert,
                    icon = Icons.Default.Warning,
                    containerColor = semantic.riskAlertContainer.copy(alpha = 0.90f),
                    contentColor = semantic.riskAlert,
                    onClick = {
                        hapticPattern(PhantomHapticPattern.RISK_ALERT)
                        onOpenScamCenter()
                    },
                )
            }
        }

        if (hasPermissionIssue) {
            item(key = "strip_perm") {
                ActionStripCapsule(
                    label = stringResource(R.string.action_center_perm_alert),
                    dotColor = MaterialTheme.colorScheme.warning,
                    icon = Icons.Default.Build,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                    contentColor = MaterialTheme.colorScheme.warning,
                    onClick = {
                        hapticPattern(PhantomHapticPattern.CONFIRM_TOGGLE)
                        onOpenPermissionHub()
                    },
                )
            }
        }

        item(key = "strip_more") {
            ActionStripCapsule(
                label = stringResource(R.string.action_center_more),
                dotColor = null,
                icon = Icons.Default.Menu,
                containerColor = semantic.brandPrimaryContainer.copy(alpha = 0.85f),
                contentColor = semantic.brandPrimary,
                onClick = {
                    hapticPattern(PhantomHapticPattern.TAB_SWITCH)
                    onOpenActionCenter()
                },
            )
        }
    }
}

@Composable
private fun ActionStripCapsule(
    label: String,
    dotColor: Color?,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = if (highContrast) MaterialTheme.colorScheme.surface else containerColor,
        modifier = Modifier
            .heightIn(min = 36.dp)
            .pressableScale(0.95f)
            .clip(shape)
            .then(
                if (highContrast) {
                    Modifier.border(1.2.dp, MaterialTheme.colorScheme.outline, shape)
                } else {
                    Modifier.innerGlowBorder(cornerRadius = 18.dp, isDark = isDark, tier = GlassTier.SURFACE)
                }
            )
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * #662 行動中心 Bottom Sheet（Layer 2 高對比磨砂容器，頂部圓角 28.dp）：
 * 2×2 快捷磁貼（詐騙中心、跨端連線、權限體檢、標籤與規則）＋ 記憶庫與設定中心直達列。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionCenterBottomSheet(
    visible: Boolean,
    riskCountToday: Int,
    onDismiss: () -> Unit,
    onOpenScamCenter: () -> Unit,
    onOpenLinkHub: () -> Unit,
    onOpenPermissionHub: () -> Unit,
    onOpenTagManagement: () -> Unit,
    onOpenMemorySubTab: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    if (!visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = if (highContrast) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.96f else 0.98f)
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.action_center_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.action_center_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // 2x2 shortcut tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActionCenterTile(
                    icon = Icons.Default.Warning,
                    title = stringResource(R.string.action_center_tile_scam),
                    subtitle = stringResource(R.string.action_center_tile_scam_desc),
                    badge = if (riskCountToday > 0) riskCountToday.toString() else null,
                    accentColor = semantic.riskAlert,
                    containerColor = semantic.riskAlertContainer,
                    onClick = {
                        onDismiss()
                        onOpenScamCenter()
                    },
                    modifier = Modifier.weight(1f),
                )
                ActionCenterTile(
                    icon = LinkDevicesIcon,
                    title = stringResource(R.string.action_center_tile_link),
                    subtitle = stringResource(R.string.action_center_tile_link_desc),
                    badge = null,
                    accentColor = semantic.safeArchived,
                    containerColor = semantic.safeArchivedContainer,
                    onClick = {
                        onDismiss()
                        onOpenLinkHub()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActionCenterTile(
                    icon = Icons.Default.Build,
                    title = stringResource(R.string.action_center_tile_perm),
                    subtitle = stringResource(R.string.action_center_tile_perm_desc),
                    badge = null,
                    accentColor = semantic.pendingReply,
                    containerColor = semantic.pendingReplyContainer,
                    onClick = {
                        onDismiss()
                        onOpenPermissionHub()
                    },
                    modifier = Modifier.weight(1f),
                )
                ActionCenterTile(
                    icon = Icons.Default.Star,
                    title = stringResource(R.string.action_center_tile_tags),
                    subtitle = stringResource(R.string.action_center_tile_tags_desc),
                    badge = null,
                    accentColor = semantic.aiReasoning,
                    containerColor = semantic.aiReasoningContainer,
                    onClick = {
                        onDismiss()
                        onOpenTagManagement()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            // Direct rows: Memory Bank & Settings Center
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionCenterDirectRow(
                    icon = MemoryIcon,
                    title = stringResource(R.string.action_center_row_memory),
                    tint = semantic.brandPrimary,
                    onClick = {
                        onDismiss()
                        onOpenMemorySubTab()
                    },
                )
                ActionCenterDirectRow(
                    icon = Icons.Default.Settings,
                    title = stringResource(R.string.action_center_row_settings),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = {
                        onDismiss()
                        onOpenSettings()
                    },
                )
            }
        }
    }
}

@Composable
private fun ActionCenterTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String?,
    accentColor: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = if (highContrast) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .heightIn(min = 96.dp)
            .pressableScale(0.96f)
            .clip(shape)
            .then(
                if (highContrast) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
                } else {
                    Modifier.innerGlowBorder(cornerRadius = 20.dp, isDark = isDark, tier = GlassTier.SURFACE)
                }
            )
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(containerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (badge != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(containerColor)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ActionCenterDirectRow(
    icon: ImageVector,
    title: String,
    tint: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .pressableScale(0.98f)
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
