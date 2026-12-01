package com.phantom.checker.ui.chat

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phantom.checker.R
import com.phantom.checker.data.MessageEntity
import com.phantom.checker.data.NoteEntity
import com.phantom.checker.service.AppDatabaseHolder
import com.phantom.checker.shared.QuotePromptItem
import com.phantom.checker.ui.LocalHighContrast
import com.phantom.checker.ui.components.GlassTier
import com.phantom.checker.ui.components.glassSurface
import com.phantom.checker.ui.components.pressableScale
import com.phantom.checker.ui.phantomSemantic
import com.phantom.checker.ui.warning
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MicVectorIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "VoiceMic",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 14f)
            curveToRelative(1.66f, 0f, 3f, -1.34f, 3f, -3f)
            verticalLineTo(5f)
            curveToRelative(0f, -1.66f, -1.34f, -3f, -3f, -3f)
            reflectiveCurveTo(9f, 3.34f, 9f, 5f)
            verticalLineToRelative(6f)
            curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f)
            close()
            moveTo(17f, 11f)
            curveToRelative(0f, 2.76f, -2.24f, 5f, -5f, 5f)
            reflectiveCurveToRelative(-5f, -2.24f, -5f, -5f)
            horizontalLineTo(5f)
            curveToRelative(0f, 3.53f, 2.61f, 6.43f, 6f, 6.92f)
            verticalLineTo(21f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(-3.08f)
            curveToRelative(3.39f, -0.49f, 6f, -3.39f, 6f, -6.92f)
            horizontalLineToRelative(-2f)
            close()
        }
    }.build()
}

/**
 * Pure local token estimator for real-time input budget feedback.
 */
fun estimateLocalTokens(inputText: String, pendingQuotes: List<QuotePromptItem>): Int {
    fun countText(s: String): Double {
        if (s.isBlank()) return 0.0
        var cjk = 0
        var nonCjkChars = 0
        for (ch in s) {
            if (Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN) {
                cjk++
            } else if (!ch.isWhitespace()) {
                nonCjkChars++
            }
        }
        return cjk * 0.7 + (nonCjkChars / 4.0) * 1.3
    }
    var total = countText(inputText)
    for (q in pendingQuotes) {
        total += countText(q.sender) + countText(q.content) + 12.0
    }
    return total.toInt().coerceAtLeast(0)
}

