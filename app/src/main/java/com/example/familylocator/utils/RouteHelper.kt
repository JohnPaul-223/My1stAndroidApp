package com.example.familylocator.utils

import com.example.familylocator.model.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object RouteHelper {

    /**
     * Fetches OSRM's available driving routes and displays the shortest returned route.
     * An empty result means routing is unavailable; the map must not draw a straight-line substitute.
     */
    suspend fun fetchRoutePolyline(start: GeoPoint, destination: GeoPoint): List<GeoPoint> {
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val urlStr = String.format(
                    Locale.US,
                    "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?alternatives=3&overview=full&geometries=geojson",
                    start.lon, start.lat, destination.lon, destination.lat
                )
                connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "SafePath-Android/1.0")
                }
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    return@withContext emptyList()
                }

                val json = connection.inputStream.bufferedReader().use { it.readText() }
                val routes = JSONObject(json).optJSONArray("routes") ?: return@withContext emptyList()
                val shortestRoute = (0 until routes.length())
                    .map { routes.getJSONObject(it) }
                    .minByOrNull { it.optDouble("distance", Double.MAX_VALUE) }
                    ?: return@withContext emptyList()
                val coordinates = shortestRoute.optJSONObject("geometry")
                    ?.optJSONArray("coordinates")
                    ?: return@withContext emptyList()
                if (coordinates.length() < 2) return@withContext emptyList()

                buildList(coordinates.length()) {
                    for (index in 0 until coordinates.length()) {
                        val coordinate = coordinates.getJSONArray(index)
                        add(GeoPoint(lat = coordinate.getDouble(1), lon = coordinate.getDouble(0)))
                    }
                }
            } catch (_: Exception) {
                emptyList()
            } finally {
                connection?.disconnect()
            }
        }
    }
}
