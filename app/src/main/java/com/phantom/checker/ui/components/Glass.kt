package com.phantom.checker.ui.components

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource

/**
 * #662 三層空間深度材質分級：
 * - [SURFACE]：Layer 1 內容表面（blur 20dp、noise 0.12、1px 內發光邊框）
 * - [FLOATING]：Layer 2 浮動操作層（blur 28dp、noise 0.10、環境陰影 12dp、高光內邊框）
 */
enum class GlassTier {
    SURFACE,
    FLOATING,
}

/**
 * 玻璃態元件：API 31+ (S) 使用 Haze 2.x 背景模糊＋高光描邊；
 * 低版本／省電／高對比自動降級為半透明壓色（不呼叫進階 API，保證 API 26+ 不崩潰）。
 */

/** 標記為模糊來源（放在可捲動內容的最上層容器） */
@Composable
fun Modifier.glassSource(state: HazeState): Modifier = this.hazeSource(state)

/**
 * #662 1px 內發光邊框（draw-phase，`drawWithCache` + `onDrawWithContent`，零每幀重組）。
 * Dark 頂部白光漸弱至底緣；Light 頂部亮白過渡至微暗底緣；HC 模式改以高對比實色細框。
 */
fun Modifier.innerGlowBorder(
    cornerRadius: Dp,
    isDark: Boolean,
    tier: GlassTier = GlassTier.SURFACE,
    highContrast: Boolean = false,
    hcOutlineColor: Color = Color.White,
): Modifier = this.drawWithCache {
    val strokePx = if (highContrast) 1.5.dp.toPx() else 0.75.dp.toPx()
    val inset = strokePx / 2f
    val r = (cornerRadius.toPx() - inset).coerceAtLeast(0f)
    val rectSize = Size(
        (size.width - strokePx).coerceAtLeast(0f),
        (size.height - strokePx).coerceAtLeast(0f),
    )
    val stroke = Stroke(width = strokePx)
    val brush = if (highContrast) {
        Brush.verticalGradient(listOf(hcOutlineColor.copy(alpha = 0.65f), hcOutlineColor.copy(alpha = 0.65f)))
    } else if (isDark) {
        val topAlpha = if (tier == GlassTier.FLOATING) 0.22f else 0.16f
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = topAlpha),
                Color.White.copy(alpha = 0.04f),
            ),
            startY = 0f,
            endY = size.height,
        )
    } else {
        val topAlpha = if (tier == GlassTier.FLOATING) 0.86f else 0.78f
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = topAlpha),
                Color(0xFF0F172A).copy(alpha = 0.08f),
            ),
            startY = 0f,
            endY = size.height,
        )
    }
    onDrawWithContent {
        drawContent()
        drawRoundRect(
            brush = brush,
            topLeft = Offset(inset, inset),
            size = rectSize,
            cornerRadius = CornerRadius(r, r),
            style = stroke,
        )
    }
}

/**
 * 玻璃表面修飾詞：API 31+ 背景模糊＋1px 內發光邊框；低版本／省電自動降級為半透明壓色＋靜態邊框。
 */
