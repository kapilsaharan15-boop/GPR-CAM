package com.pepsi.gpscamera.utils

import com.pepsi.gpscamera.storage.CoordinateFormat
import com.pepsi.gpscamera.storage.DateFormatPattern
import com.pepsi.gpscamera.storage.TimeFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

fun formatDate(date: Date, pattern: DateFormatPattern): String =
    SimpleDateFormat(pattern.pattern, Locale.getDefault()).format(date)

fun formatTime(date: Date, format: TimeFormat): String {
    val pattern = if (format == TimeFormat.H24) "HH:mm:ss" else "h:mm:ss a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(date)
}

/**
 * Formats a single latitude/longitude value either as decimal degrees ("28.6139° N")
 * or degrees-minutes-seconds ("28°36'50\"N") depending on the user's chosen format.
 */
fun formatCoordinate(value: Double, isLatitude: Boolean, format: CoordinateFormat): String {
    val hemisphere = if (isLatitude) {
        if (value >= 0) "N" else "S"
    } else {
        if (value >= 0) "E" else "W"
    }
    val absValue = abs(value)

    return when (format) {
        CoordinateFormat.DECIMAL -> String.format(Locale.US, "%.5f° %s", absValue, hemisphere)
        CoordinateFormat.DMS -> {
            val degrees = absValue.toInt()
            val minutesFull = (absValue - degrees) * 60
            val minutes = minutesFull.toInt()
            val seconds = (minutesFull - minutes) * 60
            String.format(Locale.US, "%d°%d'%.1f\"%s", degrees, minutes, seconds, hemisphere)
        }
    }
}