/**
 * Layer 2 dual-tier floating input capsule for the AI workbench:
 * - Upper tier: provider switcher, @ context picker, web search chip, live local token estimate
 * - Lower tier: attach button slot, adaptive borderless text input, D3-A RecognizerIntent voice button, send button
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatFloatingInputCapsule(
    glassState: HazeState,
    inputText: String,
    onInputTextChange: (String) -> Unit,
    pendingQuotes: List<QuotePromptItem>,
    onAttachQuote: (QuotePromptItem) -> Unit,
    onAppendContextText: (String) -> Unit,
    webSearchEnabled: Boolean,
    webSearchSupported: Boolean,
    onToggleWebSearch: () -> Unit,
    canSend: Boolean,
    onSend: () -> Unit,
    providerSwitcherSlot: @Composable () -> Unit,
    attachButtonSlot: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    val highContrast = LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var showContextSheet by remember { mutableStateOf(false) }

    val voicePromptText = stringResource(R.string.chat_voice_prompt)
    val voiceAvailable = remember(ctx) {
        val probe = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        }
        runCatching { ctx.packageManager.resolveActivity(probe, 0) != null }.getOrDefault(false)
    }
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                val merged = if (inputText.isBlank()) spoken else "$inputText $spoken"
                onInputTextChange(merged)
            }
        }
    }

    val estimatedTokens = remember(inputText, pendingQuotes) {
        estimateLocalTokens(inputText, pendingQuotes)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .glassSurface(
                state = glassState,
                fallbackColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isDark) 0.92f else 0.96f),
                cornerRadius = 24.dp,
                tier = GlassTier.FLOATING,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Upper tier: model switcher, @ context picker, web search toggle, local token estimate
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item(key = "capsule_provider") {
                providerSwitcherSlot()
            }
            item(key = "capsule_context") {
                FilterChip(
                    selected = showContextSheet,
                    onClick = { showContextSheet = true },
                    label = {
                        Text(
                            text = stringResource(R.string.chat_context_chip),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    },
                )
            }
            item(key = "capsule_web") {
                FilterChip(
                    selected = webSearchEnabled && webSearchSupported,
                    onClick = onToggleWebSearch,
                    label = {
                        Text(
                            text = if (webSearchEnabled && webSearchSupported) {
                                stringResource(R.string.chat_s_89f22e)
                            } else {
                                stringResource(R.string.chat_s_c5c547)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    },
                    modifier = Modifier.alpha(if (webSearchSupported) 1f else 0.5f),
                )
            }
            if (estimatedTokens > 0) {
                item(key = "capsule_tokens") {
                    val overBudget = estimatedTokens > 3000
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (overBudget) MaterialTheme.colorScheme.warning.copy(alpha = 0.16f)
                                else semantic.aiReasoningContainer.copy(alpha = 0.65f)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.chat_token_estimate, estimatedTokens),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (overBudget) MaterialTheme.colorScheme.warning else semantic.aiReasoning,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Lower tier: attach + borderless adaptive input + optional voice input + 40dp send button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            attachButtonSlot()

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (inputText.isEmpty()) {
                    Text(
                        text = stringResource(R.string.chat_s_3898c4),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = inputText,
                    onValueChange = onInputTextChange,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (voiceAvailable) {
                IconButton(
                    onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, voicePromptText)
                        }
                        runCatching { voiceLauncher.launch(intent) }
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = MicVectorIcon,
                        contentDescription = stringResource(R.string.chat_voice_input),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Button(
                onClick = onSend,
                enabled = canSend,
                shape = CircleShape,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .size(40.dp)
                    .pressableScale(0.90f),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.common_send),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }

    if (showContextSheet) {
        ChatContextPickerSheet(
            onDismiss = { showContextSheet = false },
            onSelectMessage = { quote ->
                showContextSheet = false
                onAttachQuote(quote)
            },
            onSelectNote = { noteText ->
                showContextSheet = false
                onAppendContextText(noteText)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatContextPickerSheet(
    onDismiss: () -> Unit,
    onSelectMessage: (QuotePromptItem) -> Unit,
    onSelectNote: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var recentMessages by remember { mutableStateOf<List<MessageEntity>>(emptyList()) }
    var pinnedNotes by remember { mutableStateOf<List<NoteEntity>>(emptyList()) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val db = AppDatabaseHolder.db(ctx.applicationContext)
            recentMessages = runCatching { db.messageDao().all().take(12) }.getOrDefault(emptyList())
            pinnedNotes = runCatching { db.noteDao().all().take(6) }.getOrDefault(emptyList())
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_context_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (recentMessages.isNotEmpty()) {
                    item(key = "ctx_hdr_msgs") {
                        Text(
                            text = stringResource(R.string.chat_context_recent_messages),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    items(recentMessages, key = { "ctx_m_${it.id}" }) { m ->
                        val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelectMessage(
                                        QuotePromptItem(
                                            messageId = m.id,
                                            appLabel = m.appLabel.ifBlank { m.packageName },
                                            sender = m.sender,
                                            timeText = runCatching { fmt.format(Date(m.timestamp)) }.getOrDefault(""),
                                            content = m.content,
                                            riskLabel = m.riskLabel,
                                            riskScore = m.riskScore,
                                            tags = emptyList(),
                                        )
                                    )
                                },
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "${m.appLabel} · ${m.sender}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = m.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (pinnedNotes.isNotEmpty()) {
                    item(key = "ctx_hdr_notes") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.chat_context_pinned_notes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    items(pinnedNotes, key = { "ctx_n_${it.id}" }) { n ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelectNote(n.content)
                                },
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = n.content.lineSequence().firstOrNull().orEmpty().ifBlank { n.content.take(28) },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = n.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (recentMessages.isEmpty() && pinnedNotes.isEmpty()) {
                    item(key = "ctx_empty") {
                        Text(
                            text = stringResource(R.string.chat_context_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
