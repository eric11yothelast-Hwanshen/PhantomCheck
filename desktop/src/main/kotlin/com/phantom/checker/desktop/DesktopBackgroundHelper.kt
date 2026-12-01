package com.phantom.checker.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.FilenameFilter
import java.util.concurrent.atomic.AtomicReference
import javax.swing.SwingUtilities

/**
 * #488 桌面端自訂背景圖片輔助（原生 FileDialog 選擇、複製進 DesktopPaths.backgroundsDir、移除還原）。
 */
object DesktopBackgroundHelper {

    private val allowedExts = setOf("png", "jpg", "jpeg", "webp", "bmp")
    private const val MAX_IMAGE_BYTES = 25L * 1024L * 1024L // 25 MB safety guard

    /**
     * 開啟系統原生檔案選擇器挑選背景圖片，驗證後複製進 DesktopPaths.backgroundsDir。
     * 若使用者取消則回傳 Result.success(null)。
     */
    suspend fun pickAndCopyBackgroundImage(): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val selectedFile = openNativeImageDialog() ?: return@runCatching null
            copyAndValidateBackground(selectedFile)
        }
    }

    fun copyAndValidateBackground(source: File): String {
        if (!source.exists() || !source.isFile) {
            throw IllegalArgumentException("File does not exist: ${source.absolutePath}")
        }
        if (source.length() <= 0L || source.length() > MAX_IMAGE_BYTES) {
            throw IllegalArgumentException("Image file size invalid (${source.length()} bytes)")
        }
        val ext = source.extension.lowercase().ifBlank { "png" }
        if (ext !in allowedExts) {
            throw IllegalArgumentException("Unsupported image format: .$ext")
        }
        val bytes = source.readBytes()
        // Validate image decodes cleanly before copying
        SkiaImage.makeFromEncoded(bytes).use { /* decoded successfully */ }

        val dir = DesktopPaths.backgroundsDir
        if (!dir.exists()) dir.mkdirs()

        val target = File(dir, "custom_bg_${System.currentTimeMillis()}.$ext")
        DesktopTls.atomicWriteFile(target, restrictOwnerOnly = false) { tmp ->
            tmp.writeBytes(bytes)
        }
        // Remove previous managed background copies (both legacy custom_bg.* and timestamped custom_bg_*) after atomic write succeeds
        dir.listFiles()
            ?.filter { it != target && (it.name.startsWith("custom_bg.") || it.name.startsWith("custom_bg_")) }
            ?.forEach { runCatching { it.delete() } }

        DesktopDiagnostics.info("Background", "Copied custom background (${bytes.size} bytes) to ${target.name}")
        return target.absolutePath
    }

    fun removeManagedBackground(currentPath: String) {
        if (currentPath.isBlank()) return
        runCatching {
            val file = File(currentPath)
            val bgDir = DesktopPaths.backgroundsDir.canonicalFile
            if (file.exists() && file.canonicalFile.parentFile == bgDir) {
                file.delete()
                DesktopDiagnostics.info("Background", "Removed managed background ${file.name}")
            }
        }
    }

    private fun openNativeImageDialog(): File? {
        val resultRef = AtomicReference<File?>(null)
        val showDialog = Runnable {
            val dialog = FileDialog(null as Frame?, DesktopStrings.bgPickerTitle, FileDialog.LOAD)
            try {
                dialog.filenameFilter = FilenameFilter { _, name ->
                    val ext = name.substringAfterLast('.', "").lowercase()
                    ext in allowedExts
                }
                dialog.isVisible = true
                val dir = dialog.directory
                val file = dialog.file
                if (!dir.isNullOrBlank() && !file.isNullOrBlank()) {
                    resultRef.set(File(dir, file))
                }
            } finally {
                dialog.dispose()
            }
        }
        if (SwingUtilities.isEventDispatchThread()) {
            showDialog.run()
        } else {
            SwingUtilities.invokeAndWait(showDialog)
        }
        return resultRef.get()
    }

    private val scrimCache = LinkedHashMap<String, Pair<androidx.compose.ui.graphics.Color, Float>>(8, 0.75f, true)

    /**
     * #662 桌面自訂桌布 16×16 主色提取＋動態 WCAG AA Scrim 計算（快取於 path + lastModified）。
     */
    fun extractDominantScrim(
        path: String,
        isLight: Boolean,
        isHighContrast: Boolean,
    ): Pair<androidx.compose.ui.graphics.Color, Float>? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val key = "${file.absolutePath}:${file.lastModified()}:$isLight:$isHighContrast"
        synchronized(scrimCache) {
            scrimCache[key]?.let { return it }
        }
        val computed = runCatching {
            val img = javax.imageio.ImageIO.read(file) ?: return@runCatching null
            val sample = java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_RGB)
            val g2 = sample.createGraphics()
            try {
                g2.setRenderingHint(
                    java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR
                )
                g2.drawImage(img, 0, 0, 16, 16, null)
            } finally {
                g2.dispose()
            }
            var sumR = 0.0
            var sumG = 0.0
            var sumB = 0.0
            val hueBins = FloatArray(12)
            val binR = FloatArray(12)
            val binG = FloatArray(12)
            val binB = FloatArray(12)
            val hsb = FloatArray(3)
            for (y in 0 until 16) {
                for (x in 0 until 16) {
                    val rgb = sample.getRGB(x, y)
                    val ri = (rgb shr 16) and 0xFF
                    val gi = (rgb shr 8) and 0xFF
                    val bi = rgb and 0xFF
                    sumR += ri / 255.0
                    sumG += gi / 255.0
                    sumB += bi / 255.0
                    java.awt.Color.RGBtoHSB(ri, gi, bi, hsb)
                    if (hsb[1] >= 0.08f && hsb[2] >= 0.10f) {
                        val bin = ((hsb[0] * 12f).toInt()).coerceIn(0, 11)
                        val w = hsb[1] * (0.4f + 0.6f * hsb[2])
                        hueBins[bin] += w
                        binR[bin] += (ri / 255f) * w
                        binG[bin] += (gi / 255f) * w
                        binB[bin] += (bi / 255f) * w
                    }
                }
            }
            val avgBg = androidx.compose.ui.graphics.Color(
                (sumR / 256.0).toFloat().coerceIn(0f, 1f),
                (sumG / 256.0).toFloat().coerceIn(0f, 1f),
                (sumB / 256.0).toFloat().coerceIn(0f, 1f),
                1f
            )
            var bestBin = -1
            var bestW = 0f
            for (i in 0 until 12) {
                if (hueBins[i] > bestW) {
                    bestW = hueBins[i]
                    bestBin = i
                }
            }
            val dom = if (bestBin >= 0 && bestW > 0f) {
                val r = (binR[bestBin] / bestW).coerceIn(0f, 1f)
                val g = (binG[bestBin] / bestW).coerceIn(0f, 1f)
                val b = (binB[bestBin] / bestW).coerceIn(0f, 1f)
                java.awt.Color.RGBtoHSB((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt(), hsb)
                hsb[1] = minOf(hsb[1], 0.20f)
                hsb[2] = if (isLight) maxOf(hsb[2], 0.90f) else minOf(hsb[2], 0.24f)
                val cInt = java.awt.Color.HSBtoRGB(hsb[0], hsb[1], hsb[2])
                androidx.compose.ui.graphics.Color(0xFF000000L or (cInt.toLong() and 0xFFFFFFL))
            } else {
                if (isLight) androidx.compose.ui.graphics.Color(0xFFE2E8F0) else androidx.compose.ui.graphics.Color(0xFF0A0E17)
            }
            val baseTint = if (isLight) androidx.compose.ui.graphics.Color(0xFFFAF8FF) else androidx.compose.ui.graphics.Color(0xFF0A0E17)
            val wBase = if (isLight) 0.88f else 0.85f
            val tint = androidx.compose.ui.graphics.Color(
                red = (baseTint.red * wBase + dom.red * (1f - wBase)).coerceIn(0f, 1f),
                green = (baseTint.green * wBase + dom.green * (1f - wBase)).coerceIn(0f, 1f),
                blue = (baseTint.blue * wBase + dom.blue * (1f - wBase)).coerceIn(0f, 1f),
                alpha = 1f
            )
            val textColor = if (isLight) androidx.compose.ui.graphics.Color(0xFF0F172A) else androidx.compose.ui.graphics.Color(0xFFEBF1F8)
            val minRatio = if (isHighContrast) 7.0 else 4.5
            var alpha = when {
                isHighContrast && isLight -> 0.88f
                isHighContrast && !isLight -> 0.78f
                isLight -> 0.76f
                else -> 0.52f
            }
            while (alpha < 0.94f) {
                val eff = DesktopThemeTokens.compositeOver(tint.copy(alpha = alpha), avgBg)
                if (DesktopThemeTokens.contrastRatio(textColor, eff) >= minRatio) break
                alpha = (alpha + 0.04f).coerceAtMost(0.94f)
            }
            tint to alpha
        }.getOrNull()
        if (computed != null) {
            synchronized(scrimCache) {
                if (scrimCache.size >= 8) {
                    val firstKey = scrimCache.keys.firstOrNull()
                    if (firstKey != null) scrimCache.remove(firstKey)
                }
                scrimCache[key] = computed
            }
        }
        return computed
    }
}
