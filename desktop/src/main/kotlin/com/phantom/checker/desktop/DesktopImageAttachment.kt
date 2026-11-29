package com.phantom.checker.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.FileDialog
import java.awt.Frame
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/**
 * #610 mini chat 圖片附件：檔案挑選、>1MB 自動壓縮（縮尺寸＋JPEG 品質階梯）、data URI 編解碼。
 * 上限以 base64 字串長度計算（1,000,000 字元 ≈ 750KB 原始位元組），符合協議 additive 限制。
 */
internal object DesktopImageAttachment {
    const val MAX_BASE64_CHARS = 1_000_000
    private const val MAX_DIMENSION = 1440
    private val SUPPORTED = setOf("png", "jpg", "jpeg", "webp", "bmp")

    fun pickImageDataUri(): String? {
        val dialog = FileDialog(null as Frame?, "Select image", FileDialog.LOAD)
        dialog.filenameFilter = java.io.FilenameFilter { _, name ->
            name.substringAfterLast('.', "").lowercase() in SUPPORTED
        }
        dialog.isVisible = true
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return encodeToDataUri(File(dir, name))
    }

    fun encodeToDataUri(file: File, maxChars: Int = MAX_BASE64_CHARS): String? = try {
        if (!file.isFile) {
            null
        } else {
            val raw = file.readBytes()
            val mime = when (file.extension.lowercase()) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                "bmp" -> "image/bmp"
                else -> "image/jpeg"
            }
            val direct = "data:$mime;base64," + Base64.getEncoder().encodeToString(raw)
            if (direct.length <= maxChars) direct else compressJpeg(file, maxChars)
        }
    } catch (err: Exception) {
        DesktopDiagnostics.warn("ChatImage", "encode failed: ${err.javaClass.simpleName}: ${err.message}")
        null
    }

    private fun compressJpeg(file: File, maxChars: Int): String? {
        val source = ImageIO.read(file) ?: return null
        var scale = 1.0
        var quality = 0.85f
        repeat(16) {
            val w = (source.width * scale).toInt().coerceAtLeast(1).coerceAtMost(MAX_DIMENSION)
            val h = (source.height * scale).toInt().coerceAtLeast(1).coerceAtMost(MAX_DIMENSION)
            val scaled = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
            val g = scaled.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(source, 0, 0, w, h, null)
            g.dispose()

            val bos = ByteArrayOutputStream()
            val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
            val out = ImageIO.createImageOutputStream(bos)
            writer.output = out
            val param = writer.defaultWriteParam
            param.compressionMode = ImageWriteParam.MODE_EXPLICIT
            param.compressionQuality = quality
            writer.write(null, IIOImage(scaled, null, null), param)
            out.close()
            writer.dispose()

            val uri = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bos.toByteArray())
            if (uri.length <= maxChars) return uri
            if (quality > 0.45f) quality -= 0.12f else scale *= 0.8
        }
        return null
    }

    fun decodeDataUri(uri: String): ImageBitmap? = try {
        val b64 = uri.substringAfter("base64,", "")
        if (b64.isBlank()) {
            null
        } else {
            val bytes = Base64.getDecoder().decode(b64)
            org.jetbrains.skia.Image.makeFromEncoded(bytes).use { it.toComposeImageBitmap() }
        }
    } catch (err: Exception) {
        null
    }
}
