package com.pepsi.gpscamera.watermark

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.StaticLayout
import android.text.Layout
import com.pepsi.gpscamera.location.AddressData
import com.pepsi.gpscamera.location.LocationData
import com.pepsi.gpscamera.storage.AppSettings
import com.pepsi.gpscamera.storage.CoordinateFormat
import com.pepsi.gpscamera.storage.WatermarkColor
import com.pepsi.gpscamera.storage.WatermarkPosition
import com.pepsi.gpscamera.utils.formatDate
import com.pepsi.gpscamera.utils.formatTime
import com.pepsi.gpscamera.utils.formatCoordinate
import java.util.Date
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Renders the semi-transparent, rounded-corner info panel directly onto the final JPEG bitmap.
 * Everything is drawn with a fixed left/right margin and auto-wraps using StaticLayout so
 * long addresses never overflow the card regardless of screen density or font size setting.
 */
@Singleton
class WatermarkEngine @Inject constructor() {

    fun applyWatermark(
        source: Bitmap,
        location: LocationData?,
        address: AddressData?,
        settings: AppSettings,
        logo: Bitmap?
    ): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)

        val density = result.width / 1080f // scale watermark to any capture resolution
        val margin = 28f * density
        val padding = 20f * density
        val cornerRadius = 18f * density
        val fontSizePx = settings.fontSizeSp * density * 1.4f
        val lineSpacing = fontSizePx * 0.35f

        val textColor = when (settings.watermarkColor) {
            WatermarkColor.WHITE -> Color.WHITE
            WatermarkColor.BLACK -> Color.BLACK
            WatermarkColor.YELLOW -> Color.parseColor("#FFEB3B")
            WatermarkColor.GREEN -> Color.parseColor("#4CAF50")
            WatermarkColor.CYAN -> Color.parseColor("#00E5FF")
        }

        val lines = buildLines(location, address, settings)
        if (lines.isEmpty()) return result

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = fontSizePx
            isAntiAlias = true
        }

        val maxTextWidth = (result.width - margin * 2 - padding * 2 -
            (if (logo != null) result.width * 0.14f else 0f)).roundToInt().coerceAtLeast(100)

        val layouts = lines.map { line ->
            StaticLayout.Builder
                .obtain(line, 0, line.length, textPaint, maxTextWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(lineSpacing, 1f)
                .build()
        }

        val totalTextHeight = layouts.sumOf { it.height } + (lineSpacing * (layouts.size - 1)).toInt()
        val logoSize = if (logo != null) totalTextHeight.coerceAtLeast((60 * density).toInt()).toFloat() else 0f
        val panelWidth = (layouts.maxOf { it.width }) + padding * 2 + (if (logo != null) logoSize + padding else 0f)
        val panelHeight = totalTextHeight + padding * 2

        val panelRect = when (settings.watermarkPosition) {
            WatermarkPosition.TOP_LEFT -> RectF(margin, margin, margin + panelWidth, margin + panelHeight)
            WatermarkPosition.TOP_RIGHT -> RectF(
                result.width - margin - panelWidth, margin,
                result.width - margin, margin + panelHeight
            )
            WatermarkPosition.BOTTOM_LEFT -> RectF(
                margin, result.height - margin - panelHeight,
                margin + panelWidth, result.height - margin
            )
            WatermarkPosition.BOTTOM_RIGHT -> RectF(
                result.width - margin - panelWidth, result.height - margin - panelHeight,
                result.width - margin, result.height - margin
            )
        }

        // Semi-transparent rounded background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 0, 0, 0)
        }
        canvas.drawRoundRect(panelRect, cornerRadius, cornerRadius, bgPaint)

        var cursorX = panelRect.left + padding
        if (logo != null) {
            val logoRect = RectF(
                cursorX, panelRect.top + (panelRect.height() - logoSize) / 2,
                cursorX + logoSize, panelRect.top + (panelRect.height() - logoSize) / 2 + logoSize
            )
            canvas.drawBitmap(logo, null, logoRect, null)
            cursorX += logoSize + padding
        }

        var cursorY = panelRect.top + padding
        layouts.forEach { layout ->
            canvas.save()
            canvas.translate(cursorX, cursorY)
            layout.draw(canvas)
            canvas.restore()
            cursorY += layout.height + lineSpacing
        }

        return result
    }

    private fun buildLines(
        location: LocationData?,
        address: AddressData?,
        settings: AppSettings
    ): List<String> {
        val lines = mutableListOf<String>()
        val now = Date()

        if (location != null) {
            val coordFormat = settings.coordinateFormat
            val latLng = "${formatCoordinate(location.latitude, true, coordFormat)}  " +
                formatCoordinate(location.longitude, false, coordFormat)
            lines += latLng

            val altitudeText = location.altitudeMeters?.let { "Alt: ${it.roundToInt()}m" } ?: "Alt: N/A"
            val accuracyText = "Acc: ±${location.horizontalAccuracyMeters.roundToInt()}m"
            lines += "$altitudeText   $accuracyText"

            val extras = mutableListOf<String>()
            location.bearingDegrees?.let { extras += "Brg: ${it.roundToInt()}°" }
            location.speedMetersPerSecond?.let { extras += "Spd: ${(it * 3.6).roundToInt()}km/h" }
            if (extras.isNotEmpty()) lines += extras.joinToString("   ")
        }

        address?.formatted()?.takeIf { it.isNotBlank() }?.let { lines += it }

        lines += "${formatDate(now, settings.dateFormat)}  ${formatTime(now, settings.timeFormat)}  " +
            TimeZone.getDefault().getDisplayName(false, TimeZone.SHORT)

        if (settings.customWatermarkText.isNotBlank()) {
            lines += settings.customWatermarkText
        }

        return lines
    }
}
