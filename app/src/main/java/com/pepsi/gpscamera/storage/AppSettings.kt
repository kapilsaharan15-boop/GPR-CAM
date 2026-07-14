package com.pepsi.gpscamera.storage

enum class WatermarkPosition { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }
enum class WatermarkColor { WHITE, BLACK, YELLOW, GREEN, CYAN }
enum class DateFormatPattern(val pattern: String) {
    DD_MMM_YYYY("dd MMM yyyy"),
    MM_DD_YYYY("MM/dd/yyyy"),
    DD_MM_YYYY("dd/MM/yyyy"),
    ISO("yyyy-MM-dd");

    companion object {
        fun fromPattern(pattern: String) = entries.find { it.pattern == pattern } ?: DD_MMM_YYYY
    }
}
enum class TimeFormat { H24, H12 }
enum class CoordinateFormat { DECIMAL, DMS }
enum class PhotoQuality(val jpegQuality: Int) {
    MAX_QUALITY(100), HIGH(90), MEDIUM(75), LOW(60)
}
enum class ImageResolution { MAX, HIGH, MEDIUM, LOW }

/**
 * Snapshot of every user-configurable setting described in the spec.
 * Backed by DataStore so changes persist across app restarts and survive process death.
 */
data class AppSettings(
    val customWatermarkText: String = "",
    val watermarkPosition: WatermarkPosition = WatermarkPosition.BOTTOM_LEFT,
    val fontSizeSp: Int = 14,
    val watermarkColor: WatermarkColor = WatermarkColor.WHITE,
    val logoUri: String? = null,
    val dateFormat: DateFormatPattern = DateFormatPattern.DD_MMM_YYYY,
    val timeFormat: TimeFormat = TimeFormat.H24,
    val coordinateFormat: CoordinateFormat = CoordinateFormat.DECIMAL,
    val photoQuality: PhotoQuality = PhotoQuality.MAX_QUALITY,
    val imageResolution: ImageResolution = ImageResolution.HIGH,
    val gpsAccuracyThresholdMeters: Int = 10
)
