package com.example.familylocator.data.repository

import androidx.compose.ui.graphics.Color
import com.example.familylocator.data.remote.SupabaseClientProvider
import com.example.familylocator.data.remote.dto.MemberLocationDto
import com.example.familylocator.location.DeviceLocationManager
import com.example.familylocator.model.Member
import com.example.familylocator.model.MemberActivityType
import com.example.familylocator.model.TrackerStatusCodec
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class LocationRepository {

    suspend fun getCircleMembers(circleId: String): List<Member> {
        if (!SupabaseClientProvider.isConfigured() || circleId.isBlank()) {
            return emptyList()
        }

        return try {
            val response = SupabaseClientProvider.client.postgrest["member_locations"]
                .select {
                    filter {
                        eq("circle_id", circleId)
                    }
                }.decodeList<MemberLocationDto>()

            response.map { it.toDomainModel() }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    private var lastPublishedLat: Double = 0.0
    private var lastPublishedLon: Double = 0.0
    private var lastPublishedTime: Long = 0L

    suspend fun updateMyLocation(memberLocation: MemberLocationDto, force: Boolean = false) {
        if (!SupabaseClientProvider.isConfigured()) return

        val now = System.currentTimeMillis()
        val distMoved = calculateDistanceMeters(lastPublishedLat, lastPublishedLon, memberLocation.lat, memberLocation.lon)

        // Publish a heartbeat after 8 seconds even while stationary so the last-seen status stays fresh.
        if (!force && distMoved < 5.0 && (now - lastPublishedTime) < 8000L) {
            return
        }

        lastPublishedLat = memberLocation.lat
        lastPublishedLon = memberLocation.lon
        lastPublishedTime = now

        try {
            SupabaseClientProvider.client.postgrest["member_locations"]
                .upsert(memberLocation)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * LocationForegroundService updates coordinates in the background. Preserve the status metadata
     * published by TrackerViewModel because it carries the active trip ID, destination and stop state.
     */
    suspend fun updateLocationHeartbeat(memberLocation: MemberLocationDto) {
        if (!SupabaseClientProvider.isConfigured()) return

        val currentStatus = try {
            SupabaseClientProvider.client.postgrest["member_locations"]
                .select {
                    filter {
                        eq("user_id", memberLocation.userId)
                    }
                }
                .decodeList<MemberLocationDto>()
                .firstOrNull()
                ?.status
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } ?: return

        updateMyLocation(memberLocation.copy(status = currentStatus))
    }

    private fun calculateDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val results = FloatArray(1)
        android.location.Location.distanceBetween(lat1, lon1, lat2, lon2, results)
        return results[0].toDouble()
    }

    fun observeDeviceLocation(context: android.content.Context): Flow<android.location.Location> {
        val locationManager = DeviceLocationManager(context)
        return locationManager.getLocationUpdates()
    }

    fun observeCircleMembersRealtime(circleId: String): Flow<List<Member>> = channelFlow {
        if (circleId.isBlank()) {
            send(emptyList())
            return@channelFlow
        }

        // Emit initial snapshot immediately
        send(getCircleMembers(circleId))

        if (!SupabaseClientProvider.isConfigured()) {
            return@channelFlow
        }

        // Resilient polling fallback so partner updates arrive even if WebSocket reconnects
        val pollJob = launch {
            while (isActive) {
                delay(4000L)
                send(getCircleMembers(circleId))
            }
        }

        // Realtime WebSocket listener for instant movement and stop-monitor events
        val realtimeJob = launch {
            val channelName = "realtime-${circleId.replace("[^A-Za-z0-9_-]".toRegex(), "_")}"
            val realtimeChannel = SupabaseClientProvider.client.channel(channelName)
            try {
                val changeFlow = realtimeChannel.postgresChangeFlow<PostgresAction>(schema = "public") {
                    table = "member_locations"
                }
                realtimeChannel.subscribe()
                changeFlow.collect {
                    send(getCircleMembers(circleId))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                try {
                    realtimeChannel.unsubscribe()
                } catch (_: Exception) {
                }
            }
        }

        pollJob.join()
        realtimeJob.cancel()
    }
}

fun MemberLocationDto.toDomainModel(): Member {
    val colorArgb = try {
        android.graphics.Color.parseColor(colorHex)
    } catch (e: Exception) {
        0xFF42A5F5.toInt()
    }

    val activityEnum = try {
        MemberActivityType.valueOf(activityType)
    } catch (e: Exception) {
        MemberActivityType.STATIONARY
    }

    val parsed = TrackerStatusCodec.parse(status)

    return Member(
        id = userId,
        name = name,
        avatarInitials = avatarInitials,
        status = parsed.displayStatus,
        address = address,
        lastSeen = formatLastSeen(lastSeen),
        battery = battery,
        isCharging = isCharging,
        lat = lat,
        lon = lon,
        speedKmh = speedKmh,
        color = Color(colorArgb),
        activityType = activityEnum,
        activeTrackerType = parsed.trackerType,
        activeDestinationName = parsed.destinationName,
        isMonitorStopped = parsed.isMonitorStopped,
        stopTimestamp = parsed.stopTimestamp,
        startPoint = parsed.startPoint,
        destinationPoint = parsed.destinationPoint,
        tripStartTimeMs = parsed.tripStartTimeMs,
        finishedTripStatus = parsed.finishedTripStatus,
        finishedTripEndTimeMs = parsed.finishedTripEndTimeMs,
        finishedTripDistanceKm = parsed.finishedTripDistanceKm
    )
}

private fun formatLastSeen(rawValue: String): String {
    val timestamp = rawValue.toLongOrNull() ?: return rawValue
    val elapsedSeconds = ((System.currentTimeMillis() - timestamp) / 1_000L).coerceAtLeast(0L)
    return when {
        elapsedSeconds < 60L -> "Just now"
        elapsedSeconds < 3_600L -> "${elapsedSeconds / 60L}m ago"
        elapsedSeconds < 86_400L -> "${elapsedSeconds / 3_600L}h ago"
        else -> "${elapsedSeconds / 86_400L}d ago"
    }
}
