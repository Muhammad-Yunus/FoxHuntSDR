package com.example.sdr

sealed interface UsbConnectionState {
    data object Disconnected : UsbConnectionState
    data class PermissionRequired(val deviceName: String, val vendorId: Int, val productId: Int) : UsbConnectionState
    data class UsbClaimedPendingStream(
        val deviceName: String,
        val vendorId: Int,
        val productId: Int,
        val fileDescriptor: Int
    ) : UsbConnectionState
    data class Connecting(val transport: String) : UsbConnectionState
    data class Connected(
        val transport: String,
        val deviceName: String,
        val sampleRateHz: Int,
        val tunerGainDb: Double,
        val agcDisabled: Boolean = true,
        val fileDescriptor: Int? = null,
        val isStreamingIq: Boolean = false,
        val activeSamplingMode: SamplingMode = SamplingMode.QUADRATURE
    ) : UsbConnectionState
    data class Error(val message: String) : UsbConnectionState
}

/**
 * Distinct RF direction-finding antenna topologies.
 * - YAGI_3EL: Unidirectional forward lobe (single bearing wedge).
 * - DIPOLE_LOOP: Bidirectional figure-8 pattern (180° front/back ambiguity shown as dashed line).
 */
enum class AntennaType(
    val label: String,
    val shortSpec: String,
    val beamwidthDeg: Float,
    val isBidirectional: Boolean
) {
    YAGI_3EL("Yagi 3-El", "Directional • 45°", 45f, false),
    DIPOLE_LOOP("Dipole / Loop", "Bidir 180° • 30°", 30f, true);

    companion object {
        fun fromStoredName(name: String?): AntennaType {
            return when (name) {
                DIPOLE_LOOP.name -> DIPOLE_LOOP
                else -> YAGI_3EL
            }
        }
    }
}

enum class ModulationPreset(val code: String, val bandwidthHz: Int, val displayLabel: String) {
    NFM("NFM", 12_500, "NFM 12.5k"),
    AM("AM", 10_000, "AM 10k"),
    CW("CW", 2_500, "CW 2.5k"),
    WFM("WFM", 180_000, "WFM 180k")
}

enum class HuntMode {
    PEAK,
    NULL
}

/**
 * RTL-SDR Blog V3 sampling architecture selector.
 * - AUTO: Dynamically uses Q-branch direct sampling below 30 MHz and R820T2 quadrature sampling at >= 30 MHz.
 * - QUADRATURE: Always routes RF through R820T2/R860 low-IF mixer (3.57 MHz IF).
 * - DIRECT_I: Bypasses tuner, feeds RTL2832U I-ADC directly.
 * - DIRECT_Q: Bypasses tuner, feeds RTL2832U Q-ADC directly (RTL-SDR Blog V3 internal HF path).
 */
enum class SamplingMode(
    val code: Int,
    val label: String,
    val shortLabel: String
) {
    AUTO(-1, "Auto (<30M Q / ≥30M Quad)", "Auto"),
    QUADRATURE(0, "Quadrature (R820T2)", "Quad"),
    DIRECT_I(1, "Direct I-Branch", "Dir-I"),
    DIRECT_Q(2, "Direct Q-Branch (V3 HF)", "Dir-Q");

    fun resolveForFrequency(freqHz: Long): SamplingMode {
        if (this != AUTO) return this
        return if (freqHz < SdrConstants.DIRECT_SAMPLING_THRESHOLD_HZ) DIRECT_Q else QUADRATURE
    }

    companion object {
        fun fromStoredName(name: String?): SamplingMode {
            return entries.firstOrNull { it.name == name } ?: AUTO
        }
    }
}

data class DspMetrics(
    val rssiDbm: Float? = null,
    val peakRssiDbm: Float? = null,
    val nullRssiDbm: Float? = null,
    val noiseFloorDbm: Float? = null,
    val snrDb: Float? = null,
    val overloadPercent: Float = 0f,
    val isOverloaded: Boolean = false,
    val spectrumBins: List<Float> = emptyList(),
    val sampleCount: Int = 0,
    val timestampMs: Long = 0L,
    val isDcCorrected: Boolean = true
) {
    val hasLiveSignal: Boolean get() = rssiDbm != null && sampleCount > 0
}

data class RssiHistoryPoint(
    val rssiDbm: Float,
    val snrDb: Float,
    val timestampMs: Long
)

object SdrConstants {
    // Realtek RTL2832U / RTL-SDR Blog V3 IDs
    const val RTL_SDR_VENDOR_ID = 0x0BDA // 3034
    const val RTL_SDR_V3_PRODUCT_ID = 0x2838 // 10296

    // RTL-SDR Blog V3 tuning range: 500 kHz (Q-branch direct sampling) to 1766 MHz (R820T2/R860)
    const val MIN_FREQ_HZ = 500_000L
    const val DIRECT_SAMPLING_THRESHOLD_HZ = 30_000_000L
    const val MAX_FREQ_HZ = 1_766_000_000L

    // Strictly RTL-SDR Blog V3 (RTL2832U + R820T2/R860, 28.8 MHz TCXO, internal HF Q-branch)
    val SUPPORTED_USB_IDS: Set<Pair<Int, Int>> = setOf(
        RTL_SDR_VENDOR_ID to RTL_SDR_V3_PRODUCT_ID
    )

    // Standard R820T2 / RTL-SDR Blog V3 manual tuner gain steps (dB)
    val R820T2_GAINS_DB: List<Double> = listOf(
        0.0, 0.9, 1.4, 2.7, 3.7, 7.7, 8.7, 12.5, 14.4, 15.7,
        16.6, 19.7, 20.7, 22.9, 25.4, 28.0, 29.7, 32.8, 33.8,
        36.4, 37.2, 38.6, 40.2, 42.1, 43.4, 43.9, 44.5, 48.0, 49.6
    )

    val ATTENUATOR_STEPS_DB: List<Float> = listOf(0f, 3f, 6f, 10f, 20f)

    val SAMPLE_RATES_HZ: List<Int> = listOf(
        250_000,
        512_000,
        1_024_000
    )

    const val DEFAULT_FREQ_HZ = 145_500_000L
    const val DEFAULT_SAMPLE_RATE_HZ = 250_000
    const val DEFAULT_CHANNEL_BW_HZ = 12_500
    const val DEFAULT_CALIBRATION_OFFSET_DB = -30.0f
    const val DEFAULT_RTL_TCP_HOST = "127.0.0.1"
    const val DEFAULT_RTL_TCP_PORT = 1234
    const val FFT_SIZE = 1024
    const val OVERLOAD_THRESHOLD_PERCENT = 1.0f
}
