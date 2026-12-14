package com.example.familylocator.data.repository

import com.example.familylocator.data.remote.SupabaseClientProvider
import com.example.familylocator.data.remote.dto.MemberLocationDto
import com.example.familylocator.model.Member
import com.example.familylocator.model.MemberActivityType
import com.example.familylocator.model.UserProfile
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class PartnerRepository {

    suspend fun updatePartnerLocation(
        profile: UserProfile,
        lat: Double,
        lon: Double,
        speedKmh: Int,
        isMonitoring: Boolean
    ) {
        if (!SupabaseClientProvider.isConfigured()) return

        val dto = MemberLocationDto(
            userId = profile.id,
            name = profile.name,
            avatarInitials = profile.avatarInitials,
            status = if (isMonitoring) "Going Home (Live)" else profile.bio,
            address = "EDSA near Rizal Ave",
            lastSeen = "Just now",
            battery = 88,
            isCharging = false,
            lat = lat,
            lon = lon,
            speedKmh = speedKmh,
            circleId = profile.partnerId ?: "solo",
            colorHex = profile.colorHex,
            activityType = if (speedKmh > 10) "DRIVING" else "STATIONARY"
        )

        try {
            SupabaseClientProvider.client.postgrest["member_locations"].upsert(dto)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun observePartnerRealtime(partnerId: String): Flow<Member?> = flow {
        if (!SupabaseClientProvider.isConfigured()) {
            // Simulated partner for demo when offline/unconfigured
            emit(
                Member(
                    id = partnerId,
                    name = "Husband (Partner)",
                    avatarInitials = "H",
                    status = "Watching your commute",
                    address = "Makati Ave",
                    lastSeen = "Just now",
                    battery = 92,
                    isCharging = true,
                    lat = 14.5547,
                    lon = 121.0244,
                    speedKmh = 0,
                    color = androidx.compose.ui.graphics.Color(0xFF42A5F5),
                    activityType = MemberActivityType.STATIONARY
                )
            )
            return@flow
        }

        try {
            val realtimeChannel = SupabaseClientProvider.client.channel("partner-locations-$partnerId")
            val changeFlow = realtimeChannel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = "member_locations"
            }

            realtimeChannel.subscribe()

            changeFlow.collect {
                val list = SupabaseClientProvider.client.postgrest["member_locations"]
                    .select {
                        filter { eq("user_id", partnerId) }
                    }.decodeList<MemberLocationDto>()

                val partnerMember = list.firstOrNull()?.toDomainModel()
                emit(partnerMember)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
