package com.example.familylocator.model

import java.util.Locale

data class ParsedMemberStatus(
    val displayStatus: String,
    val trackerType: TrackerType? = null,
    val destinationName: String? = null,
    val startPoint: GeoPoint? = null,
    val destinationPoint: GeoPoint? = null,
    val tripStartTimeMs: Long? = null,
    val finishedTripStatus: String? = null,
    val finishedTripEndTimeMs: Long? = null,
    val finishedTripDistanceKm: Double? = null,
    val isMonitorStopped: Boolean = false,
    val stopTimestamp: Long? = null
)

object TrackerStatusCodec {

    private fun encodePoint(point: GeoPoint?): String {
        if (point == null) return "-"
        return String.format(Locale.US, "%.5f,%.5f", point.lat, point.lon)
    }

    private fun decodePoint(raw: String?): GeoPoint? {
        if (raw.isNullOrBlank() || raw == "-") return null
        val parts = raw.split(",")
        val lat = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lon = parts.getOrNull(1)?.toDoubleOrNull() ?: return null
        return GeoPoint(lat, lon)
    }

    fun encodeTracking(
        trackerType: TrackerType,
        destinationName: String,
        detail: String,
        startPoint: GeoPoint? = null,
        destinationPoint: GeoPoint? = null,
        startTimeMs: Long? = null
    ): String {
        val safeDest = destinationName.replace("|", " ").replace("]", " ").ifBlank { trackerType.label }
        val startStr = encodePoint(startPoint)
        val destStr = encodePoint(destinationPoint)
        val tsStr = startTimeMs?.toString() ?: "-"
        return "[TRK|${trackerType.name}|$safeDest|$startStr|$destStr|$tsStr] $detail"
    }

    fun encodeTripFinished(
        trackerType: TrackerType,
        destinationName: String,
        startPoint: GeoPoint?,
        destinationPoint: GeoPoint?,
        startTimeMs: Long,
        endTimeMs: Long,
        distanceKm: Double,
        outcome: String,
        detail: String
    ): String {
        val safeDest = destinationName.replace("|", " ").replace("]", " ").ifBlank { trackerType.label }
        val distStr = String.format(Locale.US, "%.2f", distanceKm)
        return "[DONE|${trackerType.name}|$safeDest|${encodePoint(startPoint)}|${encodePoint(destinationPoint)}|$startTimeMs|$endTimeMs|$distStr|$outcome] $detail"
    }

    fun encodeMonitorStopped(stoppedByName: String, timestampMs: Long): String {
        val safeName = stoppedByName.ifBlank { "Partner" }
        return "[STOP|$timestampMs] Monitoring stopped by $safeName"
    }

    fun parse(rawStatus: String): ParsedMemberStatus {
        val trimmed = rawStatus.trim()
        if (trimmed.startsWith("[TRK|")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx > 5) {
                val header = trimmed.substring(1, closeIdx)
                val body = trimmed.substring(closeIdx + 1).trim()
                val parts = header.split("|")
                val tracker = parts.getOrNull(1)?.let {
                    try {
                        TrackerType.valueOf(it)
                    } catch (_: Exception) {
                        null
                    }
                }
                val dest = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
                val startPt = decodePoint(parts.getOrNull(3))
                val destPt = decodePoint(parts.getOrNull(4))
                val startMs = parts.getOrNull(5)?.toLongOrNull()
                val fallbackLabel = tracker?.let { "${it.icon} ${it.label}" } ?: "Moving"
                return ParsedMemberStatus(
                    displayStatus = body.ifBlank { fallbackLabel },
                    trackerType = tracker,
                    destinationName = dest,
                    startPoint = startPt,
                    destinationPoint = destPt,
                    tripStartTimeMs = startMs
                )
            }
        }

        if (trimmed.startsWith("[DONE|")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx > 6) {
                val header = trimmed.substring(1, closeIdx)
                val body = trimmed.substring(closeIdx + 1).trim()
                val parts = header.split("|")
                val tracker = parts.getOrNull(1)?.let {
                    try {
                        TrackerType.valueOf(it)
                    } catch (_: Exception) {
                        null
                    }
                }
                val dest = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
                val startPt = decodePoint(parts.getOrNull(3))
                val destPt = decodePoint(parts.getOrNull(4))
                val startMs = parts.getOrNull(5)?.toLongOrNull()
                val endMs = parts.getOrNull(6)?.toLongOrNull()
                val distKm = parts.getOrNull(7)?.toDoubleOrNull()
                val outcome = parts.getOrNull(8)?.takeIf { it.isNotBlank() } ?: "ARRIVED"
                return ParsedMemberStatus(
                    displayStatus = body.ifBlank { "Trip completed" },
                    trackerType = null,
                    destinationName = dest,
                    startPoint = startPt,
                    destinationPoint = destPt,
                    tripStartTimeMs = startMs,
                    finishedTripStatus = if (tracker != null) "${tracker.name}|$outcome" else outcome,
                    finishedTripEndTimeMs = endMs,
                    finishedTripDistanceKm = distKm
                )
            }
        }

        if (trimmed.startsWith("[STOP|")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx > 6) {
                val header = trimmed.substring(1, closeIdx)
                val body = trimmed.substring(closeIdx + 1).trim()
                val ts = header.split("|").getOrNull(1)?.toLongOrNull()
                return ParsedMemberStatus(
                    displayStatus = body.ifBlank { "Monitoring stopped" },
                    isMonitorStopped = true,
                    stopTimestamp = ts
                )
            }
        }

        return ParsedMemberStatus(displayStatus = trimmed.ifBlank { "Live Location Active" })
    }
}
