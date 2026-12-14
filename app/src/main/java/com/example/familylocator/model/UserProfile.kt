package com.example.familylocator.model

import androidx.compose.ui.graphics.Color

data class UserProfile(
    val id: String = "user_me",
    val name: String = "",
    val email: String = "",
    val mobile: String = "",
    val bio: String = "Live Location Active",
    val avatarInitials: String = "ME",
    val colorHex: String = "#EC407A",
    val pairingCode: String = "FL-000000",
    val partnerId: String? = null,
    val partnerName: String? = null,
    val pairChannelId: String = "pair_FL-000000",
    val isPaired: Boolean = false,
    val isMonitoringActive: Boolean = false,

    // Saved Addresses
    val homeAddress: String = "",
    val workAddress: String = "",
    val schoolAddress: String = "",
    val homeLat: Double? = null,
    val homeLon: Double? = null,
    val workLat: Double? = null,
    val workLon: Double? = null,
    val schoolLat: Double? = null,
    val schoolLon: Double? = null,

    // Schedules & Curfew
    val workStartTime: String = "08:00 AM",
    val workEndTime: String = "05:00 PM",
    val schoolStartTime: String = "07:30 AM",
    val schoolEndTime: String = "04:00 PM",
    val curfewTime: String = "10:00 PM",
    val workingDays: String = "Mon - Fri"
) {
    val themeColor: Color
        get() = try {
            Color(android.graphics.Color.parseColor(colorHex))
        } catch (e: Exception) {
            Color(0xFFEC407A)
        }
}
