package com.example.familylocator.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MemberLocationDto(
    @SerialName("user_id") val userId: String,
    @SerialName("auth_uid") val authUid: String? = null,
    @SerialName("circle_id") val circleId: String? = null,
    @SerialName("name") val name: String,
    @SerialName("avatar_initials") val avatarInitials: String,
    @SerialName("status") val status: String,
    @SerialName("address") val address: String,
    @SerialName("battery") val battery: Int,
    @SerialName("is_charging") val isCharging: Boolean = false,
    @SerialName("lat") val lat: Double,
    @SerialName("lon") val lon: Double,
    @SerialName("speed_kmh") val speedKmh: Int = 0,
    @SerialName("color_hex") val colorHex: String = "#42A5F5",
    @SerialName("activity_type") val activityType: String = "STATIONARY",
    @SerialName("last_seen") val lastSeen: String = "Just now"
)
