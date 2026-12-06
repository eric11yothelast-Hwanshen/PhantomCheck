// #301 來源：MainActivity.kt（NotesTab、NoteCardItem、NoteEditorDialog、ManualMemoRuleDialog、TuneIcon）
package com.phantom.checker.ui.notes

import com.phantom.checker.ui.components.PhantomMotion
import com.phantom.checker.ui.components.phantomEnter
import com.phantom.checker.ui.components.PhantomChevron
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.phantom.checker.data.MessageEntity
import com.phantom.checker.data.NoteEntity
import com.phantom.checker.data.TodoEntity
import com.phantom.checker.network.AiClient
import com.phantom.checker.service.AppDatabaseHolder
import com.phantom.checker.service.NotificationCollectorService
import com.phantom.checker.service.ReminderScheduler
import com.phantom.checker.ui.components.pressableScale
import com.phantom.checker.util.PhantomPrefs
import com.phantom.checker.util.PhantomSettingsBus
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

import com.phantom.checker.ui.*
import com.phantom.checker.ui.todo.*
import com.phantom.checker.R
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

private val TuneIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Tune",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(3f, 17f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(6f)
            verticalLineToRelative(-2f)
            horizontalLineTo(3f)
            close()
            moveTo(3f, 5f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(10f)
            verticalLineTo(5f)
            horizontalLineTo(3f)
            close()
            moveTo(13f, 21f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(8f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(-8f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(-2f)
            verticalLineToRelative(6f)
            horizontalLineToRelative(2f)
            close()
            moveTo(7f, 9f)
            verticalLineToRelative(2f)
            horizontalLineTo(3f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(4f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(2f)
            verticalLineTo(9f)
            horizontalLineTo(7f)
            close()
            moveTo(21f, 13f)
            verticalLineToRelative(-2f)
            horizontalLineTo(11f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(10f)
            close()
            moveTo(15f, 9f)
            horizontalLineToRelative(2f)
            verticalLineTo(7f)
            horizontalLineToRelative(4f)
            verticalLineTo(5f)
            horizontalLineToRelative(-4f)
            verticalLineTo(3f)
            horizontalLineToRelative(-2f)
            verticalLineToRelative(6f)
            close()
        }
    }.build()
}

/**
 * #245 記事卡片內容（供一般條列 / 往下露頂部 / 中央堆疊三種排列模式共用）。
 * 堆疊模式（overlapOpaque = true）啟用不透明深色底防止後卡文字透出，
 * 並以 contentMaxLines 限制內文行數讓焦點卡保持易讀。
 */

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NoteCardItem(
    note: NoteEntity,
    glassState: HazeState,
    contentMaxLines: Int = Int.MAX_VALUE,
    overlapOpaque: Boolean = false,
    expanded: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
    onOpenMessageDetail: (Long) -> Unit,
    onEdit: (NoteEntity) -> Unit,
    onDelete: (NoteEntity) -> Unit,
    onTogglePin: (NoteEntity) -> Unit,
    onAutoNoteLongPress: (NoteEntity) -> Unit,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onEnterSelection: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val accentColor = remember(note.colorHex) {
        note.colorHex?.let { hex ->
            runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
        }
    }
    val isAuto = note.source == NoteEntity.SOURCE_AUTO
    val timeText = remember(note.updatedAt) {
        PhantomPrefs.formatMessageTime(ctx, note.updatedAt, includeDate = true)
    }
    PhantomGlassCard(
        glassState = glassState,
        modifier = Modifier
            .then(if (overlapOpaque) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
            .then(
                if (!overlapOpaque && selectionMode && isSelected) {
                    Modifier.border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(18.dp)
                    )
                } else {
                    Modifier
                }
            )
            .then(
                when {
                    !overlapOpaque && selectionMode -> Modifier.clickable {
                        onToggleSelect?.invoke()
                    }
                    !overlapOpaque && onEnterSelection != null -> Modifier.combinedClickable(
                        onClick = {
                            if (isAuto && note.relatedMessageId != null) {
                                onOpenMessageDetail(note.relatedMessageId)
                            } else {
                                onEdit(note)
                            }
                        },
                        onLongClick = { onEnterSelection() }
                    )
                    isAuto -> Modifier.combinedClickable(
                        onClick = {
                            if (onToggleExpand != null) {
                                // #604 堆疊模式：點擊卡片＝展開／收合全文；來源訊息改由標籤列 chip 跳轉。
                                onToggleExpand()
                            } else if (note.relatedMessageId != null) {
                                onOpenMessageDetail(note.relatedMessageId)
                            } else {
                                onEdit(note)
                            }
                        },
                        onLongClick = { onAutoNoteLongPress(note) }
                    )
                    else -> Modifier.clickable {
                        if (onToggleExpand != null) onToggleExpand() else onEdit(note)
                    }
                }
            ),
        cornerRadius = if (overlapOpaque) 20.dp else 18.dp,
        // #604 堆疊卡內距改為 0，改由內容自行控制上下留白，讓底部標籤列真正貼齊卡片下緣，
        // 堆疊露出帶（40dp）才能完整呈現「單行預覽＋標籤列」而不半切字元。
        contentPadding = if (overlapOpaque) 0.dp else 14.dp,
        overlapOpaqueBoost = overlapOpaque
    ) {
        if (overlapOpaque) {
            // #628 堆疊卡版面：8dp 上下留白，頂列（時間＋操作鈕）貼合上方 40dp 露出帶、
            // 預覽緊接頂列（移除中段 Spacer(weight(1f)) 大空白）、標籤列穩固在底部 40dp 露出帶。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (accentColor != null) {
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .width(4.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accentColor)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Top
                ) {
                    // 第一段：標題列（時間＋精簡操作鈕，位於卡片 8..40dp，完整落於上方 40dp 露出帶）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onTogglePin(note) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = if (note.pinned) stringResource(R.string.common_unpin) else stringResource(R.string.common_pin),
                                    tint = if (note.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onEdit(note) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = stringResource(R.string.common_edit),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDelete(note) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.common_delete),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    // 第二段：內文區域（收合時緊接頂列顯示預覽；展開時完整內文可捲動）
                    if (expanded) {
                        Text(
                            text = note.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(top = 2.dp)
                                .verticalScroll(rememberScrollState())
                        )
                    } else {
                        Text(
                            text = note.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = contentMaxLines,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    // 第三段（底部露出帶）：置頂／自動／來源 App 標籤列
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val sourceMessageId = note.relatedMessageId
                        if (note.pinned) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_pin),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (isAuto) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp),
                                modifier = if (sourceMessageId != null) {
                                    Modifier.clickable { onOpenMessageDetail(sourceMessageId) }
                                } else {
                                    Modifier
                                }
                            ) {
                                Text(
                                    text = stringResource(R.string.common_auto),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val appLabel = note.relatedAppLabel
                        if (!appLabel.isNullOrBlank()) {
                            Text(
                                text = appLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sourceMessageId != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .then(
                                        if (sourceMessageId != null) {
                                            // #604 來源 chip 可直接跳回原始訊息（長按面板路徑維持不變）
                                            Modifier.clickable { onOpenMessageDetail(sourceMessageId) }
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                        } else if (!note.pinned && !isAuto) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_notes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val noteSelectCd = stringResource(R.string.batch_select_item_cd, note.content.take(24))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                if (selectionMode) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleSelect?.invoke() },
                            modifier = Modifier.semantics { contentDescription = noteSelectCd }
                        )
                    }
                }
                if (accentColor != null) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accentColor)
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (note.pinned) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_pin),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (isAuto) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_auto),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val appLabel = note.relatedAppLabel
                        if (!appLabel.isNullOrBlank()) {
                            Text(
                                text = appLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (note.pinned || isAuto || !note.relatedAppLabel.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        text = note.content,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = contentMaxLines,
                        overflow = if (contentMaxLines == Int.MAX_VALUE) {
                            TextOverflow.Clip
                        } else {
                            TextOverflow.Ellipsis
                        }
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!selectionMode) {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = { onTogglePin(note) }) {
                            Text(if (note.pinned) stringResource(R.string.common_unpin) else stringResource(R.string.common_pin))
                        }
                        Row {
                            TextButton(onClick = { onEdit(note) }) {
                                Text(stringResource(R.string.common_edit))
                            }
                            TextButton(onClick = { onDelete(note) }) {
                                Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun NotesTab(
    glassState: HazeState,
    initialEditTodoId: Long? = null,
    onConsumedEditTodoId: () -> Unit = {},
    initialQuickNewNote: Boolean = false,
    onConsumedQuickNewNote: () -> Unit = {},
    onOpenMessageDetail: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
    onReportBounds: (String, Rect) -> Unit = { _, _ -> }
) {
    val resCtx = LocalContext.current
    val ctx = LocalContext.current
    val appCtx = ctx.applicationContext
    val scope = rememberCoroutineScope()
    val db = remember(appCtx) { AppDatabaseHolder.db(appCtx) }

    val notes by remember(db) { db.noteDao().observeAll() }.collectAsState(initial = emptyList())
    val rawTodos by remember(db) { db.todoDao().observeAll() }.collectAsState(initial = emptyList())
    val memoRules by remember(db) { db.memoRuleDao().observeAll() }.collectAsState(initial = emptyList())
    val todos = remember(rawTodos) { ReminderScheduler.sortTodosSmart(rawTodos) }
    var todoFilter by remember { mutableStateOf(TodoFilterMode.ALL) }
    // #605 「系統排程」折疊子區狀態（rememberSaveable，跨設定變更與轉場保留）
    var showSystemSchedules by rememberSaveable { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteEntity?>(null) }
    var showTodoEditor by remember { mutableStateOf(false) }
    var editingTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var showMemoRulesPanel by remember { mutableStateOf(false) }
    var showManualMemoRuleDialog by remember { mutableStateOf(false) }
    var nlMemoRuleInput by remember { mutableStateOf("") }
    var isParsingMemoRule by remember { mutableStateOf(false) }
    var pendingNlMemoRule by remember { mutableStateOf<AiClient.ParsedMemoRule?>(null) }
    var neverMemoTargetMsg by remember { mutableStateOf<MessageEntity?>(null) }
    var neverMemoFallbackNote by remember { mutableStateOf<NoteEntity?>(null) }
    var pendingDeleteTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var pendingDeleteNote by remember { mutableStateOf<NoteEntity?>(null) }

    // #688 記事／待辦批量多選狀態（上限 100；記事僅 LIST 模式支援，CENTER 堆疊零改動）
    val maxBatchSelection = 100
    var selectedNoteIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selectedTodoIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchDeleteNotesConfirm by remember { mutableStateOf(false) }
    var showBatchColorNotesDialog by remember { mutableStateOf(false) }
    var showBatchTagNotesDialog by remember { mutableStateOf(false) }
    var batchTagOptions by remember { mutableStateOf<List<com.phantom.checker.data.TagEntity>>(emptyList()) }
    var showBatchDeleteTodosConfirm by remember { mutableStateOf(false) }

    val toggleNoteSelection: (Long) -> Unit = { id ->
        selectedNoteIds = if (id in selectedNoteIds) {
            selectedNoteIds - id
        } else if (selectedNoteIds.size >= maxBatchSelection) {
            onShowMessage(resCtx.getString(R.string.batch_select_limit_reached, maxBatchSelection))
            selectedNoteIds
        } else {
            selectedNoteIds + id
        }
    }
    val toggleTodoSelection: (Long) -> Unit = { id ->
        selectedTodoIds = if (id in selectedTodoIds) {
            selectedTodoIds - id
        } else if (selectedTodoIds.size >= maxBatchSelection) {
            onShowMessage(resCtx.getString(R.string.batch_select_limit_reached, maxBatchSelection))
            selectedTodoIds
        } else {
            selectedTodoIds + id
        }
    }

    LaunchedEffect(notes) {
        if (selectedNoteIds.isNotEmpty()) {
            val validIds = notes.mapTo(HashSet()) { it.id }
            selectedNoteIds = selectedNoteIds.intersect(validIds)
        }
    }
    LaunchedEffect(todos) {
        if (selectedTodoIds.isNotEmpty()) {
            val validIds = todos.mapTo(HashSet()) { it.id }
            selectedTodoIds = selectedTodoIds.intersect(validIds)
        }
    }
    BackHandler(enabled = selectedNoteIds.isNotEmpty()) { selectedNoteIds = emptySet() }
    BackHandler(enabled = selectedTodoIds.isNotEmpty()) { selectedTodoIds = emptySet() }

    if (showBatchDeleteNotesConfirm && selectedNoteIds.isNotEmpty()) {
        val targetNotes = notes.filter { it.id in selectedNoteIds }
        val autoCount = targetNotes.count { it.source == NoteEntity.SOURCE_AUTO }
        AlertDialog(
            onDismissRequest = { showBatchDeleteNotesConfirm = false },
            title = { Text(stringResource(R.string.batch_delete_notes_title, targetNotes.size)) },
            text = {
                Text(
                    if (autoCount > 0) {
                        stringResource(R.string.batch_delete_notes_with_auto_msg, targetNotes.size, autoCount)
                    } else {
                        stringResource(R.string.batch_delete_notes_msg, targetNotes.size)
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        val ids = targetNotes.map { it.id }
                        val relatedMsgIds = targetNotes.mapNotNull { it.relatedMessageId }.distinct()
                        showBatchDeleteNotesConfirm = false
                        selectedNoteIds = emptySet()
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                db.withTransaction {
                                    db.noteDao().deleteByIds(ids)
                                    if (relatedMsgIds.isNotEmpty()) {
                                        db.tagDao().deleteCrossRefsByMessageIds(relatedMsgIds)
                                    }
                                }
                                runCatching { com.phantom.checker.widget.NotesWidgetProvider.updateAllIfChanged(appCtx) }
                                runCatching { com.phantom.checker.widget.QuickNoteWidgetProvider.refreshNow(appCtx) }
                                runCatching { com.phantom.checker.service.StatsForegroundService.startOrRefresh(appCtx) }
                                com.phantom.checker.service.DesktopLinkClient.notifyNotesChanged()
                            }
                            onShowMessage(resCtx.getString(R.string.batch_notes_deleted_toast, ids.size))
                        }
                    }
                ) { Text(stringResource(R.string.common_confirm_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteNotesConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showBatchColorNotesDialog && selectedNoteIds.isNotEmpty()) {
        val batchColorOptions = listOf<Pair<String?, String>>(
            null to stringResource(R.string.common_default),
            "#EF5350" to stringResource(R.string.color_red),
            "#FFA726" to stringResource(R.string.color_orange),
            "#66BB6A" to stringResource(R.string.color_green),
            "#42A5F5" to stringResource(R.string.color_blue),
            "#AB47BC" to stringResource(R.string.color_purple)
        )
        AlertDialog(
            onDismissRequest = { showBatchColorNotesDialog = false },
            title = { Text(stringResource(R.string.batch_color_notes_title, selectedNoteIds.size)) },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    batchColorOptions.forEach { (hex, label) ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                val ids = selectedNoteIds.toList()
                                showBatchColorNotesDialog = false
                                selectedNoteIds = emptySet()
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        db.withTransaction {
                                            db.noteDao().setColorByIds(ids, hex, System.currentTimeMillis())
                                        }
                                        runCatching { com.phantom.checker.widget.NotesWidgetProvider.updateAllIfChanged(appCtx) }
                                        runCatching { com.phantom.checker.widget.QuickNoteWidgetProvider.refreshNow(appCtx) }
                                        com.phantom.checker.service.DesktopLinkClient.notifyNotesChanged()
                                    }
                                    onShowMessage(resCtx.getString(R.string.batch_notes_color_updated_toast, ids.size))
                                }
                            },
                            label = { Text(label) }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBatchColorNotesDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showBatchTagNotesDialog && selectedNoteIds.isNotEmpty()) {
        LaunchedEffect(showBatchTagNotesDialog) {
            batchTagOptions = withContext(Dispatchers.IO) { db.tagDao().all() }
        }
        AlertDialog(
            onDismissRequest = { showBatchTagNotesDialog = false },
            title = { Text(stringResource(R.string.batch_tag_notes_title, selectedNoteIds.size)) },
            text = {
                if (batchTagOptions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.batch_tag_notes_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        batchTagOptions.forEach { tag ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val targets = notes.filter { it.id in selectedNoteIds }
                                    showBatchTagNotesDialog = false
                                    selectedNoteIds = emptySet()
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            val now = System.currentTimeMillis()
                                            db.withTransaction {
                                                val refs = targets.mapNotNull { n ->
                                                    n.relatedMessageId?.let { mid ->
                                                        com.phantom.checker.data.MessageTagCrossRef(
                                                            messageId = mid,
                                                            tagId = tag.id
                                                        )
                                                    }
                                                }
                                                if (refs.isNotEmpty()) {
                                                    db.tagDao().addTagsToMessageBatch(refs)
                                                }
                                                val marker = "#${tag.name}"
                                                targets.filter { it.relatedMessageId == null }.forEach { n ->
                                                    if (!n.content.contains(marker)) {
                                                        db.noteDao().update(
                                                            n.copy(
                                                                content = "${n.content.trimEnd()} $marker",
                                                                updatedAt = now
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                            runCatching { com.phantom.checker.widget.NotesWidgetProvider.updateAllIfChanged(appCtx) }
                                            runCatching { com.phantom.checker.widget.QuickNoteWidgetProvider.refreshNow(appCtx) }
                                            com.phantom.checker.service.DesktopLinkClient.notifyNotesChanged()
                                        }
                                        onShowMessage(resCtx.getString(R.string.batch_notes_tagged_toast, targets.size, tag.name))
                                    }
                                },
                                label = { Text(tag.name) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBatchTagNotesDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showBatchDeleteTodosConfirm && selectedTodoIds.isNotEmpty()) {
        val targetCount = selectedTodoIds.size
        AlertDialog(
            onDismissRequest = { showBatchDeleteTodosConfirm = false },
            title = { Text(stringResource(R.string.batch_delete_todos_title, targetCount)) },
            text = { Text(stringResource(R.string.batch_delete_todos_msg, targetCount)) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        val ids = selectedTodoIds.toList()
                        showBatchDeleteTodosConfirm = false
                        selectedTodoIds = emptySet()
                        scope.launch {
                            ids.forEach { id -> ReminderScheduler.cancelTodo(appCtx, id) }
                            withContext(Dispatchers.IO) {
                                db.withTransaction {
                                    db.todoDao().deleteByIds(ids)
                                }
                                runCatching { com.phantom.checker.widget.ReminderWidgetProvider.updateAllIfChanged(appCtx) }
                                runCatching { com.phantom.checker.widget.TodoTodayWidgetProvider.refreshNow(appCtx) }
                                runCatching { com.phantom.checker.service.StatsForegroundService.startOrRefresh(appCtx) }
                                com.phantom.checker.service.DesktopLinkClient.notifyTodosChanged()
                            }
                            onShowMessage(resCtx.getString(R.string.batch_todos_deleted_toast, ids.size))
                        }
                    }
                ) { Text(stringResource(R.string.common_confirm_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteTodosConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    LaunchedEffect(initialQuickNewNote) {
        if (initialQuickNewNote) {
            editingNote = null
            showEditor = true
            onConsumedQuickNewNote()
        }
    }

    LaunchedEffect(initialEditTodoId, todos) {
        val targetId = initialEditTodoId ?: return@LaunchedEffect
        val found = todos.firstOrNull { it.id == targetId }
            ?: withContext(Dispatchers.IO) { db.todoDao().byId(targetId) }
        if (found != null) {
            editingTodo = found
            showTodoEditor = true
            onConsumedEditTodoId()
        }
    }

    if (showTodoEditor) {
        TodoEditorDialog(
            initial = editingTodo,
            onDismiss = {
                showTodoEditor = false
                editingTodo = null
            },
            onSave = { title, dueAt, priority, repeatRule, notesText ->
                val target = editingTodo
                showTodoEditor = false
                editingTodo = null
                scope.launch {
                    val savedId = withContext(Dispatchers.IO) {
                        db.withTransaction {
                            if (target == null) {
                                db.todoDao().insert(
                                    TodoEntity(
                                        title = title,
                                        dueAt = dueAt,
                                        isDone = false,
                                        createdAt = System.currentTimeMillis(),
                                        priority = priority,
                                        notes = notesText,
                                        repeatRule = repeatRule
                                    )
                                )
                            } else {
                                db.todoDao().update(
                                    target.copy(
                                        title = title,
                                        dueAt = dueAt,
                                        priority = priority,
                                        notes = notesText,
                                        repeatRule = repeatRule
                                    )
                                )
                                target.id
                            }
                        }
                    }
                    if (target?.isDone != true) {
                        if (dueAt > System.currentTimeMillis()) {
                            ReminderScheduler.scheduleTodo(appCtx, savedId, dueAt)
                        } else {
                            ReminderScheduler.cancelTodo(appCtx, savedId)
                        }
                    }
                    withContext(Dispatchers.IO) {
                        runCatching { com.phantom.checker.widget.ReminderWidgetProvider.updateAllIfChanged(appCtx) }
                        runCatching { com.phantom.checker.widget.TodoTodayWidgetProvider.refreshNow(appCtx) }
                    }
                    onShowMessage(if (target == null) resCtx.getString(R.string.notes_s_3398e6) else resCtx.getString(R.string.notes_s_81fe81))
                }
            }
        )
    }

    if (showEditor) {
        NoteEditorDialog(
            initial = editingNote,
            onDismiss = {
                showEditor = false
                editingNote = null
            },
            onSave = { content, colorHex ->
                val target = editingNote
                showEditor = false
                editingNote = null
                scope.launch {
                    val now = System.currentTimeMillis()
                    withContext(Dispatchers.IO) {
                        db.withTransaction {
                            if (target == null) {
                                db.noteDao().insert(
                                    NoteEntity(
                                        content = content,
                                        colorHex = colorHex,
                                        source = NoteEntity.SOURCE_MANUAL,
                                        createdAt = now,
                                        updatedAt = now
                                    )
                                )
                            } else {
                                db.noteDao().update(
                                    target.copy(
                                        content = content,
                                        colorHex = colorHex,
                                        updatedAt = now
                                    )
                                )
                            }
                        }
                        runCatching { com.phantom.checker.widget.NotesWidgetProvider.updateAllIfChanged(appCtx) }
                        runCatching { com.phantom.checker.widget.QuickNoteWidgetProvider.refreshNow(appCtx) }
                    }
                    onShowMessage(if (target == null) resCtx.getString(R.string.notes_s_61d3ff) else resCtx.getString(R.string.notes_s_e7e844))
                }
            }
        )
    }

    pendingDeleteTodo?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTodo = null },
            title = { Text(stringResource(R.string.common_confirm_delete)) },
            text = { Text("${target.title}${stringResource(R.string.memory_s_071ef4)}") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        pendingDeleteTodo = null
                        scope.launch {
                            ReminderScheduler.cancelTodo(appCtx, target.id)
                            withContext(Dispatchers.IO) {
                                db.withTransaction {
                                    db.todoDao().deleteById(target.id)
                                }
                                runCatching { com.phantom.checker.widget.ReminderWidgetProvider.updateAllIfChanged(appCtx) }
                                runCatching { com.phantom.checker.widget.TodoTodayWidgetProvider.refreshNow(appCtx) }
                            }
                            onShowMessage(resCtx.getString(R.string.notes_s_f2302c))
                        }
                    }
                ) {
                    Text(stringResource(R.string.common_confirm_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTodo = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    pendingDeleteNote?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteNote = null },
            title = { Text(stringResource(R.string.common_confirm_delete)) },
            text = { Text("${target.content.take(50)}${stringResource(R.string.memory_s_071ef4)}") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        pendingDeleteNote = null
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                db.withTransaction {
                                    db.noteDao().deleteById(target.id)
                                }
                                runCatching { com.phantom.checker.widget.NotesWidgetProvider.updateAllIfChanged(appCtx) }
                                runCatching { com.phantom.checker.widget.QuickNoteWidgetProvider.refreshNow(appCtx) }
                            }
                            onShowMessage(resCtx.getString(R.string.notes_s_2e6982))
                        }
                    }
                ) {
                    Text(stringResource(R.string.common_confirm_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteNote = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    val now = System.currentTimeMillis()
    val todayZone = java.time.ZoneId.systemDefault()
    val todayDate = java.time.Instant.ofEpochMilli(now).atZone(todayZone).toLocalDate()
    val startOfToday = todayDate.atStartOfDay(todayZone).toInstant().toEpochMilli()
    val endOfToday = todayDate.plusDays(1).atStartOfDay(todayZone).toInstant().toEpochMilli() - 1L
    val dayMs = 24L * 60L * 60L * 1000L
    // #605 系統排程判定（heuristic，不需 DB migration）：非高優先的每日／每週重複、未完成且未逾期。
    // 逾期項一律不折疊（逾期優先於折疊）；完成項不屬排程子區。
    fun isSystemSchedule(todo: TodoEntity): Boolean =
        !todo.isDone &&
            todo.repeatRule != TodoEntity.REPEAT_NONE &&
            todo.priority != TodoEntity.PRIORITY_HIGH &&
            todo.dueAt >= now

    val filteredTodos = remember(todos, todoFilter, now) {
        val sorted = ReminderScheduler.sortTodosSmart(todos, now)
        when (todoFilter) {
            TodoFilterMode.ALL -> sorted
            TodoFilterMode.PENDING -> sorted.filter { !it.isDone }
            TodoFilterMode.DONE -> sorted.filter { it.isDone }
            TodoFilterMode.OVERDUE -> sorted.filter { !it.isDone && it.dueAt < now }
        }
    }
    // 保留 sortTodosSmart 排序，僅依判定分流出主要清單與系統排程
    val primaryFilteredTodos = filteredTodos.filter { !isSystemSchedule(it) }
    val systemScheduleTodos = filteredTodos.filter { isSystemSchedule(it) }

    var showNotesSearch by remember { mutableStateOf(false) }
    var notesSearchQuery by remember { mutableStateOf("") }

    // 待辦資料操作回呼（展開／收合兩種顯示狀態共用，避免重複邏輯）
    val onEditTodo: (TodoEntity) -> Unit = { t ->
        editingTodo = t
        showTodoEditor = true
    }
    val onDeleteTodo: (TodoEntity) -> Unit = { t ->
        pendingDeleteTodo = t
    }
    val onCompleteTodo: (TodoEntity, Boolean) -> Unit = { t, checked ->
        scope.launch {
            val spawned = withContext(Dispatchers.IO) {
                val next = ReminderScheduler.completeTodoWithRecurrence(appCtx, t, checked)
                runCatching { com.phantom.checker.widget.TodoTodayWidgetProvider.refreshNow(appCtx) }
                runCatching { com.phantom.checker.widget.GoalProgressWidgetProvider.refreshNow(appCtx) }
                next
            }
            if (spawned != null) {
                onShowMessage(resCtx.getString(R.string.notes_s_44a2ba))
            }
        }
    }
    // 記事卡片內容操作回呼（三種排列模式共用）
    val onEditNote: (NoteEntity) -> Unit = { n ->
        editingNote = n
        showEditor = true
    }
    val onDeleteNote: (NoteEntity) -> Unit = { n ->
        pendingDeleteNote = n
    }
    val onTogglePinNote: (NoteEntity) -> Unit = { n ->
        scope.launch {
            withContext(Dispatchers.IO) {
                db.withTransaction {
                    db.noteDao().update(
                        n.copy(
                            pinned = !n.pinned
                        )
                    )
                }
                runCatching { com.phantom.checker.widget.NotesWidgetProvider.updateAllIfChanged(appCtx) }
                runCatching { com.phantom.checker.widget.QuickNoteWidgetProvider.refreshNow(appCtx) }
            }
        }
    }
    val onAutoNoteLongPress: (NoteEntity) -> Unit = { n ->
        val relId = n.relatedMessageId
        if (relId != null) {
            scope.launch {
                val src = withContext(Dispatchers.IO) {
                    db.messageDao().byId(relId)
                }
                if (src != null) {
                    neverMemoTargetMsg = src
                } else {
                    neverMemoFallbackNote = n
                }
            }
        } else {
            neverMemoFallbackNote = n
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxTodoExpandedHeight = maxHeight * 2f / 3f
        // 記事卡片排列模式（獨立於首頁，於設定頁調整後即時同步）；待辦收合狀態持久化
        val notesSettingsVersion by PhantomSettingsBus.version.collectAsState()
        val noteLayout = remember(notesSettingsVersion) { PhantomPrefs.getNoteCardLayoutMode(ctx) }
        val todoSectionCollapsed = remember { mutableStateOf(PhantomPrefs.isNotesTodoCollapsed(ctx)) }
        // #697 行事曆收合狀態提升至搜尋列，展開內容仍於原位置下方呈現
        var calendarExpanded by remember { mutableStateOf(false) }
        val calendarHasPerm = remember(notesSettingsVersion) {
            com.phantom.checker.util.CalendarBridge.hasReadPermission(appCtx)
        }
        val calendarSelectedIds = remember(notesSettingsVersion) {
            PhantomPrefs.getSelectedCalendarIds(appCtx)
        }
        val calendarIsReady = calendarHasPerm && calendarSelectedIds.isNotEmpty()
        val useTopBarFlowRow = maxWidth < 360.dp || LocalDensity.current.fontScale >= 1.3f

        val calendarEntryPill: @Composable () -> Unit = {
            val calPillShape = remember { RoundedCornerShape(18.dp) }
            val calStatusDesc = if (calendarIsReady) {
                stringResource(R.string.notes_s_3366b0, calendarSelectedIds.size)
            } else {
                stringResource(R.string.notes_s_5c7b7b)
            }
            val calActionDesc = if (calendarExpanded) {
                stringResource(R.string.notes_s_84a18c)
            } else {
                stringResource(R.string.notes_s_d46f99)
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { calendarExpanded = !calendarExpanded }
                    )
                    .semantics { contentDescription = "$calStatusDesc · $calActionDesc" },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .pressableScale(0.96f, calPillShape)
                        .heightIn(min = 36.dp)
                        .phantomGlassSurface(
                            state = glassState,
                            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                            cornerRadius = 18.dp
                        )
                        .clip(calPillShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (calendarIsReady) "📅 ${calendarSelectedIds.size}" else "📅 0",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    PhantomChevron(
                        expanded = calendarExpanded,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        val memoRulesButton: @Composable () -> Unit = {
            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                IconButton(
                    onClick = { showMemoRulesPanel = !showMemoRulesPanel },
                    modifier = Modifier
                        .size(48.dp)
                        .onGloballyPositioned { coords ->
                            onReportBounds(OnboardingTargets.MEMO_RULES_AREA, coords.boundsInRoot())
                        }
                ) {
                    Icon(
                        imageVector = TuneIcon,
                        contentDescription = stringResource(R.string.notes_s_d62f26),
                        tint = if (showMemoRulesPanel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (memoRules.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 4.dp, end = 4.dp)
                    ) {
                        Text(
                            text = if (memoRules.size > 99) "99+" else "${memoRules.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // 0. 搜尋膠囊列（待辦與記事共用入口；#697 中間空位放置行事曆緊湊入口，窄幅/大字體退回 FlowRow）
            if (useTopBarFlowRow) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    PhantomSearchBarPill(
                        glassState = glassState,
                        query = notesSearchQuery,
                        placeholder = stringResource(R.string.notes_s_93d32e),
                        onClick = { showNotesSearch = true }
                    )
                    calendarEntryPill()
                    memoRulesButton()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PhantomSearchBarPill(
                        glassState = glassState,
                        query = notesSearchQuery,
                        placeholder = stringResource(R.string.notes_s_93d32e),
                        onClick = { showNotesSearch = true },
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        calendarEntryPill()
                    }
                    memoRulesButton()
                }
            }

            // #373/#697 本機行事曆區：收合且已就緒時僅佔搜尋列一行；展開或零勾選導引時於原位置下方呈現
            if (!calendarIsReady || calendarExpanded) {
                Spacer(Modifier.height(10.dp))
                LocalCalendarSectionCard(
                    glassState = glassState,
                    settingsVersion = notesSettingsVersion,
                    expanded = calendarExpanded,
                    onExpandedChange = { calendarExpanded = it }
                )
            }

            Spacer(Modifier.height(10.dp))

            // 1. 待辦事項區（與 AI 助手、桌面小工具同步；可收合以節省空間）
            val pendingCount = todos.count { !it.isDone }
            val overdueCount = todos.count { !it.isDone && it.dueAt < now }
            // #605 收合摘要優先顯示手動待辦；僅在沒有任何其他未完成待辦時才顯示系統排程項
            val pendingManualTodos = todos.filter { !it.isDone && !isSystemSchedule(it) }
            val nextUpcomingTodo = pendingManualTodos.filter { it.dueAt >= now }.minByOrNull { it.dueAt }
            val overdueFallbackTodo = if (nextUpcomingTodo == null) {
                pendingManualTodos.minByOrNull { it.dueAt }
            } else {
                null
            }
            val scheduleFallbackTodo = if (pendingManualTodos.isEmpty()) {
                todos.filter { !it.isDone && isSystemSchedule(it) }.minByOrNull { it.dueAt }
            } else {
                null
            }

            PhantomGlassCard(
                glassState = glassState,
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp,
                contentPadding = 14.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            todoSectionCollapsed.value = !todoSectionCollapsed.value
                            PhantomPrefs.setNotesTodoCollapsed(ctx, todoSectionCollapsed.value)
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.notes_s_6ba2d9, pendingCount) +
                                (if (overdueCount > 0) stringResource(R.string.notes_s_93a0a6, overdueCount) else "") + "）",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.notes_s_5dead1),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            editingTodo = null
                            showTodoEditor = true
                        },
                        modifier = Modifier.onGloballyPositioned { coords ->
                            onReportBounds(OnboardingTargets.TODO_ADD, coords.boundsInRoot())
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.notes_s_75ab7d),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            todoSectionCollapsed.value = !todoSectionCollapsed.value
                            PhantomPrefs.setNotesTodoCollapsed(ctx, todoSectionCollapsed.value)
                        }
                    ) {
                        PhantomChevron(
                            expanded = !todoSectionCollapsed.value,
                            contentDescription = if (todoSectionCollapsed.value) stringResource(R.string.notes_s_4e2eaf) else stringResource(R.string.notes_s_7ca4b5),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                // 展開狀態：篩選膠囊列 + 完整待辦清單（依智慧排序：未逾期近者在上、已逾期下移、已完成殿後）
                AnimatedVisibility(
                    visible = !todoSectionCollapsed.value,
                    enter = PhantomMotion.ExpandEnter,
                    exit = PhantomMotion.ExpandExit
                ) {
                    val todoListScrollState = key(todoFilter) { rememberScrollState() }
                    Column(modifier = Modifier.heightIn(max = maxTodoExpandedHeight)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TodoFilterMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = todoFilter == mode,
                                    onClick = { todoFilter = mode },
                                    label = {
                                        val badge = when (mode) {
                                            TodoFilterMode.ALL -> todos.size
                                            TodoFilterMode.PENDING -> pendingCount
                                            TodoFilterMode.DONE -> todos.count { it.isDone }
                                            TodoFilterMode.OVERDUE -> overdueCount
                                        }
                                        Text("${mode.label}($badge)", style = MaterialTheme.typography.labelSmall)
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (selectedTodoIds.isNotEmpty()) {
                            val selectedTodos = todos.filter { it.id in selectedTodoIds }
                            val allTodosDone = selectedTodos.isNotEmpty() && selectedTodos.all { it.isDone }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.batch_selected_count, selectedTodoIds.size),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            TextButton(
                                                onClick = {
                                                    val allSelectable = filteredTodos.take(maxBatchSelection).mapTo(LinkedHashSet()) { it.id }
                                                    selectedTodoIds = if (selectedTodoIds.size == allSelectable.size && selectedTodoIds.containsAll(allSelectable)) {
                                                        emptySet()
                                                    } else {
                                                        allSelectable
                                                    }
                                                }
                                            ) {
                                                Text(stringResource(R.string.batch_select_all), style = MaterialTheme.typography.labelSmall)
                                            }
                                            TextButton(onClick = { selectedTodoIds = emptySet() }) {
                                                Text(stringResource(R.string.common_cancel), style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                val targets = selectedTodos
                                                val targetDone = !allTodosDone
                                                val ids = targets.map { it.id }
                                                selectedTodoIds = emptySet()
                                                scope.launch {
                                                    val nowTs = System.currentTimeMillis()
                                                    withContext(Dispatchers.IO) {
                                                        db.withTransaction {
                                                            db.todoDao().setDoneByIds(ids, targetDone, if (targetDone) nowTs else null)
                                                        }
                                                        if (targetDone) {
                                                            ids.forEach { ReminderScheduler.cancelTodo(appCtx, it) }
                                                        } else {
                                                            targets.forEach { t ->
                                                                if (t.dueAt > nowTs) {
                                                                    ReminderScheduler.scheduleTodo(appCtx, t.id, t.dueAt)
                                                                }
                                                            }
                                                        }
                                                        runCatching { com.phantom.checker.widget.ReminderWidgetProvider.updateAllIfChanged(appCtx) }
                                                        runCatching { com.phantom.checker.widget.TodoTodayWidgetProvider.refreshNow(appCtx) }
                                                        runCatching { com.phantom.checker.service.StatsForegroundService.startOrRefresh(appCtx) }
                                                        com.phantom.checker.service.DesktopLinkClient.notifyTodosChanged()
                                                    }
                                                    onShowMessage(
                                                        resCtx.getString(
                                                            if (targetDone) R.string.batch_todos_completed_toast else R.string.batch_todos_reopened_toast,
                                                            ids.size
                                                        )
                                                    )
                                                }
                                            },
                                            label = {
                                                Text(
                                                    text = if (allTodosDone) stringResource(R.string.batch_todo_mark_undone) else stringResource(R.string.batch_todo_mark_done),
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        )
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                val ids = selectedTodoIds.toList()
                                                selectedTodoIds = emptySet()
                                                scope.launch {
                                                    val nowTs = System.currentTimeMillis()
                                                    val delta24h = 24L * 60L * 60L * 1000L
                                                    withContext(Dispatchers.IO) {
                                                        val updatedList = db.withTransaction {
                                                            db.todoDao().postponeDueAtByIds(ids, delta24h)
                                                            db.todoDao().byIds(ids)
                                                        }
                                                        updatedList.forEach { t ->
                                                            if (!t.isDone && t.dueAt > nowTs) {
                                                                ReminderScheduler.scheduleTodo(appCtx, t.id, t.dueAt)
                                                            } else {
                                                                ReminderScheduler.cancelTodo(appCtx, t.id)
                                                            }
                                                        }
                                                        runCatching { com.phantom.checker.widget.ReminderWidgetProvider.updateAllIfChanged(appCtx) }
                                                        runCatching { com.phantom.checker.widget.TodoTodayWidgetProvider.refreshNow(appCtx) }
                                                        runCatching { com.phantom.checker.service.StatsForegroundService.startOrRefresh(appCtx) }
                                                        com.phantom.checker.service.DesktopLinkClient.notifyTodosChanged()
                                                    }
                                                    onShowMessage(resCtx.getString(R.string.batch_todos_postponed_toast, ids.size))
                                                }
                                            },
                                            label = {
                                                Text(stringResource(R.string.batch_todo_postpone_1d), style = MaterialTheme.typography.labelSmall)
                                            }
                                        )
                                        FilterChip(
                                            selected = false,
                                            onClick = { showBatchDeleteTodosConfirm = true },
                                            label = {
                                                Text(
                                                    text = stringResource(R.string.common_delete),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(todoListScrollState)
                        ) {
                            if (filteredTodos.isEmpty()) {
                                Text(
                                    text = if (todos.isEmpty()) {
                                        stringResource(R.string.notes_s_648477)
                                    } else {
                                        stringResource(R.string.notes_s_df6772)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                val todoSelectionMode = selectedTodoIds.isNotEmpty()
                                var rowIndex = 0
                                primaryFilteredTodos.forEach { todo ->
                                    if (rowIndex++ > 0) {
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    }
                                    NotesTodoRow(
                                        todo = todo,
                                        now = now,
                                        startOfToday = startOfToday,
                                        endOfToday = endOfToday,
                                        dayMs = dayMs,
                                        onEdit = onEditTodo,
                                        onDelete = onDeleteTodo,
                                        onComplete = onCompleteTodo,
                                        onOpenMessageDetail = onOpenMessageDetail,
                                        selectionMode = todoSelectionMode,
                                        isSelected = todo.id in selectedTodoIds,
                                        onToggleSelect = { toggleTodoSelection(todo.id) },
                                        onEnterSelection = {
                                            selectedNoteIds = emptySet()
                                            toggleTodoSelection(todo.id)
                                        }
                                    )
                                }
                                if (systemScheduleTodos.isNotEmpty()) {
                                    if (rowIndex > 0) {
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    }
                                    // #605 系統排程折疊子區：預設收合、標題顯示筆數，展開後可正常勾選／編輯
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showSystemSchedules = !showSystemSchedules }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        PhantomChevron(
                                            expanded = showSystemSchedules,
                                            contentDescription = if (showSystemSchedules) {
                                                stringResource(R.string.notes_system_schedules_collapse)
                                            } else {
                                                stringResource(R.string.notes_system_schedules_expand)
                                            },
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(
                                                R.string.notes_system_schedules,
                                                systemScheduleTodos.size
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    AnimatedVisibility(
                                        visible = showSystemSchedules,
                                        enter = PhantomMotion.ExpandEnter,
                                        exit = PhantomMotion.ExpandExit
                                    ) {
                                        Column {
                                            systemScheduleTodos.forEachIndexed { idx, todo ->
                                                if (idx > 0) {
                                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                                }
                                                NotesTodoRow(
                                                    todo = todo,
                                                    now = now,
                                                    startOfToday = startOfToday,
                                                    endOfToday = endOfToday,
                                                    dayMs = dayMs,
                                                    onEdit = onEditTodo,
                                                    onDelete = onDeleteTodo,
                                                    onComplete = onCompleteTodo,
                                                    onOpenMessageDetail = onOpenMessageDetail,
                                                    selectionMode = todoSelectionMode,
                                                    isSelected = todo.id in selectedTodoIds,
                                                    onToggleSelect = { toggleTodoSelection(todo.id) },
                                                    onEnterSelection = {
                                                        selectedNoteIds = emptySet()
                                                        toggleTodoSelection(todo.id)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // 收合狀態：只顯示最快到期的未完成待辦（或最少量的提示文字）
                AnimatedVisibility(
                    visible = todoSectionCollapsed.value,
                    enter = PhantomMotion.ExpandEnter,
                    exit = PhantomMotion.ExpandExit
                ) {
                    when {
                        nextUpcomingTodo != null -> NotesTodoRow(
                            todo = nextUpcomingTodo,
                            now = now,
                            startOfToday = startOfToday,
                            endOfToday = endOfToday,
                            dayMs = dayMs,
                            onEdit = onEditTodo,
                            onDelete = onDeleteTodo,
                            onComplete = onCompleteTodo,
                            onOpenMessageDetail = onOpenMessageDetail
                        )
                        overdueFallbackTodo != null -> NotesTodoRow(
                            todo = overdueFallbackTodo,
                            now = now,
                            startOfToday = startOfToday,
                            endOfToday = endOfToday,
                            dayMs = dayMs,
                            onEdit = onEditTodo,
                            onDelete = onDeleteTodo,
                            onComplete = onCompleteTodo,
                            onOpenMessageDetail = onOpenMessageDetail
                        )
                        scheduleFallbackTodo != null -> NotesTodoRow(
                            todo = scheduleFallbackTodo,
                            now = now,
                            startOfToday = startOfToday,
                            endOfToday = endOfToday,
                            dayMs = dayMs,
                            onEdit = onEditTodo,
                            onDelete = onDeleteTodo,
                            onComplete = onCompleteTodo,
                            onOpenMessageDetail = onOpenMessageDetail
                        )
                        pendingCount == 0 && todos.isNotEmpty() -> Text(
                            text = stringResource(R.string.notes_s_a3763f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        else -> Text(
                            text = stringResource(R.string.notes_s_6cb679),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 2. 記事／備忘錄標題列 + 新增按鈕
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.notes_s_224fb0, notes.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = {
                        editingNote = null
                        showEditor = true
                    },
                    modifier = Modifier.pressableScale()
                ) {
                    Text(stringResource(R.string.notes_s_7dff4f))
                }
            }

            LaunchedEffect(noteLayout) {
                if (noteLayout != PhantomPrefs.NoteCardLayoutMode.LIST && selectedNoteIds.isNotEmpty()) {
                    selectedNoteIds = emptySet()
                }
            }

            if (noteLayout == PhantomPrefs.NoteCardLayoutMode.LIST && selectedNoteIds.isNotEmpty()) {
                val selectedNotes = notes.filter { it.id in selectedNoteIds }
                val allNotesPinned = selectedNotes.isNotEmpty() && selectedNotes.all { it.pinned }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.batch_selected_count, selectedNoteIds.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        val allSelectable = notes.take(maxBatchSelection).mapTo(LinkedHashSet()) { it.id }
                                        selectedNoteIds = if (selectedNoteIds.size == allSelectable.size && selectedNoteIds.containsAll(allSelectable)) {
                                            emptySet()
                                        } else {
                                            allSelectable
                                        }
                                    }
                                ) {
                                    Text(stringResource(R.string.batch_select_all), style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton(onClick = { selectedNoteIds = emptySet() }) {
                                    Text(stringResource(R.string.common_cancel), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val ids = selectedNoteIds.toList()
                                    val targetPin = !allNotesPinned
                                    selectedNoteIds = emptySet()
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            db.withTransaction {
                                                db.noteDao().setPinnedByIds(ids, targetPin, System.currentTimeMillis())
                                            }
                                            runCatching { com.phantom.checker.widget.NotesWidgetProvider.updateAllIfChanged(appCtx) }
                                            runCatching { com.phantom.checker.widget.QuickNoteWidgetProvider.refreshNow(appCtx) }
                                            com.phantom.checker.service.DesktopLinkClient.notifyNotesChanged()
                                        }
                                        onShowMessage(
                                            resCtx.getString(
                                                if (targetPin) R.string.batch_notes_pinned_toast else R.string.batch_notes_unpinned_toast,
                                                ids.size
                                            )
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (allNotesPinned) stringResource(R.string.common_unpin) else stringResource(R.string.common_pin),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                            FilterChip(
                                selected = false,
                                onClick = { showBatchColorNotesDialog = true },
                                label = {
                                    Text(stringResource(R.string.batch_note_color), style = MaterialTheme.typography.labelSmall)
                                }
                            )
                            FilterChip(
                                selected = false,
                                onClick = { showBatchTagNotesDialog = true },
                                label = {
                                    Text(stringResource(R.string.batch_note_tag), style = MaterialTheme.typography.labelSmall)
                                }
                            )
                            FilterChip(
                                selected = false,
                                onClick = { showBatchDeleteNotesConfirm = true },
                                label = {
                                    Text(
                                        text = stringResource(R.string.common_delete),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(if (noteLayout == PhantomPrefs.NoteCardLayoutMode.CENTER) 4.dp else 8.dp))

            // 3. 記事內容：依排列模式（一般條列 / 往下露頂部 / 中央堆疊）填滿剩餘高度；
            //    待辦收起時此容器(weight(1f))自動向上延伸，釋放滑動視野
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (notes.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        EmptyStateView(
                            icon = Icons.Default.Edit,
                            title = stringResource(R.string.notes_s_b288a3),
                            description = stringResource(R.string.notes_s_3e12a3)
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                editingNote = null
                                showEditor = true
                            }
                        ) {
                            Text(stringResource(R.string.notes_s_7dff4f))
                        }
                    }
                } else {
                    when (noteLayout) {
                        PhantomPrefs.NoteCardLayoutMode.LIST -> {
                            val noteSelectionMode = selectedNoteIds.isNotEmpty()
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 120.dp)
                            ) {
                                itemsIndexed(notes, key = { _, it -> it.id }) { noteIndex, note ->
                                  Box(modifier = Modifier.animateItem().phantomEnter(noteIndex, key = note.id)) {
                                    NoteCardItem(
                                        note = note,
                                        glassState = glassState,
                                        onOpenMessageDetail = onOpenMessageDetail,
                                        onEdit = onEditNote,
                                        onDelete = onDeleteNote,
                                        onTogglePin = onTogglePinNote,
                                        onAutoNoteLongPress = onAutoNoteLongPress,
                                        selectionMode = noteSelectionMode,
                                        isSelected = note.id in selectedNoteIds,
                                        onToggleSelect = { toggleNoteSelection(note.id) },
                                        onEnterSelection = {
                                            selectedTodoIds = emptySet()
                                            toggleNoteSelection(note.id)
                                        }
                                    )
                                  }
                                }
                            }
                        }
                        PhantomPrefs.NoteCardLayoutMode.CENTER -> {
                            // #628 中央堆疊：卡高由 132/152dp 等比收斂為 112dp（fontScale ≥1.3 時 128dp），
                            // 搭配 8dp 上下留白與 2 行緊接頂列預覽，消除中段大片空白；40dp 上下露出帶只顯示完整行。
                            // CenterFocusCardStack 本體與物理參數零改動。
                            val fontScale = LocalDensity.current.fontScale
                            val collapsedCardHeight = if (fontScale >= 1.3f) 128.dp else 112.dp
                            var expandedNoteId by remember { mutableStateOf<Long?>(null) }
                            // #617 overlay 一律由最新 notes 清單解析，避免刪除／編輯後顯示過期快照
                            val expandedNote = notes.firstOrNull { it.id == expandedNoteId }
                            LaunchedEffect(expandedNoteId, notes) {
                                val id = expandedNoteId
                                if (id != null && notes.none { it.id == id }) {
                                    // 記事已被刪除或清單重算消失 → 自動收合，不殘留幽靈卡
                                    expandedNoteId = null
                                }
                            }
                            val toggleExpanded: (NoteEntity) -> Unit = { target ->
                                expandedNoteId = if (expandedNoteId == target.id) null else target.id
                            }
                            BackHandler(enabled = expandedNoteId != null) { expandedNoteId = null }
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val expandedCardHeight = (maxHeight * 0.74f)
                                    .coerceAtMost((maxHeight - 16.dp).coerceAtLeast(120.dp))
                                    .coerceAtLeast(120.dp)
                                val scrimAlpha by animateFloatAsState(
                                    targetValue = if (expandedNoteId != null) 0.38f else 0f,
                                    animationSpec = tween(180),
                                    label = "noteExpandScrim"
                                )
                                CenterFocusCardStack(
                                    items = notes,
                                    key = { it.id },
                                    modifier = Modifier.fillMaxSize(),
                                    cardHeight = collapsedCardHeight,
                                    edgeGap = 6.dp
                                ) { note ->
                                    NoteCardItem(
                                        note = note,
                                        glassState = glassState,
                                        contentMaxLines = 2,
                                        overlapOpaque = true,
                                        onToggleExpand = { toggleExpanded(note) },
                                        onOpenMessageDetail = onOpenMessageDetail,
                                        onEdit = onEditNote,
                                        onDelete = onDeleteNote,
                                        onTogglePin = onTogglePinNote,
                                        onAutoNoteLongPress = onAutoNoteLongPress
                                    )
                                }
                                if (scrimAlpha > 0.001f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = scrimAlpha))
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { expandedNoteId = null }
                                    )
                                }
                                val shownNote = expandedNote
                                val overlayVisible = expandedNoteId != null && shownNote != null
                                // #604 展開／收合以高度動畫呈現（等效 animateContentSize），內容超出時裁切
                                val overlayHeight by animateDpAsState(
                                    targetValue = if (overlayVisible) expandedCardHeight else 0.dp,
                                    animationSpec = tween(220),
                                    label = "noteExpandHeight"
                                )
                                val overlayAlpha by animateFloatAsState(
                                    targetValue = if (overlayVisible) 1f else 0f,
                                    animationSpec = tween(160),
                                    label = "noteExpandAlpha"
                                )
                                if (shownNote != null && overlayHeight > 0.dp && overlayAlpha > 0.001f) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(0.94f)
                                                .height(overlayHeight)
                                                .clipToBounds()
                                                .alpha(overlayAlpha)
                                        ) {
                                            NoteCardItem(
                                                note = shownNote,
                                                glassState = glassState,
                                                contentMaxLines = Int.MAX_VALUE,
                                                overlapOpaque = true,
                                                expanded = true,
                                                onToggleExpand = { expandedNoteId = null },
                                                onOpenMessageDetail = onOpenMessageDetail,
                                                onEdit = { target ->
                                                    // #617 進入編輯器即收合 overlay；儲存後堆疊由最新 notes 重繪
                                                    expandedNoteId = null
                                                    onEditNote(target)
                                                },
                                                onDelete = onDeleteNote,
                                                onTogglePin = onTogglePinNote,
                                                onAutoNoteLongPress = onAutoNoteLongPress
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

    // 自動記事規則浮動面板：位於 BoxWithConstraints 作用域內，以取得 maxWidth/maxHeight 與 BoxScope.align


        BackHandler(enabled = showMemoRulesPanel) {
            showMemoRulesPanel = false
        }

        if (showMemoRulesPanel) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showMemoRulesPanel = false }
                    )
            )
        }

        val panelWidth = minOf(340.dp, maxWidth * 0.9f)
        val panelMaxHeight = maxHeight * 0.65f
        val autoSkipWhitelist = remember(notesSettingsVersion) {
            PhantomPrefs.getAutoSkipAiWhitelist(appCtx)
        }
        var showExcludeAppPicker by remember { mutableStateOf(false) }
        var recentAppsForExclude by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

        AnimatedVisibility(
            visible = showMemoRulesPanel,
            enter = expandHorizontally(
                expandFrom = Alignment.End,
                animationSpec = spring(stiffness = 380f, dampingRatio = 0.85f)
            ) + expandVertically(
                expandFrom = Alignment.Top,
                animationSpec = spring(stiffness = 380f, dampingRatio = 0.85f)
            ) + fadeIn(animationSpec = tween(250)),
            exit = shrinkHorizontally(
                shrinkTowards = Alignment.End,
                animationSpec = tween(200)
            ) + shrinkVertically(
                shrinkTowards = Alignment.Top,
                animationSpec = tween(200)
            ) + fadeOut(animationSpec = tween(200)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 52.dp)
        ) {
            PhantomFloatingSurface(
                modifier = Modifier
                    .width(panelWidth)
                    .heightIn(max = panelMaxHeight),
                cornerRadius = 20.dp,
                contentPadding = 14.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.notes_s_5d095e, memoRules.size),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val apps = withContext(Dispatchers.IO) {
                                            val fromMsgs = db.messageDao().recent()
                                                .filter { it.packageName.isNotBlank() }
                                                .map { it.packageName to it.appLabel.ifBlank { it.packageName } }
                                            val fromRules = memoRules
                                                .filter { !it.packageName.isNullOrBlank() }
                                                .map { it.packageName!! to it.packageName }
                                            (fromMsgs + fromRules)
                                                .distinctBy { it.first }
                                                .sortedBy { it.second.lowercase(Locale.ROOT) }
                                        }
                                        recentAppsForExclude = apps
                                        showExcludeAppPicker = true
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.pressableScale()
                            ) {
                                Text(
                                    stringResource(R.string.memo_exclude_app_picker_btn),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            OutlinedButton(
                                onClick = { showManualMemoRuleDialog = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.pressableScale()
                            ) {
                                Text(
                                    stringResource(R.string.common_manual_add),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.notes_s_81a316),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.notes_s_ffb49f),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = nlMemoRuleInput,
                                onValueChange = { nlMemoRuleInput = it },
                                placeholder = { Text(stringResource(R.string.notes_s_464d7e)) },
                                singleLine = true,
                                enabled = !isParsingMemoRule,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val text = nlMemoRuleInput.trim()
                                    if (text.isEmpty() || isParsingMemoRule) return@Button
                                    isParsingMemoRule = true
                                    scope.launch {
                                        try {
                                            val result = AiClient.parseMemoRule(appCtx, text)
                                            result.fold(
                                                onSuccess = { parsed ->
                                                    pendingNlMemoRule = parsed
                                                },
                                                onFailure = { err ->
                                                    onShowMessage(err.message ?: resCtx.getString(R.string.notes_s_a71edd))
                                                }
                                            )
                                        } finally {
                                            isParsingMemoRule = false
                                        }
                                    }
                                },
                                enabled = nlMemoRuleInput.isNotBlank() && !isParsingMemoRule
                            ) {
                                if (isParsingMemoRule) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text(stringResource(R.string.common_send))
                                }
                            }
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (memoRules.isEmpty()) {
                            item(key = "memo_rules_empty") {
                                Text(
                                    text = stringResource(R.string.notes_s_53c20d),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(memoRules, key = { "memo_rule_${it.id}" }) { rule ->
                                val (badgeContainer, badgeContent, badgeText) = when (rule.action) {
                                    com.phantom.checker.data.MemoRuleEntity.ACTION_NOTE -> Triple(
                                        MaterialTheme.colorScheme.tertiaryContainer,
                                        MaterialTheme.colorScheme.onTertiaryContainer,
                                        stringResource(R.string.notes_s_341b62)
                                    )
                                    com.phantom.checker.data.MemoRuleEntity.ACTION_TODO -> Triple(
                                        MaterialTheme.colorScheme.primaryContainer,
                                        MaterialTheme.colorScheme.onPrimaryContainer,
                                        stringResource(R.string.notes_s_b9fb67)
                                    )
                                    else -> Triple(
                                        MaterialTheme.colorScheme.errorContainer,
                                        MaterialTheme.colorScheme.onErrorContainer,
                                        stringResource(R.string.notes_s_b0edc4)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = com.phantom.checker.ui.phantomSurfaceAlpha(0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Surface(color = badgeContainer, shape = RoundedCornerShape(6.dp)) {
                                                    Text(
                                                        text = badgeText,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = badgeContent,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                                Text(
                                                    text = com.phantom.checker.util.MemoRuleEngine.formatConditionSummary(rule),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        com.phantom.checker.ui.components.FluidSwitch(
                                            checked = rule.isEnabled,
                                            onCheckedChange = { enabled ->
                                                scope.launch {
                                                    withContext(Dispatchers.IO) {
                                                        db.memoRuleDao().update(rule.copy(isEnabled = enabled))
                                                        com.phantom.checker.service.NotificationCollectorService.invalidateRuleCaches()
                                                    }
                                                }
                                            }
                                        )
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    withContext(Dispatchers.IO) {
                                                        db.memoRuleDao().deleteById(rule.id)
                                                        com.phantom.checker.service.NotificationCollectorService.invalidateRuleCaches()
                                                    }
                                                    onShowMessage(resCtx.getString(R.string.notes_s_d1215f))
                                                }
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = stringResource(R.string.notes_s_a287b5),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // #696 自動不分析白名單管理區（可檢視並一鍵加回 AI 分析）
                        item(key = "auto_skip_whitelist_header") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                HorizontalDivider()
                                Text(
                                    text = stringResource(R.string.auto_skip_whitelist_section_title, autoSkipWhitelist.size),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.auto_skip_whitelist_section_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (autoSkipWhitelist.isEmpty()) {
                            item(key = "auto_skip_whitelist_empty") {
                                Text(
                                    text = stringResource(R.string.auto_skip_whitelist_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(autoSkipWhitelist, key = { "auto_skip_${it.signature}" }) { entry ->
                                val label = entry.titlePreview.ifBlank { entry.appLabel.ifBlank { entry.packageName } }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = com.phantom.checker.ui.phantomSurfaceAlpha(0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.appLabel.ifBlank { entry.packageName },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                PhantomPrefs.removeAutoSkipAiWhitelistEntry(appCtx, entry.signature)
                                                onShowMessage(resCtx.getString(R.string.auto_skip_whitelist_removed_toast, label))
                                            }
                                        ) {
                                            Text(
                                                text = stringResource(R.string.auto_skip_whitelist_remove_btn),
                                                style = MaterialTheme.typography.labelMedium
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

        if (showExcludeAppPicker) {
            AlertDialog(
                onDismissRequest = { showExcludeAppPicker = false },
                title = { Text(stringResource(R.string.memo_exclude_app_picker_title)) },
                text = {
                    if (recentAppsForExclude.isEmpty()) {
                        Text(
                            text = stringResource(R.string.memo_exclude_app_picker_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(recentAppsForExclude, key = { "exclude_app_${it.first}" }) { (pkg, appName) ->
                                val existingRule = memoRules.firstOrNull {
                                    it.action == com.phantom.checker.data.MemoRuleEntity.ACTION_NEVER &&
                                        it.packageName == pkg &&
                                        it.sender.isNullOrBlank() &&
                                        it.keyword.isNullOrBlank() &&
                                        it.isEnabled
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = appName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (appName != pkg) {
                                            Text(
                                                text = pkg,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (existingRule != null) {
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    withContext(Dispatchers.IO) {
                                                        db.memoRuleDao().deleteById(existingRule.id)
                                                        com.phantom.checker.service.NotificationCollectorService.invalidateRuleCaches()
                                                    }
                                                    onShowMessage(resCtx.getString(R.string.memo_exclude_app_removed_toast, appName))
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(stringResource(R.string.memo_exclude_app_action_reinclude), style = MaterialTheme.typography.labelMedium)
                                        }
                                    } else {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    withContext(Dispatchers.IO) {
                                                        db.memoRuleDao().insert(
                                                            com.phantom.checker.data.MemoRuleEntity(
                                                                packageName = pkg,
                                                                sender = null,
                                                                keyword = null,
                                                                action = com.phantom.checker.data.MemoRuleEntity.ACTION_NEVER,
                                                                isEnabled = true,
                                                                createdAt = System.currentTimeMillis(),
                                                                source = com.phantom.checker.data.MemoRuleEntity.SOURCE_MANUAL
                                                            )
                                                        )
                                                        com.phantom.checker.service.NotificationCollectorService.invalidateRuleCaches()
                                                    }
                                                    onShowMessage(resCtx.getString(R.string.memo_exclude_app_added_toast, appName))
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(stringResource(R.string.memo_exclude_app_action_exclude), style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showExcludeAppPicker = false }) {
                        Text(stringResource(R.string.common_close))
                    }
                }
            )
        }
    }

    if (showManualMemoRuleDialog) {
        ManualMemoRuleDialog(
            onDismiss = { showManualMemoRuleDialog = false },
            onSave = { pkg, sender, keyword, action ->
                showManualMemoRuleDialog = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        db.memoRuleDao().insert(
                            com.phantom.checker.data.MemoRuleEntity(
                                packageName = pkg,
                                sender = sender,
                                keyword = keyword,
                                action = action,
                                isEnabled = true,
                                createdAt = System.currentTimeMillis(),
                                source = com.phantom.checker.data.MemoRuleEntity.SOURCE_MANUAL
                            )
                        )
                        com.phantom.checker.service.NotificationCollectorService.invalidateRuleCaches()
                    }
                    onShowMessage(resCtx.getString(R.string.notes_s_99387e))
                }
            }
        )
    }

    pendingNlMemoRule?.let { parsed ->
        val summary = buildString {
            val parts = listOfNotNull(
                parsed.app?.let { "App $it" },
                parsed.sender?.let { resCtx.getString(R.string.notes_s_0e15ed, it) },
                parsed.keyword?.let { resCtx.getString(R.string.notes_s_e450f6, it) }
            )
            append(parts.joinToString("／"))
            append(" → ")
            append(com.phantom.checker.util.MemoRuleEngine.actionLabel(parsed.memoAction))
        }
        AlertDialog(
            onDismissRequest = { pendingNlMemoRule = null },
            title = { Text(stringResource(R.string.notes_s_e2bfad)) },
            text = { Text(summary) },
            confirmButton = {
                Button(onClick = {
                    val rule = parsed
                    pendingNlMemoRule = null
                    nlMemoRuleInput = ""
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            db.memoRuleDao().insert(
                                com.phantom.checker.data.MemoRuleEntity(
                                    packageName = rule.app,
                                    sender = rule.sender,
                                    keyword = rule.keyword,
                                    action = rule.memoAction,
                                    isEnabled = true,
                                    createdAt = System.currentTimeMillis(),
                                    source = com.phantom.checker.data.MemoRuleEntity.SOURCE_CHAT
                                )
                            )
                            com.phantom.checker.service.NotificationCollectorService.invalidateRuleCaches()
                        }
                        onShowMessage(resCtx.getString(R.string.notes_s_99387e))
                    }
                }) {
                    Text(stringResource(R.string.common_confirm_create))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingNlMemoRule = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    neverMemoTargetMsg?.let { srcMsg ->
        NeverAutoMemoConfirmDialog(
            packageName = srcMsg.packageName,
            appLabel = srcMsg.appLabel,
            sender = srcMsg.sender,
            defaultKeyword = srcMsg.content,
            onDismiss = { neverMemoTargetMsg = null },
            onConfirm = { pkg, snd, kw ->
                neverMemoTargetMsg = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        db.memoRuleDao().insert(
                            com.phantom.checker.data.MemoRuleEntity(
                                packageName = pkg,
                                sender = snd,
                                keyword = kw,
                                action = com.phantom.checker.data.MemoRuleEntity.ACTION_NEVER,
                                isEnabled = true,
                                createdAt = System.currentTimeMillis(),
                                source = com.phantom.checker.data.MemoRuleEntity.SOURCE_DETAIL
                            )
                        )
                        com.phantom.checker.service.NotificationCollectorService.invalidateRuleCaches()
                    }
                    onShowMessage(resCtx.getString(R.string.notes_s_b617bb))
                }
            }
        )
    }

    neverMemoFallbackNote?.let { targetNote ->
        NeverAutoMemoConfirmDialog(
            packageName = null,
            appLabel = targetNote.relatedAppLabel.orEmpty(),
            sender = targetNote.relatedAppLabel,
            defaultKeyword = targetNote.content,
            onDismiss = { neverMemoFallbackNote = null },
            onConfirm = { pkg, snd, kw ->
                neverMemoFallbackNote = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        db.memoRuleDao().insert(
                            com.phantom.checker.data.MemoRuleEntity(
                                packageName = pkg,
                                sender = snd,
                                keyword = kw,
                                action = com.phantom.checker.data.MemoRuleEntity.ACTION_NEVER,
                                isEnabled = true,
                                createdAt = System.currentTimeMillis(),
                                source = com.phantom.checker.data.MemoRuleEntity.SOURCE_DETAIL
                            )
                        )
                        com.phantom.checker.service.NotificationCollectorService.invalidateRuleCaches()
                    }
                    onShowMessage(resCtx.getString(R.string.notes_s_b617bb))
                }
            }
        )
    }

    val nq = notesSearchQuery.trim()
    val matchedTodos = remember(todos, nq) {
        if (nq.isEmpty()) emptyList()
        else todos.filter {
            it.title.contains(nq, ignoreCase = true) || it.notes.contains(nq, ignoreCase = true)
        }
    }
    val matchedNotes = remember(notes, nq) {
        if (nq.isEmpty()) emptyList()
        else notes.filter {
            (it.relatedAppLabel?.contains(nq, ignoreCase = true) == true) || it.content.contains(nq, ignoreCase = true)
        }
    }
    PhantomFullScreenSearchOverlay(
        visible = showNotesSearch,
        query = notesSearchQuery,
        onQueryChange = { notesSearchQuery = it },
        onDismiss = { showNotesSearch = false },
        placeholder = stringResource(R.string.notes_s_6c8ee0),
        resultsContent = {
            if (nq.isEmpty()) {
                item(key = "notes_search_hint") {
                    Text(
                        text = stringResource(R.string.notes_s_78afb8),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            } else if (matchedTodos.isEmpty() && matchedNotes.isEmpty()) {
                item(key = "notes_search_empty") {
                    Text(
                        text = stringResource(R.string.notes_s_87b3dd, nq),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            } else {
                if (matchedTodos.isNotEmpty()) {
                    item(key = "notes_search_todos_hdr") {
                        Text(
                            text = stringResource(R.string.notes_s_bc1472, matchedTodos.size),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    items(matchedTodos, key = { "todo_${it.id}" }) { todo ->
                        PhantomGlassCard(
                            glassState = glassState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showNotesSearch = false
                                    editingTodo = todo
                                    showTodoEditor = true
                                },
                            cornerRadius = 14.dp,
                            contentPadding = 12.dp
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = todo.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        textDecoration = if (todo.isDone) TextDecoration.LineThrough else TextDecoration.None
                                    )
                                    Text(
                                        text = PhantomPrefs.formatMessageTime(appCtx, todo.dueAt, includeDate = true),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (todo.notes.isNotBlank()) {
                                        Text(
                                            text = todo.notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (todo.relatedMessageId != null) {
                                    IconButton(
                                        onClick = {
                                            showNotesSearch = false
                                            onOpenMessageDetail(todo.relatedMessageId)
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Info,
                                            contentDescription = stringResource(R.string.notes_s_7f4858),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (matchedNotes.isNotEmpty()) {
                    item(key = "notes_search_notes_hdr") {
                        Text(
                            text = stringResource(R.string.notes_s_dc660e, matchedNotes.size),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    items(matchedNotes, key = { "note_${it.id}" }) { note ->
                        PhantomGlassCard(
                            glassState = glassState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showNotesSearch = false
                                    editingNote = note
                                    showEditor = true
                                },
                            cornerRadius = 14.dp,
                            contentPadding = 12.dp
                        ) {
                            val appLabel = note.relatedAppLabel
                            if (!appLabel.isNullOrBlank()) {
                                Text(
                                    text = appLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = note.content,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    )
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteEditorDialog(
    initial: NoteEntity?,
    onDismiss: () -> Unit,
    onSave: (content: String, colorHex: String?) -> Unit
) {
    var content by remember(initial) { mutableStateOf(initial?.content ?: "") }
    var selectedColor by remember(initial) { mutableStateOf(initial?.colorHex) }
    val colorOptions = listOf<Pair<String?, String>>(
        null to stringResource(R.string.common_default),
        "#EF5350" to stringResource(R.string.color_red),
        "#FFA726" to stringResource(R.string.color_orange),
        "#66BB6A" to stringResource(R.string.color_green),
        "#42A5F5" to stringResource(R.string.color_blue),
        "#AB47BC" to stringResource(R.string.color_purple)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) stringResource(R.string.notes_s_7dff4f) else stringResource(R.string.notes_s_a5ab2c)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text(stringResource(R.string.notes_s_1ad989)) },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.notes_s_02cd43),
                    style = MaterialTheme.typography.labelMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    colorOptions.forEach { (hex, label) ->
                        FilterChip(
                            selected = selectedColor == hex,
                            onClick = { selectedColor = hex },
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = content.trim().isNotEmpty(),
                onClick = { onSave(content.trim(), selectedColor) }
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


@Composable
internal fun ManualMemoRuleDialog(
    onDismiss: () -> Unit,
    onSave: (packageName: String?, sender: String?, keyword: String?, action: String) -> Unit
) {
    val ctx = LocalContext.current
    var pkgText by remember { mutableStateOf("") }
    var senderText by remember { mutableStateOf("") }
    var keywordText by remember { mutableStateOf("") }
    var selectedAction by remember { mutableStateOf(com.phantom.checker.data.MemoRuleEntity.ACTION_NEVER) }
    var showAppDropdown by remember { mutableStateOf(false) }
    var appOptions by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    LaunchedEffect(Unit) {
        appOptions = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val fromDb = runCatching {
                AppDatabaseHolder.db(ctx.applicationContext).messageDao().groupByApp()
                    .map { it.packageName to it.appLabel.ifBlank { it.packageName } }
            }.getOrDefault(emptyList())
            val installed = runCatching {
                pm.getInstalledApplications(0)
                    .filter { (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }
                    .map { it.packageName to pm.getApplicationLabel(it).toString() }
            }.getOrDefault(emptyList())
            (fromDb + installed)
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }
        }
    }

    val isValid = pkgText.isNotBlank() || senderText.isNotBlank() || keywordText.isNotBlank()

    PhantomDialog(onDismissRequest = onDismiss) {
        Text(
            text = stringResource(R.string.notes_s_f31f8a),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                Text(
                    text = stringResource(R.string.notes_s_0bb6e1),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box {
                    OutlinedTextField(
                        value = pkgText,
                        onValueChange = { pkgText = it },
                        label = { Text(stringResource(R.string.notes_s_c81e40)) },
                        placeholder = { Text(stringResource(R.string.notes_s_d0af33)) },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { showAppDropdown = true }) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.notes_s_563220)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    DropdownMenu(
                        expanded = showAppDropdown,
                        onDismissRequest = { showAppDropdown = false }
                    ) {
                        appOptions.take(40).forEach { (pkg, label) ->
                            DropdownMenuItem(
                                text = { Text("$label ($pkg)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    pkgText = pkg
                                    showAppDropdown = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = senderText,
                    onValueChange = { senderText = it },
                    label = { Text(stringResource(R.string.notes_s_b4dc31)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = keywordText,
                    onValueChange = { keywordText = it },
                    label = { Text(stringResource(R.string.notes_s_a471b9)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.notes_s_048f23),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                listOf(
                    com.phantom.checker.data.MemoRuleEntity.ACTION_NEVER to stringResource(R.string.notes_s_3740f0),
                    com.phantom.checker.data.MemoRuleEntity.ACTION_TODO to stringResource(R.string.notes_s_cf23d4),
                    com.phantom.checker.data.MemoRuleEntity.ACTION_NOTE to stringResource(R.string.notes_s_a94618)
                ).forEach { (act, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedAction = act },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedAction == act,
                            onClick = { selectedAction = act }
                        )
                        Text(text = label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
            Button(
                onClick = {
                    onSave(
                        pkgText.trim().takeIf { it.isNotEmpty() },
                        senderText.trim().takeIf { it.isNotEmpty() },
                        keywordText.trim().takeIf { it.isNotEmpty() },
                        selectedAction
                    )
                },
                enabled = isValid
            ) {
                Text(stringResource(R.string.common_save))
            }
        }
    }

}

private enum class CalendarRangeMode(@StringRes val labelRes: Int, val days: Long) {
    DAY(R.string.notes_calendar_day, 1L),
    WEEK(R.string.notes_calendar_week, 7L),
    MONTH(R.string.notes_calendar_month, 31L)
}

/**
 * #373 本機行事曆區（日／週／月檢視）：
 * - 未授權或 0 個日曆被勾選時絕不靜默空白，直接顯示導引卡「前往設定勾選日曆」直達按鈕。
 * - 已勾選時僅查已勾選日曆，全程 Dispatchers.IO，支援日／週／月範圍切換與深色／大字體不破版。
 */
@Composable
private fun LocalCalendarSectionCard(
    glassState: HazeState,
    settingsVersion: Long,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit
) {
    val resCtx = LocalContext.current
    val ctx = LocalContext.current
    val appCtx = ctx.applicationContext
    var rangeMode by remember { mutableStateOf(CalendarRangeMode.WEEK) }
    var events by remember { mutableStateOf<List<com.phantom.checker.util.CalendarBridge.CalendarEventInstance>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    val hasPerm = remember(settingsVersion) { com.phantom.checker.util.CalendarBridge.hasReadPermission(appCtx) }
    val selectedIds = remember(settingsVersion) { PhantomPrefs.getSelectedCalendarIds(appCtx) }
    val isReady = hasPerm && selectedIds.isNotEmpty()

    LaunchedEffect(isReady, expanded, rangeMode, settingsVersion) {
        if (!isReady || !expanded) {
            if (!isReady) events = emptyList()
            return@LaunchedEffect
        }
        loading = true
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val beginMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = today.plusDays(rangeMode.days).atStartOfDay(zone).toInstant().toEpochMilli()
        events = runCatching {
            com.phantom.checker.util.CalendarBridge.queryInstances(appCtx, beginMs, endMs, selectedIds)
        }.getOrDefault(emptyList())
        loading = false
    }

    PhantomGlassCard(
        glassState = glassState,
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        contentPadding = 12.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onExpandedChange(!expanded) },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isReady) {
                            stringResource(R.string.notes_s_3366b0, selectedIds.size)
                        } else {
                            stringResource(R.string.notes_s_5c7b7b)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                PhantomChevron(
 expanded = expanded,
                    contentDescription = if (expanded) stringResource(R.string.notes_s_84a18c) else stringResource(R.string.notes_s_d46f99),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!isReady) {
                // 0 個日曆被勾選或未授權時不得靜默空白：始終顯示明確導引卡與直達設定按鈕
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (!hasPerm) {
                            stringResource(R.string.notes_s_ac225c)
                        } else {
                            stringResource(R.string.notes_s_4ecd0e)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            val intent = Intent(ctx, com.phantom.checker.ui.SettingsActivity::class.java).apply {
                                putExtra("highlight_card_key", "memory_assistant")
                            }
                            ctx.startActivity(intent)
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(stringResource(R.string.notes_s_f6cda0), style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else if (expanded) {
                com.phantom.checker.ui.components.PhantomSecondaryTabRow(
                    tabs = CalendarRangeMode.entries.map { stringResource(it.labelRes) },
                    selectedIndex = rangeMode.ordinal,
                    onSelect = { idx -> rangeMode = CalendarRangeMode.entries[idx] }
                )
                if (loading) {
                    Text(
                        text = stringResource(R.string.notes_s_72f354),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (events.isEmpty()) {
                    Text(
                        text = stringResource(R.string.notes_s_273431, stringResource(rangeMode.labelRes)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val zone = remember { java.time.ZoneId.systemDefault() }
                    val dateFmt = remember { java.time.format.DateTimeFormatter.ofPattern("MM/dd", java.util.Locale.US) }
                    val timeFmt = remember { java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.US) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        events.take(20).forEach { ev ->
                            val timeLabel = if (ev.allDay) {
                                val d = java.time.Instant.ofEpochMilli(ev.beginMs)
                                    .atZone(java.time.ZoneOffset.UTC)
                                    .toLocalDate()
                                resCtx.getString(R.string.notes_s_d15fdd, d.format(dateFmt))
                            } else {
                                val s = java.time.Instant.ofEpochMilli(ev.beginMs).atZone(zone)
                                val e = java.time.Instant.ofEpochMilli(ev.endMs).atZone(zone)
                                "${s.format(dateFmt)} ${s.format(timeFmt)}–${e.format(timeFmt)}"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = timeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = ev.title + (ev.location?.let { " · $it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

