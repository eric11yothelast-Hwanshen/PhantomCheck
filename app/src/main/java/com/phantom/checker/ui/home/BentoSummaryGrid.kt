package com.phantom.checker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phantom.checker.R
import com.phantom.checker.service.DesktopLinkClient
import com.phantom.checker.service.PhoneLinkConnState
import com.phantom.checker.ui.LinkDevicesIcon
import com.phantom.checker.ui.LocalHighContrast
import com.phantom.checker.ui.PhantomSemanticColors
import com.phantom.checker.ui.components.GlassTier
import com.phantom.checker.ui.components.PhantomAnimatedCount
import com.phantom.checker.ui.components.innerGlowBorder
import com.phantom.checker.ui.components.pressableScale
import com.phantom.checker.ui.components.riskPulseBorder
import com.phantom.checker.ui.phantomSemantic
import com.phantom.checker.ui.warning

/**
 * #680 首頁單列 4 格緊湊 Bento 玻璃摘要區（LIST 模式顯示；minHeight = 64.dp，
 * 可用寬度 < 360.dp 或 fontScale ≥ 1.3 自動退回 2×2 FlowRow 防裁切）：
 * 1. 今日未讀重要人脈（電光藍 pendingReply）
 * 2. 待取貨／帳單提醒（琥珀 warning）
 * 3. 攔截風險數（翡翠綠 0 件／琥珀紅脈衝 ≥1 件）
 * 4. 桌面連線心跳（即時讀取 DesktopLinkClient.status，零輪詢）
 */
@Composable
fun BentoSummaryGrid(
    unreadCount: Int,
    pickupAndBillCount: Int,
    todayScamCount: Int,
    onClickUnread: () -> Unit,
    onClickPickups: () -> Unit,
    onClickRisks: () -> Unit,
    onClickDesktopLink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val linkStatus by DesktopLinkClient.status.collectAsState()
    val isDesktopOnline = linkStatus.connState == PhoneLinkConnState.CONNECTED
    val desktopStatusText = if (isDesktopOnline) {
        linkStatus.connectedDesktopName.ifBlank { stringResource(R.string.bento_link_online) }
    } else {
        stringResource(R.string.bento_link_offline)
    }

    val unreadTitle = stringResource(R.string.bento_unread_title)
    val unreadSub = stringResource(R.string.bento_unread_sub)
    val pickupTitle = stringResource(R.string.bento_pickup_title)
    val pickupSub = stringResource(R.string.bento_pickup_sub)
    val riskTitle = stringResource(R.string.bento_risk_title)
    val riskSub = if (todayScamCount > 0) {
        stringResource(R.string.bento_risk_alert)
    } else {
        stringResource(R.string.bento_risk_safe)
    }
    val linkTitle = stringResource(R.string.bento_link_title)
    val warningColor = MaterialTheme.colorScheme.warning
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val renderCards: @Composable (Modifier) -> Unit = { cardModifier ->
        BentoMetricCard(
            title = unreadTitle,
            subtitle = unreadSub,
            count = unreadCount,
            icon = Icons.Default.Email,
            accentColor = semantic.pendingReply,
            containerColor = semantic.pendingReplyContainer,
            pulseRisk = false,
            onClick = onClickUnread,
            modifier = cardModifier,
        )
        BentoMetricCard(
            title = pickupTitle,
            subtitle = pickupSub,
            count = pickupAndBillCount,
            icon = Icons.Default.Notifications,
            accentColor = warningColor,
            containerColor = surfaceHigh,
            pulseRisk = false,
            onClick = onClickPickups,
            modifier = cardModifier,
        )
        BentoMetricCard(
            title = riskTitle,
            subtitle = riskSub,
            count = todayScamCount,
            icon = Icons.Default.Warning,
            accentColor = if (todayScamCount > 0) semantic.riskAlert else semantic.safeArchived,
            containerColor = if (todayScamCount > 0) semantic.riskAlertContainer else semantic.safeArchivedContainer,
            pulseRisk = todayScamCount > 0,
            onClick = onClickRisks,
            modifier = cardModifier,
        )
        BentoStatusCard(
            title = linkTitle,
            statusText = desktopStatusText,
            isOnline = isDesktopOnline,
            icon = LinkDevicesIcon,
            accentColor = if (isDesktopOnline) semantic.safeArchived else onSurfaceVariant,
            containerColor = if (isDesktopOnline) semantic.safeArchivedContainer else surfaceHigh,
            onClick = onClickDesktopLink,
            modifier = cardModifier,
        )
    }

    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val useTwoRows = maxWidth < 360.dp || fontScale >= 1.3f
        if (useTwoRows) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = 2,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                renderCards(Modifier.weight(1f))
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                renderCards(Modifier.weight(1f))
            }
        }
    }
}

/**
 * #662 CENTER 堆疊模式專用單行迷你 Bento 摘要條（heightIn min = 44.dp），
 * 確保 CenterFocusCardStack 保留 100% 視窗高度與幾何手感零改動。
 */
