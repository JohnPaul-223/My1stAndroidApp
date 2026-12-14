package com.example.familylocator

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.familylocator.model.CommuteMode
import com.example.familylocator.service.LocationForegroundService
import com.example.familylocator.ui.components.AuthScreen
import com.example.familylocator.ui.components.CommuteArrivedSheet
import com.example.familylocator.ui.components.CommutePreviewSheet
import com.example.familylocator.ui.components.FloatingMapControls
import com.example.familylocator.ui.components.GoingOutDialog
import com.example.familylocator.ui.components.LiveCommuteSheet
import com.example.familylocator.ui.components.MemberBottomSheetContent
import com.example.familylocator.ui.components.MemberMap
import com.example.familylocator.ui.components.NewTemplateDialog
import com.example.familylocator.ui.components.OnDemandCommuteBar
import com.example.familylocator.ui.components.OnboardingScreen
import com.example.familylocator.ui.components.PairingDialog
import com.example.familylocator.ui.components.ProfileDialog
import com.example.familylocator.ui.components.SettingsDialog
import com.example.familylocator.ui.components.TopCircleBar
import com.example.familylocator.ui.components.TripHistoryDialog
import com.example.familylocator.ui.theme.FamilyLocatorTheme
import com.example.familylocator.viewmodel.TrackerViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContent {
            FamilyLocatorTheme {
                FamilyTrackerScreen()
            }
        }
    }
}

