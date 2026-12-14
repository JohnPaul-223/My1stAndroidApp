package com.example.familylocator.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.familylocator.MainActivity
import com.example.familylocator.data.local.UserPreferences
import com.example.familylocator.data.remote.dto.MemberLocationDto
import com.example.familylocator.data.repository.LocationRepository
import com.example.familylocator.location.DeviceLocationManager
import com.example.familylocator.model.MemberActivityType
import com.example.familylocator.utils.AddressHelper
import com.example.familylocator.utils.BatteryUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class LocationForegroundService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    private var trackingJob: Job? = null
    private val locationRepository = LocationRepository()

    companion object {
        const val ACTION_START_TRACKING = "ACTION_START_TRACKING"
        const val ACTION_STOP_TRACKING = "ACTION_STOP_TRACKING"
        const val CHANNEL_ID = "location_tracking_channel"
        const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, LocationForegroundService::class.java).apply {
                action = ACTION_START_TRACKING
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LocationForegroundService::class.java).apply {
                action = ACTION_STOP_TRACKING
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val monitoringActive = UserPreferences(applicationContext).loadUserProfile().isMonitoringActive
        return try {
            when (intent?.action) {
                ACTION_START_TRACKING -> startForegroundTracking()
                ACTION_STOP_TRACKING -> stopForegroundTracking()
                null -> if (monitoringActive) startForegroundTracking() else stopSelf(startId)
            }
            START_STICKY
        } catch (_: SecurityException) {
            trackingJob?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            START_NOT_STICKY
        }
    }

    private fun startForegroundTracking() {
        if (!DeviceLocationManager(applicationContext).hasLocationPermission()) {
            trackingJob?.cancel()
            stopSelf()
            return
        }

        val notification = buildNotification("Sharing live GPS movement")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        trackingJob?.cancel()
        trackingJob = serviceScope.launch {
            val locationManager = DeviceLocationManager(applicationContext)
            val prefs = UserPreferences(applicationContext)
            var lastGeocodeTime = 0L
            var cachedAddress = ""

            locationManager.getLocationUpdates(4000L).collect { location ->
                val speedKmh = (location.speed * 3.6).toInt().coerceAtLeast(0)
                val statusText = if (speedKmh > 0) {
                    "Moving at $speedKmh km/h • Live GPS Active"
                } else {
                    "Location active (±${location.accuracy.toInt()}m)"
                }
                updateNotification(statusText)

                val profile = prefs.loadUserProfile()
                if (profile.isMonitoringActive) {
                    val now = System.currentTimeMillis()
                    if (now - lastGeocodeTime > 30000L || cachedAddress.isBlank()) {
                        lastGeocodeTime = now
                        cachedAddress = AddressHelper.reverseGeocode(
                            applicationContext,
                            location.latitude,
                            location.longitude
                        ) ?: String.format(
                            Locale.getDefault(),
                            "%.4f, %.4f",
                            location.latitude,
                            location.longitude
                        )
                    }
                    val (batteryPct, isCharging) = BatteryUtils.getBatteryStatus(applicationContext)
                    val activity = when {
                        speedKmh > 10 -> MemberActivityType.DRIVING
                        speedKmh > 2 -> MemberActivityType.WALKING
                        else -> MemberActivityType.STATIONARY
                    }
                    locationRepository.updateLocationHeartbeat(
                        MemberLocationDto(
                            userId = profile.id,
                            circleId = profile.pairChannelId,
                            name = profile.name.ifBlank { "Family User" },
                            avatarInitials = profile.avatarInitials,
                            status = if (speedKmh > 0) "Moving • $speedKmh km/h" else "Live Monitoring Active",
                            address = cachedAddress,
                            battery = batteryPct,
                            isCharging = isCharging,
                            lat = location.latitude,
                            lon = location.longitude,
                            speedKmh = speedKmh,
                            colorHex = profile.colorHex,
                            activityType = activity.name,
                            lastSeen = System.currentTimeMillis().toString()
                        )
                    )
                }
            }
        }
    }

    private fun stopForegroundTracking() {
        trackingJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Family Location Tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows notification when movement monitoring is active."
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SafePath • Movement Monitor")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
