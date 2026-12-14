package com.example.familylocator.viewmodel

import android.app.Application
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.familylocator.data.local.UserPreferences
import com.example.familylocator.data.remote.dto.MemberLocationDto
import com.example.familylocator.data.remote.SupabaseClientProvider
import com.example.familylocator.data.repository.LocationRepository
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import com.example.familylocator.location.DeviceLocationManager
import com.example.familylocator.model.CommuteLogEvent
import com.example.familylocator.model.CommuteMode
import com.example.familylocator.model.CommuteRoute
import com.example.familylocator.model.DestinationTemplate
import com.example.familylocator.model.GeoPoint
import com.example.familylocator.model.Member
import com.example.familylocator.model.MemberActivityType
import com.example.familylocator.model.TrackerStatusCodec
import com.example.familylocator.model.TrackerType
import com.example.familylocator.model.TransportVehicle
import com.example.familylocator.model.TripHistoryEntry
import com.example.familylocator.model.UserProfile
import com.example.familylocator.model.sampleCommuteRoutes
import com.example.familylocator.model.sampleVehicles
import com.example.familylocator.utils.AddressHelper
import com.example.familylocator.utils.BatteryUtils
import com.example.familylocator.utils.QrCodeGenerator
import com.example.familylocator.utils.RouteHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

val StyleLiberty = "https://tiles.openfreemap.org/styles/liberty"
val StyleBright = "https://tiles.openfreemap.org/styles/bright"

private const val MAX_MOVEMENT_TRACE_POINTS = 1_200

data class TrackerUiState(
    val authChecking: Boolean = true,
    val isAuthenticated: Boolean = false,
    val authSubmitting: Boolean = false,
    val authenticatedEmail: String? = null,
    val authErrorMessage: String? = null,
    val authInfoMessage: String? = null,
    val hasCompletedOnboarding: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasGpsFix: Boolean = false,
    val userProfile: UserProfile = UserProfile(),
    val members: List<Member> = emptyList(),
    val selectedMember: Member? = null,
    val isSharingLocation: Boolean = false,
    val currentCircleName: String = "My Tracker",
    val mapStyleUrl: String = StyleLiberty,
    val isSatelliteView: Boolean = false,
    val isMonitoringActive: Boolean = false,
    val activeTrackerType: TrackerType? = null,
    val activeTrackerDestination: String? = null,
    val trackerStartTimeMs: Long = 0L,
    val trackerStartPoint: GeoPoint? = null,
    val trackerDestinationPoint: GeoPoint? = null,
    val selfPlannedRoutePoints: List<GeoPoint> = emptyList(),
    val partnerPlannedRoutePoints: List<GeoPoint> = emptyList(),
    val trackerDistanceTraveledKm: Double = 0.0,
    val selfMaxSpeedKmh: Int = 0,
    val selfMovementTrail: List<GeoPoint> = emptyList(),
    val partnerMovementTrail: List<GeoPoint> = emptyList(),
    val partnerMovementLogs: List<CommuteLogEvent> = emptyList(),
    val tripHistory: List<TripHistoryEntry> = emptyList(),
    val selectedHistoryTrip: TripHistoryEntry? = null,
    val showHistoryDialog: Boolean = false,
    val historyOwnerId: String? = null,
    val partnerAlertMessage: String? = null,
    val pairingErrorMessage: String? = null,
    val cameraFocusNonce: Int = 0,
    val showProfileDialog: Boolean = false,
    val showPairingDialog: Boolean = false,
    val showGoingOutDialog: Boolean = false,
    val currentAddress: String = "Locating GPS...",
    val currentLat: Double? = null,
    val currentLon: Double? = null,
    val currentSpeedKmh: Int = 0,

    // Movement / Commute Tracking States
    val commuteMode: CommuteMode = CommuteMode.HOME,
    val templates: List<DestinationTemplate> = emptyList(),
    val selectedTemplate: DestinationTemplate? = null,
    val vehicles: List<TransportVehicle> = sampleVehicles,
    val selectedVehicleIndex: Int = 0,
    val commuteRoutes: List<CommuteRoute> = sampleCommuteRoutes,
    val selectedRouteIndex: Int = 0,
    val commuteLogs: List<CommuteLogEvent> = emptyList(),
    val commuteEtaMinutes: Int = 0,
    val commuteDistanceLeftKm: Double = 0.0,
    val commuteCurrentLocationStr: String = "Locating GPS...",
    val commuteSpeedKmh: Int = 0,
    val showNewTemplateDialog: Boolean = false,
    val showSettingsDialog: Boolean = false
)

class TrackerViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = UserPreferences(application)
    private val repository = LocationRepository()
    private val locationManager = DeviceLocationManager(application)

    private val _uiState = MutableStateFlow(TrackerUiState())
    val uiState: StateFlow<TrackerUiState> = _uiState.asStateFlow()

    private var gpsTrackingJob: Job? = null
    private var partnerRealtimeJob: Job? = null
    private var pairingTimeoutJob: Job? = null
    private var lastGeocodeTimeMs: Long = 0L
    private var lastGeocodedLat: Double = 0.0
    private var lastGeocodedLon: Double = 0.0
    private var monitorSessionStartTs: Long = System.currentTimeMillis()
    private var activeSelfTripId: String? = null
    private var lastPartnerTrackerType: TrackerType? = null
    private var lastPartnerActivity: MemberActivityType? = null
    private var lastPartnerRouteKey: String? = null
    private var lastPartnerFinishedKey: String? = null
    private var authenticatedUid: String? = null
    private var remoteSetupUid: String? = null
    private var remoteSetupInFlightUid: String? = null

    init {
        val loadedProfile = prefs.loadUserProfile()
        val onboardingDone = prefs.hasCompletedOnboarding()
        val hasPermission = locationManager.hasLocationPermission()
        val templates = templatesForProfile(loadedProfile)
        val savedHistory = prefs.loadTripHistory()
        val resumeLegacyPair = loadedProfile.isPaired &&
            !loadedProfile.isMonitoringActive &&
            prefs.getLastMonitorStopTimestamp() == 0L
        val initialProfile = if (resumeLegacyPair) {
            loadedProfile.copy(isMonitoringActive = true).also(prefs::saveUserProfile)
        } else {
            loadedProfile
        }
        val restoredActiveTrip = savedHistory.firstOrNull {
            it.ownerUserId == initialProfile.id && it.status == "ACTIVE"
        }

        val initialSelf = if (onboardingDone && loadedProfile.name.isNotBlank()) {
            listOf(
                Member(
                    id = loadedProfile.id,
                    name = "${loadedProfile.name} (You)",
                    avatarInitials = loadedProfile.avatarInitials,
                    status = if (hasPermission) "Locating GPS..." else "Location permission needed",
                    address = loadedProfile.homeAddress.ifBlank { "Waiting for GPS..." },
                    lastSeen = "Now",
                    battery = BatteryUtils.getBatteryStatus(application).first,
                    isCharging = BatteryUtils.getBatteryStatus(application).second,
                    lat = loadedProfile.homeLat ?: 14.5995,
                    lon = loadedProfile.homeLon ?: 120.9842,
                    speedKmh = 0,
                    color = loadedProfile.themeColor,
                    isSelf = true
                )
            )
        } else {
            emptyList()
        }

        _uiState.value = _uiState.value.copy(
            hasCompletedOnboarding = onboardingDone,
            hasLocationPermission = hasPermission,
            userProfile = initialProfile,
            members = initialSelf,
            templates = templates,
            tripHistory = savedHistory,
            isMonitoringActive = initialProfile.isMonitoringActive,
            isSharingLocation = initialProfile.isMonitoringActive,
            activeTrackerType = restoredActiveTrip?.trackerType,
            activeTrackerDestination = restoredActiveTrip?.destinationName,
            trackerStartTimeMs = restoredActiveTrip?.startTimeMs ?: 0L,
            trackerStartPoint = restoredActiveTrip?.startPoint,
            trackerDestinationPoint = restoredActiveTrip?.destinationPoint,
            selfMovementTrail = restoredActiveTrip?.routePoints.orEmpty(),
            trackerDistanceTraveledKm = restoredActiveTrip?.distanceKm ?: 0.0,
            selfMaxSpeedKmh = restoredActiveTrip?.maxSpeedKmh ?: 0,
            selectedTemplate = restoredActiveTrip
                ?.takeIf { it.trackerType != TrackerType.LIVE_MOVEMENT }
                ?.let {
                    DestinationTemplate(
                        id = "restored_${it.id}",
                        name = it.destinationName,
                        address = it.destinationAddress,
                        icon = it.trackerType.icon,
                        destinationPoint = it.destinationPoint,
                        trackerType = it.trackerType
                    )
                },
            commuteMode = if (restoredActiveTrip?.trackerType == TrackerType.GOING_HOME ||
                restoredActiveTrip?.trackerType == TrackerType.GOING_OUT
            ) CommuteMode.TRACKING else CommuteMode.HOME,
            currentCircleName = when {
                initialProfile.isPaired -> "Connected: ${initialProfile.partnerName ?: "Partner"}"
                !initialProfile.partnerId.isNullOrBlank() -> "Connecting to ${initialProfile.partnerName ?: "partner"}"
                else -> "My Live Map"
            }
        )

        viewModelScope.launch {
            repository.syncIssue.collect { issue ->
                if (issue != null) {
                    val state = _uiState.value
                    if (state.showPairingDialog || !state.userProfile.partnerName.isNullOrBlank()) {
                        _uiState.value = state.copy(pairingErrorMessage = issue.message)
                    }
                }
            }
        }

        restoredActiveTrip?.let {
            activeSelfTripId = it.id
            monitorSessionStartTs = it.startTimeMs
        }
        if (initialProfile.isMonitoringActive && restoredActiveTrip == null) {
            beginLiveMovementSession()
        }

        viewModelScope.launch {
            SupabaseClientProvider.client.auth.sessionStatus.collect { status ->
                when (status) {
                    SessionStatus.Initializing -> {
                        _uiState.value = _uiState.value.copy(authChecking = true)
                    }
                    is SessionStatus.Authenticated -> {
                        val user = status.session.user
                        onAuthenticated(user?.id.orEmpty(), user?.email)
                    }
                    is SessionStatus.NotAuthenticated -> {
                        authenticatedUid = null
                        remoteSetupUid = null
                        remoteSetupInFlightUid = null
                        gpsTrackingJob?.cancel()
                        partnerRealtimeJob?.cancel()
                        _uiState.value = _uiState.value.copy(
                            authChecking = false,
                            isAuthenticated = false,
                            authSubmitting = false,
                            authenticatedEmail = null
                        )
                    }
                    is SessionStatus.RefreshFailure -> {
                        authenticatedUid = null
                        remoteSetupUid = null
                        remoteSetupInFlightUid = null
                        gpsTrackingJob?.cancel()
                        partnerRealtimeJob?.cancel()
                        _uiState.value = _uiState.value.copy(
                            authChecking = false,
                            isAuthenticated = false,
                            authSubmitting = false,
                            authenticatedEmail = null,
                            authErrorMessage = "Your sign-in session expired. Please sign in again."
                        )
                    }
                }
            }
        }
    }

    fun authenticate(email: String, password: String, createAccount: Boolean) {
        val cleanEmail = email.trim()
        _uiState.value = _uiState.value.copy(
            authSubmitting = true,
            authErrorMessage = null,
            authInfoMessage = null
        )
        viewModelScope.launch {
            try {
                val auth = SupabaseClientProvider.client.auth
                if (createAccount) {
                    auth.signUpWith(Email) {
                        this.email = cleanEmail
                        this.password = password
                    }
                    if (auth.currentUserOrNull() == null) {
                        _uiState.value = _uiState.value.copy(
                            authSubmitting = false,
                            authInfoMessage = "Check your email for the confirmation link, then return here and sign in."
                        )
                    }
                } else {
                    auth.signInWith(Email) {
                        this.email = cleanEmail
                        this.password = password
                    }
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    authSubmitting = false,
                    authErrorMessage = e.message?.take(240) ?: "Authentication failed. Check your email, password, and internet connection."
                )
            }
        }
    }

    private fun onAuthenticated(uid: String, email: String?) {
        if (uid.isBlank()) return
        val isNewUser = authenticatedUid != uid
        authenticatedUid = uid
        val currentProfile = _uiState.value.userProfile
        val updatedProfile = if (!email.isNullOrBlank() && currentProfile.email != email) {
            currentProfile.copy(email = email).also(prefs::saveUserProfile)
        } else {
            currentProfile
        }
        _uiState.value = _uiState.value.copy(
            authChecking = false,
            isAuthenticated = true,
            authSubmitting = false,
            authenticatedEmail = email,
            authErrorMessage = null,
            authInfoMessage = null,
            userProfile = updatedProfile
        )
        if (isNewUser && _uiState.value.hasLocationPermission) {
            startLocationTracking()
        }
        configureAuthenticatedProfile()
    }

    private fun configureAuthenticatedProfile() {
        val state = _uiState.value
        val uid = authenticatedUid ?: return
        if (!state.isAuthenticated || !state.hasCompletedOnboarding ||
            remoteSetupUid == uid || remoteSetupInFlightUid == uid
        ) return

        remoteSetupInFlightUid = uid
        viewModelScope.launch {
            try {
                val profile = _uiState.value.userProfile
                repository.registerPairingCode(profile.pairingCode, profile.id, profile.name.ifBlank { "SafePath User" })

                val channelCode = profile.pairChannelId.removePrefix("pair_")
                if ((!profile.partnerId.isNullOrBlank() || profile.isPaired) &&
                    !channelCode.equals(profile.pairingCode, ignoreCase = true)
                ) {
                    repository.joinPairingCode(channelCode, profile.id, profile.name.ifBlank { "SafePath User" })
                }

                remoteSetupUid = uid
                if (_uiState.value.pairingErrorMessage?.startsWith("Secure location setup failed.") == true) {
                    _uiState.value = _uiState.value.copy(pairingErrorMessage = null)
                }
                if (_uiState.value.hasLocationPermission) startLocationTracking()
                observePairChannel(_uiState.value.userProfile.pairChannelId)
                if (_uiState.value.isMonitoringActive) beginLiveMovementSession()
                publishSelfToRemote(force = true)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    pairingErrorMessage = "Secure location setup failed. Run the latest supabase_email_auth_pairing.sql in this project's SQL Editor, then close and reopen Pair & Share."
                )
            } finally {
                if (remoteSetupInFlightUid == uid) remoteSetupInFlightUid = null
            }
        }
    }

    fun refreshLocationPermissionState() {
        val granted = locationManager.hasLocationPermission()
        _uiState.value = _uiState.value.copy(hasLocationPermission = granted)
        if (granted) {
            startLocationTracking()
        }
    }

    fun completeOnboarding(
        name: String,
        homeAddress: String,
        homePoint: GeoPoint?,
        workAddress: String,
        workPoint: GeoPoint?,
        colorHex: String
    ) {
        val cleanName = name.trim()
        val cleanHome = homeAddress.trim()
        val cleanWork = workAddress.trim()
        val currentProfile = _uiState.value.userProfile
        val authenticatedEmail = _uiState.value.authenticatedEmail
            ?.trim()
            .orEmpty()
            .ifBlank { currentProfile.email }
        val initials = computeInitials(cleanName)
        val schoolPoint = if (currentProfile.schoolLat != null && currentProfile.schoolLon != null) {
            GeoPoint(currentProfile.schoolLat, currentProfile.schoolLon)
        } else null

        val updatedProfile = currentProfile.copy(
            name = cleanName,
            email = authenticatedEmail,
            homeAddress = cleanHome,
            workAddress = cleanWork,
            homeLat = homePoint?.lat,
            homeLon = homePoint?.lon,
            workLat = workPoint?.lat,
            workLon = workPoint?.lon,
            avatarInitials = initials,
            colorHex = colorHex,
            bio = "Live Location Active"
        )

        prefs.saveUserProfile(updatedProfile)
        prefs.setOnboardingCompleted(true)

        val currentLat = _uiState.value.currentLat ?: 14.5995
        val currentLon = _uiState.value.currentLon ?: 120.9842
        val selfMember = buildSelfMember(
            profile = updatedProfile,
            lat = currentLat,
            lon = currentLon,
            speedKmh = _uiState.value.currentSpeedKmh,
            address = _uiState.value.currentAddress.takeIf { _uiState.value.hasGpsFix } ?: cleanHome,
            accuracy = 15f
        )

        val otherMembers = _uiState.value.members.filterNot { it.isSelf || it.id == updatedProfile.id }
        _uiState.value = _uiState.value.copy(
            hasCompletedOnboarding = true,
            userProfile = updatedProfile,
            members = listOf(selfMember) + otherMembers,
            templates = templatesForProfile(updatedProfile),
            cameraFocusNonce = _uiState.value.cameraFocusNonce + 1
        )

        resolveProfileAddressCoordinates(updatedProfile, homePoint, workPoint, schoolPoint)

        if (_uiState.value.isAuthenticated) {
            configureAuthenticatedProfile()
        }
    }

    fun startLocationTracking() {
        if (!_uiState.value.isAuthenticated) return
        if (!locationManager.hasLocationPermission()) return
        if (gpsTrackingJob?.isActive == true) return

        _uiState.value = _uiState.value.copy(hasLocationPermission = true)
        gpsTrackingJob = viewModelScope.launch {
            repository.observeDeviceLocation(getApplication()).collect { location ->
                updateUserGpsLocation(location)
            }
        }
    }

    private fun updateUserGpsLocation(location: Location) {
        val context = getApplication<Application>()
        val lat = location.latitude
        val lon = location.longitude
        val speedKmh = (location.speed * 3.6).toInt().coerceAtLeast(0)
        val firstFix = !_uiState.value.hasGpsFix

        val now = System.currentTimeMillis()
        val movedSinceGeocode = distanceMeters(lastGeocodedLat, lastGeocodedLon, lat, lon)
        if (now - lastGeocodeTimeMs > 25000L || movedSinceGeocode > 60.0 || _uiState.value.currentAddress == "Locating GPS...") {
            lastGeocodeTimeMs = now
            lastGeocodedLat = lat
            lastGeocodedLon = lon
            viewModelScope.launch {
                val resolved = AddressHelper.reverseGeocode(context, lat, lon)
                if (!resolved.isNullOrBlank()) {
                    _uiState.value = _uiState.value.copy(
                        currentAddress = resolved,
                        commuteCurrentLocationStr = resolved
                    )
                    refreshSelfMemberInList()
                }
            }
        }

        val currentAddress = _uiState.value.currentAddress.let {
            if (it == "Locating GPS...") {
                String.format(Locale.getDefault(), "GPS: %.4f, %.4f", lat, lon)
            } else it
        }

        var updatedTrail = _uiState.value.selfMovementTrail
        var updatedDistanceTraveled = _uiState.value.trackerDistanceTraveledKm
        var updatedStartPoint = _uiState.value.trackerStartPoint
        var updatedMaxSpeed = _uiState.value.selfMaxSpeedKmh

        if (_uiState.value.commuteMode == CommuteMode.TRACKING ||
            _uiState.value.activeTrackerType == TrackerType.LIVE_MOVEMENT
        ) {
            val newPoint = GeoPoint(lat, lon)
            if (updatedStartPoint == null) {
                updatedStartPoint = newPoint
                val destPt = _uiState.value.trackerDestinationPoint
                if (destPt != null) {
                    viewModelScope.launch {
                        val routePts = RouteHelper.fetchRoutePolyline(newPoint, destPt)
                        _uiState.value = _uiState.value.copy(selfPlannedRoutePoints = routePts)
                        refreshSelfMemberInList()
                    }
                }
            }
            if (speedKmh > updatedMaxSpeed) {
                updatedMaxSpeed = speedKmh
            }
            val lastPoint = updatedTrail.lastOrNull()
            if (lastPoint == null) {
                updatedTrail = listOf(newPoint)
            } else {
                val stepMeters = distanceMeters(lastPoint.lat, lastPoint.lon, lat, lon)
                if (stepMeters >= 8.0) {
                    updatedTrail = (updatedTrail + newPoint).takeLast(MAX_MOVEMENT_TRACE_POINTS)
                    updatedDistanceTraveled += (stepMeters / 1000.0)
                }
            }

            // Update active self trip entry in history
            activeSelfTripId?.let { tripId ->
                updateHistoryEntry(tripId) { entry ->
                    entry.copy(
                        startPoint = entry.startPoint ?: updatedStartPoint,
                        routePoints = updatedTrail,
                        distanceKm = Math.round(updatedDistanceTraveled * 100.0) / 100.0,
                        maxSpeedKmh = maxOf(entry.maxSpeedKmh, updatedMaxSpeed)
                    )
                }
            }
        }

        val currentProfile = _uiState.value.userProfile
        val updatedSelfMember = buildSelfMember(
            profile = currentProfile,
            lat = lat,
            lon = lon,
            speedKmh = speedKmh,
            address = currentAddress,
            accuracy = location.accuracy,
            trail = updatedTrail,
            startPoint = updatedStartPoint
        )

        val existingPartner = _uiState.value.members.filterNot { it.isSelf || it.id == currentProfile.id }
        val finalMembers = listOf(updatedSelfMember) + existingPartner

        _uiState.value = _uiState.value.copy(
            hasGpsFix = true,
            currentLat = lat,
            currentLon = lon,
            currentSpeedKmh = speedKmh,
            currentAddress = currentAddress,
            commuteCurrentLocationStr = currentAddress,
            commuteSpeedKmh = speedKmh,
            trackerStartPoint = updatedStartPoint,
            selfMaxSpeedKmh = updatedMaxSpeed,
            selfMovementTrail = updatedTrail,
            trackerDistanceTraveledKm = Math.round(updatedDistanceTraveled * 100.0) / 100.0,
            members = finalMembers,
            selectedMember = if (_uiState.value.selectedMember?.id == updatedSelfMember.id) updatedSelfMember else _uiState.value.selectedMember,
            cameraFocusNonce = if (firstFix) _uiState.value.cameraFocusNonce + 1 else _uiState.value.cameraFocusNonce
        )

        if (_uiState.value.commuteMode == CommuteMode.TRACKING ||
            _uiState.value.activeTrackerType == TrackerType.LIVE_MOVEMENT
        ) {
            val destPoint = _uiState.value.selectedTemplate?.destinationPoint ?: _uiState.value.trackerDestinationPoint
            if (destPoint != null) {
                val distMeters = distanceMeters(lat, lon, destPoint.lat, destPoint.lon)
                val distKm = Math.round(distMeters / 100.0) / 10.0
                val speedAvg = if (speedKmh > 4) speedKmh else 20
                val etaMin = ((distKm / speedAvg) * 60).toInt().coerceAtLeast(1)

                val arrivalRadiusMeters = maxOf(100.0, location.accuracy.toDouble() * 1.5)
                if (location.accuracy <= 75f && distMeters <= arrivalRadiusMeters) {
                    finishCommute()
                } else {
                    _uiState.value = _uiState.value.copy(
                        commuteDistanceLeftKm = distKm,
                        commuteEtaMinutes = etaMin
                    )
                }
            } else {
                _uiState.value = _uiState.value.copy(
                    commuteDistanceLeftKm = _uiState.value.trackerDistanceTraveledKm
                )
            }
        }

        if (_uiState.value.isSharingLocation && _uiState.value.hasCompletedOnboarding) {
            publishSelfToRemote(force = firstFix)
        }
    }

    private fun observePairChannel(channelId: String) {
        if (!_uiState.value.isAuthenticated) return
        partnerRealtimeJob?.cancel()
        partnerRealtimeJob = viewModelScope.launch {
            repository.observeCircleMembersRealtime(channelId).collect { remoteMembers ->
                val currentState = _uiState.value
                val myId = currentState.userProfile.id
                val remotePartner = remoteMembers.firstOrNull {
                    it.id != myId &&
                        (currentState.userProfile.partnerId.isNullOrBlank() ||
                            it.id == currentState.userProfile.partnerId)
                } ?: return@collect

                var updatedProfile = currentState.userProfile
                var alertMsg: String? = null
                var shouldStartLocalMonitor = false
                var didConfirmConnection = false

                if (!updatedProfile.isPaired) {
                    updatedProfile = updatedProfile.copy(
                        isPaired = true,
                        partnerId = remotePartner.id,
                        partnerName = remotePartner.name,
                        pairChannelId = channelId,
                        isMonitoringActive = true
                    )
                    prefs.saveUserProfile(updatedProfile)
                    shouldStartLocalMonitor = !currentState.isMonitoringActive
                    pairingTimeoutJob?.cancel()
                    pairingTimeoutJob = null
                    didConfirmConnection = true
                    alertMsg = "🔗 You are connected to ${remotePartner.name}. Live location sharing is on."
                } else if (updatedProfile.partnerId != remotePartner.id ||
                    updatedProfile.partnerName != remotePartner.name
                ) {
                    updatedProfile = updatedProfile.copy(
                        partnerId = remotePartner.id,
                        partnerName = remotePartner.name,
                        pairChannelId = channelId
                    )
                    prefs.saveUserProfile(updatedProfile)
                }

                // Handle mutual "Stop Monitor for Both" signal from partner
                val stopTs = remotePartner.stopTimestamp
                if (remotePartner.isMonitorStopped &&
                    stopTs != null &&
                    stopTs > monitorSessionStartTs &&
                    stopTs > prefs.getLastMonitorStopTimestamp()
                ) {
                    prefs.setLastMonitorStopTimestamp(stopTs)
                    updatedProfile = updatedProfile.copy(isMonitoringActive = false)
                    prefs.saveUserProfile(updatedProfile)

                    activeSelfTripId?.let { id ->
                        finalizeHistoryEntry(
                            tripId = id,
                            outcome = "STOPPED",
                            endTimeMs = stopTs,
                            endEvent = CommuteLogEvent(getCurrentTimeStr(), "🛑 Monitoring stopped by ${remotePartner.name}")
                        )
                        activeSelfTripId = null
                    }
                    _uiState.value.tripHistory.firstOrNull {
                        it.ownerUserId == remotePartner.id && it.status == "ACTIVE"
                    }?.let { partnerTrip ->
                        finalizeHistoryEntry(
                            tripId = partnerTrip.id,
                            outcome = "STOPPED",
                            endTimeMs = stopTs,
                            endEvent = CommuteLogEvent(getCurrentTimeStr(), "🛑 ${remotePartner.name} stopped sharing")
                        )
                    }
                    lastPartnerTrackerType = null
                    lastPartnerRouteKey = null

                    val partnerLog = CommuteLogEvent(
                        getCurrentTimeStr(),
                        "🛑 ${remotePartner.name} stopped monitoring for both users"
                    )
                    _uiState.value = _uiState.value.copy(
                        userProfile = updatedProfile,
                        isMonitoringActive = false,
                        isSharingLocation = false,
                        activeTrackerType = null,
                        activeTrackerDestination = null,
                        trackerStartTimeMs = 0L,
                        trackerStartPoint = null,
                        trackerDestinationPoint = null,
                        trackerDistanceTraveledKm = 0.0,
                        selfMovementTrail = emptyList(),
                        partnerMovementTrail = emptyList(),
                        selfPlannedRoutePoints = emptyList(),
                        partnerPlannedRoutePoints = emptyList(),
                        commuteMode = CommuteMode.HOME,
                        selectedTemplate = null,
                        partnerAlertMessage = "🛑 Monitoring stopped by ${remotePartner.name}",
                        partnerMovementLogs = (listOf(partnerLog) + _uiState.value.partnerMovementLogs).take(30)
                    )
                    publishSelfRawStatus("Monitor Stopped", force = true)
                    return@collect
                }

                // Handle partner's finished trip summary ([DONE|...]) so shared history stays synced
                val finishedStatus = remotePartner.finishedTripStatus
                val finishedEndMs = remotePartner.finishedTripEndTimeMs
                if (!finishedStatus.isNullOrBlank() && finishedEndMs != null) {
                    val finKey = "${remotePartner.id}_$finishedEndMs"
                    if (finKey != lastPartnerFinishedKey) {
                        lastPartnerFinishedKey = finKey
                        val parts = finishedStatus.split("|")
                        val tType = parts.getOrNull(0)?.let {
                            try { TrackerType.valueOf(it) } catch (_: Exception) { TrackerType.GOING_OUT }
                        } ?: TrackerType.GOING_OUT
                        val outcome = parts.getOrNull(1) ?: "ARRIVED"
                        val startMs = remotePartner.tripStartTimeMs ?: finishedEndMs
                        val tripId = "${remotePartner.id}_$startMs"

                        val existing = _uiState.value.tripHistory.find { it.id == tripId }
                        if (existing != null) {
                            finalizeHistoryEntry(
                                tripId = tripId,
                                outcome = outcome,
                                endTimeMs = finishedEndMs,
                                overrideDistanceKm = remotePartner.finishedTripDistanceKm,
                                endEvent = CommuteLogEvent(getCurrentTimeStr(), "✅ ${remotePartner.name} ${outcome.lowercase()} (${remotePartner.activeDestinationName ?: tType.label})")
                            )
                        } else {
                            val newEntry = TripHistoryEntry(
                                id = tripId,
                                ownerUserId = remotePartner.id,
                                ownerName = remotePartner.name,
                                trackerType = tType,
                                destinationName = remotePartner.activeDestinationName ?: tType.label,
                                destinationAddress = remotePartner.address,
                                startAddress = remotePartner.startPoint?.let {
                                    String.format(Locale.US, "%.4f, %.4f", it.lat, it.lon)
                                } ?: remotePartner.address,
                                startTimeMs = startMs,
                                endTimeMs = finishedEndMs,
                                distanceKm = remotePartner.finishedTripDistanceKm ?: 0.0,
                                maxSpeedKmh = remotePartner.speedKmh,
                                status = outcome,
                                startPoint = remotePartner.startPoint,
                                destinationPoint = remotePartner.destinationPoint,
                                routePoints = listOfNotNull(remotePartner.startPoint, GeoPoint(remotePartner.lat, remotePartner.lon)),
                                events = listOf(CommuteLogEvent(getCurrentTimeStr(), "✅ ${remotePartner.name} $outcome"))
                            )
                            prependHistoryEntry(newEntry)
                        }
                    }
                }

                // Track partner movement trail, Start->Destination route line, and shared history
                val savedPartnerTrip = remotePartner.tripStartTimeMs?.let { startTime ->
                    currentState.tripHistory.firstOrNull {
                        it.ownerUserId == remotePartner.id &&
                            it.startTimeMs == startTime &&
                            it.status == "ACTIVE"
                    }
                }
                var partnerTrail = currentState.partnerMovementTrail.ifEmpty {
                    savedPartnerTrip?.routePoints.orEmpty()
                }
                var partnerPlanned = currentState.partnerPlannedRoutePoints
                val newPoint = GeoPoint(remotePartner.lat, remotePartner.lon)
                val partnerTrackerChanged = remotePartner.activeTrackerType != lastPartnerTrackerType
                if (partnerTrackerChanged && lastPartnerTrackerType != null) {
                    partnerTrail = emptyList()
                    partnerPlanned = emptyList()
                    lastPartnerRouteKey = null
                    _uiState.value.tripHistory.firstOrNull {
                        it.ownerUserId == remotePartner.id &&
                            it.status == "ACTIVE" &&
                            it.trackerType != remotePartner.activeTrackerType
                    }?.let { previousTrip ->
                        finalizeHistoryEntry(
                            tripId = previousTrip.id,
                            outcome = "STOPPED",
                            endTimeMs = remotePartner.tripStartTimeMs ?: System.currentTimeMillis(),
                            endEvent = CommuteLogEvent(
                                getCurrentTimeStr(),
                                "📍 ${remotePartner.name} started a new tracking session"
                            )
                        )
                    }
                }

                if (remotePartner.activeTrackerType != null) {
                    val effectiveStart = remotePartner.startPoint ?: partnerTrail.firstOrNull() ?: newPoint
                    if (partnerTrail.isEmpty()) {
                        partnerTrail = if (effectiveStart != newPoint) listOf(effectiveStart, newPoint) else listOf(newPoint)
                    } else {
                        val lastTrailPoint = partnerTrail.last()
                        if (distanceMeters(lastTrailPoint.lat, lastTrailPoint.lon, newPoint.lat, newPoint.lon) >= 8.0) {
                            partnerTrail = (partnerTrail + newPoint).takeLast(MAX_MOVEMENT_TRACE_POINTS)
                        }
                    }

                    // Fetch Start -> Destination route line for partner if destination coords are available
                    val destPt = remotePartner.destinationPoint
                    if (destPt != null) {
                        val routeKey = "${remotePartner.id}|${effectiveStart.lat},${effectiveStart.lon}|${destPt.lat},${destPt.lon}"
                        if (routeKey != lastPartnerRouteKey) {
                            lastPartnerRouteKey = routeKey
                            viewModelScope.launch {
                                val pts = RouteHelper.fetchRoutePolyline(effectiveStart, destPt)
                                _uiState.value = _uiState.value.copy(partnerPlannedRoutePoints = pts)
                            }
                        }
                    } else {
                        partnerPlanned = emptyList()
                    }
                } else {
                    if (lastPartnerTrackerType != null) {
                        partnerTrail = emptyList()
                        partnerPlanned = emptyList()
                        lastPartnerRouteKey = null
                    }
                }

                val partnerLogs = currentState.partnerMovementLogs.toMutableList()
                val partnerTripStart = remotePartner.tripStartTimeMs ?: System.currentTimeMillis()
                val partnerTripId = "${remotePartner.id}_$partnerTripStart"

                if (remotePartner.activeTrackerType != null && remotePartner.activeTrackerType != lastPartnerTrackerType) {
                    val destText = remotePartner.activeDestinationName?.let { " ($it)" } ?: ""
                    val msg = "${remotePartner.activeTrackerType.icon} ${remotePartner.name} started ${remotePartner.activeTrackerType.label}$destText tracker"
                    alertMsg = msg
                    val ev = CommuteLogEvent(getCurrentTimeStr(), msg)
                    partnerLogs.add(0, ev)

                    val existingTrip = _uiState.value.tripHistory.find { it.id == partnerTripId }
                    if (existingTrip == null) {
                        prependHistoryEntry(
                            TripHistoryEntry(
                                id = partnerTripId,
                                ownerUserId = remotePartner.id,
                                ownerName = remotePartner.name,
                                trackerType = remotePartner.activeTrackerType,
                                destinationName = remotePartner.activeDestinationName ?: remotePartner.activeTrackerType.label,
                                destinationAddress = remotePartner.address,
                                startAddress = remotePartner.address,
                                startTimeMs = partnerTripStart,
                                distanceKm = computeTrailDistanceKm(partnerTrail),
                                maxSpeedKmh = remotePartner.speedKmh,
                                status = "ACTIVE",
                                startPoint = remotePartner.startPoint ?: newPoint,
                                destinationPoint = remotePartner.destinationPoint,
                                routePoints = partnerTrail,
                                events = listOf(ev)
                            )
                        )
                    }
                } else if (remotePartner.activeTrackerType != null) {
                    var moveEvent: CommuteLogEvent? = null
                    if (remotePartner.activityType != lastPartnerActivity) {
                        val moveMsg = when (remotePartner.activityType) {
                            MemberActivityType.DRIVING -> "🚗 ${remotePartner.name} is moving (${remotePartner.speedKmh} km/h)"
                            MemberActivityType.WALKING -> "🚶 ${remotePartner.name} is walking (${remotePartner.speedKmh} km/h)"
                            MemberActivityType.STATIONARY -> "📍 ${remotePartner.name} paused / stationary"
                            MemberActivityType.CYCLING -> "🚲 ${remotePartner.name} is cycling (${remotePartner.speedKmh} km/h)"
                        }
                        moveEvent = CommuteLogEvent(getCurrentTimeStr(), moveMsg)
                        partnerLogs.add(0, moveEvent)
                    }
                    updateHistoryEntry(partnerTripId) { entry ->
                        entry.copy(
                            routePoints = partnerTrail,
                            distanceKm = computeTrailDistanceKm(partnerTrail),
                            maxSpeedKmh = maxOf(entry.maxSpeedKmh, remotePartner.speedKmh),
                            destinationPoint = remotePartner.destinationPoint ?: entry.destinationPoint,
                            events = if (moveEvent != null) listOf(moveEvent) + entry.events else entry.events
                        )
                    }
                } else if (lastPartnerTrackerType != null) {
                    val msg = "✅ ${remotePartner.name} finished ${lastPartnerTrackerType?.label} tracker"
                    alertMsg = msg
                    val ev = CommuteLogEvent(getCurrentTimeStr(), msg)
                    partnerLogs.add(0, ev)
                    // Mark any active partner trip as ARRIVED if not already finalized by [DONE|...]
                    _uiState.value.tripHistory.firstOrNull {
                        it.ownerUserId == remotePartner.id && it.status == "ACTIVE"
                    }?.let { activeEntry ->
                        finalizeHistoryEntry(
                            tripId = activeEntry.id,
                            outcome = "ARRIVED",
                            endTimeMs = System.currentTimeMillis(),
                            endEvent = ev
                        )
                    }
                }

                lastPartnerTrackerType = remotePartner.activeTrackerType
                lastPartnerActivity = remotePartner.activityType

                val enrichedPartner = remotePartner.copy(
                    movementTrail = partnerTrail,
                    plannedRoutePoints = partnerPlanned
                )
                val selfMember = _uiState.value.members.firstOrNull { it.isSelf || it.id == myId }
                val updatedList = listOfNotNull(selfMember, enrichedPartner)

                _uiState.value = _uiState.value.copy(
                    userProfile = updatedProfile,
                    currentCircleName = "Connected: ${remotePartner.name}",
                    isMonitoringActive = updatedProfile.isMonitoringActive,
                    isSharingLocation = updatedProfile.isMonitoringActive,
                    members = updatedList,
                    partnerMovementTrail = partnerTrail,
                    partnerMovementLogs = partnerLogs.take(30),
                    partnerAlertMessage = alertMsg ?: _uiState.value.partnerAlertMessage,
                    pairingErrorMessage = if (didConfirmConnection) null else _uiState.value.pairingErrorMessage,
                    showPairingDialog = if (didConfirmConnection) false else _uiState.value.showPairingDialog,
                    selectedMember = if (_uiState.value.selectedMember?.id == enrichedPartner.id) enrichedPartner else _uiState.value.selectedMember
                )
                if (shouldStartLocalMonitor) {
                    beginLiveMovementSession()
                }
            }
        }
    }

    fun clearPartnerAlert() {
        _uiState.value = _uiState.value.copy(partnerAlertMessage = null)
    }

    fun clearPairingError() {
        _uiState.value = _uiState.value.copy(pairingErrorMessage = null)
    }

    fun showHistoryDialog(ownerUserId: String? = null) {
        _uiState.value = _uiState.value.copy(
            showHistoryDialog = true,
            historyOwnerId = ownerUserId
        )
    }

    fun dismissHistoryDialog() {
        _uiState.value = _uiState.value.copy(
            showHistoryDialog = false,
            historyOwnerId = null
        )
    }

    fun deleteHistoryEntry(tripId: String) {
        val state = _uiState.value
        val tripToDelete = state.tripHistory.firstOrNull { it.id == tripId } ?: return
        if (tripToDelete.status == "ACTIVE") return
        val updatedHistory = state.tripHistory.filterNot { it.id == tripId }

        prefs.saveTripHistory(updatedHistory)
        val deletedSelectedTrip = state.selectedHistoryTrip?.id == tripId
        _uiState.value = state.copy(
            tripHistory = updatedHistory,
            selectedHistoryTrip = if (deletedSelectedTrip) null else state.selectedHistoryTrip,
            cameraFocusNonce = if (deletedSelectedTrip) state.cameraFocusNonce + 1 else state.cameraFocusNonce
        )
    }

    fun viewHistoryTripOnMap(trip: TripHistoryEntry) {
        _uiState.value = _uiState.value.copy(
            selectedHistoryTrip = trip,
            showHistoryDialog = false,
            historyOwnerId = null,
            cameraFocusNonce = _uiState.value.cameraFocusNonce + 1
        )
    }

    fun clearHistoryTripFromMap() {
        _uiState.value = _uiState.value.copy(
            selectedHistoryTrip = null,
            cameraFocusNonce = _uiState.value.cameraFocusNonce + 1
        )
    }

    fun recenterOnSelf() {
        val selfMember = _uiState.value.members.firstOrNull { it.isSelf }
        _uiState.value = _uiState.value.copy(
            selectedMember = selfMember,
            cameraFocusNonce = _uiState.value.cameraFocusNonce + 1
        )
    }

    fun refreshApp() {
        val currentState = _uiState.value
        val hasPermission = locationManager.hasLocationPermission()
        _uiState.value = currentState.copy(
            hasLocationPermission = hasPermission,
            selectedMember = currentState.members.firstOrNull { it.isSelf },
            cameraFocusNonce = currentState.cameraFocusNonce + 1
        )
        if (!currentState.isAuthenticated || !hasPermission) return

        startLocationTracking()
        observePairChannel(currentState.userProfile.pairChannelId)
        publishSelfToRemote(force = true)
    }

    fun selectMember(member: Member?) {
        _uiState.value = _uiState.value.copy(
            selectedMember = member,
            cameraFocusNonce = _uiState.value.cameraFocusNonce + 1
        )
    }

    fun removeMember(memberId: String) {
        if (memberId == _uiState.value.userProfile.id) return
        unpairPartner()
    }

    fun toggleLocationSharing(enabled: Boolean) {
        if (enabled) {
            if (!_uiState.value.isMonitoringActive) {
                beginLiveMovementSession()
            }
        } else {
            stopMonitorForBoth()
        }
    }

    private fun beginLiveMovementSession() {
        val state = _uiState.value
        val currentTripIsActive = activeSelfTripId?.let { activeId ->
            state.tripHistory.any { it.id == activeId && it.status == "ACTIVE" }
        } == true
        if (currentTripIsActive) {
            // A new pairing can change the shared channel while tracking is already active.
            // Republish immediately so the partner does not have to wait for the next GPS heartbeat.
            publishSelfToRemote(force = true)
            return
        }

        val startedAt = System.currentTimeMillis()
        val profile = state.userProfile.copy(isMonitoringActive = true)
        val startPoint = if (state.currentLat != null && state.currentLon != null) {
            GeoPoint(state.currentLat, state.currentLon)
        } else {
            null
        }
        val tripId = "${profile.id}_$startedAt"
        val startEvent = CommuteLogEvent(
            getCurrentTimeStr(),
            "📍 Live location sharing started"
        )
        monitorSessionStartTs = startedAt
        activeSelfTripId = tripId
        prefs.saveUserProfile(profile)
        prependHistoryEntry(
            TripHistoryEntry(
                id = tripId,
                ownerUserId = profile.id,
                ownerName = "${profile.name.ifBlank { "You" }} (You)",
                trackerType = TrackerType.LIVE_MOVEMENT,
                destinationName = "Live movement",
                destinationAddress = "Shared live location",
                startAddress = state.currentAddress,
                startTimeMs = startedAt,
                maxSpeedKmh = state.currentSpeedKmh,
                status = "ACTIVE",
                startPoint = startPoint,
                routePoints = listOfNotNull(startPoint),
                events = listOf(startEvent)
            )
        )
        _uiState.value = _uiState.value.copy(
            userProfile = profile,
            isMonitoringActive = true,
            isSharingLocation = true,
            activeTrackerType = TrackerType.LIVE_MOVEMENT,
            activeTrackerDestination = "Live movement",
            trackerStartTimeMs = startedAt,
            trackerStartPoint = startPoint,
            trackerDestinationPoint = null,
            selfMovementTrail = listOfNotNull(startPoint),
            trackerDistanceTraveledKm = 0.0,
            selfMaxSpeedKmh = state.currentSpeedKmh,
            selectedTemplate = null,
            selectedHistoryTrip = null,
            commuteMode = CommuteMode.HOME,
            commuteLogs = listOf(startEvent)
        )
        refreshSelfMemberInList()
        publishSelfToRemote(force = true)
    }

    fun toggleSatelliteView() {
        val nextSatellite = !_uiState.value.isSatelliteView
        val nextStyle = if (nextSatellite) StyleBright else StyleLiberty
        _uiState.value = _uiState.value.copy(
            isSatelliteView = nextSatellite,
            mapStyleUrl = nextStyle
        )
    }

    // --- QR Code Pairing ---

    fun pairWithQrOrCode(rawInput: String) {
        val parsed = QrCodeGenerator.parsePayload(rawInput)
        if (parsed == null) {
            _uiState.value = _uiState.value.copy(pairingErrorMessage = "Invalid QR code or pairing code.")
            return
        }

        val currentProfile = _uiState.value.userProfile
        if (parsed.pairingCode.equals(currentProfile.pairingCode, ignoreCase = true) ||
            parsed.userId == currentProfile.id
        ) {
            _uiState.value = _uiState.value.copy(pairingErrorMessage = "You cannot scan or enter your own QR code.")
            return
        }
        if (currentProfile.isPaired) {
            val message = if (currentProfile.partnerId == parsed.userId) {
                "You are already connected to ${currentProfile.partnerName ?: parsed.name}."
            } else {
                "Unlink from ${currentProfile.partnerName ?: "your current partner"} before connecting to someone else."
            }
            _uiState.value = _uiState.value.copy(pairingErrorMessage = message)
            return
        }
        if (!_uiState.value.isAuthenticated) {
            _uiState.value = _uiState.value.copy(pairingErrorMessage = "Sign in before connecting to another user.")
            return
        }

        val sharedChannel = "pair_${parsed.pairingCode.uppercase()}"
        val targetPartnerId = parsed.userId.takeUnless { it.startsWith("partner_") }
        val pendingProfile = currentProfile.copy(
            isPaired = false,
            partnerId = targetPartnerId,
            partnerName = parsed.name,
            pairChannelId = sharedChannel,
            isMonitoringActive = false
        )
        prefs.saveUserProfile(pendingProfile)
        val selfMember = _uiState.value.members.firstOrNull { it.isSelf }
        _uiState.value = _uiState.value.copy(
            userProfile = pendingProfile,
            currentCircleName = "Connecting to ${parsed.name}",
            isMonitoringActive = false,
            isSharingLocation = false,
            members = listOfNotNull(selfMember),
            showPairingDialog = true,
            pairingErrorMessage = null,
            partnerAlertMessage = null
        )

        pairingTimeoutJob?.cancel()
        viewModelScope.launch {
            try {
                repository.joinPairingCode(
                    parsed.pairingCode,
                    pendingProfile.id,
                    pendingProfile.name.ifBlank { "SafePath User" }
                )
                val activeProfile = _uiState.value.userProfile
                if (activeProfile.pairChannelId != sharedChannel) return@launch
                val sharingProfile = activeProfile.copy(isMonitoringActive = true)
                prefs.saveUserProfile(sharingProfile)
                _uiState.value = _uiState.value.copy(
                    userProfile = sharingProfile,
                    isMonitoringActive = true,
                    isSharingLocation = true
                )
                observePairChannel(sharedChannel)
                beginLiveMovementSession()

                pairingTimeoutJob = viewModelScope.launch {
                    delay(30_000L)
                    val latestProfile = _uiState.value.userProfile
                    if (!latestProfile.isPaired &&
                        latestProfile.pairChannelId == sharedChannel &&
                        latestProfile.partnerName == parsed.name
                    ) {
                        unpairPartner()
                        _uiState.value = _uiState.value.copy(
                            partnerAlertMessage = "Couldn't connect to ${parsed.name}. Keep both phones online and make sure the other person has opened the app."
                        )
                    }
                }
            } catch (e: Exception) {
                val latest = _uiState.value.userProfile
                if (latest.pairChannelId == sharedChannel && !latest.isPaired) {
                    val restored = latest.copy(
                        partnerId = null,
                        partnerName = null,
                        pairChannelId = "pair_${latest.pairingCode}",
                        isMonitoringActive = false
                    )
                    prefs.saveUserProfile(restored)
                    _uiState.value = _uiState.value.copy(
                        userProfile = restored,
                        currentCircleName = "My Live Map",
                        isMonitoringActive = false,
                        isSharingLocation = false,
                        pairingErrorMessage = e.message?.take(200)
                            ?: "Connection request failed. Check internet and the Supabase SQL setup."
                    )
                }
            }
        }
    }

    fun unpairPartner() {
        pairingTimeoutJob?.cancel()
        pairingTimeoutJob = null
        val currentProfile = _uiState.value.userProfile
        val previousChannel = currentProfile.pairChannelId
        val ownChannel = "pair_${currentProfile.pairingCode}"
        val hadConnection = currentProfile.isPaired || !currentProfile.partnerId.isNullOrBlank()
        activeSelfTripId?.let { id ->
            finalizeHistoryEntry(
                tripId = id,
                outcome = "STOPPED",
                endTimeMs = System.currentTimeMillis(),
                endEvent = CommuteLogEvent(getCurrentTimeStr(), "🔓 Location sharing disconnected")
            )
            activeSelfTripId = null
        }
        val updatedProfile = currentProfile.copy(
            isPaired = false,
            partnerId = null,
            partnerName = null,
            pairChannelId = ownChannel,
            isMonitoringActive = false
        )
        prefs.saveUserProfile(updatedProfile)

        val selfMember = _uiState.value.members.firstOrNull { it.isSelf }
        _uiState.value = _uiState.value.copy(
            userProfile = updatedProfile,
            currentCircleName = "My Live Map",
            members = listOfNotNull(selfMember),
            isMonitoringActive = false,
            isSharingLocation = false,
            activeTrackerType = null,
            activeTrackerDestination = null,
            trackerStartTimeMs = 0L,
            trackerStartPoint = null,
            trackerDestinationPoint = null,
            trackerDistanceTraveledKm = 0.0,
            selfMovementTrail = emptyList(),
            selfPlannedRoutePoints = emptyList(),
            partnerPlannedRoutePoints = emptyList(),
            commuteMode = CommuteMode.HOME,
            selectedMember = null,
            partnerMovementTrail = emptyList(),
            partnerMovementLogs = emptyList(),
            showPairingDialog = false,
            pairingErrorMessage = null
        )

        if (_uiState.value.isAuthenticated) {
            viewModelScope.launch {
                try {
                    if (hadConnection) repository.leavePairing(previousChannel)
                    repository.registerPairingCode(
                        updatedProfile.pairingCode,
                        updatedProfile.id,
                        updatedProfile.name.ifBlank { "SafePath User" }
                    )
                    observePairChannel(ownChannel)
                    publishSelfRawStatus("Solo Mode Active", force = true)
                } catch (e: Exception) {
                    _uiState.value = _uiState.value.copy(
                        pairingErrorMessage = e.message?.take(200)
                            ?: "Could not update the connection on the server."
                    )
                }
            }
        }
    }

    // --- Going Home & Going Out Movement Trackers ---

    fun startGoingHomeTracker() {
        val profile = _uiState.value.userProfile
        val homeAddr = profile.homeAddress.ifBlank { "Home Address" }
        val homePoint = if (profile.homeLat != null && profile.homeLon != null) {
            GeoPoint(profile.homeLat, profile.homeLon)
        } else null

        val homeTemplate = DestinationTemplate(
            id = "going_home",
            name = "Going Home",
            address = homeAddr,
            icon = "🏠",
            destinationPoint = homePoint,
            trackerType = TrackerType.GOING_HOME
        )
        startMovementTracker(TrackerType.GOING_HOME, "Home", homeAddr, homeTemplate)
    }

    fun showGoingOutDialog() {
        _uiState.value = _uiState.value.copy(showGoingOutDialog = true)
    }

    fun dismissGoingOutDialog() {
        _uiState.value = _uiState.value.copy(showGoingOutDialog = false)
    }

    fun startGoingOutTracker(destinationName: String, destinationAddress: String, destPoint: GeoPoint? = null) {
        val cleanName = destinationName.trim().ifBlank { "Going Out" }
        val cleanAddr = destinationAddress.trim().ifBlank { "Live Outing Movement" }
        val template = DestinationTemplate(
            id = "going_out_${System.currentTimeMillis()}",
            name = "Going Out • $cleanName",
            address = cleanAddr,
            icon = "🚶",
            destinationPoint = destPoint,
            trackerType = TrackerType.GOING_OUT
        )
        _uiState.value = _uiState.value.copy(showGoingOutDialog = false)
        startMovementTracker(TrackerType.GOING_OUT, cleanName, cleanAddr, template)
    }

    private fun startMovementTracker(
        trackerType: TrackerType,
        destinationLabel: String,
        destinationAddress: String,
        template: DestinationTemplate
    ) {
        activeSelfTripId?.let { previousTripId ->
            val previousTrip = _uiState.value.tripHistory.firstOrNull {
                it.id == previousTripId && it.status == "ACTIVE"
            }
            if (previousTrip != null) {
                finalizeHistoryEntry(
                    tripId = previousTripId,
                    outcome = "STOPPED",
                    endTimeMs = System.currentTimeMillis(),
                    endEvent = CommuteLogEvent(
                        getCurrentTimeStr(),
                        "🛑 Started a new movement tracker"
                    )
                )
            }
            activeSelfTripId = null
        }
        monitorSessionStartTs = System.currentTimeMillis()
        val updatedProfile = _uiState.value.userProfile.copy(isMonitoringActive = true)
        prefs.saveUserProfile(updatedProfile)

        val startPt = if (_uiState.value.currentLat != null && _uiState.value.currentLon != null) {
            GeoPoint(_uiState.value.currentLat!!, _uiState.value.currentLon!!)
        } else null
        val currentTrail = if (startPt != null) listOf(startPt) else emptyList()

        val startMsg = if (updatedProfile.isPaired) {
            "${trackerType.icon} Started ${trackerType.label} ($destinationLabel). ${updatedProfile.partnerName ?: "Partner"} is monitoring."
        } else {
            "${trackerType.icon} Started ${trackerType.label} ($destinationLabel). Pair via QR to share live."
        }
        val initialEvent = CommuteLogEvent(getCurrentTimeStr(), startMsg)

        val tripId = "${updatedProfile.id}_$monitorSessionStartTs"
        activeSelfTripId = tripId

        prependHistoryEntry(
            TripHistoryEntry(
                id = tripId,
                ownerUserId = updatedProfile.id,
                ownerName = "${updatedProfile.name.ifBlank { "You" }} (You)",
                trackerType = trackerType,
                destinationName = destinationLabel,
                destinationAddress = destinationAddress,
                startAddress = _uiState.value.currentAddress,
                startTimeMs = monitorSessionStartTs,
                distanceKm = 0.0,
                maxSpeedKmh = _uiState.value.currentSpeedKmh,
                status = "ACTIVE",
                startPoint = startPt,
                destinationPoint = template.destinationPoint,
                routePoints = currentTrail,
                events = listOf(initialEvent)
            )
        )

        _uiState.value = _uiState.value.copy(
            userProfile = updatedProfile,
            isMonitoringActive = true,
            isSharingLocation = true,
            activeTrackerType = trackerType,
            activeTrackerDestination = destinationLabel,
            trackerStartTimeMs = monitorSessionStartTs,
            trackerStartPoint = startPt,
            trackerDestinationPoint = template.destinationPoint,
            selfPlannedRoutePoints = emptyList(),
            trackerDistanceTraveledKm = 0.0,
            selfMaxSpeedKmh = _uiState.value.currentSpeedKmh,
            selfMovementTrail = currentTrail,
            selectedTemplate = template,
            selectedHistoryTrip = null,
            commuteMode = CommuteMode.TRACKING,
            commuteLogs = listOf(initialEvent),
            cameraFocusNonce = _uiState.value.cameraFocusNonce + 1
        )

        // Resolve destination coordinates if not yet geocoded, then fetch Start->Destination map line
        viewModelScope.launch {
            var resolvedDestPt = template.destinationPoint
            if (resolvedDestPt == null && destinationAddress.isNotBlank() && destinationAddress != "Live Outing Movement" && destinationAddress != "General Outing") {
                resolvedDestPt = AddressHelper.forwardGeocode(getApplication(), destinationAddress)
                if (resolvedDestPt != null) {
                    _uiState.value = _uiState.value.copy(
                        trackerDestinationPoint = resolvedDestPt,
                        selectedTemplate = _uiState.value.selectedTemplate?.copy(destinationPoint = resolvedDestPt)
                    )
                    updateHistoryEntry(tripId) { it.copy(destinationPoint = resolvedDestPt) }
                }
            }
            val currentStart = _uiState.value.trackerStartPoint
            if (currentStart != null && resolvedDestPt != null) {
                val routePts = RouteHelper.fetchRoutePolyline(currentStart, resolvedDestPt)
                _uiState.value = _uiState.value.copy(
                    selfPlannedRoutePoints = routePts,
                    cameraFocusNonce = _uiState.value.cameraFocusNonce + 1
                )
            }
            refreshSelfMemberInList()
            publishSelfToRemote(force = true)
        }
    }

    /**
     * Stops live monitoring & movement tracking for BOTH connected users.
     */
    fun stopMonitorForBoth() {
        val stopTs = System.currentTimeMillis()
        prefs.setLastMonitorStopTimestamp(stopTs)

        val updatedProfile = _uiState.value.userProfile.copy(isMonitoringActive = false)
        prefs.saveUserProfile(updatedProfile)

        activeSelfTripId?.let { id ->
            finalizeHistoryEntry(
                tripId = id,
                outcome = "STOPPED",
                endTimeMs = stopTs,
                endEvent = CommuteLogEvent(
                    getCurrentTimeStr(),
                    if (_uiState.value.userProfile.isPaired) {
                        "🛑 Stopped monitoring for both users"
                    } else {
                        "🛑 Live movement tracking stopped"
                    }
                )
            )
            activeSelfTripId = null
        }

        _uiState.value = _uiState.value.copy(
            userProfile = updatedProfile,
            isMonitoringActive = false,
            isSharingLocation = false,
            activeTrackerType = null,
            activeTrackerDestination = null,
            trackerStartPoint = null,
            trackerDestinationPoint = null,
            selfPlannedRoutePoints = emptyList(),
            commuteMode = CommuteMode.HOME,
            selectedTemplate = null,
            commuteLogs = emptyList(),
            selfMovementTrail = emptyList(),
            partnerAlertMessage = if (updatedProfile.isPaired) {
                "🛑 Stopped monitoring for both you and ${updatedProfile.partnerName ?: "partner"}"
            } else {
                "🛑 Movement monitoring stopped"
            }
        )

        refreshSelfMemberInList()
        val stopStatus = TrackerStatusCodec.encodeMonitorStopped(updatedProfile.name, stopTs)
        publishSelfRawStatus(stopStatus, force = true)
    }

    fun finishCommute() {
        val endTs = System.currentTimeMillis()
        val template = _uiState.value.selectedTemplate
        val trackerType = _uiState.value.activeTrackerType ?: template?.trackerType ?: TrackerType.GOING_OUT
        val destName = _uiState.value.activeTrackerDestination ?: template?.name ?: trackerType.label
        val arrivalLog = CommuteLogEvent(getCurrentTimeStr(), "✅ Arrived at ${template?.name ?: "destination"}")
        val updatedProfile = _uiState.value.userProfile.copy(isMonitoringActive = false)
        prefs.saveUserProfile(updatedProfile)

        val distKm = _uiState.value.trackerDistanceTraveledKm
        val startPt = _uiState.value.trackerStartPoint
        val destPt = _uiState.value.trackerDestinationPoint
        val startMs = _uiState.value.trackerStartTimeMs

        activeSelfTripId?.let { id ->
            finalizeHistoryEntry(
                tripId = id,
                outcome = "ARRIVED",
                endTimeMs = endTs,
                endEvent = arrivalLog
            )
            activeSelfTripId = null
        }

        _uiState.value = _uiState.value.copy(
            userProfile = updatedProfile,
            isMonitoringActive = false,
            isSharingLocation = false,
            activeTrackerType = null,
            activeTrackerDestination = null,
            trackerStartPoint = null,
            trackerDestinationPoint = null,
            selfPlannedRoutePoints = emptyList(),
            commuteMode = CommuteMode.ARRIVED,
            commuteLogs = listOf(arrivalLog) + _uiState.value.commuteLogs,
            partnerAlertMessage = "✅ Arrived at $destName. Movement tracker stopped."
        )
        refreshSelfMemberInList()
        val doneStatus = TrackerStatusCodec.encodeTripFinished(
            trackerType = trackerType,
            destinationName = destName,
            startPoint = startPt,
            destinationPoint = destPt,
            startTimeMs = startMs,
            endTimeMs = endTs,
            distanceKm = distKm,
            outcome = "ARRIVED",
            detail = "Arrived at $destName"
        )
        publishSelfRawStatus(doneStatus, force = true)
    }

    fun stopCommuteTracking() {
        if (_uiState.value.commuteMode == CommuteMode.ARRIVED) {
            _uiState.value = _uiState.value.copy(
                commuteMode = CommuteMode.HOME,
                selectedTemplate = null,
                commuteLogs = emptyList(),
                selfMovementTrail = emptyList()
            )
            refreshSelfMemberInList()
            publishSelfToRemote(force = true)
        } else {
            stopMonitorForBoth()
        }
    }

    fun selectVehicle(index: Int) {
        _uiState.value = _uiState.value.copy(selectedVehicleIndex = index)
    }

    fun selectRoute(index: Int) {
        _uiState.value = _uiState.value.copy(selectedRouteIndex = index)
    }

    fun startCommuteTracking() {
        val template = _uiState.value.selectedTemplate ?: return
        startMovementTracker(template.trackerType, template.name, template.address, template)
    }

    // --- Dialogs & Profile Management ---

    fun showSettingsDialog() {
        _uiState.value = _uiState.value.copy(showSettingsDialog = true)
    }

    fun dismissSettingsDialog() {
        _uiState.value = _uiState.value.copy(showSettingsDialog = false)
    }

    fun showNewTemplateDialog() {
        _uiState.value = _uiState.value.copy(showNewTemplateDialog = true)
    }

    fun dismissNewTemplateDialog() {
        _uiState.value = _uiState.value.copy(showNewTemplateDialog = false)
    }

    fun createDestinationTemplate(
        name: String,
        address: String,
        icon: String,
        destinationPoint: GeoPoint? = null
    ) {
        val newTemplate = DestinationTemplate(
            id = "custom_${UUID.randomUUID()}",
            name = name.trim(),
            address = address.trim(),
            icon = icon,
            destinationPoint = destinationPoint,
            trackerType = TrackerType.GOING_OUT
        )
        val updatedTemplates = _uiState.value.templates + newTemplate
        prefs.saveCustomDestinationTemplates(updatedTemplates)
        _uiState.value = _uiState.value.copy(
            templates = updatedTemplates,
            showNewTemplateDialog = false
        )

        if (destinationPoint == null) {
            viewModelScope.launch {
                val resolved = AddressHelper.forwardGeocode(getApplication(), newTemplate.address) ?: return@launch
                val current = _uiState.value
                val updated = current.templates.map {
                    if (it.id == newTemplate.id) it.copy(destinationPoint = resolved) else it
                }
                prefs.saveCustomDestinationTemplates(updated)
                _uiState.value = current.copy(templates = updated)
            }
        }
    }

    fun deleteTemplate(id: String) {
        if (id in setOf("home", "work", "school")) return
        val updatedTemplates = _uiState.value.templates.filterNot { it.id == id }
        prefs.saveCustomDestinationTemplates(updatedTemplates)
        _uiState.value = _uiState.value.copy(templates = updatedTemplates)
    }

    fun showProfileDialog() {
        _uiState.value = _uiState.value.copy(showProfileDialog = true)
    }

    fun dismissProfileDialog() {
        _uiState.value = _uiState.value.copy(showProfileDialog = false)
    }

    fun showPairingDialog() {
        val existingError = _uiState.value.pairingErrorMessage
        _uiState.value = _uiState.value.copy(
            showPairingDialog = true,
            pairingErrorMessage = existingError ?: repository.syncIssue.value?.message
        )
        configureAuthenticatedProfile()
    }

    fun dismissPairingDialog() {
        _uiState.value = _uiState.value.copy(showPairingDialog = false, pairingErrorMessage = null)
    }

    fun updateProfile(
        name: String,
        mobile: String,
        homeAddress: String,
        homePoint: GeoPoint?,
        workAddress: String,
        workPoint: GeoPoint?,
        schoolAddress: String,
        schoolPoint: GeoPoint?,
        bio: String,
        initials: String,
        colorHex: String
    ) {
        val currentProfile = _uiState.value.userProfile
        val cleanHome = homeAddress.trim()
        val cleanWork = workAddress.trim()
        val cleanSchool = schoolAddress.trim()
        val selectedHomePoint = homePoint ?: pointForUnchangedAddress(
            cleanHome,
            currentProfile.homeAddress,
            currentProfile.homeLat,
            currentProfile.homeLon
        )
        val selectedWorkPoint = workPoint ?: pointForUnchangedAddress(
            cleanWork,
            currentProfile.workAddress,
            currentProfile.workLat,
            currentProfile.workLon
        )
        val selectedSchoolPoint = schoolPoint ?: pointForUnchangedAddress(
            cleanSchool,
            currentProfile.schoolAddress,
            currentProfile.schoolLat,
            currentProfile.schoolLon
        )
        val updatedProfile = currentProfile.copy(
            name = name.trim(),
            email = _uiState.value.authenticatedEmail?.trim().takeUnless { it.isNullOrBlank() }
                ?: currentProfile.email,
            mobile = mobile.trim(),
            homeAddress = cleanHome,
            workAddress = cleanWork,
            schoolAddress = cleanSchool,
            homeLat = selectedHomePoint?.lat,
            homeLon = selectedHomePoint?.lon,
            workLat = selectedWorkPoint?.lat,
            workLon = selectedWorkPoint?.lon,
            schoolLat = selectedSchoolPoint?.lat,
            schoolLon = selectedSchoolPoint?.lon,
            bio = bio.trim().ifBlank { "Live Location Active" },
            avatarInitials = initials.trim().take(2).uppercase().ifBlank { computeInitials(name) },
            colorHex = colorHex
        )
        prefs.saveUserProfile(updatedProfile)

        _uiState.value = _uiState.value.copy(
            userProfile = updatedProfile,
            templates = templatesForProfile(updatedProfile),
            showProfileDialog = false
        )
        refreshSelfMemberInList()
        publishSelfToRemote(force = true)
        resolveProfileAddressCoordinates(
            updatedProfile,
            selectedHomePoint,
            selectedWorkPoint,
            selectedSchoolPoint
        )
    }

    fun updateSavedLocations(
        homeAddress: String,
        homePoint: GeoPoint?,
        workAddress: String,
        workPoint: GeoPoint?
    ) {
        val currentProfile = _uiState.value.userProfile
        val cleanHome = homeAddress.trim()
        val cleanWork = workAddress.trim()
        val selectedHomePoint = homePoint ?: pointForUnchangedAddress(
            cleanHome,
            currentProfile.homeAddress,
            currentProfile.homeLat,
            currentProfile.homeLon
        )
        val selectedWorkPoint = workPoint ?: pointForUnchangedAddress(
            cleanWork,
            currentProfile.workAddress,
            currentProfile.workLat,
            currentProfile.workLon
        )
        val schoolPoint = if (currentProfile.schoolLat != null && currentProfile.schoolLon != null) {
            GeoPoint(currentProfile.schoolLat, currentProfile.schoolLon)
        } else null
        val updatedProfile = currentProfile.copy(
            homeAddress = cleanHome,
            homeLat = selectedHomePoint?.lat,
            homeLon = selectedHomePoint?.lon,
            workAddress = cleanWork,
            workLat = selectedWorkPoint?.lat,
            workLon = selectedWorkPoint?.lon
        )
        prefs.saveUserProfile(updatedProfile)
        _uiState.value = _uiState.value.copy(
            userProfile = updatedProfile,
            templates = templatesForProfile(updatedProfile)
        )
        refreshSelfMemberInList()
        publishSelfToRemote(force = true)
        resolveProfileAddressCoordinates(
            updatedProfile,
            selectedHomePoint,
            selectedWorkPoint,
            schoolPoint
        )
    }

    private fun pointForUnchangedAddress(
        newAddress: String,
        oldAddress: String,
        oldLat: Double?,
        oldLon: Double?
    ): GeoPoint? = if (newAddress == oldAddress && oldLat != null && oldLon != null) {
        GeoPoint(oldLat, oldLon)
    } else null

    private fun resolveProfileAddressCoordinates(
        profile: UserProfile,
        homePoint: GeoPoint?,
        workPoint: GeoPoint?,
        schoolPoint: GeoPoint?
    ) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val resolvedHome = if (profile.homeAddress.isBlank()) null
            else homePoint ?: AddressHelper.forwardGeocode(context, profile.homeAddress)
            val resolvedWork = if (profile.workAddress.isBlank()) null
            else workPoint ?: AddressHelper.forwardGeocode(context, profile.workAddress)
            val resolvedSchool = if (profile.schoolAddress.isBlank()) null
            else schoolPoint ?: AddressHelper.forwardGeocode(context, profile.schoolAddress)

            val latestProfile = _uiState.value.userProfile
            if (latestProfile.id != profile.id ||
                latestProfile.homeAddress != profile.homeAddress ||
                latestProfile.workAddress != profile.workAddress ||
                latestProfile.schoolAddress != profile.schoolAddress
            ) return@launch

            val resolvedProfile = latestProfile.copy(
                homeLat = resolvedHome?.lat,
                homeLon = resolvedHome?.lon,
                workLat = resolvedWork?.lat,
                workLon = resolvedWork?.lon,
                schoolLat = resolvedSchool?.lat,
                schoolLon = resolvedSchool?.lon
            )
            prefs.saveUserProfile(resolvedProfile)
            _uiState.value = _uiState.value.copy(
                userProfile = resolvedProfile,
                templates = templatesForProfile(resolvedProfile)
            )
            refreshSelfMemberInList()
            publishSelfToRemote(force = true)
        }
    }

    // --- Trip History Helpers ---

    private fun prependHistoryEntry(entry: TripHistoryEntry) {
        val updated = (listOf(entry) + _uiState.value.tripHistory.filterNot { it.id == entry.id }).take(50)
        prefs.saveTripHistory(updated)
        _uiState.value = _uiState.value.copy(tripHistory = updated)
    }

    private fun updateHistoryEntry(tripId: String, transform: (TripHistoryEntry) -> TripHistoryEntry) {
        var changed = false
        val updated = _uiState.value.tripHistory.map { entry ->
            if (entry.id == tripId) {
                changed = true
                transform(entry)
            } else entry
        }
        if (changed) {
            prefs.saveTripHistory(updated)
            _uiState.value = _uiState.value.copy(tripHistory = updated)
        }
    }

    private fun finalizeHistoryEntry(
        tripId: String,
        outcome: String,
        endTimeMs: Long,
        overrideDistanceKm: Double? = null,
        endEvent: CommuteLogEvent? = null
    ) {
        updateHistoryEntry(tripId) { entry ->
            entry.copy(
                status = outcome,
                endTimeMs = endTimeMs,
                distanceKm = overrideDistanceKm ?: entry.distanceKm,
                events = if (endEvent != null) listOf(endEvent) + entry.events else entry.events
            )
        }
    }

    private fun computeTrailDistanceKm(points: List<GeoPoint>): Double {
        if (points.size < 2) return 0.0
        var totalMeters = 0.0
        for (i in 1 until points.size) {
            totalMeters += distanceMeters(points[i - 1].lat, points[i - 1].lon, points[i].lat, points[i].lon)
        }
        return Math.round((totalMeters / 1000.0) * 100.0) / 100.0
    }

    // --- Internal Helpers ---

    private fun refreshSelfMemberInList() {
        val profile = _uiState.value.userProfile
        val lat = _uiState.value.currentLat ?: profile.homeLat ?: 14.5995
        val lon = _uiState.value.currentLon ?: profile.homeLon ?: 120.9842
        val selfMember = buildSelfMember(
            profile = profile,
            lat = lat,
            lon = lon,
            speedKmh = _uiState.value.currentSpeedKmh,
            address = _uiState.value.currentAddress,
            accuracy = 15f,
            trail = _uiState.value.selfMovementTrail,
            startPoint = _uiState.value.trackerStartPoint
        )
        val partner = _uiState.value.members.filterNot { it.isSelf || it.id == profile.id }
        _uiState.value = _uiState.value.copy(members = listOf(selfMember) + partner)
    }

    private fun buildSelfMember(
        profile: UserProfile,
        lat: Double,
        lon: Double,
        speedKmh: Int,
        address: String,
        accuracy: Float,
        trail: List<GeoPoint> = _uiState.value.selfMovementTrail,
        startPoint: GeoPoint? = _uiState.value.trackerStartPoint
    ): Member {
        val context = getApplication<Application>()
        val (batteryPct, isCharging) = BatteryUtils.getBatteryStatus(context)
        val activity = when {
            speedKmh > 10 -> MemberActivityType.DRIVING
            speedKmh > 2 -> MemberActivityType.WALKING
            else -> MemberActivityType.STATIONARY
        }
        val activeTracker = _uiState.value.activeTrackerType
        val statusText = when {
            activeTracker != null -> {
                val dest = _uiState.value.activeTrackerDestination ?: activeTracker.label
                if (speedKmh > 0) "${activeTracker.icon} ${activeTracker.label} ($dest) • $speedKmh km/h"
                else "${activeTracker.icon} ${activeTracker.label} ($dest) • Active"
            }
            !_uiState.value.isSharingLocation -> "Monitoring Paused"
            speedKmh > 0 -> "Moving • $speedKmh km/h"
            _uiState.value.hasGpsFix -> "Live Location Active"
            else -> "Locating GPS..."
        }
        val displayAddress = if (_uiState.value.hasGpsFix) {
            "$address (±${accuracy.toInt()}m)"
        } else {
            address
        }
        return Member(
            id = profile.id,
            name = "${profile.name.ifBlank { "You" }} (You)",
            avatarInitials = profile.avatarInitials,
            status = statusText,
            address = displayAddress,
            lastSeen = "Just now",
            battery = batteryPct,
            isCharging = isCharging,
            lat = lat,
            lon = lon,
            speedKmh = speedKmh,
            color = profile.themeColor,
            activityType = activity,
            isSelf = true,
            activeTrackerType = activeTracker,
            activeDestinationName = _uiState.value.activeTrackerDestination,
            movementTrail = trail,
            startPoint = startPoint,
            destinationPoint = _uiState.value.trackerDestinationPoint,
            plannedRoutePoints = _uiState.value.selfPlannedRoutePoints,
            tripStartTimeMs = _uiState.value.trackerStartTimeMs.takeIf { it > 0L }
        )
    }

    private fun publishSelfToRemote(force: Boolean = false) {
        val state = _uiState.value
        val speedKmh = state.currentSpeedKmh
        val activeTracker = state.activeTrackerType
        val statusStr = if (activeTracker != null) {
            val dest = state.activeTrackerDestination ?: activeTracker.label
            val moveDetail = if (speedKmh > 0) "Moving • $speedKmh km/h" else "Active"
            TrackerStatusCodec.encodeTracking(
                trackerType = activeTracker,
                destinationName = dest,
                detail = moveDetail,
                startPoint = state.trackerStartPoint,
                destinationPoint = state.trackerDestinationPoint,
                startTimeMs = state.trackerStartTimeMs.takeIf { it > 0L }
            )
        } else if (!state.isSharingLocation) {
            "Monitoring Paused"
        } else if (speedKmh > 0) {
            "Moving • $speedKmh km/h"
        } else {
            "Live Location Active"
        }
        publishSelfRawStatus(statusStr, force)
    }

    private fun publishSelfRawStatus(rawStatus: String, force: Boolean) {
        val state = _uiState.value
        if (!state.isAuthenticated) return
        val profile = state.userProfile
        val lat = state.currentLat ?: profile.homeLat ?: 14.5995
        val lon = state.currentLon ?: profile.homeLon ?: 120.9842
        val speedKmh = state.currentSpeedKmh
        val activity = when {
            speedKmh > 10 -> MemberActivityType.DRIVING
            speedKmh > 2 -> MemberActivityType.WALKING
            else -> MemberActivityType.STATIONARY
        }
        val (batteryPct, isCharging) = BatteryUtils.getBatteryStatus(getApplication())

        viewModelScope.launch {
            val dto = MemberLocationDto(
                userId = profile.id,
                circleId = profile.pairChannelId,
                name = profile.name.ifBlank { "Family User" },
                avatarInitials = profile.avatarInitials,
                status = rawStatus,
                address = state.currentAddress,
                battery = batteryPct,
                isCharging = isCharging,
                lat = lat,
                lon = lon,
                speedKmh = speedKmh,
                colorHex = profile.colorHex,
                activityType = activity.name,
                lastSeen = System.currentTimeMillis().toString()
            )
            repository.updateMyLocation(dto, force = force)
        }
    }

    private fun templatesForProfile(profile: UserProfile): List<DestinationTemplate> =
        buildTemplatesFromProfile(profile) + prefs.loadCustomDestinationTemplates()

    private fun buildTemplatesFromProfile(profile: UserProfile): List<DestinationTemplate> {
        val list = mutableListOf<DestinationTemplate>()
        val homePoint = if (profile.homeLat != null && profile.homeLon != null) {
            GeoPoint(profile.homeLat, profile.homeLon)
        } else null
        list.add(
            DestinationTemplate(
                id = "home",
                name = "Going Home",
                address = profile.homeAddress.ifBlank { "Home Address" },
                icon = "🏠",
                destinationPoint = homePoint,
                trackerType = TrackerType.GOING_HOME
            )
        )
        if (profile.workAddress.isNotBlank()) {
            val workPoint = if (profile.workLat != null && profile.workLon != null) {
                GeoPoint(profile.workLat, profile.workLon)
            } else null
            list.add(
                DestinationTemplate(
                    id = "work",
                    name = "Work",
                    address = profile.workAddress,
                    icon = "💼",
                    destinationPoint = workPoint,
                    trackerType = TrackerType.GOING_OUT
                )
            )
        }
        if (profile.schoolAddress.isNotBlank()) {
            val schoolPoint = if (profile.schoolLat != null && profile.schoolLon != null) {
                GeoPoint(profile.schoolLat, profile.schoolLon)
            } else null
            list.add(
                DestinationTemplate(
                    id = "school",
                    name = "School",
                    address = profile.schoolAddress,
                    icon = "🏫",
                    destinationPoint = schoolPoint,
                    trackerType = TrackerType.GOING_OUT
                )
            )
        }
        return list
    }

    private fun computeInitials(name: String): String {
        val parts = name.trim().split("\\s+".toRegex()).filter { it.isNotBlank() }
        return when {
            parts.size >= 2 -> "${parts[0].take(1)}${parts[1].take(1)}".uppercase()
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "ME"
        }
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        if (lat1 == 0.0 && lon1 == 0.0) return Double.MAX_VALUE
        val results = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, results)
        return results[0].toDouble()
    }

    private fun getCurrentTimeStr(): String {
        val sdf = SimpleDateFormat("h:mm a", Locale.getDefault())
        return sdf.format(Date())
    }
}
