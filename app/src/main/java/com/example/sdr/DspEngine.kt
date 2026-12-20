package com.example.sdr

import java.util.Arrays
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Zero-allocation real-time 1024-point Radix-2 Cooley-Tukey FFT processor with Hanning windowing.
 * Features DC offset removal (suppresses zero-IF LO spike), direct linear channel power integration,
 * median out-of-channel noise floor, SNR (dB), and ADC clipping/overload (>1% samples hitting ±127).
 */
class DspEngine(
    private val fftSize: Int = SdrConstants.FFT_SIZE
) {
    private val hanning = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }
    private val windowGainCorrection: Float = hanning.sum() / fftSize

    private val rawI = FloatArray(fftSize)
    private val rawQ = FloatArray(fftSize)
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val magSq = FloatArray(fftSize)
    private val powerDb = FloatArray(fftSize)
    private val noiseBuf = FloatArray(fftSize)

    @Volatile
    private var peakRssi: Float? = null

    @Volatile
    private var nullRssi: Float? = null

    @Synchronized
    fun resetPeakNull() {
        peakRssi = null
        nullRssi = null
    }

    @Synchronized
    fun processIqFrame(
        rawIq: ByteArray,
        sampleRateHz: Int,
        channelBandwidthHz: Int = SdrConstants.DEFAULT_CHANNEL_BW_HZ,
        calibrationOffsetDb: Float = SdrConstants.DEFAULT_CALIBRATION_OFFSET_DB,
        attenuatorDb: Float = 0f
    ): DspMetrics {
        if (sampleRateHz <= 0 || rawIq.size < fftSize * 2) {
            return DspMetrics()
        }

        // Pass 1: Convert unsigned 8-bit I/Q [0..255] to [-1..+1], check ADC clipping, accumulate DC mean
        var clippedSamples = 0
        var sumI = 0f
        var sumQ = 0f
        for (i in 0 until fftSize) {
            val iByte = rawIq[i * 2].toInt() and 0xFF
            val qByte = rawIq[i * 2 + 1].toInt() and 0xFF
            if (iByte <= 1 || iByte >= 254) clippedSamples++
            if (qByte <= 1 || qByte >= 254) clippedSamples++

            val ni = (iByte - 127.5f) / 127.5f
            val nq = (qByte - 127.5f) / 127.5f
            rawI[i] = ni
            rawQ[i] = nq
            sumI += ni
            sumQ += nq
        }

        val meanI = sumI / fftSize
        val meanQ = sumQ / fftSize
        val overloadPct = (clippedSamples.toFloat() / (fftSize * 2f)) * 100f
        val isOverloaded = overloadPct > SdrConstants.OVERLOAD_THRESHOLD_PERCENT

        // Pass 2: Subtract DC mean (removes RTL-SDR LO leakage spike) & apply Hanning window
        for (i in 0 until fftSize) {
            val w = hanning[i]
            real[i] = (rawI[i] - meanI) * w
            imag[i] = (rawQ[i] - meanQ) * w
        }

        // In-place Radix-2 Cooley-Tukey FFT
        fftInPlace(real, imag)

        // FFT-shift and compute linear magnitude squared + dBFS power spectrum
        val half = fftSize / 2
        val normFactor = fftSize * windowGainCorrection
        val invNormSq = 1.0 / (normFactor.toDouble() * normFactor.toDouble())
        for (k in 0 until fftSize) {
            val shifted = (k + half) % fftSize
            val re = real[shifted].toDouble()
            val im = imag[shifted].toDouble()
            val pLin = (re * re + im * im) * invNormSq
            magSq[k] = pLin.toFloat()
            powerDb[k] = (10.0 * log10(max(pLin, 1e-12))).toFloat()
        }

        val hzPerBin = sampleRateHz.toFloat() / fftSize.toFloat()
        val halfBwBins = max(1, ((channelBandwidthHz / 2f) / hzPerBin).toInt())
        val center = half

        var channelLinearSum = 0.0
        var channelCount = 0
        var noiseCount = 0

        for (k in 0 until fftSize) {
            val dist = abs(k - center)
            if (dist <= halfBwBins) {
                channelLinearSum += magSq[k].toDouble()
                channelCount++
            } else if (dist > halfBwBins * 3) {
                noiseBuf[noiseCount++] = powerDb[k]
            }
        }

        val channelDbfs = if (channelCount > 0) {
            (10.0 * log10(max(channelLinearSum / channelCount, 1e-12))).toFloat()
        } else {
            -120f
        }

        val noiseFloorDbfs = if (noiseCount >= 32) {
            Arrays.sort(noiseBuf, 0, noiseCount)
            noiseBuf[noiseCount / 2] // Median rejects adjacent interferers
        } else {
            // Wideband signals (e.g. WFM 180 kHz @ 250 kSPS) leave few out-of-band bins;
            // use the 20th percentile of the entire spectrum as the real live noise floor.
            System.arraycopy(powerDb, 0, noiseBuf, 0, fftSize)
            Arrays.sort(noiseBuf, 0, fftSize)
            noiseBuf[(fftSize * 0.20f).toInt().coerceIn(0, fftSize - 1)]
        }

        val totalOffset = calibrationOffsetDb + attenuatorDb
        val rssiDbm = (channelDbfs + totalOffset).takeIf { it.isFinite() } ?: -120f
        val noiseFloorDbm = (noiseFloorDbfs + totalOffset).takeIf { it.isFinite() } ?: -120f
        val snrDb = max(0f, rssiDbm - noiseFloorDbm)

        peakRssi = peakRssi?.let { max(it, rssiDbm) } ?: rssiDbm
        nullRssi = nullRssi?.let { min(it, rssiDbm) } ?: rssiDbm

        // Downsample 1024 FFT bins into 64 clean display bins scaled relative to noise floor
        val binGroup = fftSize / 64
        val floorRef = noiseFloorDbfs - 6f
        val preview = List(64) { idx ->
            var maxVal = -140f
            val start = idx * binGroup
            for (j in start until start + binGroup) {
                if (powerDb[j] > maxVal) maxVal = powerDb[j]
            }
            ((maxVal - floorRef) / 60f).coerceIn(0f, 1f)
        }

        return DspMetrics(
            rssiDbm = rssiDbm,
            peakRssiDbm = peakRssi,
            nullRssiDbm = nullRssi,
            noiseFloorDbm = noiseFloorDbm,
            snrDb = snrDb,
            overloadPercent = overloadPct,
            isOverloaded = isOverloaded,
            spectrumBins = preview,
            sampleCount = fftSize,
            timestampMs = System.currentTimeMillis(),
            isDcCorrected = true
        )
    }

    private fun fftInPlace(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wLenRe = cos(angle).toFloat()
            val wLenIm = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                val halfLen = len / 2
                for (k in 0 until halfLen) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + halfLen] * wRe - im[i + k + halfLen] * wIm
                    val vIm = re[i + k + halfLen] * wIm + im[i + k + halfLen] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + halfLen] = uRe - vRe
                    im[i + k + halfLen] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
