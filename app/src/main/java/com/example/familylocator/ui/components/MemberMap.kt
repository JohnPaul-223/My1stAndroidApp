package com.example.familylocator.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.familylocator.model.GeoPoint
import com.example.familylocator.model.Member
import com.example.familylocator.model.TripHistoryEntry
import com.example.familylocator.model.TrackerType
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.IconFactory
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

@Composable
fun MemberMap(
    members: List<Member>,
    selectedMember: Member?,
    selectedHistoryTrip: TripHistoryEntry? = null,
    cameraFocusNonce: Int = 0,
    styleUrl: String = "https://tiles.openfreemap.org/styles/liberty",
    onSelectMember: (Member) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember { MapLibre.getInstance(context) }

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
        }
    }

    var lastHandledFocusNonce by remember { mutableIntStateOf(-1) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try {
                mapView.onDestroy()
            } catch (_: Exception) {}
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { mapView },
        update = { view ->
            val shouldMoveCamera = cameraFocusNonce != lastHandledFocusNonce
            if (shouldMoveCamera) {
                lastHandledFocusNonce = cameraFocusNonce
            }
            view.getMapAsync { maplibreMap ->
                val currentStyle = maplibreMap.style
                if (currentStyle == null || currentStyle.url != styleUrl) {
                    maplibreMap.setStyle(styleUrl) {
                        updateMapMarkersAndCamera(
                            maplibreMap = maplibreMap,
                            members = members,
                            selectedMember = selectedMember,
                            selectedHistoryTrip = selectedHistoryTrip,
                            moveCamera = true,
                            onSelectMember = onSelectMember,
                            context = context
                        )
                    }
                } else {
                    updateMapMarkersAndCamera(
                        maplibreMap = maplibreMap,
                        members = members,
                        selectedMember = selectedMember,
                        selectedHistoryTrip = selectedHistoryTrip,
                        moveCamera = shouldMoveCamera,
                        onSelectMember = onSelectMember,
                        context = context
                    )
                }
            }
        }
    )
}

