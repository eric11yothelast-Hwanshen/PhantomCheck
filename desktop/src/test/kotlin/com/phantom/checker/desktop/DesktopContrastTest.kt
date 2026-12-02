package com.phantom.checker.desktop

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * #520 WCAG 2.1 對比度自動化守門測試：
 * 針對 6 種預設強調色 × 4 套主題面（Dark / Light / HC-Dark / HC-Light），
 * 驗證實際 surface 上之 textPrimary/textSecondary/textMuted/accentText/success/warning/error
 * 及 HC 非文字邊框皆符合 WCAG 門檻（一般文字 ≥4.5:1、高對比 ≥7.0:1、非文字 ≥3.0:1）。
 */
class DesktopContrastTest {

    @Test
    fun allSixAccentsAcrossFourThemeModesMeetWcagContrast() {
        val modes = listOf(
            Triple("Dark", false, false),
            Triple("Light", true, false),
            Triple("HC-Dark", false, true),
            Triple("HC-Light", true, true)
        )

        for (preset in AccentPreset.entries) {
            for ((label, isLight, isHc) in modes) {
                val settings = DesktopSettings(
                    accentPreset = preset,
                    lightTheme = isLight,
                    highContrastText = isHc
                )
                val tokens = DesktopThemeTokens.from(settings)
                val pageBg = if (isLight) Color(0xFFE8EEF7) else Color(0xFF0A0E17)
                val effSurface = DesktopThemeTokens.compositeOver(tokens.surface, pageBg)
                val minText = if (isHc) 7.0 else 4.5

                fun assertRatio(name: String, fg: Color, bg: Color, threshold: Double) {
                    val ratio = DesktopThemeTokens.contrastRatio(fg, bg)
                    assertTrue(
                        ratio >= threshold,
                        "[$label / ${preset.key}] $name contrast ratio ${"%.2f".format(ratio)} < $threshold"
                    )
                }

                assertRatio("textPrimary", tokens.textPrimary, effSurface, minText)
                assertRatio("textSecondary", tokens.textSecondary, effSurface, minText)
                assertRatio("textMuted", tokens.textMuted, effSurface, minText)
                assertRatio("accentText", tokens.accentText, effSurface, minText)
                assertRatio("success", tokens.success, effSurface, minText)
                assertRatio("warning", tokens.warning, effSurface, minText)
                assertRatio("error", tokens.error, effSurface, minText)
                assertRatio("onAccent", tokens.onAccent, tokens.accent, 4.5)
                assertRatio("riskAlert/container", tokens.riskAlert, tokens.riskAlertContainer, 4.5)
                assertRatio("pendingReply/container", tokens.pendingReply, tokens.pendingReplyContainer, 4.5)
                assertRatio("aiReasoning/container", tokens.aiReasoning, tokens.aiReasoningContainer, 4.5)
                assertRatio("safeArchived/container", tokens.safeArchived, tokens.safeArchivedContainer, 4.5)

                if (isHc) {
                    assertRatio("border(non-text)", tokens.border, effSurface, 3.0)
                    assertTrue(tokens.popupBg.alpha >= 0.99f, "[$label] HC popupBg must be opaque")
                } else {
                    assertTrue(tokens.popupBg.alpha >= 0.94f, "[$label] popupBg alpha must be >= 0.94")
                }
            }
        }
    }

    @Test
    fun animationModeDefaultsAndPowerSaverProfile() {
        val balanced = DesktopMotionProfile(AnimationMode.BALANCED)
        assertTrue(balanced.isBalanced)
        assertTrue(balanced.allowInfiniteLoops)
        assertTrue(balanced.showToastCountdownBar)

        val powerSaver = DesktopMotionProfile(AnimationMode.POWER_SAVER)
        assertTrue(powerSaver.isPowerSaver)
        assertTrue(!powerSaver.allowInfiniteLoops)
        assertTrue(!powerSaver.showToastCountdownBar)
        assertTrue(!powerSaver.allowPressScale)
    }

    @Test
    fun desktopSelectedBubbleAndElevatedSurfaceMeetWcagContrast() {
        val modes = listOf(
            Triple("Dark", false, false),
            Triple("Light", true, false),
            Triple("HC-Dark", false, true),
            Triple("HC-Light", true, true)
        )
        for (preset in AccentPreset.entries) {
            for ((label, isLight, isHc) in modes) {
                val tokens = DesktopThemeTokens.from(
                    DesktopSettings(accentPreset = preset, lightTheme = isLight, highContrastText = isHc)
                )
                val pageBg = if (isLight) Color(0xFFE8EEF7) else Color(0xFF0A0E17)
                val effSurface = DesktopThemeTokens.compositeOver(tokens.surface, pageBg)
                val effElevated = DesktopThemeTokens.compositeOver(tokens.surfaceElevated, pageBg)
                val effSelected = DesktopThemeTokens.compositeOver(tokens.selectedBg, effSurface)
                val minText = if (isHc) 7.0 else 4.5

                fun check(name: String, fg: Color, bg: Color) {
                    val ratio = DesktopThemeTokens.contrastRatio(fg, bg)
                    assertTrue(
                        ratio >= minText,
                        "[$label / ${preset.key}] $name contrast ${"%.2f".format(ratio)} < $minText"
                    )
                }

                check("textPrimary/selectedBg", tokens.textPrimary, effSelected)
                check("textSecondary/selectedBg", tokens.textSecondary, effSelected)
                check("textMuted/surfaceElevated", tokens.textMuted, effElevated)
                check("textPrimary/surfaceElevated", tokens.textPrimary, effElevated)
            }
        }
    }

