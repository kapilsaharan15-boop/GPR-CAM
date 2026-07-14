package com.pepsi.gpscamera.storage

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.pepsi.gpscamera.location.LocationData
import com.pepsi.gpscamera.utils.Constants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

sealed class SaveResult {
    data class Success(val filePath: String, val displayName: String) : SaveResult()
    data class Failure(val reason: String) : SaveResult()
}

/**
 * Persists the final watermarked bitmap to Pictures/GPS Camera Pro/ using MediaStore
 * (required on API 29+ scoped storage, and works fine as a direct file write below that),
 * then stamps the real GPS coordinates into the JPEG's EXIF block so the photo is still
 * geotagged correctly if it's ever opened in Google Photos, Lightroom, etc.
 */
@Singleton
class ImageStorageHelper @Inject constructor(
    private val context: Context
) {
    private val filenameFormatter = SimpleDateFormat(Constants.FILENAME_PATTERN, Locale.US)

    suspend fun saveImage(
        bitmap: Bitmap,
        jpegQuality: Int,
        location: LocationData?
    ): SaveResult = withContext(Dispatchers.IO) {
        val displayName = "${filenameFormatter.format(Date())}.jpg"

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveViaMediaStore(bitmap, displayName, jpegQuality, location)
            } else {
                saveViaLegacyFile(bitmap, displayName, jpegQuality, location)
            }
        } catch (e: IOException) {
            SaveResult.Failure(e.message ?: "Unknown storage error")
        }
    }

    private fun saveViaMediaStore(
        bitmap: Bitmap,
        displayName: String,
        jpegQuality: Int,
        location: LocationData?
    ): SaveResult {
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_PICTURES}/${Constants.IMAGE_FOLDER_NAME}"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, Constants.MIME_TYPE_JPEG)
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return SaveResult.Failure("Could not create MediaStore entry (storage full?)")

        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
        } ?: return SaveResult.Failure("Could not open output stream")

        // Stamp EXIF GPS tags directly on the MediaStore-backed file descriptor.
        if (location != null) {
            resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                writeExifGpsTags(exif, location)
                exif.saveAttributes()
            }
        }

        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)

        return SaveResult.Success(uri.toString(), displayName)
    }

    private fun saveViaLegacyFile(
        bitmap: Bitmap,
        displayName: String,
        jpegQuality: Int,
        location: LocationData?
    ): SaveResult {
        val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        val appDir = File(picturesDir, Constants.IMAGE_FOLDER_NAME)
        if (!appDir.exists() && !appDir.mkdirs()) {
            return SaveResult.Failure("Could not create ${appDir.absolutePath}")
        }

        val file = File(appDir, displayName)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
        }

        if (location != null) {
            val exif = ExifInterface(file.absolutePath)
            writeExifGpsTags(exif, location)
            exif.saveAttributes()
        }

        // Tell the media scanner about the new file so it shows up immediately in Gallery apps.
        MediaStore.Images.Media.insertImage(
            context.contentResolver, file.absolutePath, displayName, null
        )

        return SaveResult.Success(file.absolutePath, displayName)
    }

    private fun writeExifGpsTags(exif: ExifInterface, location: LocationData) {
        exif.setLatLong(location.latitude, location.longitude)
        exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, if (location.latitude >= 0) "N" else "S")
        exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, if (location.longitude >= 0) "E" else "W")
        location.altitudeMeters?.let {
            exif.setAttribute(ExifInterface.TAG_GPS_ALTITUDE, "${abs(it)}/1")
            exif.setAttribute(ExifInterface.TAG_GPS_ALTITUDE_REF, if (it >= 0) "0" else "1")
        }
        location.bearingDegrees?.let {
            exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION, "${it}/1")
            exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF, "T")
        }
    }
}
