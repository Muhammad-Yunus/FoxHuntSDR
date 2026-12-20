package com.example.ui

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BearingEntity
import com.example.data.BreadcrumbEntity
import com.example.data.ExportFormat
import com.example.data.FoxHuntDatabase
import com.example.data.FoxHuntRepository
import com.example.data.MissionEntity
import com.example.data.MissionExporter
import com.example.data.SdrSettings
import com.example.data.SettingsRepository
import com.example.sdr.AntennaType
import com.example.sdr.DspEngine
import com.example.sdr.DspMetrics
import com.example.sdr.GeigerAudioEngine
import com.example.sdr.HuntMode
import com.example.sdr.ModulationPreset
import com.example.sdr.RssiHistoryPoint
import com.example.sdr.RtlSdrNativeBridge
import com.example.sdr.RtlSdrUsbManager
import com.example.sdr.SamplingMode
import com.example.sdr.SdrConstants
import com.example.sdr.UsbConnectionState
import com.example.sensor.GpsLocationState
import com.example.sensor.LocationProvider
import com.example.sensor.OrientationSensorProvider
import com.example.sensor.OrientationState
import com.example.triangulation.LatLon
import com.example.triangulation.TriangulationEngine
import com.example.triangulation.TriangulationEstimate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FoxHuntUiState(
    val activeMission: MissionEntity? = null,
    val missions: List<MissionEntity> = emptyList(),
    val bearings: List<BearingEntity> = emptyList(),
    val breadcrumbs: List<BreadcrumbEntity> = emptyList(),
    val allBearings: List<BearingEntity> = emptyList(),
    val txEstimate: TriangulationEstimate? = null,
    val distanceToEstimateMeters: Double? = null,
    val bearingToEstimateDeg: Float? = null,
    val usbState: UsbConnectionState = UsbConnectionState.Disconnected,
    val detectedUsbSummary: String = "No USB-OTG devices attached",
    val isNativeLibLoaded: Boolean = RtlSdrNativeBridge.isNativeLibraryLoaded,
    val lastError: String? = null,
    val tunerGainsDb: List<Double> = SdrConstants.R820T2_GAINS_DB,
    val settings: SdrSettings = SdrSettings(),
    val dspMetrics: DspMetrics = DspMetrics(),
    val rssiHistory: List<RssiHistoryPoint> = emptyList(),
    val orientation: OrientationState = OrientationState(),
    val gpsLocation: GpsLocationState = GpsLocationState(),
    val antennaType: AntennaType = AntennaType.YAGI_3EL,
    val huntMode: HuntMode = HuntMode.PEAK,
    val audioGeigerEnabled: Boolean = false,
    val breadcrumbLoggingEnabled: Boolean = true,
    val homeFilter: String = "All",
    val attenuatorEnabled: Boolean = false,
    val statusBannerMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class FoxHuntViewModel(application: Application) : AndroidViewModel(application) {
    private val db = FoxHuntDatabase.getInstance(application)
    private val repository = FoxHuntRepository(db.missionDao(), db.bearingDao(), db.breadcrumbDao())
    private val settingsRepo = SettingsRepository(application)
    private val usbManager = RtlSdrUsbManager(application, viewModelScope)
    private val dspEngine = DspEngine(SdrConstants.FFT_SIZE)
    private val geigerAudio = GeigerAudioEngine(viewModelScope)
    private val orientationProvider = OrientationSensorProvider(application)
    private val locationProvider = LocationProvider(application)

    private val _dspMetrics = MutableStateFlow(DspMetrics())
    private val _rssiHistory = MutableStateFlow<List<RssiHistoryPoint>>(emptyList())
    private val _antennaType = MutableStateFlow(AntennaType.YAGI_3EL)
    private val _huntMode = MutableStateFlow(HuntMode.PEAK)
    private val _audioEnabled = MutableStateFlow(false)
    private val _breadcrumbLogging = MutableStateFlow(true)
    private val _homeFilter = MutableStateFlow("All")
    private val _statusBanner = MutableStateFlow<String?>(null)

    private var lastHistoryAppendMs = 0L
    private var lastBreadcrumbAppendMs = 0L
    private var lastBreadcrumbLatLon: LatLon? = null
    private var lastNonZeroAttenuatorDb: Float = 3f // Default to user's Radiall 3 dB attenuator
    private var initialParamsSynced = false

    private val settingsState: StateFlow<SdrSettings> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, SdrSettings())

    private val activeMissionState: StateFlow<MissionEntity?> = repository.activeMission
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val activeBearingsState: StateFlow<List<BearingEntity>> = activeMissionState
        .flatMapLatest { mission ->
            if (mission == null) flowOf(emptyList()) else repository.observeBearings(mission.id)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val activeBreadcrumbsState: StateFlow<List<BreadcrumbEntity>> = activeMissionState
        .flatMapLatest { mission ->
            if (mission == null) flowOf(emptyList()) else repository.observeBreadcrumbs(mission.id)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _uiState = MutableStateFlow(FoxHuntUiState())
    val uiState: StateFlow<FoxHuntUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val mission = repository.ensureDefaultMission()
            _antennaType.value = AntennaType.fromStoredName(mission.antennaType)
        }
        usbManager.registerReceiver()
        orientationProvider.start()

        // Sync persisted settings -> hardware driver + orientation provider
        viewModelScope.launch {
            settingsState.collectLatest { cfg ->
                orientationProvider.setAntennaOffset(cfg.antennaOffsetDeg)
                if (cfg.attenuatorDb > 0f) {
                    lastNonZeroAttenuatorDb = cfg.attenuatorDb
                }
                if (!initialParamsSynced) {
                    initialParamsSynced = true
                    usbManager.configureInitialParams(
                        freqHz = cfg.frequencyHz,
                        sampleRateHz = cfg.sampleRateHz,
                        gainDb = cfg.tunerGainDb,
                        samplingMode = SamplingMode.fromStoredName(cfg.samplingMode)
                    )
                }
            }
        }

        // Sync antenna type whenever the active mission changes
        viewModelScope.launch {
            activeMissionState.collectLatest { mission ->
                if (mission != null) {
                    _antennaType.value = AntennaType.fromStoredName(mission.antennaType)
                }
            }
        }

        // Feed live I/Q buffers into zero-allocation 1024-pt Hanning FFT using conflate()
        // so frames drop cleanly BETWEEN FFT passes instead of interrupting mid-computation.
        viewModelScope.launch(Dispatchers.Default) {
            usbManager.iqBufferFlow
                .conflate()
                .collect { iqChunk ->
                    val cfg = settingsState.value
                    val metrics = dspEngine.processIqFrame(
                        rawIq = iqChunk,
                        sampleRateHz = cfg.sampleRateHz,
                        channelBandwidthHz = cfg.channelBandwidthHz,
                        calibrationOffsetDb = cfg.calibrationOffsetDb,
                        attenuatorDb = cfg.attenuatorDb
                    )
                    _dspMetrics.value = metrics
                    geigerAudio.updateSignal(metrics.rssiDbm, _huntMode.value)

                    val now = System.currentTimeMillis()
                    if (metrics.rssiDbm != null && now - lastHistoryAppendMs >= 1_000L) {
                        lastHistoryAppendMs = now
                        val point = RssiHistoryPoint(
                            rssiDbm = metrics.rssiDbm,
                            snrDb = metrics.snrDb ?: 0f,
                            timestampMs = now
                        )
                        _rssiHistory.value = (_rssiHistory.value + point).takeLast(16)
                    }
                }
        }

        // Update geomagnetic declination and store real GPS breadcrumbs when track logging is ON
        viewModelScope.launch {
            locationProvider.state.collectLatest { gps ->
                if (gps.latitude != null && gps.longitude != null) {
                    orientationProvider.updateLocation(gps.latitude, gps.longitude, gps.altitudeMeters)
                    val mission = activeMissionState.value
                    val now = System.currentTimeMillis()
                    val currentPos = LatLon(gps.latitude, gps.longitude)
                    val movedEnough = lastBreadcrumbLatLon?.let { prev ->
                        TriangulationEngine.haversineMeters(prev, currentPos) >= 2.0
                    } ?: true

                    if (_breadcrumbLogging.value && mission != null && gps.isLocked &&
                        movedEnough && now - lastBreadcrumbAppendMs >= 6_000L
                    ) {
                        lastBreadcrumbAppendMs = now
                        lastBreadcrumbLatLon = currentPos
                        repository.insertBreadcrumb(
                            BreadcrumbEntity(
                                missionId = mission.id,
                                latitude = gps.latitude,
                                longitude = gps.longitude,
                                rssiDbm = _dspMetrics.value.rssiDbm,
                                snrDb = _dspMetrics.value.snrDb,
                                gpsAccuracyM = gps.accuracyMeters ?: 10f,
                                timestampMs = now
                            )
                        )
                    }
                }
            }
        }

        // Combine all reactive streams into a single immutable UI state
        viewModelScope.launch {
            combine(
                combine(
                    activeMissionState,
                    repository.allMissions,
                    activeBearingsState,
                    activeBreadcrumbsState,
                    repository.allBearings
                ) { active, missions, bearings, breadcrumbs, allBearings ->
                    MissionBundle(active, missions, bearings, breadcrumbs, allBearings)
                },
                combine(
                    usbManager.connectionState,
                    usbManager.lastError,
                    usbManager.detectedUsbSummary,
                    settingsState,
                    _dspMetrics
                ) { usb, err, usbSummary, cfg, dsp ->
                    SdrBundle(usb, err, usbSummary, cfg, dsp)
                },
                combine(
                    _rssiHistory,
                    orientationProvider.state,
                    locationProvider.state,
                    _antennaType,
                    _huntMode
                ) { history, orient, gps, antenna, mode ->
                    SensorBundle(history, orient, gps, antenna, mode)
                },
                combine(
                    _audioEnabled,
                    _breadcrumbLogging,
                    _homeFilter,
                    _statusBanner
                ) { audio, logTrack, filter, banner ->
                    UiFlags(audio, logTrack, filter, banner)
                }
            ) { missionB, sdrB, sensorB, flags ->
                val estimate = TriangulationEngine.estimate(missionB.bearings)
                val distToEst = if (estimate != null && sensorB.gps.latitude != null && sensorB.gps.longitude != null) {
                    TriangulationEngine.haversineMeters(
                        LatLon(sensorB.gps.latitude, sensorB.gps.longitude),
                        LatLon(estimate.estimatedLat, estimate.estimatedLon)
                    )
                } else null
                val brgToEst = if (estimate != null && sensorB.gps.latitude != null && sensorB.gps.longitude != null) {
                    TriangulationEngine.bearingDegrees(
                        LatLon(sensorB.gps.latitude, sensorB.gps.longitude),
                        LatLon(estimate.estimatedLat, estimate.estimatedLon)
                    )
                } else null

                FoxHuntUiState(
                    activeMission = missionB.activeMission,
                    missions = missionB.missions,
                    bearings = missionB.bearings,
                    breadcrumbs = missionB.breadcrumbs,
                    allBearings = missionB.allBearings,
                    txEstimate = estimate,
                    distanceToEstimateMeters = distToEst,
                    bearingToEstimateDeg = brgToEst,
                    usbState = sdrB.usbState,
                    detectedUsbSummary = sdrB.usbSummary,
                    isNativeLibLoaded = RtlSdrNativeBridge.isNativeLibraryLoaded,
                    lastError = sdrB.lastError,
                    tunerGainsDb = usbManager.tunerGainsDb.value,
                    settings = sdrB.settings,
                    dspMetrics = sdrB.dsp,
                    rssiHistory = sensorB.history,
                    orientation = sensorB.orientation,
                    gpsLocation = sensorB.gps,
                    antennaType = sensorB.antennaType,
                    huntMode = sensorB.huntMode,
                    audioGeigerEnabled = flags.audioEnabled,
                    breadcrumbLoggingEnabled = flags.breadcrumbLogging,
                    homeFilter = flags.homeFilter,
                    attenuatorEnabled = sdrB.settings.attenuatorDb > 0f,
                    statusBannerMessage = flags.statusBanner
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    fun startLocationUpdates() {
        locationProvider.startUpdates()
    }

    fun scanAndConnectUsb() {
        val cfg = settingsState.value
        usbManager.configureInitialParams(
            cfg.frequencyHz,
            cfg.sampleRateHz,
            cfg.tunerGainDb,
            SamplingMode.fromStoredName(cfg.samplingMode)
        )
        usbManager.scanAndConnectUsb()
    }

    fun connectRtlTcp(host: String, port: Int) {
        val cfg = settingsState.value
        usbManager.configureInitialParams(
            cfg.frequencyHz,
            cfg.sampleRateHz,
            cfg.tunerGainDb,
            SamplingMode.fromStoredName(cfg.samplingMode)
        )
        viewModelScope.launch {
            settingsRepo.updateRtlTcpEndpoint(host, port)
        }
        usbManager.connectRtlTcp(host, port)
    }

    fun disconnectSdr() {
        usbManager.disconnect()
        _dspMetrics.value = DspMetrics()
        _rssiHistory.value = emptyList()
        dspEngine.resetPeakNull()
    }

    fun setFrequencyHz(freqHz: Long) {
        val clamped = freqHz.coerceIn(SdrConstants.MIN_FREQ_HZ, SdrConstants.MAX_FREQ_HZ)
        viewModelScope.launch {
            settingsRepo.updateFrequency(clamped)
            activeMissionState.value?.let {
                repository.updateMission(it.copy(frequencyHz = clamped))
            }
        }
        usbManager.setFrequencyHz(clamped)
        dspEngine.resetPeakNull()
        _rssiHistory.value = emptyList()
    }

    fun setSampleRateHz(sampleRateHz: Int) {
        val valid = if (sampleRateHz in SdrConstants.SAMPLE_RATES_HZ) sampleRateHz else SdrConstants.DEFAULT_SAMPLE_RATE_HZ
        viewModelScope.launch { settingsRepo.updateSampleRate(valid) }
        usbManager.setSampleRateHz(valid)
        dspEngine.resetPeakNull()
    }

    fun setSamplingMode(mode: SamplingMode) {
        viewModelScope.launch { settingsRepo.updateSamplingMode(mode) }
        usbManager.setSamplingMode(mode)
        dspEngine.resetPeakNull()
        _rssiHistory.value = emptyList()
        val resolved = mode.resolveForFrequency(settingsState.value.frequencyHz)
        _statusBanner.value = if (mode == SamplingMode.AUTO) {
            "Sampling: Auto (active ${resolved.shortLabel} @ ${String.format(java.util.Locale.US, "%.3f", settingsState.value.frequencyHz / 1_000_000.0)} MHz)."
        } else {
            "Sampling mode set to ${mode.label}."
        }
    }

    fun setModulation(preset: ModulationPreset) {
        viewModelScope.launch {
            settingsRepo.updateModulation(preset.code, preset.bandwidthHz)
            activeMissionState.value?.let {
                repository.updateMission(it.copy(modulation = preset.code))
            }
        }
        dspEngine.resetPeakNull()
    }

    fun setTunerGainDb(gainDb: Double) {
        val clamped = gainDb.coerceIn(0.0, 49.6)
        viewModelScope.launch { settingsRepo.updateTunerGain(clamped) }
        usbManager.setTunerGainDb(clamped)
        dspEngine.resetPeakNull()
    }

    fun setCalibrationOffsetDb(offsetDb: Float) {
        val clamped = offsetDb.coerceIn(-120f, 60f)
        viewModelScope.launch { settingsRepo.updateCalibrationOffset(clamped) }
        dspEngine.resetPeakNull()
    }

    fun setAntennaOffsetDeg(offsetDeg: Float) {
        viewModelScope.launch { settingsRepo.updateAntennaOffset(offsetDeg) }
        orientationProvider.setAntennaOffset(offsetDeg)
    }

    fun setAntennaType(type: AntennaType) {
        _antennaType.value = type
        viewModelScope.launch {
            activeMissionState.value?.let {
                repository.updateMission(it.copy(antennaType = type.name))
            }
        }
        _statusBanner.value = "Antenna set to ${type.label} (${type.shortSpec})."
    }

    fun toggleAttenuator(enabled: Boolean) {
        val nextDb = if (enabled) lastNonZeroAttenuatorDb else 0f
        setAttenuatorDb(nextDb)
    }

    fun cycleAttenuatorStep() {
        val steps = SdrConstants.ATTENUATOR_STEPS_DB
        val current = settingsState.value.attenuatorDb
        val idx = steps.indexOfFirst { kotlin.math.abs(it - current) < 0.1f }
        val next = steps[(idx + 1) % steps.size]
        setAttenuatorDb(next)
    }

    fun setAttenuatorDb(attDb: Float) {
        if (attDb > 0f) lastNonZeroAttenuatorDb = attDb
        viewModelScope.launch { settingsRepo.updateAttenuatorDb(attDb) }
        dspEngine.resetPeakNull()
        _statusBanner.value = if (attDb > 0f) {
            "RF attenuator offset set to ${attDb.toInt()} dB."
        } else {
            "RF attenuator bypassed (0 dB)."
        }
    }

    fun setHuntMode(mode: HuntMode) {
        _huntMode.value = mode
        geigerAudio.updateSignal(_dspMetrics.value.rssiDbm, mode)
    }

    fun toggleAudioGeiger() {
        val next = !_audioEnabled.value
        _audioEnabled.value = next
        if (next) {
            geigerAudio.updateSignal(_dspMetrics.value.rssiDbm, _huntMode.value)
            geigerAudio.start()
        } else {
            geigerAudio.stop()
        }
    }

    fun setHomeFilter(filter: String) {
        _homeFilter.value = filter
    }

    fun toggleBreadcrumbLogging(enabled: Boolean) {
        _breadcrumbLogging.value = enabled
        _statusBanner.value = if (enabled) "GPS breadcrumb logging ON." else "GPS breadcrumb logging paused."
    }

    fun resetPeakNullHold() {
        dspEngine.resetPeakNull()
        _rssiHistory.value = emptyList()
    }

    fun clearBanner() {
        _statusBanner.value = null
        usbManager.clearError()
    }

    fun lockCurrentBearing(): Boolean {
        val gps = _uiState.value.gpsLocation
        val mission = _uiState.value.activeMission ?: return false
        if (gps.latitude == null || gps.longitude == null) {
            _statusBanner.value = "Waiting for GPS lock before saving bearing."
            return false
        }

        val orient = _uiState.value.orientation
        val dsp = _uiState.value.dspMetrics
        val antenna = _uiState.value.antennaType
        val count = _uiState.value.bearings.size + 1
        val hasLiveRf = dsp.hasLiveSignal
        val snr = dsp.snrDb ?: 0f
        val acc = gps.accuracyMeters ?: 10f

        val confidence = when {
            !hasLiveRf -> "Manual"
            orient.isMagneticAnomaly -> "Low"
            snr >= 18f && acc <= 10f -> "High"
            snr >= 10f || acc <= 20f -> "Med"
            else -> "Low"
        }

        val bearing = BearingEntity(
            missionId = mission.id,
            label = "Bearing #$count",
            latitude = gps.latitude,
            longitude = gps.longitude,
            gpsAccuracyM = acc,
            bearingTrueDeg = orient.adjustedBearingDeg,
            magneticDeclinationDeg = orient.declinationDeg,
            antennaOffsetDeg = orient.antennaOffsetDeg,
            rssiDbm = dsp.rssiDbm ?: -120f,
            snrDb = snr,
            beamwidthDeg = antenna.beamwidthDeg,
            isBidirectional = antenna.isBidirectional,
            huntMode = _huntMode.value.name,
            confidenceLabel = confidence
        )

        viewModelScope.launch {
            repository.insertBearing(bearing)
            _statusBanner.value = if (hasLiveRf) {
                "Locked P$count at ${orient.adjustedBearingDeg.toInt()}° True North (${antenna.label})."
            } else {
                "Locked P$count manually (no live RTL-SDR stream) at ${orient.adjustedBearingDeg.toInt()}°."
            }
        }
        vibrateConfirmation()
        return true
    }

    fun createMission(name: String, freqMhz: Double, modulation: String = "NFM") {
        val freqHz = (freqMhz * 1_000_000.0).toLong().coerceIn(SdrConstants.MIN_FREQ_HZ, SdrConstants.MAX_FREQ_HZ)
        val preset = ModulationPreset.entries.firstOrNull { it.code == modulation } ?: ModulationPreset.NFM
        viewModelScope.launch {
            repository.createMission(name, freqHz, preset.code, _antennaType.value.name)
            settingsRepo.updateFrequency(freqHz)
            settingsRepo.updateModulation(preset.code, preset.bandwidthHz)
            usbManager.setFrequencyHz(freqHz)
            dspEngine.resetPeakNull()
            _rssiHistory.value = emptyList()
            lastBreadcrumbLatLon = null
            _statusBanner.value = "Activated \"$name\" at ${String.format("%.3f", freqHz / 1_000_000.0)} MHz."
        }
    }

    fun selectMission(missionId: Long) {
        viewModelScope.launch {
            repository.setActiveMission(missionId)
            val m = _uiState.value.missions.firstOrNull { it.id == missionId }
            if (m != null) {
                val preset = ModulationPreset.entries.firstOrNull { it.code == m.modulation } ?: ModulationPreset.NFM
                settingsRepo.updateFrequency(m.frequencyHz)
                settingsRepo.updateModulation(preset.code, preset.bandwidthHz)
                _antennaType.value = AntennaType.fromStoredName(m.antennaType)
                usbManager.setFrequencyHz(m.frequencyHz)
                dspEngine.resetPeakNull()
                _rssiHistory.value = emptyList()
                lastBreadcrumbLatLon = null
            }
        }
    }

    fun deleteBearing(bearingId: Long) {
        viewModelScope.launch { repository.deleteBearing(bearingId) }
    }

    fun deleteMission(missionId: Long) {
        viewModelScope.launch {
            repository.deleteMission(missionId)
            repository.ensureDefaultMission()
        }
    }

    fun exportActiveMission(context: Context, format: ExportFormat) {
        val mission = _uiState.value.activeMission ?: return
        MissionExporter.exportAndShare(
            context = context,
            mission = mission,
            bearings = _uiState.value.bearings,
            breadcrumbs = _uiState.value.breadcrumbs,
            estimate = _uiState.value.txEstimate,
            format = format
        )
    }

    private fun vibrateConfirmation() {
        val ctx = getApplication<Application>()
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(70)
        }
    }

    override fun onCleared() {
        geigerAudio.stop()
        orientationProvider.stop()
        locationProvider.stopUpdates()
        usbManager.unregisterReceiver()
        usbManager.disconnect()
        super.onCleared()
    }

    private data class MissionBundle(
        val activeMission: MissionEntity?,
        val missions: List<MissionEntity>,
        val bearings: List<BearingEntity>,
        val breadcrumbs: List<BreadcrumbEntity>,
        val allBearings: List<BearingEntity>
    )

    private data class SdrBundle(
        val usbState: UsbConnectionState,
        val lastError: String?,
        val usbSummary: String,
        val settings: SdrSettings,
        val dsp: DspMetrics
    )

    private data class SensorBundle(
        val history: List<RssiHistoryPoint>,
        val orientation: OrientationState,
        val gps: GpsLocationState,
        val antennaType: AntennaType,
        val huntMode: HuntMode
    )

    private data class UiFlags(
        val audioEnabled: Boolean,
        val breadcrumbLogging: Boolean,
        val homeFilter: String,
        val statusBanner: String?
    )
}