@Composable
fun Modifier.glassSurface(
    state: HazeState,
    fallbackColor: Color,
    outlineColor: Color? = null,
    cornerRadius: Dp = 24.dp,
    tier: GlassTier = GlassTier.SURFACE,
): Modifier {
    val ctx = LocalContext.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val highContrast = com.phantom.checker.ui.LocalHighContrast.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val motionProfile = rememberMotionProfile()
    val glassEnabled = com.phantom.checker.ui.ThemePreferences.isGlassEffectEnabled(ctx)
    val isPowerSave = motionProfile == PhoneMotionProfile.POWER_SAVER || remember(ctx) {
        runCatching {
            (ctx.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)
                ?.isPowerSaveMode == true
        }.getOrDefault(false)
    }

    val borderWidth = if (highContrast) 1.5.dp else 1.dp
    val resolvedOutline = when {
        highContrast -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
        outlineColor != null -> outlineColor
        isDark -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val shadowMod = if (tier == GlassTier.FLOATING && !highContrast) {
        val elevation = if (isPowerSave || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) 4.dp else 12.dp
        Modifier.shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.18f),
            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
        )
    } else {
        Modifier
    }

    if (highContrast) {
        return this
            .clip(shape)
            .background(color = MaterialTheme.colorScheme.surface)
            .border(width = borderWidth, color = resolvedOutline, shape = shape)
    }

    val effectiveFallback = when {
        !isDark && fallbackColor.alpha < 0.92f -> fallbackColor.copy(alpha = 0.96f)
        isDark && (isPowerSave || !glassEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) ->
            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f)
        else -> fallbackColor
    }

    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && glassEnabled && !isPowerSave
    return if (canBlur) {
        val surfaceColor = MaterialTheme.colorScheme.surface
        val blurDp = if (tier == GlassTier.FLOATING) 28.dp else 20.dp
        val noise = if (tier == GlassTier.FLOATING) 0.10f else 0.12f
        val tintAlpha = when {
            tier == GlassTier.FLOATING && isDark -> 0.72f
            tier == GlassTier.FLOATING && !isDark -> 0.94f
            isDark -> 0.62f
            else -> 0.90f
        }
        val blurStyle = remember(surfaceColor, isDark, effectiveFallback, tier) {
            HazeBlurStyle {
                blurEnabled(true)
                blurRadius(blurDp)
                noiseFactor(noise)
                colorEffects(
                    listOf(
                        HazeColorEffect.tint(surfaceColor.copy(alpha = tintAlpha))
                    )
                )
                fallbackColorEffect(HazeColorEffect.tint(effectiveFallback))
            }
        }
        this
            .then(shadowMod)
            .clip(shape)
            .hazeBlur(
                input = HazeInput.Sources(state),
                style = blurStyle,
            )
            .innerGlowBorder(
                cornerRadius = cornerRadius,
                isDark = isDark,
                tier = tier,
                highContrast = false,
            )
    } else {
        this
            .then(shadowMod)
            .clip(shape)
            .background(color = effectiveFallback)
            .border(width = borderWidth, color = resolvedOutline, shape = shape)
    }
}

/**
 * 玻璃卡片容器：內容需先以 Modifier.glassSource(state) 標記為模糊來源。
 */
@Composable
fun GlassCard(
    glassState: HazeState,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    contentPadding: Dp = 16.dp,
    tier: GlassTier = GlassTier.SURFACE,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            .glassSurface(
                state = glassState,
                fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                cornerRadius = cornerRadius,
                tier = tier,
            ),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

/**
 * 按壓微縮放微互動（#398 升級）：按壓時 spring 縮放至 [targetScale]，放開回彈；
 * 傳入 [glowShape] 時於按壓中以 draw-phase 疊加主色邊光。
 * 不消費點擊事件；手指移動超過 touch slop 或手勢被他人消費（捲動）時提前釋放，避免捲動中卡在縮小狀態。
 * 動畫值僅在 graphicsLayer / drawWithContent lambda 讀取，不觸發重組。
 */
fun Modifier.pressableScale(targetScale: Float = 0.96f, glowShape: Shape? = null): Modifier = composed {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val glowColor = MaterialTheme.colorScheme.primary
    val slop = LocalViewConfiguration.current.touchSlop
    val safeTargetScale = if (targetScale.isFinite()) targetScale.coerceIn(0.5f, 1.2f) else 0.96f
    this
        .graphicsLayer {
            val p = if (press.value.isFinite()) press.value.coerceIn(0f, 1.2f) else 0f
            val s = 1f - (1f - safeTargetScale) * p
            scaleX = s
            scaleY = s
        }
        .then(
            if (glowShape != null) {
                Modifier.drawWithContent {
                    drawContent()
                    val p = if (press.value.isFinite()) press.value.coerceIn(0f, 1f) else 0f
                    if (p > 0f) {
                        val outline = glowShape.createOutline(size, layoutDirection, this)
                        drawOutline(outline, glowColor.copy(alpha = 0.07f * p))
                        drawOutline(
                            outline,
                            glowColor.copy(alpha = 0.35f * p),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }
                }
            } else {
                Modifier
            },
        )
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                scope.launch {
                    press.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 800f))
                }
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (change.isConsumed ||
                            (change.position - down.position).getDistance() > slop
                        ) {
                            break
                        }
                    }
                } finally {
                    scope.launch {
                        press.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 600f))
                    }
                }
            }
        }
}
