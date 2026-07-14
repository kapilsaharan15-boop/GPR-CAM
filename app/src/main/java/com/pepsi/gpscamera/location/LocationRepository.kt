package com.pepsi.gpscamera.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.Priority
import com.pepsi.gpscamera.utils.Constants
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wraps FusedLocationProviderClient in a cold Flow so the ViewModel layer can simply
 * `collect` location updates with structured-concurrency lifecycle handling instead of
 * manually managing callback registration/teardown.
 *
 * Always requests PRIORITY_HIGH_ACCURACY as specified — this tells Play Services to
 * prefer GPS over network/cell-tower positioning whenever possible.
 */
@Singleton
class LocationRepository @Inject constructor(
    private val fusedLocationClient: FusedLocationProviderClient,
    private val context: Context
) {

    /** True if the user has GPS or network location turned on at the system level. */
    fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    @SuppressLint("MissingPermission") // Caller is required to have checked permissions first.
    fun observeLocation(): Flow<LocationData> = callbackFlow {
        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            Constants.LOCATION_UPDATE_INTERVAL_MS
        )
            .setMinUpdateIntervalMillis(Constants.LOCATION_FASTEST_INTERVAL_MS)
            .setWaitForAccurateLocation(true)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                trySend(
                    LocationData(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        altitudeMeters = if (location.hasAltitude()) location.altitude else null,
                        horizontalAccuracyMeters = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE,
                        bearingDegrees = if (location.hasBearing()) location.bearing else null,
                        speedMetersPerSecond = if (location.hasSpeed()) location.speed else null,
                        satelliteCount = location.extras?.getInt("satellites", -1)
                            ?.takeIf { it > 0 },
                        timestampMillis = location.time
                    )
                )
            }
        }

        fusedLocationClient.requestLocationUpdates(request, callback, null)

        awaitClose {
            fusedLocationClient.removeLocationUpdates(callback)
        }
    }
}
