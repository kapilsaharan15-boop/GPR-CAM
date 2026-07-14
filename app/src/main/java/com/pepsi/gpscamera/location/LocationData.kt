package com.pepsi.gpscamera.location

/**
 * Immutable snapshot of everything we know about the device's position at a moment in time.
 * Fields are nullable where the underlying sensor value isn't always available
 * (e.g. altitude / bearing / speed / satellite count depend on the device and fix type).
 */
data class LocationData(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?,
    val horizontalAccuracyMeters: Float,
    val bearingDegrees: Float?,
    val speedMetersPerSecond: Float?,
    val satelliteCount: Int?,
    val timestampMillis: Long
) {
    /** Simple traffic-light classification used to color the GPS status chip. */
    fun accuracyLevel(thresholdMeters: Float): AccuracyLevel = when {
        horizontalAccuracyMeters <= thresholdMeters -> AccuracyLevel.EXCELLENT
        horizontalAccuracyMeters <= thresholdMeters * 2.5f -> AccuracyLevel.MEDIUM
        else -> AccuracyLevel.POOR
    }
}

enum class AccuracyLevel { EXCELLENT, MEDIUM, POOR }

/** Reverse-geocoded address broken into the components the spec calls for. */
data class AddressData(
    val village: String? = null,
    val city: String? = null,
    val district: String? = null,
    val state: String? = null,
    val country: String? = null,
    val postalCode: String? = null
) {
    /** Human-readable single line, skipping any parts that came back null. */
    fun formatted(): String =
        listOfNotNull(village, city, district, state, country, postalCode)
            .distinct()
            .joinToString(", ")
}
