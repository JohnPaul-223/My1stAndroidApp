package com.example.familylocator.utils

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.example.familylocator.model.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

data class LocationSuggestion(
    val address: String,
    val point: GeoPoint
)

object LocationSuggestionProvider {

    suspend fun search(
        context: Context,
        query: String,
        limit: Int = 5
    ): List<LocationSuggestion> {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 3 || !Geocoder.isPresent()) return emptyList()

        return withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
                val results = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { continuation ->
                        geocoder.getFromLocationName(cleanQuery, limit) { addresses ->
                            if (continuation.isActive) continuation.resume(addresses.orEmpty())
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(cleanQuery, limit).orEmpty()
                }

                results.mapNotNull { address -> address.toLocationSuggestion() }
                    .distinctBy { it.address }
                    .take(limit)
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    private fun Address.toLocationSuggestion(): LocationSuggestion? {
        val formatted = getAddressLine(0)?.trim().orEmpty().ifBlank {
            listOfNotNull(featureName, locality, adminArea)
                .map(String::trim)
                .filter(String::isNotBlank)
                .distinct()
                .joinToString(", ")
        }
        if (formatted.isBlank()) return null
        return LocationSuggestion(formatted, GeoPoint(latitude, longitude))
    }
}
