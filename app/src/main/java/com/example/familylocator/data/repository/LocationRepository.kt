package com.example.familylocator.data.repository

import android.util.Log
import androidx.compose.ui.graphics.Color
import com.example.familylocator.data.remote.SupabaseClientProvider
import com.example.familylocator.data.remote.dto.MemberLocationDto
import io.github.jan.supabase.auth.auth
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class LocationSyncIssue(
    val operation: String,
    val message: String
)

class LocationRepository {

    private val _syncIssue = MutableStateFlow<LocationSyncIssue?>(null)
    val syncIssue: StateFlow<LocationSyncIssue?> = _syncIssue.asStateFlow()
    private var lastReportedIssueMessage: String? = null
    private var lastReportedIssueTimeMs: Long = 0L

    private fun reportSyncIssue(operation: String, error: Exception? = null) {
        val details = error?.message.orEmpty().lowercase()
        val isPermissionFailure = listOf(
            "401", "403", "42501", "row-level security", "permission denied", "not authorized"
        ).any(details::contains)
        val isMissingTable = listOf("42p01", "does not exist", "404").any(details::contains)
        val message = when {
            !SupabaseClientProvider.isConfigured() ->
                "Location sharing is not configured. Check the app's Supabase settings."
            isPermissionFailure ->
                "The location server rejected the $operation. Sign in and run supabase_email_auth_pairing.sql in this Supabase project to configure circle access."
            isMissingTable ->
                "The Supabase member_locations table could not be found. Check the backend table setup."
            operation == "publish" ->
                "Couldn't send your location to the location server. Check internet and server availability."
            else ->
                "Couldn't load shared locations from the location server. Check internet and server availability."
        }

        val now = System.currentTimeMillis()
        if (message == lastReportedIssueMessage && now - lastReportedIssueTimeMs < 30_000L) return
        lastReportedIssueMessage = message
        lastReportedIssueTimeMs = now
        _syncIssue.value = LocationSyncIssue(operation, message)
        if (error != null) {
            Log.e("LocationRepository", "${operation} failed (${error.javaClass.simpleName}): ${error.message}")
        } else {
            Log.e("LocationRepository", message)
        }
    }

    private fun clearSyncIssue(operation: String) {
        if (_syncIssue.value?.operation == operation) {
            _syncIssue.value = null
        }
    }

    private fun currentAuthUid(): String? =
        SupabaseClientProvider.client.auth.currentUserOrNull()?.id

    suspend fun registerPairingCode(pairingCode: String, appUserId: String, displayName: String) {
        val client = SupabaseClientProvider.client
        check(currentAuthUid() != null) { "Sign in before registering your pairing code." }
        client.postgrest.rpc(
            "register_pairing_code",
            buildJsonObject {
                put("p_pairing_code", pairingCode)
                put("p_app_user_id", appUserId)
                put("p_display_name", displayName)
            }
        )
    }

    suspend fun joinPairingCode(pairingCode: String, appUserId: String, displayName: String) {
        val client = SupabaseClientProvider.client
        check(currentAuthUid() != null) { "Sign in before connecting to another user." }
        client.postgrest.rpc(
            "join_pairing_code",
            buildJsonObject {
                put("p_pairing_code", pairingCode)
                put("p_app_user_id", appUserId)
                put("p_display_name", displayName)
            }
        )
    }

    suspend fun leavePairing(circleId: String) {
        val client = SupabaseClientProvider.client
        check(currentAuthUid() != null) { "Sign in before disconnecting." }
        client.postgrest.rpc(
            "leave_pairing",
            buildJsonObject { put("p_circle_id", circleId) }
        )
    }

    suspend fun getCircleMembers(circleId: String): List<Member> {
        if (circleId.isBlank()) return emptyList()
        if (!SupabaseClientProvider.isConfigured()) {
            reportSyncIssue("read")
            return emptyList()
        }

        return try {
            val response = SupabaseClientProvider.client.postgrest["member_locations"]
                .select {
                    filter {
                        eq("circle_id", circleId)
                    }
                }.decodeList<MemberLocationDto>()

            clearSyncIssue("read")
            response.map { it.toDomainModel() }
        } catch (e: Exception) {
            reportSyncIssue("read", e)
            emptyList()
        }
    }

    private var lastPublishedLat: Double = 0.0
    private var lastPublishedLon: Double = 0.0
    private var lastPublishedTime: Long = 0L

    suspend fun updateMyLocation(memberLocation: MemberLocationDto, force: Boolean = false) {
        if (!SupabaseClientProvider.isConfigured()) {
            reportSyncIssue("publish")
            return
        }

        val authUid = currentAuthUid()
        if (authUid.isNullOrBlank()) {
            reportSyncIssue("publish", IllegalStateException("No signed-in Supabase user"))
            return
        }
        val authenticatedLocation = memberLocation.copy(authUid = authUid)

        val now = System.currentTimeMillis()
        val distMoved = calculateDistanceMeters(lastPublishedLat, lastPublishedLon, authenticatedLocation.lat, authenticatedLocation.lon)

        // Publish a heartbeat after 8 seconds even while stationary so the last-seen status stays fresh.
        if (!force && distMoved < 5.0 && (now - lastPublishedTime) < 8000L) {
            return
        }

        lastPublishedLat = memberLocation.lat
        lastPublishedLon = memberLocation.lon
        lastPublishedTime = now

        try {
            SupabaseClientProvider.client.postgrest["member_locations"]
                .upsert(authenticatedLocation)
            clearSyncIssue("publish")
        } catch (e: Exception) {
            reportSyncIssue("publish", e)
        }
    }

    /**
     * LocationForegroundService updates coordinates in the background. Preserve the status metadata
     * published by TrackerViewModel because it carries the active trip ID, destination and stop state.
     */
    suspend fun updateLocationHeartbeat(memberLocation: MemberLocationDto) {
        if (!SupabaseClientProvider.isConfigured()) {
            reportSyncIssue("publish")
            return
        }
        val authUid = currentAuthUid()
        if (authUid.isNullOrBlank()) {
            reportSyncIssue("publish", IllegalStateException("No signed-in Supabase user"))
            return
        }

        val currentStatus = try {
            SupabaseClientProvider.client.postgrest["member_locations"]
                .select {
                    filter {
                        eq("user_id", memberLocation.userId)
                    }
                }
                .decodeList<MemberLocationDto>()
                .also { clearSyncIssue("read") }
                .firstOrNull()
                ?.status
        } catch (e: Exception) {
            reportSyncIssue("read", e)
            null
        } ?: return

        updateMyLocation(memberLocation.copy(status = currentStatus, authUid = authUid))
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