@Composable
fun FamilyTrackerScreen(
    viewModel: TrackerViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isMemberPanelExpanded by rememberSaveable { mutableStateOf(false) }

    val permissionsToRequest = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    // Location & Notification Permission Launcher
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
        if (fineGranted || coarseGranted) {
            viewModel.refreshLocationPermissionState()
        } else {
            Toast.makeText(
                context,
                "Location permission is required to show your live location",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(uiState.isAuthenticated, uiState.hasLocationPermission) {
        if (uiState.isAuthenticated && !uiState.hasLocationPermission) {
            locationPermissionLauncher.launch(permissionsToRequest)
        }
    }

    // Show partner connection / tracker / mutual-stop alerts
    LaunchedEffect(uiState.partnerAlertMessage) {
        val msg = uiState.partnerAlertMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearPartnerAlert()
        }
    }

    // Manage Background Location Foreground Service lifecycle
    LaunchedEffect(
        uiState.isMonitoringActive,
        uiState.isSharingLocation,
        uiState.commuteMode,
        uiState.hasLocationPermission,
        uiState.isAuthenticated
    ) {
        val shouldTrackInBackground = uiState.isMonitoringActive ||
            uiState.isSharingLocation ||
            uiState.commuteMode == CommuteMode.TRACKING
        if (uiState.isAuthenticated && uiState.hasLocationPermission && shouldTrackInBackground) {
            LocationForegroundService.start(context)
        } else {
            LocationForegroundService.stop(context)
        }
    }

    if (uiState.authChecking) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = androidx.compose.material3.MaterialTheme.colorScheme.background
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("Checking your sign-in…")
            }
        }
        return
    }

    if (!uiState.isAuthenticated) {
        AuthScreen(
            isSubmitting = uiState.authSubmitting,
            errorMessage = uiState.authErrorMessage,
            infoMessage = uiState.authInfoMessage,
            onAuthenticate = { email, password, createAccount ->
                viewModel.authenticate(email, password, createAccount)
            }
        )
        return
    }

    // First-install onboarding: collect the profile after account authentication.
    if (!uiState.hasCompletedOnboarding) {
        OnboardingScreen(
            hasLocationPermission = uiState.hasLocationPermission,
            onRequestLocationPermission = {
                locationPermissionLauncher.launch(permissionsToRequest)
            },
            onCompleteSetup = { name, home, homePoint, work, workPoint, colorHex ->
                viewModel.completeOnboarding(
                    name = name,
                    homeAddress = home,
                    homePoint = homePoint,
                    workAddress = work,
                    workPoint = workPoint,
                    colorHex = colorHex
                )
            }
        )
        return
    }

    val partnerMember = uiState.members.firstOrNull { !it.isSelf }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Full Screen Live Map showing current user & paired partner
            MemberMap(
                members = uiState.members,
                selectedMember = uiState.selectedMember,
                selectedHistoryTrip = uiState.selectedHistoryTrip,
                cameraFocusNonce = uiState.cameraFocusNonce,
                styleUrl = uiState.mapStyleUrl,
                onSelectMember = { member ->
                    viewModel.selectMember(member)
                    isMemberPanelExpanded = true
                },
                modifier = Modifier.fillMaxSize()
            )

            // Banner when previewing a historical trip route line
            val historyTrip = uiState.selectedHistoryTrip
            if (historyTrip != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF1E293B),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 64.dp, start = 16.dp, end = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${historyTrip.trackerType.icon} Viewing ${historyTrip.ownerName}'s ${historyTrip.destinationName} line",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { viewModel.clearHistoryTripFromMap() },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Close", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Top Circle Header Bar
            TopCircleBar(
                userProfile = uiState.userProfile,
                circleName = uiState.currentCircleName,
                memberCount = uiState.members.count { !it.isSelf },
                onCircleClick = { viewModel.showPairingDialog() },
                onProfileClick = { viewModel.showProfileDialog() },
                onPairingClick = { viewModel.showPairingDialog() },
                onAddMemberClick = { viewModel.showPairingDialog() },
                onRefreshClick = {
                    viewModel.refreshApp()
                    scope.launch { snackbarHostState.showSnackbar("Map and connections refreshed") }
                },
                onSettingsClick = { viewModel.showSettingsDialog() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
            )

            // Floating Map Controls (Right Side)
            FloatingMapControls(
                isSatelliteView = uiState.isSatelliteView,
                onToggleSatellite = { viewModel.toggleSatelliteView() },
                onRecenterUser = { viewModel.recenterOnSelf() },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(bottom = 210.dp)
            )

            // Bottom Panel Content Switching based on Tracker Mode
            when (uiState.commuteMode) {
                CommuteMode.HOME -> {
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        OnDemandCommuteBar(
                            userProfile = uiState.userProfile,
                            partnerMember = partnerMember,
                            isMonitoringActive = uiState.isMonitoringActive,
                            isSharingLocation = uiState.isSharingLocation,
                            onStartGoingHome = { viewModel.startGoingHomeTracker() },
                            onStartGoingOut = { viewModel.showGoingOutDialog() },
                            onStopMonitorBoth = { viewModel.stopMonitorForBoth() },
                            onViewPartnerOnMap = { partner ->
                                viewModel.selectMember(partner)
                                isMemberPanelExpanded = true
                            }
                        )

                        MemberBottomSheetContent(
                            members = uiState.members,
                            selectedMember = uiState.selectedMember,
                            isSharingLocation = uiState.isSharingLocation,
                            isPaired = uiState.userProfile.isPaired,
                            partnerName = uiState.userProfile.partnerName,
                            partnerMovementLogs = uiState.partnerMovementLogs,
                            onSharingChange = { enabled -> viewModel.toggleLocationSharing(enabled) },
                            onSelectMember = { member -> viewModel.selectMember(member) },
                            onOpenHistory = { member -> viewModel.showHistoryDialog(member?.id) },
                            isExpanded = isMemberPanelExpanded,
                            onExpandedChange = { isMemberPanelExpanded = it }
                        )
                    }
                }

                CommuteMode.PREVIEW -> {
                    val selectedTemplate = uiState.selectedTemplate
                    if (selectedTemplate != null) {
                        CommutePreviewSheet(
                            template = selectedTemplate,
                            vehicles = uiState.vehicles,
                            selectedVehicleIndex = uiState.selectedVehicleIndex,
                            onSelectVehicle = { index -> viewModel.selectVehicle(index) },
                            routes = uiState.commuteRoutes,
                            selectedRouteIndex = uiState.selectedRouteIndex,
                            onSelectRoute = { index -> viewModel.selectRoute(index) },
                            etaMinutes = uiState.commuteEtaMinutes,
                            distanceKm = uiState.commuteDistanceLeftKm,
                            onCancel = { viewModel.stopCommuteTracking() },
                            onStartTracking = { viewModel.startCommuteTracking() },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }

                CommuteMode.TRACKING -> {
                    LiveCommuteSheet(
                        trackerType = uiState.activeTrackerType,
                        template = uiState.selectedTemplate,
                        isPaired = uiState.userProfile.isPaired,
                        partnerName = uiState.userProfile.partnerName,
                        etaMinutes = uiState.commuteEtaMinutes,
                        distanceKm = uiState.commuteDistanceLeftKm,
                        distanceTraveledKm = uiState.trackerDistanceTraveledKm,
                        currentLocationStr = uiState.commuteCurrentLocationStr,
                        speedKmh = uiState.commuteSpeedKmh,
                        logs = uiState.commuteLogs,
                        onStopMonitorBoth = { viewModel.stopMonitorForBoth() },
                        onArrived = { viewModel.finishCommute() },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }

                CommuteMode.ARRIVED -> {
                    val templateName = uiState.selectedTemplate?.name ?: "Destination"
                    val templateAddress = uiState.selectedTemplate?.address ?: "Address"
                    CommuteArrivedSheet(
                        templateName = templateName,
                        address = templateAddress,
                        onDone = { viewModel.stopCommuteTracking() },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }

            // Dialogs
            if (uiState.showGoingOutDialog) {
                GoingOutDialog(
                    templates = uiState.templates,
                    onDismiss = { viewModel.dismissGoingOutDialog() },
                    onStartGoingOut = { name, address, point ->
                        viewModel.startGoingOutTracker(name, address, point)
                    }
                )
            }

            if (uiState.showProfileDialog) {
                ProfileDialog(
                    userProfile = uiState.userProfile,
                    onDismiss = { viewModel.dismissProfileDialog() },
                    onSaveProfile = { name, mobile, home, homePoint, work, workPoint, school, schoolPoint, bio, initials, colorHex ->
                        viewModel.updateProfile(
                            name = name,
                            mobile = mobile,
                            homeAddress = home,
                            homePoint = homePoint,
                            workAddress = work,
                            workPoint = workPoint,
                            schoolAddress = school,
                            schoolPoint = schoolPoint,
                            bio = bio,
                            initials = initials,
                            colorHex = colorHex
                        )
                    },
                    onOpenPairing = {
                        viewModel.dismissProfileDialog()
                        viewModel.showPairingDialog()
                    }
                )
            }

            if (uiState.showPairingDialog) {
                PairingDialog(
                    userProfile = uiState.userProfile,
                    errorMessage = uiState.pairingErrorMessage,
                    onClearError = { viewModel.clearPairingError() },
                    onDismiss = { viewModel.dismissPairingDialog() },
                    onPairWithQrOrCode = { raw -> viewModel.pairWithQrOrCode(raw) },
                    onStopMonitorBoth = { viewModel.stopMonitorForBoth() },
                    onUnpair = { viewModel.unpairPartner() }
                )
            }

            if (uiState.showNewTemplateDialog) {
                NewTemplateDialog(
                    onDismiss = { viewModel.dismissNewTemplateDialog() },
                    onSave = { name, address, icon, point ->
                        viewModel.createDestinationTemplate(name, address, icon, point)
                    }
                )
            }

            if (uiState.showHistoryDialog) {
                TripHistoryDialog(
                    trips = uiState.tripHistory,
                    myUserId = uiState.userProfile.id,
                    ownerUserIdFilter = uiState.historyOwnerId,
                    ownerNameFilter = uiState.historyOwnerId?.let { ownerId ->
                        if (ownerId == uiState.userProfile.id) {
                            "${uiState.userProfile.name} (You)"
                        } else {
                            uiState.members.firstOrNull { it.id == ownerId }?.name
                                ?: uiState.userProfile.partnerName
                        }
                    },
                    onDismiss = { viewModel.dismissHistoryDialog() },
                    onViewTripOnMap = { trip -> viewModel.viewHistoryTripOnMap(trip) },
                    onDeleteTrip = { trip -> viewModel.deleteHistoryEntry(trip.id) }
                )
            }

            if (uiState.showSettingsDialog) {
                SettingsDialog(
                    members = uiState.members,
                    profile = uiState.userProfile,
                    templates = uiState.templates,
                    inviteCode = uiState.userProfile.pairingCode,
                    hasLocationPermission = uiState.hasLocationPermission,
                    onDismiss = { viewModel.dismissSettingsDialog() },
                    onSaveLocations = { home, homePoint, work, workPoint ->
                        viewModel.updateSavedLocations(home, homePoint, work, workPoint)
                    },
                    onAddMemberClick = { viewModel.showPairingDialog() },
                    onRemoveMember = { memberId -> viewModel.removeMember(memberId) },
                    onNewTemplateClick = { viewModel.showNewTemplateDialog() },
                    onDeleteTemplate = { id -> viewModel.deleteTemplate(id) }
                )
            }
        }
    }
}
