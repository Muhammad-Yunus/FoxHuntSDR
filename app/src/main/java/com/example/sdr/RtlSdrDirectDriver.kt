package com.example.sdr

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.util.Log
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin direct USB-OTG driver for Realtek RTL2832U + Rafael Micro R820T/R820T2/R860
 * (RTL-SDR Blog V3, VID 0x0BDA / PID 0x2838) based on the osmocom librtlsdr & tuner_r82xx
 * register specifications. Eliminates the need for an external rtl_tcp server app.
 */
class RtlSdrDirectDriver(
    private val device: UsbDevice,
    private val connection: UsbDeviceConnection
) {
    private var claimedInterface: UsbInterface? = null
    private var bulkInEndpoint: UsbEndpoint? = null

    // Shadow registers for R820T/R820T2 (0x05..0x1f -> indices 0..26)
    private val shadowRegs = R82XX_INIT_ARRAY.copyOf()

    @Volatile
    private var isOpen = false

    @Volatile
    private var currentSampleRateHz: Int = SdrConstants.DEFAULT_SAMPLE_RATE_HZ

    @Volatile
    private var currentFreqHz: Long = SdrConstants.DEFAULT_FREQ_HZ

    @Volatile
    private var currentGainTenthsDb: Int = 280

    @Volatile
    private var currentSamplingMode: SamplingMode = SamplingMode.AUTO

    @Volatile
    private var appliedDirectMode: Int = -1

    data class InitResult(
        val success: Boolean,
        val tunerName: String = "R820T2/R860",
        val chipIdHex: String = "",
        val activeSamplingMode: SamplingMode = SamplingMode.QUADRATURE,
        val errorMessage: String? = null
    )

    @Synchronized
    fun open(
        sampleRateHz: Int,
        freqHz: Long,
        gainDb: Double,
        samplingMode: SamplingMode = SamplingMode.AUTO
    ): InitResult {
        close()

        val usbInterface = findBulkInterface(device)
            ?: return InitResult(false, errorMessage = "No USB bulk-IN interface found on RTL-SDR V3.")
        val endpoint = findBulkInEndpoint(usbInterface)
            ?: return InitResult(false, errorMessage = "No USB bulk-IN endpoint found on interface ${usbInterface.id}.")

        if (!connection.claimInterface(usbInterface, true)) {
            return InitResult(false, errorMessage = "Failed to claim USB interface ${usbInterface.id}.")
        }
        claimedInterface = usbInterface
        bulkInEndpoint = endpoint

        return try {
            // Reset shadow array and sampling mode cache for a clean power-up
            R82XX_INIT_ARRAY.copyInto(shadowRegs)
            appliedDirectMode = -1
            currentSamplingMode = samplingMode

            // 1. Verify dummy USB control write works (wakes RTL2832U controller on OTG hubs)
            val testOk = writeReg(USBB, USB_SYSCTL, 0x09, 1)
            if (!testOk) {
                throw IllegalStateException("USB control transfer failed (USB_SYSCTL). Check OTG cable power.")
            }

            // 2. Initialize RTL2832U baseband & demodulator
            initBaseband()

            // 3. Enable I2C repeater and probe Rafael Micro R820T2 / R860 tuner at 0x34.
            // IMPORTANT: Per osmocom librtlsdr, reg 0x00 returns 0x69 RAW on the wire (do NOT bitRev!).
            setI2cRepeater(true)
            var rawChipId = i2cReadReg(R820T_I2C_ADDR, 0x00)
            if (rawChipId < 0) {
                try { Thread.sleep(15L) } catch (_: InterruptedException) {}
                rawChipId = i2cReadReg(R820T_I2C_ADDR, 0x00)
            }
            val revChipId = if (rawChipId >= 0) bitRev(rawChipId) else -1
            val rawHex = if (rawChipId >= 0) "0x%02X".format(rawChipId) else "N/A"
            val revHex = if (revChipId >= 0) "0x%02X".format(revChipId) else "N/A"
            Log.i(TAG, "Probed RTL-SDR V3 R82xx chip ID on I2C 0x34: raw=$rawHex rev=$revHex")

            val tunerName = if (rawChipId == R820T_CHECK_VAL) {
                "R820T2 / R860"
            } else {
                setI2cRepeater(false)
                throw IllegalStateException(
                    "Expected RTL-SDR V3 tuner R820T2/R860 (0x69) on I2C 0x34, got $rawHex (rev=$revHex)."
                )
            }

            // 4. Initialize R820T2/R860 registers and leave repeater closed
            initR82xx()
            setI2cRepeater(false)

            // 5. Apply sample rate, manual gain (AGC OFF), sampling mode & target frequency
            currentSampleRateHz = sampleRateHz
            currentFreqHz = freqHz.coerceIn(SdrConstants.MIN_FREQ_HZ, SdrConstants.MAX_FREQ_HZ)
            currentGainTenthsDb = (gainDb * 10.0).roundToInt().coerceIn(0, 496)

            setSampleRate(currentSampleRateHz)
            val resolved = currentSamplingMode.resolveForFrequency(currentFreqHz)
            applySamplingHardware(resolved.code, currentFreqHz)
            if (resolved == SamplingMode.QUADRATURE) {
                setManualGain(currentGainTenthsDb)
            }
            setFrequency(currentFreqHz)
            resetBuffer()

            isOpen = true
            InitResult(
                success = true,
                tunerName = tunerName,
                chipIdHex = rawHex,
                activeSamplingMode = resolved
            )
        } catch (e: Exception) {
            Log.e(TAG, "RTL-SDR V3 direct USB init failed", e)
            close()
            InitResult(false, errorMessage = e.message ?: "USB-OTG initialization error")
        }
    }

    @Synchronized
    fun setSampleRate(sampRateHz: Int): Boolean {
        val rate = sampRateHz.coerceIn(225_001, 3_200_000)
        val rsampRatio = ((RTL_XTAL_HZ.toLong() shl 22) / rate.toLong()) and 0x0FFFFFFCL
        val high = ((rsampRatio shr 16) and 0xFFFFL).toInt()
        val low = (rsampRatio and 0xFFFFL).toInt()

        var ok = true
        ok = demodWriteReg(1, 0x9F, high, 2) && ok
        ok = demodWriteReg(1, 0xA1, low, 2) && ok
        // Soft-reset demod to apply new resampler ratio
        ok = demodWriteReg(1, 0x01, 0x14, 1) && ok
        ok = demodWriteReg(1, 0x01, 0x10, 1) && ok

        if (ok) {
            currentSampleRateHz = rate
            // Keep R820T2 IF filter updated when in quadrature mode
            if (isOpen && appliedDirectMode == 0) {
                setI2cRepeater(true)
                runCatching { r82xxSetBandwidth(rate) }
                setI2cRepeater(false)
            }
        }
        return ok
    }

    @Synchronized
    fun setSamplingMode(mode: SamplingMode): Boolean {
        currentSamplingMode = mode
        if (!isOpen) return true
        val resolved = mode.resolveForFrequency(currentFreqHz)
        val ok = applySamplingHardware(resolved.code, currentFreqHz)
        val tuned = setFrequency(currentFreqHz)
        resetBuffer()
        return ok && tuned
    }

    fun getResolvedSamplingMode(freqHz: Long = currentFreqHz): SamplingMode {
        return currentSamplingMode.resolveForFrequency(freqHz)
    }

    @Synchronized
    fun setFrequency(freqHz: Long): Boolean {
        val clamped = freqHz.coerceIn(SdrConstants.MIN_FREQ_HZ, SdrConstants.MAX_FREQ_HZ)
        val resolved = currentSamplingMode.resolveForFrequency(clamped)
        if (appliedDirectMode != resolved.code) {
            applySamplingHardware(resolved.code, clamped)
            resetBuffer()
        }

        return if (resolved != SamplingMode.QUADRATURE) {
            // Direct sampling (I or Q branch): tune RTL2832U internal DDC (Nyquist-folded modulo 28.8 MHz)
            val foldedFreqHz = clamped % RTL_XTAL_HZ.toLong()
            val ok = setIfFreq(foldedFreqHz)
            if (ok) currentFreqHz = clamped
            ok
        } else {
            // Quadrature mode: tune R820T2/R860 low-IF mixer (high-side LO = rf + 3.57 MHz)
            val loFreq = clamped + R82XX_IF_FREQ_HZ
            setI2cRepeater(true)
            try {
                val muxOk = r82xxSetMux(loFreq)
                val pllLocked = r82xxSetPll(loFreq)
                if (muxOk) currentFreqHz = clamped
                if (!pllLocked) {
                    Log.w(TAG, "R820T2 PLL lock bit not set at ${clamped / 1_000_000.0} MHz")
                }
                muxOk
            } finally {
                setI2cRepeater(false)
            }
        }
    }

    @Synchronized
    fun setManualGain(gainTenthsDb: Int): Boolean {
        val clamped = gainTenthsDb.coerceIn(0, 496)
        currentGainTenthsDb = clamped
        // Skip R820T2 gain writes while tuner is bypassed in direct sampling mode
        if (appliedDirectMode > 0) {
            return demodWriteReg(0, 0x19, 0x05, 1)
        }
        setI2cRepeater(true)
        return try {
            // Force AGC OFF: LNA manual (reg 0x05 bit 4 = 1), Mixer manual (reg 0x07 bit 4 = 0)
            var ok = r82xxWriteMask(0x05, 0x10, 0x10)
            ok = r82xxWriteMask(0x07, 0x00, 0x10) && ok
            // Fixed VGA gain (16.3 dB) per osmocom librtlsdr
            ok = r82xxWriteMask(0x0C, 0x0B, 0x9F) && ok

            var totalGain = 0
            var lnaIndex = 0
            var mixIndex = 0
            for (i in 0 until 15) {
                if (totalGain >= clamped) break
                totalGain += R82XX_LNA_GAIN_STEPS[++lnaIndex]
                if (totalGain >= clamped) break
                totalGain += R82XX_MIXER_GAIN_STEPS[++mixIndex]
            }

            // Set LNA gain (reg 0x05 low nibble)
            ok = r82xxWriteMask(0x05, lnaIndex and 0x0F, 0x0F) && ok
            // Set Mixer gain (reg 0x07 low nibble)
            ok = r82xxWriteMask(0x07, mixIndex and 0x0F, 0x0F) && ok
            // Ensure RTL2832U digital AGC stays disabled (SDR mode)
            ok = demodWriteReg(0, 0x19, 0x05, 1) && ok
            ok
        } finally {
            setI2cRepeater(false)
        }
    }

    /**
     * Exact osmocom rtlsdr_set_direct_sampling register sequence for RTL-SDR Blog V3:
     *  - mode 0 (QUADRATURE): Wake R820T2, enable 3.57 MHz low-IF + spectrum inversion, I-ADC (0x80)
     *  - mode 1 (DIRECT_I):   Standby R820T2, disable zero-IF/inversion, I-ADC (0x80), DDC tuning
     *  - mode 2 (DIRECT_Q):   Standby R820T2, disable zero-IF/inversion, Q-ADC (0x90 — V3 HF path), DDC tuning
     */
    private fun applySamplingHardware(directMode: Int, freqHz: Long): Boolean {
        val ok: Boolean
        if (directMode == 0) {
            setI2cRepeater(true)
            runCatching { r82xxWriteMask(0x06, 0x00, 0x40) } // Wake R820T2/R860
            setI2cRepeater(false)

            var r = demodWriteReg(1, 0xB1, 0x1B, 1) // Disable zero-IF mode (R820T2 low-IF)
            r = demodWriteReg(1, 0x15, 0x01, 1) && r // Enable spectrum inversion (high-side LO)
            r = demodWriteReg(0, 0x08, 0x4D, 1) && r // In-phase ADC path
            r = demodWriteReg(0, 0x06, 0x80, 1) && r // Select I-ADC input
            r = demodWriteReg(0, 0x19, 0x05, 1) && r // SDR mode, digital AGC OFF
            r = setIfFreq(R82XX_IF_FREQ_HZ) && r
            appliedDirectMode = 0
            setManualGain(currentGainTenthsDb)
            ok = r
            Log.i(TAG, "Switched RTL-SDR V3 to QUADRATURE (R820T2 low-IF 3.57 MHz) for ${freqHz / 1_000_000.0} MHz")
        } else {
            val adcRegVal = if (directMode == 2) 0x90 else 0x80
            setI2cRepeater(true)
            runCatching { r82xxWriteMask(0x06, 0x40, 0x40) } // Standby R820T2/R860
            setI2cRepeater(false)

            var r = demodWriteReg(1, 0xB1, 0x1A, 1) // Disable zero-IF mode for direct sampling
            r = demodWriteReg(1, 0x15, 0x00, 1) && r // Disable spectrum inversion
            r = demodWriteReg(0, 0x08, 0x4D, 1) && r // Single ADC input path
            r = demodWriteReg(0, 0x06, adcRegVal, 1) && r // 0x90 = Q-branch (V3 HF), 0x80 = I-branch
            r = demodWriteReg(0, 0x19, 0x05, 1) && r // SDR mode, digital AGC OFF
            r = setIfFreq(freqHz % RTL_XTAL_HZ.toLong()) && r
            appliedDirectMode = directMode
            ok = r
            val branch = if (directMode == 2) "Q-BRANCH (V3 HF)" else "I-BRANCH"
            Log.i(TAG, "Switched RTL-SDR V3 to DIRECT SAMPLING $branch for ${freqHz / 1_000_000.0} MHz")
        }
        return ok
    }

    @Synchronized
    fun resetBuffer(): Boolean {
        val ok1 = writeReg(USBB, USB_EPA_CTL, 0x1002, 2)
        val ok2 = writeReg(USBB, USB_EPA_CTL, 0x0000, 2)
        return ok1 && ok2
    }

    /**
     * Reads raw unsigned 8-bit interleaved I/Q bytes directly from the USB bulk-IN endpoint.
     * Note: Must NOT be @Synchronized with open/close to allow concurrent streaming and tuning,
     * only the control transfers serialize on `this`.
     */
    fun readIqBulk(buffer: ByteArray, length: Int = buffer.size, timeoutMs: Int = 1_500): Int {
        val ep = bulkInEndpoint ?: return -1
        if (!isOpen) return -1
        return connection.bulkTransfer(ep, buffer, length, timeoutMs)
    }

    @Synchronized
    fun close() {
        isOpen = false
        appliedDirectMode = -1
        claimedInterface?.let { intf ->
            runCatching { connection.releaseInterface(intf) }
        }
        claimedInterface = null
        bulkInEndpoint = null
    }

    // ---- RTL2832U Baseband & Register Initialization (osmocom librtlsdr.c) ----

    private fun initBaseband() {
        // Initialize USB endpoints
        writeReg(USBB, USB_SYSCTL, 0x09, 1)
        writeReg(USBB, USB_EPA_MAXPKT, 0x0002, 2)
        writeReg(USBB, USB_EPA_CTL, 0x1002, 2)

        // Power on demodulator
        writeReg(SYSB, DEMOD_CTL_1, 0x22, 1)
        writeReg(SYSB, DEMOD_CTL, 0xE8, 1)

        // Reset demod (bit 3, soft_rst)
        demodWriteReg(1, 0x01, 0x14, 1)
        demodWriteReg(1, 0x01, 0x10, 1)

        // Disable spectrum inversion & adjacent channel rejection
        demodWriteReg(1, 0x15, 0x00, 1)
        demodWriteReg(1, 0x16, 0x0000, 2)

        // Clear DDC shift and IF frequency registers
        for (i in 0..5) {
            demodWriteReg(1, 0x16 + i, 0x00, 1)
        }

        // Write default 16-tap anti-aliasing FIR filter (packed into 20 bytes)
        setDefaultFir()

        // Enable SDR mode, disable DAGC (bit 5)
        demodWriteReg(0, 0x19, 0x05, 1)

        // Init FSM state-holding registers
        demodWriteReg(1, 0x93, 0xF0, 1)
        demodWriteReg(1, 0x94, 0x0F, 1)
        demodWriteReg(1, 0x95, 0x00, 1)

        // Disable zero-IF mode & enable DC filter
        demodWriteReg(1, 0xB1, 0x1B, 1)
        demodWriteReg(0, 0x08, 0x4D, 1)

        // Only enable in-phase ADC input (R820T2 outputs real IF)
        demodWriteReg(0, 0x06, 0x80, 1)

        // Apply default testmode off (normal I/Q)
        demodWriteReg(0, 0x19, 0x05, 1)
    }

    private fun setDefaultFir() {
        val fir = ByteArray(20)
        // First 8 coefficients: 8-bit signed
        for (i in 0 until 8) {
            fir[i] = FIR_DEFAULT[i].coerceIn(-128, 127).toByte()
        }
        // Next 8 coefficients: 12-bit signed packed pairwise into 12 bytes
        for (i in 0 until 8 step 2) {
            val val0 = FIR_DEFAULT[8 + i].coerceIn(-2048, 2047)
            val val1 = FIR_DEFAULT[8 + i + 1].coerceIn(-2048, 2047)
            val offset = 8 + (i * 3) / 2
            fir[offset] = (val0 shr 4).toByte()
            fir[offset + 1] = (((val0 and 0x0F) shl 4) or ((val1 shr 8) and 0x0F)).toByte()
            fir[offset + 2] = (val1 and 0xFF).toByte()
        }
        for (i in fir.indices) {
            demodWriteReg(1, 0x1C + i, fir[i].toInt() and 0xFF, 1)
        }
    }

    private fun setIfFreq(freqHz: Long): Boolean {
        val ifFreq = (((freqHz * (1L shl 22)) / RTL_XTAL_HZ.toLong()) * -1L).toInt()
        var ok = demodWriteReg(1, 0x19, (ifFreq shr 16) and 0x3F, 1)
        ok = demodWriteReg(1, 0x1A, (ifFreq shr 8) and 0xFF, 1) && ok
        ok = demodWriteReg(1, 0x1B, ifFreq and 0xFF, 1) && ok
        return ok
    }

    private fun setI2cRepeater(on: Boolean): Boolean {
        return demodWriteReg(1, 0x01, if (on) 0x18 else 0x10, 1)
    }

    // ---- Rafael Micro R820T/R820T2 Initialization & Tuning (osmocom tuner_r82xx.c) ----

    private fun initR82xx() {
        // Write baseline shadow registers 0x05..0x1F in 7-byte chunks (RTL2832U I2C limit)
        r82xxWriteBlock(REG_SHADOW_START, shadowRegs, 0, shadowRegs.size)

        // Configure standard 6 MHz low-IF path (3.57 MHz IF output for RTL2832U)
        r82xxWriteMask(0x0C, 0x00, 0x0F) // Clear VGA gain bits temporarily
        r82xxWriteMask(0x0A, 0x10, 0x1F) // IF filter BW baseline
        r82xxWriteMask(0x0B, 0x6B, 0xFF) // High-pass corner + filter bw
        r82xxWriteMask(0x0F, 0x00, 0x04) // Filter BW extension bit
        r82xxWriteMask(0x10, 0x00, 0x03) // Xtal cap = 0 pF for TCXO (RTL-SDR Blog V3!)
        r82xxWriteMask(0x18, 0x40, 0xC0) // Image rejection / ring PLL default
        r82xxWriteMask(0x19, 0x00, 0x30) // Calibration mode off
        r82xxWriteMask(0x1D, 0x00, 0x38) // Output buffer & AGC clock default
        r82xxWriteMask(0x17, 0x08, 0x08) // Open drain initial

        // Ensure AGC clock & normal power state
        r82xxWriteMask(0x06, 0x00, 0x40) // Normal power (not standby)
        r82xxWriteMask(0x05, 0x00, 0x20) // LNA loop-through OFF
        r82xxWriteMask(0x07, 0x00, 0x80) // Mixer normal
        r82xxWriteMask(0x13, 0x00, 0x30) // Normal clock mode
        r82xxWriteMask(0x0C, 0x0B, 0x9F) // Fixed VGA gain 16.3 dB
    }

    private fun r82xxSetBandwidth(sampleRateHz: Int) {
        // Keep R820T2 IF filter centered cleanly over 3.57 MHz low-IF (matches osmocom default)
        // Narrowing below 6 MHz without shifting IF_FREQ can attenuate the 3.57 MHz carrier.
        val reg0b = if (sampleRateHz <= 512_000) 0x6B else 0x8B
        r82xxWriteMask(0x0A, 0x10, 0x1F)
        r82xxWriteMask(0x0B, reg0b, 0xEF)
    }

    private fun r82xxSetMux(loFreqHz: Long): Boolean {
        val freqMhz = (loFreqHz / 1_000_000L).toInt()
        val range = R82XX_FREQ_RANGES.lastOrNull { freqMhz >= it.freqMhz } ?: R82XX_FREQ_RANGES.first()

        var ok = r82xxWriteMask(0x17, range.openD, 0x08)
        ok = r82xxWriteMask(0x1A, range.rfMuxPloy, 0xC3) && ok
        ok = r82xxWriteMask(0x1B, range.tfC, 0xFF) && ok
        // Xtal cap = 0 pF works cleanly for RTL-SDR V3 1-ppm TCXO
        ok = r82xxWriteMask(0x10, 0x00, 0x0B) && ok
        return ok
    }

    private fun r82xxSetPll(loFreqHz: Long): Boolean {
        // Calculate divider (mix_div = 2, 4, 8, 16, 32, 64) so VCO lands in 1.77–3.54 GHz
        val refFreq = RTL_XTAL_HZ.toLong()
        val twoRef = 2L * refFreq
        var mixDiv = 2
        var divNum = 0
        while (mixDiv <= 64) {
            if ((loFreqHz * mixDiv) in VCO_MIN_HZ until VCO_MAX_HZ) {
                break
            }
            mixDiv = mixDiv shl 1
            divNum++
        }
        if (mixDiv > 64) {
            mixDiv = 64
            divNum = 5
        }

        // Write divider selection to reg 0x10 (bits 7:5)
        r82xxWriteMask(0x10, (divNum shl 5) and 0xE0, 0xE0)

        // Set PLL reference divider / VCO fine & power registers
        r82xxWriteMask(0x12, 0x80, 0xE0) // VCO fine current

        val vcoFreq = loFreqHz * mixDiv
        val nint = (vcoFreq / twoRef).toInt()
        val vcoFra = vcoFreq - (twoRef * nint.toLong())

        // Split nint into ni and si per R820T2 spec: nint = 4 * ni + si + 13
        val ni = ((nint - 13) / 4).coerceIn(0, 63)
        val si = ((nint - 13) % 4).coerceIn(0, 3)

        // Fractional-N Sigma-Delta Modulator (16-bit)
        val sdm = ((vcoFra * 65_536L) / twoRef).toInt().coerceIn(0, 65_535)
        val reg14 = (ni and 0x3F) or ((si and 0x03) shl 6)

        // Enable SDM if fractional part != 0
        r82xxWriteMask(0x12, if (sdm == 0) 0x08 else 0x00, 0x08)

        r82xxWriteMask(0x14, reg14, 0xFF)
        r82xxWriteMask(0x15, sdm and 0xFF, 0xFF)
        r82xxWriteMask(0x16, (sdm shr 8) and 0xFF, 0xFF)

        // Check PLL lock bit (reg 0x02 bit 0x40 after bit-reversal)
        for (attempt in 0 until 4) {
            try { Thread.sleep(10L) } catch (_: InterruptedException) { break }
            val raw = i2cReadReg(R820T_I2C_ADDR, 0x02)
            if (raw >= 0) {
                val status = bitRev(raw)
                if ((status and 0x40) != 0) {
                    return true
                }
            }
            // Retry bump VCO current slightly on second miss
            if (attempt == 1) {
                r82xxWriteMask(0x12, 0x60, 0xE0)
            }
        }
        return false
    }

    private fun r82xxWriteMask(reg: Int, value: Int, mask: Int): Boolean {
        val idx = reg - REG_SHADOW_START
        if (idx !in shadowRegs.indices) return false
        val oldVal = shadowRegs[idx].toInt() and 0xFF
        val newVal = (oldVal and mask.inv()) or (value and mask)
        shadowRegs[idx] = newVal.toByte()
        return i2cWrite(R820T_I2C_ADDR, byteArrayOf(reg.toByte(), newVal.toByte()))
    }

    private fun r82xxWriteBlock(startReg: Int, data: ByteArray, offset: Int, len: Int): Boolean {
        var pos = 0
        while (pos < len) {
            val chunkLen = minOf(MAX_I2C_CHUNK, len - pos)
            val payload = ByteArray(chunkLen + 1)
            payload[0] = (startReg + pos).toByte()
            System.arraycopy(data, offset + pos, payload, 1, chunkLen)
            if (!i2cWrite(R820T_I2C_ADDR, payload)) return false
            pos += chunkLen
        }
        return true
    }

    // ---- Low-Level RTL2832U USB Control Transfers ----

    private fun writeReg(block: Int, addr: Int, value: Int, len: Int): Boolean {
        val data = ByteArray(len)
        // Osmocom librtlsdr sends 16-bit USB register values in big-endian byte order
        if (len == 1) {
            data[0] = (value and 0xFF).toByte()
        } else {
            data[0] = ((value shr 8) and 0xFF).toByte()
            data[1] = (value and 0xFF).toByte()
        }
        val index = (block shl 8) or 0x10
        val rc = connection.controlTransfer(CTRL_OUT, 0, addr, index, data, len, USB_TIMEOUT_MS)
        return rc >= 0
    }

    private fun demodWriteReg(page: Int, addr: Int, value: Int, len: Int): Boolean {
        val data = ByteArray(len)
        if (len == 1) {
            data[0] = (value and 0xFF).toByte()
        } else {
            data[0] = ((value shr 8) and 0xFF).toByte()
            data[1] = (value and 0xFF).toByte()
        }
        val wValue = (addr shl 8) or 0x20
        val index = 0x10 or page
        val rc = connection.controlTransfer(CTRL_OUT, 0, wValue, index, data, len, USB_TIMEOUT_MS)
        // Standard librtlsdr dummy read latches demod write cleanly
        val dummy = ByteArray(1)
        connection.controlTransfer(CTRL_IN, 0, (0x01 shl 8) or 0x20, 0x0A, dummy, 1, USB_TIMEOUT_MS)
        return rc >= 0
    }

    private fun i2cWrite(i2cAddr: Int, data: ByteArray): Boolean {
        val index = (IICB shl 8) or 0x10
        val rc = connection.controlTransfer(CTRL_OUT, 0, i2cAddr, index, data, data.size, USB_TIMEOUT_MS)
        return rc >= 0
    }

    private fun i2cReadReg(i2cAddr: Int, reg: Int): Int {
        val regBuf = byteArrayOf(reg.toByte())
        val writeIndex = (IICB shl 8) or 0x10
        val wr = connection.controlTransfer(CTRL_OUT, 0, i2cAddr, writeIndex, regBuf, 1, USB_TIMEOUT_MS)
        if (wr < 0) return -1
        val readBuf = ByteArray(reg + 1)
        val readIndex = IICB shl 8
        val rd = connection.controlTransfer(CTRL_IN, 0, i2cAddr, readIndex, readBuf, readBuf.size, USB_TIMEOUT_MS)
        return if (rd > reg) readBuf[reg].toInt() and 0xFF else -1
    }

    private fun findBulkInterface(dev: UsbDevice): UsbInterface? {
        for (i in 0 until dev.interfaceCount) {
            val intf = dev.getInterface(i)
            if (findBulkInEndpoint(intf) != null) return intf
        }
        return null
    }

    private fun findBulkInEndpoint(intf: UsbInterface): UsbEndpoint? {
        for (i in 0 until intf.endpointCount) {
            val ep = intf.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK && ep.direction == UsbConstants.USB_DIR_IN) {
                return ep
            }
        }
        return null
    }

    private fun bitRev(value: Int): Int {
        val b = value and 0xFF
        return (BIT_LUT[b and 0x0F] shl 4) or BIT_LUT[b shr 4]
    }

    private data class FreqRange(
        val freqMhz: Int,
        val openD: Int,
        val rfMuxPloy: Int,
        val tfC: Int
    )

    companion object {
        private const val TAG = "RtlSdrDirectDriver"

        // USB Control Request Types
        private const val CTRL_IN = 0xC0
        private const val CTRL_OUT = 0x40
        private const val USB_TIMEOUT_MS = 1_000
        private const val MAX_I2C_CHUNK = 7

        // RTL2832U register blocks
        private const val DEMODB = 0
        private const val USBB = 1
        private const val SYSB = 2
        private const val IICB = 6

        // RTL2832U USB & SYS registers
        private const val USB_SYSCTL = 0x2000
        private const val USB_EPA_CTL = 0x2148
        private const val USB_EPA_MAXPKT = 0x2158
        private const val DEMOD_CTL = 0x3000
        private const val DEMOD_CTL_1 = 0x300B

        // Clock & IF constants (RTL-SDR Blog V3 28.8 MHz TCXO + R820T2/R860 3.57 MHz IF)
        private const val RTL_XTAL_HZ = 28_800_000
        private const val R820T_I2C_ADDR = 0x34
        private const val R820T_CHECK_VAL = 0x69
        private const val REG_SHADOW_START = 0x05
        private const val R82XX_IF_FREQ_HZ = 3_570_000L
        private const val VCO_MIN_HZ = 1_770_000_000L
        private const val VCO_MAX_HZ = 3_540_000_000L

        private val BIT_LUT = intArrayOf(
            0x0, 0x8, 0x4, 0xC, 0x2, 0xA, 0x6, 0xE,
            0x1, 0x9, 0x5, 0xD, 0x3, 0xB, 0x7, 0xF
        )

        // Default 16-tap symmetric anti-aliasing FIR coefficients (osmocom librtlsdr.c)
        private val FIR_DEFAULT = intArrayOf(
            -54, -36, -41, -40, -32, -14, 14, 53,
            101, 156, 215, 273, 327, 372, 404, 421
        )

        // Verbatim osmocom tuner_r82xx.c init shadow registers (0x05..0x1F)
        private val R82XX_INIT_ARRAY = byteArrayOf(
            0x83.toByte(), 0x32.toByte(), 0x75.toByte(),               // 0x05..0x07
            0xC0.toByte(), 0x40.toByte(), 0xD6.toByte(), 0x6C.toByte(), // 0x08..0x0B
            0xF5.toByte(), 0x63.toByte(), 0x75.toByte(), 0x68.toByte(), // 0x0C..0x0F
            0x6C.toByte(), 0x83.toByte(), 0x80.toByte(), 0x00.toByte(), // 0x10..0x13
            0x0F.toByte(), 0x00.toByte(), 0xC0.toByte(), 0x30.toByte(), // 0x14..0x17
            0x48.toByte(), 0xCC.toByte(), 0x60.toByte(), 0x00.toByte(), // 0x18..0x1B
            0x54.toByte(), 0xAE.toByte(), 0x4A.toByte(), 0xC0.toByte()  // 0x1C..0x1F
        )

        // Verbatim osmocom tuner_r82xx.c gain step tables (in tenths of a dB)
        private val R82XX_LNA_GAIN_STEPS = intArrayOf(
            0, 9, 13, 40, 38, 13, 31, 22, 26, 31, 26, 14, 19, 5, 35, 13
        )
        private val R82XX_MIXER_GAIN_STEPS = intArrayOf(
            0, 5, 10, 10, 19, 9, 10, 25, 17, 10, 8, 16, 13, 6, 3, -8
        )

        // Tracking filter / mux band table covering 0–1766 MHz (osmocom tuner_r82xx.c)
        private val R82XX_FREQ_RANGES = listOf(
            FreqRange(0,   0x08, 0x02, 0xDF),
            FreqRange(50,  0x08, 0x02, 0xBE),
            FreqRange(55,  0x08, 0x02, 0x8B),
            FreqRange(60,  0x08, 0x02, 0x7B),
            FreqRange(65,  0x08, 0x02, 0x69),
            FreqRange(70,  0x08, 0x02, 0x58),
            FreqRange(75,  0x00, 0x02, 0x44),
            FreqRange(80,  0x00, 0x02, 0x44),
            FreqRange(90,  0x00, 0x02, 0x34),
            FreqRange(100, 0x00, 0x02, 0x34),
            FreqRange(110, 0x00, 0x02, 0x24),
            FreqRange(120, 0x00, 0x02, 0x24),
            FreqRange(140, 0x00, 0x02, 0x14),
            FreqRange(180, 0x00, 0x02, 0x13),
            FreqRange(220, 0x00, 0x02, 0x13),
            FreqRange(250, 0x00, 0x02, 0x11),
            FreqRange(280, 0x00, 0x02, 0x00),
            FreqRange(310, 0x00, 0x41, 0x00),
            FreqRange(450, 0x00, 0x41, 0x00),
            FreqRange(588, 0x00, 0x40, 0x00),
            FreqRange(650, 0x00, 0x40, 0x00)
        )
    }
}
