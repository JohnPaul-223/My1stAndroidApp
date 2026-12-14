package com.example.familylocator

import com.example.familylocator.model.GeoPoint
import com.example.familylocator.model.TrackerStatusCodec
import com.example.familylocator.model.TrackerType
import com.example.familylocator.utils.QrCodeGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerStatusAndQrTest {

    @Test
    fun encodeAndParseGoingHomeStatusWithRouteEndpoints() {
        val start = GeoPoint(14.59950, 120.98420)
        val dest = GeoPoint(14.60910, 120.98900)
        val startMs = 1734123456000L
        val encoded = TrackerStatusCodec.encodeTracking(
            trackerType = TrackerType.GOING_HOME,
            destinationName = "Home",
            detail = "Moving • 24 km/h",
            startPoint = start,
            destinationPoint = dest,
            startTimeMs = startMs
        )
        val parsed = TrackerStatusCodec.parse(encoded)

        assertEquals("Moving • 24 km/h", parsed.displayStatus)
        assertEquals(TrackerType.GOING_HOME, parsed.trackerType)
        assertEquals("Home", parsed.destinationName)
        assertEquals(start.lat, parsed.startPoint!!.lat, 0.0001)
        assertEquals(dest.lon, parsed.destinationPoint!!.lon, 0.0001)
        assertEquals(startMs, parsed.tripStartTimeMs)
        assertFalse(parsed.isMonitorStopped)
    }

    @Test
    fun encodeAndParseTripFinishedSummary() {
        val start = GeoPoint(14.59950, 120.98420)
        val dest = GeoPoint(14.55470, 121.02440)
        val encoded = TrackerStatusCodec.encodeTripFinished(
            trackerType = TrackerType.GOING_OUT,
            destinationName = "Work",
            startPoint = start,
            destinationPoint = dest,
            startTimeMs = 1734123000000L,
            endTimeMs = 1734124000000L,
            distanceKm = 4.25,
            outcome = "ARRIVED",
            detail = "Arrived at Work"
        )
        val parsed = TrackerStatusCodec.parse(encoded)

        assertEquals("Arrived at Work", parsed.displayStatus)
        assertEquals("GOING_OUT|ARRIVED", parsed.finishedTripStatus)
        assertEquals(1734124000000L, parsed.finishedTripEndTimeMs)
        assertEquals(4.25, parsed.finishedTripDistanceKm!!, 0.001)
        assertEquals(start.lat, parsed.startPoint!!.lat, 0.0001)
        assertEquals(dest.lon, parsed.destinationPoint!!.lon, 0.0001)
    }

    @Test
    fun encodeAndParseMonitorStoppedSignal() {
        val ts = 1734123456789L
        val encoded = TrackerStatusCodec.encodeMonitorStopped("Maria", ts)
        val parsed = TrackerStatusCodec.parse(encoded)

        assertTrue(parsed.isMonitorStopped)
        assertEquals(ts, parsed.stopTimestamp)
        assertEquals("Monitoring stopped by Maria", parsed.displayStatus)
        assertNull(parsed.trackerType)
    }

    @Test
    fun parseQrJsonPayloadAndPlainCode() {
        val jsonPayload = """{"type":"family_locator_pair","userId":"usr_123","pairingCode":"FL-ABC123","name":"Maria","colorHex":"#EC407A"}"""
        val parsedJson = QrCodeGenerator.parsePayload(jsonPayload)
        assertNotNull(parsedJson)
        assertEquals("usr_123", parsedJson?.userId)
        assertEquals("FL-ABC123", parsedJson?.pairingCode)
        assertEquals("Maria", parsedJson?.name)

        val parsedPlain = QrCodeGenerator.parsePayload("  fl-xyz987 ")
        assertNotNull(parsedPlain)
        assertEquals("FL-XYZ987", parsedPlain?.pairingCode)
    }
}
