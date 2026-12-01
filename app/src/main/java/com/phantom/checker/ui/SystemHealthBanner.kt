package com.phantom.checker.ui

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.phantom.checker.R
import com.phantom.checker.network.AiClient
import com.phantom.checker.shizuku.ShizukuManager
import com.phantom.checker.ui.components.GlassTier
import com.phantom.checker.ui.components.PhantomChevron
import com.phantom.checker.ui.components.PhantomMotion
import com.phantom.checker.ui.components.innerGlowBorder

/**
 * #662 設定中心常駐系統健康度橫幅（零輪詢：僅在 ON_RESUME 與 PhantomSettingsBus 變更時重檢）：
 * 檢測 4 項：① 通知監聽權限、② Shizuku 狀態、③ 背景保活（電池白名單）、④ AI API Key。
 * 全綠燈自動收合為單行翡翠綠膠囊（44dp）；有異常時展開並提供一鍵修復按鈕。
 */
@Composable
fun SystemHealthBanner(
    settingsBusVer: Long,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val appCtx = ctx.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val shizukuState by ShizukuManager.state.collectAsState()
    val listenerOk = remember(resumeTick, settingsBusVer) {
        NotificationManagerCompat.getEnabledListenerPackages(appCtx).contains(appCtx.packageName)
    }
    val batteryOk = remember(resumeTick, settingsBusVer) {
        isBatteryOptimizationIgnored(appCtx)
    }
    val apiKeyOk = remember(resumeTick, settingsBusVer) {
        AiClient.getActiveProfile(appCtx) != null
    }
    val shizukuOk = shizukuState.isReady

    val okCount = listOf(listenerOk, shizukuOk, batteryOk, apiKeyOk).count { it }
    val coreHealthy = listenerOk && batteryOk && apiKeyOk
    var expanded by remember(coreHealthy) { mutableStateOf(!coreHealthy) }

    val shape = RoundedCornerShape(16.dp)
    val accentColor = when {
        okCount == 4 -> semantic.safeArchived
        !listenerOk -> semantic.riskAlert
        else -> MaterialTheme.colorScheme.warning
    }
    val containerColor = when {
        highContrast -> MaterialTheme.colorScheme.surface
        okCount == 4 -> semantic.safeArchivedContainer.copy(alpha = 0.72f)
        !listenerOk -> semantic.riskAlertContainer.copy(alpha = 0.78f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }

    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (highContrast) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
                } else {
                    Modifier.innerGlowBorder(cornerRadius = 16.dp, isDark = isDark, tier = GlassTier.SURFACE)
                }
            ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
                Text(
                    text = if (okCount == 4) {
                        stringResource(R.string.health_banner_all_ok, okCount)
                    } else {
                        stringResource(R.string.health_banner_needs_attention, okCount)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (okCount == 4 || !listenerOk) accentColor else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                PhantomChevron(
                    expanded = expanded,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    iconSize = 20.dp,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = PhantomMotion.ExpandEnter,
                exit = PhantomMotion.ExpandExit,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    HealthCheckItemRow(
                        label = stringResource(R.string.health_item_listener),
                        isOk = listenerOk,
                        optional = false,
                        onFix = { openNotificationListenerSettings(ctx) },
                    )
                    HealthCheckItemRow(
                        label = stringResource(R.string.health_item_battery),
                        isOk = batteryOk,
                        optional = false,
                        onFix = { openBatteryOptimizationSettings(ctx) },
                    )
                    HealthCheckItemRow(
                        label = stringResource(R.string.health_item_apikey),
                        isOk = apiKeyOk,
                        optional = false,
                        onFix = { ctx.startActivity(Intent(ctx, ApiKeySettingsActivity::class.java)) },
                    )
                    HealthCheckItemRow(
                        label = stringResource(R.string.health_item_shizuku),
                        isOk = shizukuOk,
                        optional = true,
                        onFix = { ctx.startActivity(Intent(ctx, PermissionHubActivity::class.java)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HealthCheckItemRow(
    label: String,
    isOk: Boolean,
    optional: Boolean,
    onFix: () -> Unit,
) {
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val dotColor = when {
        isOk -> semantic.safeArchived
        optional -> MaterialTheme.colorScheme.warning
        else -> semantic.riskAlert
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (isOk) {
            Text(
                text = stringResource(R.string.health_status_ok),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = semantic.safeArchived,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        } else {
            TextButton(
                onClick = onFix,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (optional) stringResource(R.string.health_status_optional) else stringResource(R.string.health_action_fix),
                    style = MaterialTheme.typography.labelMedium,
                    color = dotColor,
                )
            }
        }
    }
}