private fun updateMapMarkersAndCamera(
    maplibreMap: MapLibreMap,
    members: List<Member>,
    selectedMember: Member?,
    selectedHistoryTrip: TripHistoryEntry?,
    moveCamera: Boolean,
    onSelectMember: (Member) -> Unit,
    context: Context
) {
    maplibreMap.clear()

    val iconFactory = IconFactory.getInstance(context)
    val boundsBuilder = LatLngBounds.Builder()
    var boundsPointCount = 0

    // If viewing a historical trip on the map, draw its start, route, and destination
    if (selectedHistoryTrip != null) {
        val tripPoints = selectedHistoryTrip.routePoints
        if (tripPoints.size >= 2) {
            drawHighlightedRoute(maplibreMap, tripPoints)
            tripPoints.forEach {
                boundsBuilder.include(LatLng(it.lat, it.lon))
                boundsPointCount++
            }
        }

        selectedHistoryTrip.startPoint?.let { start ->
            val pos = LatLng(start.lat, start.lon)
            boundsBuilder.include(pos)
            boundsPointCount++
            maplibreMap.addMarker(
                MarkerOptions()
                    .position(pos)
                    .title("Start (${selectedHistoryTrip.ownerName})")
                    .snippet(selectedHistoryTrip.startAddress)
                    .icon(iconFactory.fromBitmap(createEndpointPinBitmap(context, "S", 0xFF2E7D32.toInt())))
            )
        }

        val endPt = selectedHistoryTrip.destinationPoint ?: tripPoints.lastOrNull()
        endPt?.let { dest ->
            val pos = LatLng(dest.lat, dest.lon)
            boundsBuilder.include(pos)
            boundsPointCount++
            maplibreMap.addMarker(
                MarkerOptions()
                    .position(pos)
                    .title("${selectedHistoryTrip.trackerType.icon} ${selectedHistoryTrip.destinationName}")
                    .snippet(selectedHistoryTrip.destinationAddress)
                    .icon(iconFactory.fromBitmap(createEndpointPinBitmap(context, "D", 0xFFD32F2F.toInt())))
            )
        }
    }

    members.forEach { member ->
        val position = LatLng(member.lat, member.lon)
        boundsBuilder.include(position)
        boundsPointCount++

        val isSelected = member.id == selectedMember?.id
        val avatarBitmap = createAvatarMarkerBitmap(context, member, isSelected)
        val icon = iconFactory.fromBitmap(avatarBitmap)

        maplibreMap.addMarker(
            MarkerOptions()
                .position(position)
                .title(member.name)
                .snippet("${member.status} • ${member.address}")
                .icon(icon)
        )

        // Draw planned route line from start to destination (Start -> Destination)
        if (member.plannedRoutePoints.size >= 2) {
            drawHighlightedRoute(maplibreMap, member.plannedRoutePoints)
            member.plannedRoutePoints.forEach { pt ->
                boundsBuilder.include(LatLng(pt.lat, pt.lon))
                boundsPointCount++
            }
        }

        // Draw live traveled movement breadcrumb line (Start -> Current Position)
        val traveledPoints: List<GeoPoint> = buildList {
            if (member.startPoint != null && member.movementTrail.none {
                    it.lat == member.startPoint.lat && it.lon == member.startPoint.lon
                }
            ) {
                add(member.startPoint)
            }
            addAll(member.movementTrail)
            if (member.activeTrackerType != null) {
                add(GeoPoint(member.lat, member.lon))
            }
        }
        if (traveledPoints.size >= 2) {
            val traveledRoute = traveledPoints.map { LatLng(it.lat, it.lon) }
            maplibreMap.addPolyline(
                PolylineOptions()
                    .addAll(traveledRoute)
                    .color(0xFFFFFFFF.toInt())
                    .width(12f)
            )
            maplibreMap.addPolyline(
                PolylineOptions()
                    .addAll(traveledRoute)
                    .color(member.color.toArgb())
                    .width(7f)
            )
        }

        // Draw Start & Destination pins during active Going Home / Going Out tracking
        if (member.activeTrackerType != null && member.activeTrackerType != TrackerType.LIVE_MOVEMENT) {
            member.startPoint?.let { start ->
                val startPos = LatLng(start.lat, start.lon)
                boundsBuilder.include(startPos)
                boundsPointCount++
                maplibreMap.addMarker(
                    MarkerOptions()
                        .position(startPos)
                        .title("Trip Start (${member.name})")
                        .snippet("Started ${member.activeTrackerType.label}")
                        .icon(iconFactory.fromBitmap(createEndpointPinBitmap(context, "START", 0xFF2E7D32.toInt())))
                )
            }
            member.destinationPoint?.let { dest ->
                val destPos = LatLng(dest.lat, dest.lon)
                boundsBuilder.include(destPos)
                boundsPointCount++
                maplibreMap.addMarker(
                    MarkerOptions()
                        .position(destPos)
                        .title("Destination: ${member.activeDestinationName ?: member.activeTrackerType.label}")
                        .snippet("${member.name}'s destination")
                        .icon(iconFactory.fromBitmap(createEndpointPinBitmap(context, "DEST", 0xFFD32F2F.toInt())))
                )
            }
        }
    }

    val driveSummary = selectedMember?.driveSummary
    if (driveSummary != null && driveSummary.routePoints.isNotEmpty()) {
        drawHighlightedRoute(maplibreMap, driveSummary.routePoints)
    }

    maplibreMap.setOnMarkerClickListener { marker ->
        val matchedMember = members.find { it.name == marker.title }
        if (matchedMember != null) {
            onSelectMember(matchedMember)
            true
        } else false
    }

    if (moveCamera && boundsPointCount > 0) {
        if (selectedHistoryTrip != null && boundsPointCount >= 2) {
            try {
                maplibreMap.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 140))
                return
            } catch (_: Exception) {
            }
        }

        if (selectedMember != null) {
            maplibreMap.animateCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(selectedMember.lat, selectedMember.lon), 15.5)
            )
            return
        }

        val activeRoute = members.firstOrNull { it.activeTrackerType != null }
            ?.plannedRoutePoints
            .orEmpty()
        if (activeRoute.size >= 2) {
            try {
                maplibreMap.animateCamera(
                    CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120)
                )
                return
            } catch (_: Exception) {
            }
        }

        if (members.size == 1 && boundsPointCount == 1) {
            maplibreMap.animateCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(members[0].lat, members[0].lon), 15.0)
            )
        } else if (boundsPointCount >= 2) {
            try {
                maplibreMap.animateCamera(
                    CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 140)
                )
            } catch (_: Exception) {
                members.firstOrNull()?.let {
                    maplibreMap.animateCamera(
                        CameraUpdateFactory.newLatLngZoom(LatLng(it.lat, it.lon), 14.0)
                    )
                }
            }
        }
    }
}

