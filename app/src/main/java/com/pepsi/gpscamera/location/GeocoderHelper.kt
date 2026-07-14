package com.pepsi.gpscamera.location

import android.content.Context
import android.location.Geocoder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Reverse-geocodes coordinates into a human-readable address using Android's Geocoder.
 * Geocoder itself does a network call under the hood, so we first check connectivity —
 * if there's no internet we skip straight to "unavailable" rather than blocking on a
 * request that's guaranteed to time out. Coordinates are always saved regardless.
 */
@Singleton
class GeocoderHelper @Inject constructor(
    private val context: Context
) {
    private val geocoder: Geocoder by lazy { Geocoder(context) }

    fun isInternetAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Returns null when offline, geocoder is unavailable, or no address could be resolved. */
    suspend fun reverseGeocode(latitude: Double, longitude: Double): AddressData? {
        if (!isInternetAvailable() || !Geocoder.isPresent()) return null

        return try {
            val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(latitude, longitude, 1) { results ->
                        cont.resume(results.firstOrNull())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
            } ?: return null

            AddressData(
                village = address.subLocality,
                city = address.locality ?: address.subAdminArea,
                district = address.subAdminArea,
                state = address.adminArea,
                country = address.countryName,
                postalCode = address.postalCode
            )
        } catch (_: Exception) {
            // Geocoder throws IOException on network hiccups — treat as "unavailable" rather
            // than crashing the capture flow.
            null
        }
    }
}
