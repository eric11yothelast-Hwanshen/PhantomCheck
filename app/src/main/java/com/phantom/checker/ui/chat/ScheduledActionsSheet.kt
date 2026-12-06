package com.phantom.checker.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phantom.checker.R
import com.phantom.checker.data.ScheduledActionEntity
import com.phantom.checker.service.AppDatabaseHolder
import com.phantom.checker.service.ScheduledActionEngine
import com.phantom.checker.ui.PhantomFloatingSurface
import com.phantom.checker.util.PhantomPrefs
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@Composable
internal fun cadenceLabel(cadence: String): String = when (cadence) {
    ScheduledActionEntity.CADENCE_DAILY -> stringResource(R.string.scheduled_cadence_daily)
    ScheduledActionEntity.CADENCE_WEEKLY -> stringResource(R.string.scheduled_cadence_weekly)
    ScheduledActionEntity.CADENCE_MONTHLY -> stringResource(R.string.scheduled_cadence_monthly)
    else -> stringResource(R.string.scheduled_cadence_once)
}

/**
 * #659 自然語言建立排程確認卡（必經使用者確認才建立，可調整標題/指令/週期/時間/聯網）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduledActionConfirmCard(
    draft: ScheduledActionEngine.Draft,
    onConfirm: (ScheduledActionEngine.Draft) -> Unit,
    onDismiss: () -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    val initZdt = remember(draft.scheduledAt) { Instant.ofEpochMilli(draft.scheduledAt).atZone(zone) }
    var title by remember(draft) { mutableStateOf(draft.title) }
    var prompt by remember(draft) { mutableStateOf(draft.prompt) }
    var cadence by remember(draft) { mutableStateOf(draft.cadence) }
    var hour by remember(draft) { mutableIntStateOf(initZdt.hour) }
    var minute by remember(draft) { mutableIntStateOf(initZdt.minute) }
    var useNetwork by remember(draft) { mutableStateOf(draft.useNetwork) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.scheduled_confirm_card_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(48) },
                label = { Text(stringResource(R.string.scheduled_field_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it.take(ScheduledActionEngine.MAX_PROMPT_LENGTH) },
                label = { Text(stringResource(R.string.scheduled_field_prompt)) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    ScheduledActionEntity.CADENCE_DAILY,
                    ScheduledActionEntity.CADENCE_WEEKLY,
                    ScheduledActionEntity.CADENCE_MONTHLY,
                    ScheduledActionEntity.CADENCE_ONCE
                ).forEach { c ->
                    FilterChip(
                        selected = cadence == c,
                        onClick = { cadence = c },
                        label = { Text(cadenceLabel(c), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.scheduled_field_time, hour, minute),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                OutlinedButton(onClick = { hour = (hour + 1) % 24 }) { Text("+1h") }
                OutlinedButton(onClick = { minute = (minute + 15) % 60 }) { Text("+15m") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.scheduled_field_use_network),
                    style = MaterialTheme.typography.bodySmall
                )
                com.phantom.checker.ui.components.FluidSwitch(checked = useNetwork, onCheckedChange = { useNetwork = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
                Button(
                    enabled = prompt.isNotBlank(),
                    onClick = {
                        val baseDate = initZdt.toLocalDate()
                        var target = ZonedDateTime.of(baseDate, LocalTime.of(hour, minute), zone)
                        val now = Instant.now()
                        if (!target.toInstant().isAfter(now)) {
                            target = target.plusDays(1)
                        }
                        onConfirm(
                            ScheduledActionEngine.Draft(
                                title = title.ifBlank { prompt.take(28) },
                                prompt = prompt,
                                cadence = cadence,
                                scheduledAt = target.toInstant().toEpochMilli(),
                                useNetwork = useNetwork
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.scheduled_confirm_create_btn))
                }
            }
        }
    }
}

/**
 * #659 排程任務管理面板（列表 / 暫停 / 恢復 / 新增 / 編輯 / 刪除 / 全域聯網開關 / 上限 10）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ScheduledActionsSheet(
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit,
    onOpenProactiveRoom: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val appCtx = ctx.applicationContext
    val scope = rememberCoroutineScope()
    val dao = remember { AppDatabaseHolder.db(appCtx).scheduledActionDao() }
    val actions by dao.observeAll().collectAsState(initial = emptyList())
    var globalNetworkEnabled by remember {
        mutableStateOf(PhantomPrefs.isScheduledActionsNetworkEnabled(appCtx))
    }
    var editingTarget by remember { mutableStateOf<ScheduledActionEntity?>(null) }
    var creatingNew by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent
    ) {
        PhantomFloatingSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 22.dp,
            contentPadding = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.scheduled_actions_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(
                                R.string.scheduled_actions_quota_label,
                                actions.size,
                                ScheduledActionEngine.MAX_ACTIONS
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        enabled = actions.size < ScheduledActionEngine.MAX_ACTIONS,
                        onClick = { creatingNew = true }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text(stringResource(R.string.scheduled_actions_add_btn))
                    }
                }

                // 全域聯網開關
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.scheduled_global_network_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.scheduled_global_network_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    com.phantom.checker.ui.components.FluidSwitch(
                        checked = globalNetworkEnabled,
                        onCheckedChange = { enabled ->
                            globalNetworkEnabled = enabled
                            PhantomPrefs.setScheduledActionsNetworkEnabled(appCtx, enabled)
                        }
                    )
                }

                HorizontalDivider()

                if (actions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.scheduled_actions_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(actions, key = { it.id }) { item ->
                            val nextText = remember(item.nextRunAt) {
                                PhantomPrefs.formatMessageTime(ctx, item.nextRunAt, includeDate = true)
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${cadenceLabel(item.cadence)} · $nextText",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        com.phantom.checker.ui.components.FluidSwitch(
                                            checked = item.isEnabled,
                                            onCheckedChange = { enabled ->
                                                scope.launch {
                                                    ScheduledActionEngine.setEnabled(appCtx, item.id, enabled)
                                                }
                                            }
                                        )
                                    }
                                    Text(
                                        text = item.prompt,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.lastResultDigest.isNotBlank()) {
                                        Text(
                                            text = stringResource(R.string.scheduled_last_result_prefix, item.lastResultDigest),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(
                                                onClick = {
                                                    onDismiss()
                                                    onOpenProactiveRoom()
                                                }
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.scheduled_view_result),
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                            }
                                            if (item.isEnabled) {
                                                TextButton(
                                                    onClick = {
                                                        ScheduledActionEngine.enqueueExecution(appCtx, item.id)
                                                        onFeedback(ctx.getString(R.string.scheduled_run_now_toast, item.title))
                                                    }
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.scheduled_run_now_btn),
                                                        style = MaterialTheme.typography.labelMedium
                                                    )
                                                }
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = { editingTarget = item }) {
                                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.common_edit))
                                            }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    ScheduledActionEngine.deleteAction(appCtx, item.id)
                                                    onFeedback(ctx.getString(R.string.scheduled_deleted_toast))
                                                }
                                            }) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = stringResource(R.string.common_delete),
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (creatingNew || editingTarget != null) {
        ScheduledActionEditorDialog(
            initial = editingTarget,
            onDismiss = {
                creatingNew = false
                editingTarget = null
            },
            onSave = { title, prompt, cadence, scheduledAt, useNetwork ->
                val target = editingTarget
                creatingNew = false
                editingTarget = null
                scope.launch {
                    if (target == null) {
                        ScheduledActionEngine.createAction(
                            appCtx,
                            ScheduledActionEngine.Draft(title, prompt, cadence, scheduledAt, useNetwork)
                        ).onSuccess {
                            onFeedback(ctx.getString(R.string.scheduled_created_toast, it.title))
                        }.onFailure {
                            onFeedback(ctx.getString(R.string.scheduled_limit_reached, ScheduledActionEngine.MAX_ACTIONS))
                        }
                    } else {
                        ScheduledActionEngine.updateAction(
                            appCtx,
                            target.copy(
                                title = title,
                                prompt = prompt,
                                cadence = cadence,
                                scheduledAt = scheduledAt,
                                useNetwork = useNetwork
                            )
                        )
                        onFeedback(ctx.getString(R.string.scheduled_updated_toast))
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduledActionEditorDialog(
    initial: ScheduledActionEntity?,
    onDismiss: () -> Unit,
    onSave: (title: String, prompt: String, cadence: String, scheduledAt: Long, useNetwork: Boolean) -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    val initZdt = remember(initial) {
        if (initial != null) Instant.ofEpochMilli(initial.scheduledAt).atZone(zone)
        else ZonedDateTime.of(LocalDate.now(zone).plusDays(1), LocalTime.of(8, 0), zone)
    }
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var prompt by remember(initial) { mutableStateOf(initial?.prompt.orEmpty()) }
    var cadence by remember(initial) { mutableStateOf(initial?.cadence ?: ScheduledActionEntity.CADENCE_DAILY) }
    var hour by remember(initial) { mutableIntStateOf(initZdt.hour) }
    var minute by remember(initial) { mutableIntStateOf(initZdt.minute) }
    var useNetwork by remember(initial) { mutableStateOf(initial?.useNetwork ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initial == null) stringResource(R.string.scheduled_editor_new_title)
                else stringResource(R.string.scheduled_editor_edit_title)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(48) },
                    label = { Text(stringResource(R.string.scheduled_field_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it.take(ScheduledActionEngine.MAX_PROMPT_LENGTH) },
                    label = { Text(stringResource(R.string.scheduled_field_prompt)) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        ScheduledActionEntity.CADENCE_DAILY,
                        ScheduledActionEntity.CADENCE_WEEKLY,
                        ScheduledActionEntity.CADENCE_MONTHLY,
                        ScheduledActionEntity.CADENCE_ONCE
                    ).forEach { c ->
                        FilterChip(
                            selected = cadence == c,
                            onClick = { cadence = c },
                            label = { Text(cadenceLabel(c), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.scheduled_field_time, hour, minute),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = { hour = (hour + 1) % 24 }) { Text("+1h") }
                    OutlinedButton(onClick = { minute = (minute + 15) % 60 }) { Text("+15m") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.scheduled_field_use_network), style = MaterialTheme.typography.bodySmall)
                    com.phantom.checker.ui.components.FluidSwitch(checked = useNetwork, onCheckedChange = { useNetwork = it })
                }
            }
        },
        confirmButton = {
            Button(
                enabled = prompt.isNotBlank(),
                onClick = {
                    val baseDate = LocalDate.now(zone)
                    var target = ZonedDateTime.of(baseDate, LocalTime.of(hour, minute), zone)
                    if (!target.toInstant().isAfter(Instant.now())) {
                        target = target.plusDays(1)
                    }
                    onSave(
                        title.ifBlank { prompt.take(28) },
                        prompt,
                        cadence,
                        target.toInstant().toEpochMilli(),
                        useNetwork
                    )
                }
            ) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}
