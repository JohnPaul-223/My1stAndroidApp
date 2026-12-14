package com.example.familylocator.model

import kotlinx.serialization.Serializable

enum class CommuteMode {
    HOME,       // Normal map view
    PREVIEW,    // Choosing vehicle & route
    TRACKING,   // Live movement tracking (Going Home / Going Out)
    ARRIVED     // Arrived at destination
}

@Serializable
enum class TrackerType(val label: String, val icon: String) {
    GOING_HOME("Going Home", "🏠"),
    GOING_OUT("Going Out", "🚶"),
    LIVE_MOVEMENT("Live Movement", "📍")
}

@Serializable
data class DestinationTemplate(
    val id: String,
    val name: String,
    val address: String,
    val icon: String,
    val destinationPoint: GeoPoint? = null,
    val trackerType: TrackerType = TrackerType.GOING_OUT,
    val geofenceRadiusMeters: Int = 100
)

data class TransportVehicle(
    val name: String,
    val icon: String,
    val speedMultiplier: Double
)

data class CommuteRoute(
    val id: Int,
    val name: String,
    val durationMinutes: Int,
    val distanceKm: Double,
    val note: String,
    val points: List<GeoPoint>
)

@Serializable
data class CommuteLogEvent(
    val timeStr: String,
    val text: String
)

@Serializable
data class TripHistoryEntry(
    val id: String,
    val ownerUserId: String,
    val ownerName: String,
    val trackerType: TrackerType,
    val destinationName: String,
    val destinationAddress: String,
    val startAddress: String,
    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val distanceKm: Double = 0.0,
    val maxSpeedKmh: Int = 0,
    val status: String = "ACTIVE", // ACTIVE, ARRIVED, STOPPED
    val startPoint: GeoPoint? = null,
    val destinationPoint: GeoPoint? = null,
    val routePoints: List<GeoPoint> = emptyList(),
    val events: List<CommuteLogEvent> = emptyList()
)

val sampleVehicles = listOf(
    TransportVehicle("Walking", "🚶", 0.3),
    TransportVehicle("Commute / Bus", "🚐", 0.8),
    TransportVehicle("Car / Moto", "🚗", 1.1)
)

val sampleTemplates = listOf(
    DestinationTemplate(
        id = "home",
        name = "Going Home",
        address = "Home Address",
        icon = "🏠",
        trackerType = TrackerType.GOING_HOME
    )
)

val sampleCommuteRoutes = listOf(
    CommuteRoute(
        id = 0,
        name = "Direct Route",
        durationMinutes = 18,
        distanceKm = 5.0,
        note = "Live GPS movement tracking",
        points = emptyList()
    )
)
