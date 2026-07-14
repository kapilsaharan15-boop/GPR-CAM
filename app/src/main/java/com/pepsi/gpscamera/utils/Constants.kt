package com.pepsi.gpscamera.utils

/** Central place for magic numbers / keys so nothing is duplicated across the codebase. */
object Constants {

    // Location
    const val LOCATION_UPDATE_INTERVAL_MS = 2000L
    const val LOCATION_FASTEST_INTERVAL_MS = 1000L
    const val DEFAULT_ACCURACY_THRESHOLD_METERS = 10f

    // Storage
    const val IMAGE_FOLDER_NAME = "GPS Camera Pro"
    const val FILENAME_PATTERN = "yyyy-MM-dd_HH-mm-ss"
    const val MIME_TYPE_JPEG = "image/jpeg"

    // DataStore
    const val SETTINGS_DATASTORE_NAME = "gps_camera_settings"

    // Preference keys (must match res/xml/root_preferences.xml)
    const val PREF_CUSTOM_TEXT = "pref_custom_text"
    const val PREF_WATERMARK_POSITION = "pref_watermark_position"
    const val PREF_FONT_SIZE = "pref_font_size"
    const val PREF_WATERMARK_COLOR = "pref_watermark_color"
    const val PREF_LOGO_URI = "pref_logo_uri"
    const val PREF_DATE_FORMAT = "pref_date_format"
    const val PREF_TIME_FORMAT = "pref_time_format"
    const val PREF_COORDINATE_FORMAT = "pref_coordinate_format"
    const val PREF_PHOTO_QUALITY = "pref_photo_quality"
    const val PREF_IMAGE_RESOLUTION = "pref_image_resolution"
    const val PREF_GPS_ACCURACY_THRESHOLD = "pref_gps_accuracy_threshold"

    // Result codes
    const val REQUEST_CODE_PERMISSIONS = 1001
    const val REQUEST_CODE_LOGO_PICKER = 1002
}
