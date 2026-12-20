package com.example

import com.example.sdr.DspEngine
import com.example.sdr.ModulationPreset
import com.example.sdr.SamplingMode
import com.example.sdr.SdrConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class DspEngineTest {

    private fun generateIqTone(
        sampleCount: Int,
        sampleRateHz: Int,
        toneFreqHz: Double,
        amplitude: Double,
        dcOffsetI: Double = 0.0,
        dcOffsetQ: Double = 0.0
    ): ByteArray {
        val out = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val phase = 2.0 * PI * toneFreqHz * i / sampleRateHz
            val fi = (dcOffsetI + amplitude * cos(phase)).coerceIn(-1.0, 1.0)
            val fq = (dcOffsetQ + amplitude * sin(phase)).coerceIn(-1.0, 1.0)
            out[i * 2] = ((fi * 127.5) + 127.5).roundToInt().coerceIn(0, 255).toByte()
            out[i * 2 + 1] = ((fq * 127.5) + 127.5).roundToInt().coerceIn(0, 255).toByte()
        }
        return out
    }

    @Test
    fun nfmStrongCarrierProducesHighSnrAndValidRssi() {
        val engine = DspEngine(SdrConstants.FFT_SIZE)
        val iq = generateIqTone(
            sampleCount = SdrConstants.FFT_SIZE,
            sampleRateHz = 250_000,
            toneFreqHz = 2_000.0,
            amplitude = 0.5,
            dcOffsetI = 0.05
        )
        val metrics = engine.processIqFrame(
            rawIq = iq,
            sampleRateHz = 250_000,
            channelBandwidthHz = ModulationPreset.NFM.bandwidthHz
        )
        assertTrue(metrics.hasLiveSignal)
        assertNotNull(metrics.rssiDbm)
        assertNotNull(metrics.snrDb)
        assertTrue("Expected SNR > 25 dB, got ${metrics.snrDb}", (metrics.snrDb ?: 0f) > 25f)
        assertFalse(metrics.isOverloaded)
    }

    @Test
    fun wfmAt250kSpsComputesRealNoiseFloorAndPositiveSnr() {
        val engine = DspEngine(SdrConstants.FFT_SIZE)
        val iq = generateIqTone(
            sampleCount = SdrConstants.FFT_SIZE,
            sampleRateHz = 250_000,
            toneFreqHz = 35_000.0,
            amplitude = 0.4
        )
        val metrics = engine.processIqFrame(
            rawIq = iq,
            sampleRateHz = 250_000,
            channelBandwidthHz = ModulationPreset.WFM.bandwidthHz
        )
        assertTrue(metrics.hasLiveSignal)
        assertTrue("Expected WFM SNR > 10 dB, got ${metrics.snrDb}", (metrics.snrDb ?: 0f) > 10f)
        assertTrue("Expected spectrum bins populated", metrics.spectrumBins.size == 64)
    }

    @Test
    fun clippedIqTriggersOverloadFlag() {
        val engine = DspEngine(SdrConstants.FFT_SIZE)
        val iq = generateIqTone(
            sampleCount = SdrConstants.FFT_SIZE,
            sampleRateHz = 250_000,
            toneFreqHz = 5_000.0,
            amplitude = 1.6 // Clipped heavily beyond [-1, +1]
        )
        val metrics = engine.processIqFrame(
            rawIq = iq,
            sampleRateHz = 250_000,
            channelBandwidthHz = ModulationPreset.NFM.bandwidthHz
        )
        assertTrue("Expected ADC overload detection", metrics.isOverloaded)
        assertTrue(metrics.overloadPercent > SdrConstants.OVERLOAD_THRESHOLD_PERCENT)
    }

    @Test
    fun autoSamplingModeSwitchesAt30MhzThreshold() {
        assertEquals(SamplingMode.DIRECT_Q, SamplingMode.AUTO.resolveForFrequency(7_050_000L))
        assertEquals(SamplingMode.DIRECT_Q, SamplingMode.AUTO.resolveForFrequency(29_999_999L))
        assertEquals(SamplingMode.QUADRATURE, SamplingMode.AUTO.resolveForFrequency(30_000_000L))
        assertEquals(SamplingMode.QUADRATURE, SamplingMode.AUTO.resolveForFrequency(100_890_000L))
        assertEquals(SamplingMode.DIRECT_I, SamplingMode.DIRECT_I.resolveForFrequency(145_500_000L))
        assertEquals(SamplingMode.QUADRATURE, SamplingMode.QUADRATURE.resolveForFrequency(7_050_000L))
    }
}
