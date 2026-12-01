package com.phantom.checker.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.roundToInt

/**
 * #662 純 Kotlin Canvas 微縮進度環渲染器（零 Glance 依賴）：
 * 繪製 96×96px 抗鋸齒圓環 Bitmap 供 RemoteViews.setImageViewBitmap 使用。
 */
object WidgetRingRenderer {

    private const val SIZE_PX = 96
    private const val STROKE_PX = 10f

    fun renderProgressRing(
        progress: Float,
        arcColor: Int,
        trackColor: Int,
        textColor: Int,
        centerLabel: String? = null,
    ): Bitmap {
        val clamped = progress.coerceIn(0f, 1f)
        val bmp = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pad = STROKE_PX / 2f + 4f
        val rect = RectF(pad, pad, SIZE_PX - pad, SIZE_PX - pad)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = STROKE_PX
            color = trackColor
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawOval(rect, trackPaint)

        if (clamped > 0.005f) {
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = STROKE_PX
                color = arcColor
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawArc(rect, -90f, clamped * 360f, false, arcPaint)
        }

        val label = centerLabel ?: "${(clamped * 100f).roundToInt()}%"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val fm = textPaint.fontMetrics
        val textY = SIZE_PX / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, SIZE_PX / 2f, textY, textPaint)
        return bmp
    }
}
