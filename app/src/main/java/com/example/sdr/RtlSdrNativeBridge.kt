package com.example.sdr

/**
 * JNI bridge to native librtlsdr_jni wrapping librtlsdr + libusb via an Android USB-OTG
 * raw file descriptor. Loads gracefully when prebuilt native .so binaries are absent so
 * the app can fall back cleanly to the real rtl_tcp binary socket client.
 */
object RtlSdrNativeBridge {
    val isNativeLibraryLoaded: Boolean = try {
        System.loadLibrary("rtlsdr_jni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun nativeOpenFd(fd: Int, sampleRateHz: Int, centerFreqHz: Long): Int
    external fun nativeSetFrequency(freqHz: Long): Int
    external fun nativeSetSampleRate(sampleRateHz: Int): Int
    external fun nativeSetManualGainMode(manual: Boolean): Int
    external fun nativeSetTunerGain(gainTenthsDb: Int): Int
    external fun nativeGetTunerGains(): IntArray
    external fun nativeReadSync(buffer: ByteArray, length: Int): Int
    external fun nativeClose()

    fun getAvailableGainsDb(): List<Double> {
        if (!isNativeLibraryLoaded) return SdrConstants.R820T2_GAINS_DB
        return try {
            val raw = nativeGetTunerGains()
            if (raw.isEmpty()) SdrConstants.R820T2_GAINS_DB else raw.map { it / 10.0 }
        } catch (_: UnsatisfiedLinkError) {
            SdrConstants.R820T2_GAINS_DB
        }
    }
}
