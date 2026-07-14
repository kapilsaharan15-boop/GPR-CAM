package com.pepsi.gpscamera.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import com.pepsi.gpscamera.utils.Constants
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for every setting under Settings > *.
 *
 * Deliberately backed by the app's *default* SharedPreferences rather than DataStore:
 * androidx.preference's PreferenceFragmentCompat already reads/writes that same store
 * automatically for every Preference widget in root_preferences.xml, so this repository
 * only needs to *observe* it (via registerOnSharedPreferenceChangeListener wrapped as a
 * Flow) instead of re-implementing a parallel persistence layer the Settings screen would
 * have to be manually kept in sync with.
 */
@Singleton
class SettingsRepository @Inject constructor(
    private val context: Context
) {
    private val prefs: SharedPreferences by lazy {
        PreferenceManager.getDefaultSharedPreferences(context)
    }

    private fun snapshot(): AppSettings = AppSettings(
        customWatermarkText = prefs.getString(Constants.PREF_CUSTOM_TEXT, "") ?: "",
        watermarkPosition = prefs.getString(Constants.PREF_WATERMARK_POSITION, null)
            ?.let { runCatching { WatermarkPosition.valueOf(it) }.getOrNull() }
            ?: WatermarkPosition.BOTTOM_LEFT,
        fontSizeSp = prefs.getInt(Constants.PREF_FONT_SIZE, 14),
        watermarkColor = prefs.getString(Constants.PREF_WATERMARK_COLOR, null)
            ?.let { runCatching { WatermarkColor.valueOf(it) }.getOrNull() }
            ?: WatermarkColor.WHITE,
        logoUri = prefs.getString(Constants.PREF_LOGO_URI, null),
        dateFormat = DateFormatPattern.fromPattern(prefs.getString(Constants.PREF_DATE_FORMAT, "dd MMM yyyy") ?: "dd MMM yyyy"),
        timeFormat = if (prefs.getString(Constants.PREF_TIME_FORMAT, "24H") == "12H") TimeFormat.H12 else TimeFormat.H24,
        coordinateFormat = if (prefs.getString(Constants.PREF_COORDINATE_FORMAT, "DECIMAL") == "DMS") CoordinateFormat.DMS else CoordinateFormat.DECIMAL,
        photoQuality = prefs.getString(Constants.PREF_PHOTO_QUALITY, null)
            ?.let { runCatching { PhotoQuality.valueOf(it) }.getOrNull() }
            ?: PhotoQuality.MAX_QUALITY,
        imageResolution = prefs.getString(Constants.PREF_IMAGE_RESOLUTION, null)
            ?.let { runCatching { ImageResolution.valueOf(it) }.getOrNull() }
            ?: ImageResolution.HIGH,
        gpsAccuracyThresholdMeters = prefs.getInt(Constants.PREF_GPS_ACCURACY_THRESHOLD, 10)
    )

    /** Emits the current settings immediately, then again every time any preference changes. */
    val settingsFlow: Flow<AppSettings> = callbackFlow {
        trySend(snapshot())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            trySend(snapshot())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun updateLogoUri(uriString: String?) {
        prefs.edit().apply {
            if (uriString == null) remove(Constants.PREF_LOGO_URI) else putString(Constants.PREF_LOGO_URI, uriString)
        }.apply()
    }
}