    @Test
    fun mobileV6UiHotspotsMeetWcagContrastAcrossFourModes() {
        data class MobilePalette(
            val name: String,
            val minRatio: Double,
            val bg: Color,
            val surfaceContainer: Color,
            val primary: Color,
            val onPrimary: Color,
            val primaryContainer: Color,
            val onPrimaryContainer: Color,
            val onSurface: Color,
            val onSurfaceVariant: Color,
            val aiReasoning: Color,
            val aiReasoningContainer: Color,
            val safeArchived: Color,
            val highContrast: Boolean,
        )

        val palettes = listOf(
            MobilePalette(
                name = "Light", minRatio = 4.5,
                bg = Color(0xFFFAF8FF), surfaceContainer = Color(0xFFF1ECF9),
                primary = Color(0xFF5B21B6), onPrimary = Color.White,
                primaryContainer = Color(0xFFEDE9FE), onPrimaryContainer = Color(0xFF2E1065),
                onSurface = Color(0xFF14101F), onSurfaceVariant = Color(0xFF3E3650),
                aiReasoning = Color(0xFF6B21A8), aiReasoningContainer = Color(0xFFF3E8FF),
                safeArchived = Color(0xFF047857), highContrast = false,
            ),
            MobilePalette(
                name = "Dark", minRatio = 4.5,
                bg = Color(0xFF0E0A18), surfaceContainer = Color(0xFF1B152B),
                primary = Color(0xFFC4B5FD), onPrimary = Color(0xFF2E1065),
                primaryContainer = Color(0xFF4C1D95), onPrimaryContainer = Color(0xFFEDE9FE),
                onSurface = Color(0xFFF3EFFB), onSurfaceVariant = Color(0xFFCAC2D9),
                aiReasoning = Color(0xFFD8B4FE), aiReasoningContainer = Color(0xFF241445),
                safeArchived = Color(0xFF34D399), highContrast = false,
            ),
            MobilePalette(
                name = "HC-Light", minRatio = 7.0,
                bg = Color(0xFFFFFFFF), surfaceContainer = Color(0xFFF1F5F9),
                primary = Color(0xFF3B0764), onPrimary = Color.White,
                primaryContainer = Color(0xFFE9D5FF), onPrimaryContainer = Color(0xFF1E0038),
                onSurface = Color(0xFF000000), onSurfaceVariant = Color(0xFF1E293B),
                aiReasoning = Color(0xFF4C1D95), aiReasoningContainer = Color(0xFFF3E8FF),
                safeArchived = Color(0xFF064E3B), highContrast = true,
            ),
            MobilePalette(
                name = "HC-Dark", minRatio = 7.0,
                bg = Color(0xFF000000), surfaceContainer = Color(0xFF111827),
                primary = Color(0xFFDDD6FE), onPrimary = Color(0xFF1A0536),
                primaryContainer = Color(0xFF3B0764), onPrimaryContainer = Color.White,
                onSurface = Color(0xFFFFFFFF), onSurfaceVariant = Color(0xFFE2E8F0),
                aiReasoning = Color(0xFFE9D5FF), aiReasoningContainer = Color(0xFF241445),
                safeArchived = Color(0xFF6EE7B7), highContrast = true,
            ),
        )

        for (p in palettes) {
            fun check(hotspot: String, fg: Color, bg: Color, threshold: Double = p.minRatio) {
                val ratio = DesktopThemeTokens.contrastRatio(fg, bg)
                assertTrue(
                    ratio >= threshold,
                    "[Mobile ${p.name}] $hotspot contrast ${"%.2f".format(ratio)} < $threshold"
                )
            }

            // #674 ChatWorkbenchItem model badge (0.92f / 1.0f HC) & header timestamp
            val badgeBg = DesktopThemeTokens.compositeOver(
                p.aiReasoningContainer.copy(alpha = if (p.highContrast) 1.0f else 0.92f),
                p.bg
            )
            check("ChatWorkbenchItem.modelBadge", p.aiReasoning, badgeBg)
            check("ChatWorkbenchItem.headerTimestamp", p.onSurfaceVariant, p.bg)

            // #676 ChatScreen user bubble timestamp (0.90f / 1.0f HC) & AI bottom timestamp (solid onSurfaceVariant)
            check(
                "ChatScreen.userBubbleTimestamp",
                p.onPrimary.copy(alpha = if (p.highContrast) 1.0f else 0.90f),
                p.primary
            )
            check("ChatScreen.aiBottomTimestamp", p.onSurfaceVariant, p.bg)

            // #676 BentoSummaryGrid & BentoMiniSummaryStrip & PhantomSecondaryTabRow
            check("BentoStatusCard.offlineStatus", p.onSurfaceVariant, p.surfaceContainer)
            check("BentoStatusCard.onlineStatus", p.safeArchived, p.surfaceContainer)
            check("BentoMetricCard.subtitle", p.onSurfaceVariant, p.surfaceContainer)
            check("BentoMiniSummaryStrip.text", p.onSurface, p.surfaceContainer)
            check("BentoMiniSummaryStrip.markAllRead", p.primary, p.surfaceContainer)
            check("PhantomSecondaryTabRow.unselected", p.onSurfaceVariant, p.surfaceContainer)
            check("PhantomSecondaryTabRow.selected", p.onPrimaryContainer, p.primaryContainer)
        }
    }
}
