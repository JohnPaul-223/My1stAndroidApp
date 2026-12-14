package com.example.familylocator.utils

import android.content.Context
import android.location.Geocoder
import android.os.Build
import com.example.familylocator.model.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

object AddressHelper {

    suspend fun reverseGeocode(context: Context, lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        return withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(lat, lon, 1) { addresses ->
                            val formatted = addresses.firstOrNull()?.let { addr ->
                                listOfNotNull(
                                    addr.thoroughfare ?: addr.featureName,
                                    addr.subLocality ?: addr.locality,
                                    addr.adminArea
                                ).distinct().joinToString(", ").ifBlank { addr.getAddressLine(0) }
                            }
                            if (cont.isActive) cont.resume(formatted)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val addresses = geocoder.getFromLocation(lat, lon, 1)
                    addresses?.firstOrNull()?.let { addr ->
                        listOfNotNull(
                            addr.thoroughfare ?: addr.featureName,
                            addr.subLocality ?: addr.locality,
                            addr.adminArea
                        ).distinct().joinToString(", ").ifBlank { addr.getAddressLine(0) }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun forwardGeocode(context: Context, query: String): GeoPoint? {
        if (query.isBlank() || !Geocoder.isPresent()) return null
        return withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocationName(query, 1) { addresses ->
                            val point = addresses.firstOrNull()?.let { GeoPoint(it.latitude, it.longitude) }
                            if (cont.isActive) cont.resume(point)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val addresses = geocoder.getFromLocationName(query, 1)
                    addresses?.firstOrNull()?.let { GeoPoint(it.latitude, it.longitude) }
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