@Composable
fun BentoMiniSummaryStrip(
    todayCount: Int,
    unreadCount: Int,
    todayScamCount: Int,
    onClick: () -> Unit,
    onMarkAllRead: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val shape = RoundedCornerShape(16.dp)
    val showMarkAllRead = unreadCount > 0 && onMarkAllRead != null
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .pressableScale(0.98f)
            .clip(shape)
            .then(
                if (highContrast) {
                    Modifier.border(1.2.dp, MaterialTheme.colorScheme.outline, shape)
                } else {
                    Modifier.innerGlowBorder(cornerRadius = 16.dp, isDark = isDark, tier = GlassTier.SURFACE)
                }
            )
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(
                    start = 14.dp,
                    end = if (showMarkAllRead) 6.dp else 14.dp,
                    top = if (showMarkAllRead) 2.dp else 10.dp,
                    bottom = if (showMarkAllRead) 2.dp else 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (todayScamCount > 0) semantic.riskAlert else semantic.safeArchived),
            )
            Text(
                text = stringResource(R.string.bento_mini_summary, todayCount, unreadCount, todayScamCount),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (showMarkAllRead) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                    TextButton(
                        onClick = onMarkAllRead,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.common_mark_all_read),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoMetricCard(
    title: String,
    subtitle: String,
    count: Int,
    icon: ImageVector,
    accentColor: Color,
    containerColor: Color,
    pulseRisk: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val shape = RoundedCornerShape(16.dp)
    val a11yDesc = "$title, $count, $subtitle"
    Surface(
        shape = shape,
        color = if (highContrast) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .heightIn(min = 64.dp)
            .pressableScale(0.96f)
            .clip(shape)
            .then(
                if (highContrast) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
                } else {
                    Modifier.innerGlowBorder(cornerRadius = 16.dp, isDark = isDark, tier = GlassTier.SURFACE)
                }
            )
            .riskPulseBorder(
                active = pulseRisk && !highContrast,
                cornerRadius = 16.dp,
                startColor = semantic.riskPulseGlowStart,
                endColor = semantic.riskPulseGlowEnd,
            )
            .semantics { contentDescription = a11yDesc }
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(containerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(13.dp),
                    )
                }
                PhantomAnimatedCount(
                    count = count,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (count > 0) accentColor else MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun BentoStatusCard(
    title: String,
    statusText: String,
    isOnline: Boolean,
    icon: ImageVector,
    accentColor: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shape = RoundedCornerShape(16.dp)
    val a11yDesc = "$title, $statusText"
    Surface(
        shape = shape,
        color = if (highContrast) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .heightIn(min = 64.dp)
            .pressableScale(0.96f)
            .clip(shape)
            .then(
                if (highContrast) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
                } else {
                    Modifier.innerGlowBorder(cornerRadius = 16.dp, isDark = isDark, tier = GlassTier.SURFACE)
                }
            )
            .semantics { contentDescription = a11yDesc }
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(containerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (isOnline) accentColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private val AMOUNT_REGEX = Regex("""(?:NT\$|US\$|\$|¥|€|新台幣)\s?\d[\d,]*(?:\.\d+)?|\d[\d,]*\s?元""")
private val OTP_REGEX = Regex("""(?i)(?:驗證碼|OTP|code|密碼)[^\d]{0,6}(\d{4,8})""")
private val TIME_REGEX = Regex("""\b\d{1,2}[:：]\d{2}\b|\b\d{1,2}/\d{1,2}\b""")

/**
 * #662 訊息正文關鍵實體高亮（純函式，呼叫端以 remember(msg.id, msg.content) 快取避免重組重算）：
 * - 金額 → 翡翠綠微底紋 + SemiBold
 * - 驗證碼 → 電光藍微底紋 + Monospace
 * - 時間／日期 → 品牌紫淡底紋
 */
fun highlightMessageEntities(
    text: String,
    semantic: PhantomSemanticColors,
): AnnotatedString {
    if (text.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        AMOUNT_REGEX.findAll(text).forEach { match ->
            addStyle(
                style = SpanStyle(
                    color = semantic.safeArchived,
                    background = semantic.safeArchivedContainer.copy(alpha = 0.65f),
                    fontWeight = FontWeight.SemiBold,
                ),
                start = match.range.first,
                end = match.range.last + 1,
            )
        }
        OTP_REGEX.findAll(text).forEach { match ->
            val group = match.groups[1] ?: match.groups[0]
            if (group != null) {
                addStyle(
                    style = SpanStyle(
                        color = semantic.pendingReply,
                        background = semantic.pendingReplyContainer.copy(alpha = 0.72f),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    ),
                    start = group.range.first,
                    end = group.range.last + 1,
                )
            }
        }
        TIME_REGEX.findAll(text).forEach { match ->
            addStyle(
                style = SpanStyle(
                    color = semantic.brandPrimary,
                    background = semantic.brandPrimaryContainer.copy(alpha = 0.55f),
                    fontWeight = FontWeight.Medium,
                ),
                start = match.range.first,
                end = match.range.last + 1,
            )
        }
    }
}