private fun drawHighlightedRoute(maplibreMap: MapLibreMap, points: List<GeoPoint>) {
    val route = points.map { LatLng(it.lat, it.lon) }
    maplibreMap.addPolyline(
        PolylineOptions()
            .addAll(route)
            .color(0xFFFFFFFF.toInt())
            .width(13f)
    )
    maplibreMap.addPolyline(
        PolylineOptions()
            .addAll(route)
            .color(0xFF005BFF.toInt())
            .width(8f)
    )
}

private fun createEndpointPinBitmap(context: Context, label: String, bgColor: Int): Bitmap {
    val density = context.resources.displayMetrics.density
    val widthPx = (if (label.length > 2) 56 else 36) * density
    val heightPx = 32 * density
    val bitmap = Bitmap.createBitmap(widthPx.toInt(), heightPx.toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    paint.color = android.graphics.Color.WHITE
    canvas.drawRoundRect(0f, 0f, widthPx, heightPx - 6 * density, 10 * density, 10 * density, paint)

    paint.color = bgColor
    val inset = 2 * density
    canvas.drawRoundRect(
        inset,
        inset,
        widthPx - inset,
        heightPx - 6 * density - inset,
        8 * density,
        8 * density,
        paint
    )

    paint.color = android.graphics.Color.WHITE
    paint.textSize = 10 * density
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    paint.textAlign = Paint.Align.CENTER
    val textY = ((heightPx - 6 * density) / 2) - ((paint.descent() + paint.ascent()) / 2)
    canvas.drawText(label, widthPx / 2, textY, paint)
    return bitmap
}

private fun createAvatarMarkerBitmap(
    context: Context,
    member: Member,
    isSelected: Boolean
): Bitmap {
    val density = context.resources.displayMetrics.density
    val sizePx = (if (isSelected) 52 else 44) * density
    val pinHeightPx = sizePx + 12 * density

    val bitmap = Bitmap.createBitmap(sizePx.toInt(), pinHeightPx.toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    val ringColor = when {
        member.activeTrackerType != null -> 0xFF2E7D32.toInt()
        isSelected -> 0xFF2196F3.toInt()
        else -> 0xFFFFFFFF.toInt()
    }

    paint.color = ringColor
    val pointerWidth = 12 * density
    val pointerHeight = 10 * density
    val pointerLeft = (sizePx - pointerWidth) / 2
    val pointerPath = android.graphics.Path().apply {
        moveTo(pointerLeft, sizePx - 3 * density)
        lineTo(sizePx / 2, sizePx + pointerHeight)
        lineTo(pointerLeft + pointerWidth, sizePx - 3 * density)
        close()
    }
    canvas.drawPath(pointerPath, paint)

    paint.color = ringColor
    canvas.drawCircle(sizePx / 2, sizePx / 2, sizePx / 2, paint)

    val borderMargin = if (isSelected || member.activeTrackerType != null) 4 * density else 3 * density
    paint.color = member.color.toArgb()
    canvas.drawCircle(sizePx / 2, sizePx / 2, (sizePx / 2) - borderMargin, paint)

    paint.color = android.graphics.Color.WHITE
    paint.textSize = (if (isSelected) 17 else 14) * density
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    paint.textAlign = Paint.Align.CENTER

    val textY = (sizePx / 2) - ((paint.descent() + paint.ascent()) / 2)
    canvas.drawText(member.avatarInitials, sizePx / 2, textY, paint)

    return bitmap
}
