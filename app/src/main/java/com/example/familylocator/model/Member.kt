package com.example.familylocator.model

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable

@Serializable
data class GeoPoint(
    val lat: Double,
    val lon: Double
)

enum class MemberActivityType {
    STATIONARY,
    DRIVING,
    WALKING,
    CYCLING
}

enum class DriveEventType {
    HARD_BRAKING,
    RAPID_ACCELERATION,
    SPEEDING,
    PHONE_USAGE
}

data class DriveEvent(
    val type: DriveEventType,
    val title: String,
    val timestamp: String,
    val valueStr: String,
    val lat: Double,
    val lon: Double
)

data class DriveSummary(
    val maxSpeedKmh: Int,
    val avgSpeedKmh: Int,
    val distanceKm: Double,
    val durationMinutes: Int,
    val safetyScore: Int, // 0 to 100
    val events: List<DriveEvent>,
    val routePoints: List<GeoPoint>
)

data class Member(
    val id: String,
    val name: String,
    val avatarInitials: String,
    val status: String,
    val address: String,
    val lastSeen: String,
    val battery: Int,
    val isCharging: Boolean = false,
    val lat: Double,
    val lon: Double,
    val speedKmh: Int = 0,
    val color: Color,
    val activityType: MemberActivityType = MemberActivityType.STATIONARY,
    val isSelf: Boolean = false,
    val driveSummary: DriveSummary? = null,
    val activeTrackerType: TrackerType? = null,
    val activeDestinationName: String? = null,
    val isMonitorStopped: Boolean = false,
    val stopTimestamp: Long? = null,
    val movementTrail: List<GeoPoint> = emptyList(),
    val startPoint: GeoPoint? = null,
    val destinationPoint: GeoPoint? = null,
    val plannedRoutePoints: List<GeoPoint> = emptyList(),
    val tripStartTimeMs: Long? = null,
    val finishedTripStatus: String? = null,
    val finishedTripEndTimeMs: Long? = null,
    val finishedTripDistanceKm: Double? = null
)

val samplePapaDriveRoute = listOf(
    GeoPoint(14.5995, 120.9842),
    GeoPoint(14.6010, 120.9855),
    GeoPoint(14.6035, 120.9870),
    GeoPoint(14.6060, 120.9880),
    GeoPoint(14.6091, 120.9890)
)

val samplePapaDriveEvents = listOf(
    DriveEvent(
        type = DriveEventType.SPEEDING,
        title = "Speeding Warning",
        timestamp = "2:14 PM",
        valueStr = "86 km/h (Limit 60)",
        lat = 14.6035,
        lon = 120.9870
    ),
    DriveEvent(
        type = DriveEventType.HARD_BRAKING,
        title = "Hard Braking",
        timestamp = "2:18 PM",
        valueStr = "-18 km/h in 1.2s",
        lat = 14.6060,
        lon = 120.9880
    )
)

val sampleMembersList = listOf(
    Member(
        id = "1",
        name = "Mama",
        avatarInitials = "MA",
        status = "At Home",
        address = "123 Rizal Ave, Manila",
        lastSeen = "Just now",
        battery = 86,
        isCharging = true,
        lat = 14.5995,
        lon = 120.9842,
        speedKmh = 0,
        color = Color(0xFFE57373),
        activityType = MemberActivityType.STATIONARY
    ),
    Member(
        id = "2",
        name = "Papa",
        avatarInitials = "PA",
        status = "Driving • 38 km/h",
        address = "EDSA, Quezon City",
        lastSeen = "2m ago",
        battery = 54,
        isCharging = false,
        lat = 14.6091,
        lon = 120.9890,
        speedKmh = 38,
        color = Color(0xFF42A5F5),
        activityType = MemberActivityType.DRIVING,
        driveSummary = DriveSummary(
            maxSpeedKmh = 86,
            avgSpeedKmh = 44,
            distanceKm = 12.8,
            durationMinutes = 22,
            safetyScore = 88,
            events = samplePapaDriveEvents,
            routePoints = samplePapaDriveRoute
        )
    ),
    Member(
        id = "3",
        name = "Ate",
        avatarInitials = "AT",
        status = "At School",
        address = "University Belt, Sampaloc",
        lastSeen = "5m ago",
        battery = 71,
        isCharging = false,
        lat = 14.5890,
        lon = 120.9760,
        speedKmh = 0,
        color = Color(0xFF66BB6A),
        activityType = MemberActivityType.STATIONARY
    ),
    Member(
        id = "4",
        name = "Bunso",
        avatarInitials = "BU",
        status = "Walking",
        address = "Grandma's Street, Tondo",
        lastSeen = "1m ago",
        battery = 18,
        isCharging = false,
        lat = 14.6040,
        lon = 120.9700,
        speedKmh = 4,
        color = Color(0xFFFFB74D),
        activityType = MemberActivityType.WALKING
    )
)
