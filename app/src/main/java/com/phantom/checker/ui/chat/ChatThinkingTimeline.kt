package com.phantom.checker.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phantom.checker.R
import com.phantom.checker.ui.components.PhantomChevron
import com.phantom.checker.ui.components.PhantomMotion
import com.phantom.checker.ui.phantomSemantic
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * #662 思維鏈（CoT）細線收納＋即時秒數計時器：
 * - 左側 1.5dp 垂直極光紫漸層導引線（aiAuroraStops）
 * - 串流中僅更新單一 elapsedTenths，結束即停止協程（零背景輪詢）
 * - 預設收合，展開採 PhantomMotion.ExpandEnter
 */
@Composable
fun ChatThinkingTimeline(
    thinkingText: String,
    messageKey: Any,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    elapsedSecondsFixed: Float? = null,
) {
    if (thinkingText.isBlank() && !isStreaming) return
    val semantic = MaterialTheme.colorScheme.phantomSemantic
    var expanded by remember(messageKey) { mutableStateOf(false) }
    var elapsedTenths by remember(messageKey) { mutableIntStateOf(0) }

    LaunchedEffect(isStreaming, messageKey) {
        if (isStreaming) {
            val startMs = System.currentTimeMillis()
            while (isStreaming) {
                elapsedTenths = ((System.currentTimeMillis() - startMs) / 100L).toInt()
                delay(100L)
            }
        }
    }

    val headerLabel = when {
        isStreaming -> {
            val sec = String.format(Locale.US, "%.1fs", elapsedTenths / 10f)
            stringResource(R.string.chat_thinking_live, sec)
        }
        elapsedSecondsFixed != null && elapsedSecondsFixed > 0f -> {
            val sec = String.format(Locale.US, "%.1fs", elapsedSecondsFixed)
            stringResource(R.string.chat_thinking_done, sec)
        }
        elapsedTenths > 0 -> {
            val sec = String.format(Locale.US, "%.1fs", elapsedTenths / 10f)
            stringResource(R.string.chat_thinking_done, sec)
        }
        else -> stringResource(R.string.chat_thinking_saved)
    }

    val guideBrush = remember(semantic.aiAuroraStops) {
        Brush.verticalGradient(colors = semantic.aiAuroraStops)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(guideBrush),
            )
            Text(
                text = headerLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = semantic.aiReasoning,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            PhantomChevron(
                expanded = expanded,
                tint = semantic.aiReasoning,
                iconSize = 18.dp,
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = PhantomMotion.ExpandEnter,
            exit = PhantomMotion.ExpandExit,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(start = 7.dp, end = 6.dp, top = 4.dp, bottom = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(1.dp))
                        .background(guideBrush),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = thinkingText,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
