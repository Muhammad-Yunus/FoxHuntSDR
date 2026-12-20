package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.FoxHuntViewModel
import com.example.ui.components.FloatingPillBottomNav
import com.example.ui.components.NavDestination
import com.example.ui.components.formatFrequencyMhz
import com.example.ui.screens.ArScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.NewMissionDialog
import com.example.ui.screens.QuickAlertsDialog
import com.example.ui.screens.SdrSettingsDialog
import com.example.ui.screens.SweepScreen
import com.example.ui.theme.FoxHuntTheme
import com.example.ui.theme.IceBlueBackground
import com.example.ui.theme.SlatePrimary
import com.example.ui.theme.SurfacePureWhite

class MainActivity : ComponentActivity() {
    private val viewModel: FoxHuntViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleUsbIntent(intent)

        setContent {
            FoxHuntTheme {
                FoxHuntApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            viewModel.scanAndConnectUsb()
        }
    }

    /**
     * Hardware Volume Down quick-locks the current bearing during field hunts.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val locked = viewModel.lockCurrentBearing()
            if (locked) return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
private fun FoxHuntApp(viewModel: FoxHuntViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: NavDestination.HOME.route
    val snackbarHostState = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current

    var showSettingsDialog by remember { mutableStateOf(false) }
    var showNewMissionDialog by remember { mutableStateOf(false) }
    var showAlertsDialog by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val fine = results[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarse = results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fine || coarse) {
            viewModel.startLocationUpdates()
        }
    }

    // Start high-accuracy GPS automatically if already permitted, otherwise ask politely once
    LaunchedEffect(Unit) {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasFine) {
            viewModel.startLocationUpdates()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // Display transient feedback banners
    LaunchedEffect(uiState.statusBannerMessage) {
        val msg = uiState.statusBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    fun navigateTop(dest: NavDestination) {
        if (currentRoute == dest.route) return
        navController.navigate(dest.route) {
            popUpTo(NavDestination.HOME.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IceBlueBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        NavHost(
            navController = navController,
            startDestination = NavDestination.HOME.route,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(NavDestination.HOME.route) {
                HomeScreen(
                    uiState = uiState,
                    onFilterSelected = viewModel::setHomeFilter,
                    onQuickFreqSelected = viewModel::setFrequencyHz,
                    onToggleBreadcrumbLogging = viewModel::toggleBreadcrumbLogging,
                    onSelectAntenna = viewModel::setAntennaType,
                    onConnectUsbClick = viewModel::scanAndConnectUsb,
                    onToggleAttenuator = viewModel::toggleAttenuator,
                    onCycleAttenuatorStep = viewModel::cycleAttenuatorStep,
                    onOpenSearch = { showSettingsDialog = true },
                    onOpenAlerts = { showAlertsDialog = true },
                    onOpenSettings = { showSettingsDialog = true },
                    onNavigateToSweep = { navigateTop(NavDestination.SWEEP) }
                )
            }

            composable(NavDestination.SWEEP.route) {
                SweepScreen(
                    uiState = uiState,
                    onBack = { navigateTop(NavDestination.HOME) },
                    onOpenSettings = { showSettingsDialog = true },
                    onSelectHuntMode = viewModel::setHuntMode,
                    onToggleAudio = viewModel::toggleAudioGeiger,
                    onNavigateToAr = { navigateTop(NavDestination.AR) },
                    onLockBearing = viewModel::lockCurrentBearing,
                    onRequestLocationPermission = {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    onStepGainDb = viewModel::setTunerGainDb,
                    onCycleModulation = {
                        val presets = com.example.sdr.ModulationPreset.entries
                        val curIdx = presets.indexOfFirst { it.code == uiState.settings.modulation }.coerceAtLeast(0)
                        viewModel.setModulation(presets[(curIdx + 1) % presets.size])
                    }
                )
            }

            composable(NavDestination.MAP.route) {
                MapScreen(
                    uiState = uiState,
                    onBack = { navigateTop(NavDestination.HOME) },
                    onOpenSettings = { showSettingsDialog = true },
                    onDeleteBearing = viewModel::deleteBearing
                )
            }

            composable(NavDestination.AR.route) {
                ArScreen(
                    uiState = uiState,
                    onBack = { navigateTop(NavDestination.HOME) },
                    onRecalibrate = {
                        viewModel.setAntennaOffsetDeg(uiState.settings.antennaOffsetDeg)
                        viewModel.resetPeakNullHold()
                    },
                    onSelectGainDb = viewModel::setTunerGainDb
                )
            }

            composable(NavDestination.LOGS.route) {
                LogsScreen(
                    uiState = uiState,
                    onBack = { navigateTop(NavDestination.HOME) },
                    onNewMission = { showNewMissionDialog = true },
                    onSelectMission = viewModel::selectMission,
                    onDeleteMission = viewModel::deleteMission,
                    onDeleteBearing = viewModel::deleteBearing,
                    onExport = viewModel::exportActiveMission
                )
            }
        }

        // Floating Snackbar above bottom pill navigation bar (respects 3-button/gesture bar height)
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 96.dp, start = 18.dp, end = 18.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = SlatePrimary,
                contentColor = SurfacePureWhite
            )
        }

        // Floating White Pill Bottom Navigation Bar
        FloatingPillBottomNav(
            currentRoute = currentRoute,
            onNavigate = ::navigateTop,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        if (showSettingsDialog) {
            SdrSettingsDialog(
                uiState = uiState,
                onDismiss = { showSettingsDialog = false },
                onConnectUsb = viewModel::scanAndConnectUsb,
                onConnectRtlTcp = { host, port ->
                    viewModel.connectRtlTcp(host, port)
                    showSettingsDialog = false
                },
                onDisconnect = viewModel::disconnectSdr,
                onSetFrequencyHz = viewModel::setFrequencyHz,
                onSetSampleRateHz = viewModel::setSampleRateHz,
                onSetSamplingMode = viewModel::setSamplingMode,
                onSetModulation = viewModel::setModulation,
                onSetGainDb = viewModel::setTunerGainDb,
                onSetAttenuatorDb = viewModel::setAttenuatorDb,
                onSetAntennaOffset = viewModel::setAntennaOffsetDeg,
                onSetCalibrationOffset = viewModel::setCalibrationOffsetDb
            )
        }

        if (showNewMissionDialog) {
            NewMissionDialog(
                defaultFreqMhz = formatFrequencyMhz(uiState.settings.frequencyHz),
                onDismiss = { showNewMissionDialog = false },
                onCreate = viewModel::createMission
            )
        }

        if (showAlertsDialog) {
            QuickAlertsDialog(
                uiState = uiState,
                onDismiss = { showAlertsDialog = false },
                onOpenSettings = { showSettingsDialog = true }
            )
        }
    }
}
