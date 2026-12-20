package com.example.sdr

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Fault-tolerant RTL-SDR V3 USB-OTG host manager and rtl_tcp binary protocol client.
 * Never generates mock or simulated I/Q samples.
 */
class RtlSdrUsbManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val permissionAction = "${context.packageName}.USB_PERMISSION"

    private val _connectionState = MutableStateFlow<UsbConnectionState>(UsbConnectionState.Disconnected)
    val connectionState: StateFlow<UsbConnectionState> = _connectionState.asStateFlow()

    private val _tunerGainsDb = MutableStateFlow(RtlSdrNativeBridge.getAvailableGainsDb())
    val tunerGainsDb: StateFlow<List<Double>> = _tunerGainsDb.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _detectedUsbSummary = MutableStateFlow("No USB devices")
    val detectedUsbSummary: StateFlow<String> = _detectedUsbSummary.asStateFlow()

    private val _iqBufferFlow = MutableSharedFlow<ByteArray>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val iqBufferFlow: SharedFlow<ByteArray> = _iqBufferFlow.asSharedFlow()

    private var activeUsbConnection: UsbDeviceConnection? = null
    private var directDriver: RtlSdrDirectDriver? = null
    private var tcpSocket: Socket? = null
    private var tcpOut: DataOutputStream? = null
    private var streamJob: Job? = null

    @Volatile
    private var currentFreqHz: Long = SdrConstants.DEFAULT_FREQ_HZ

    @Volatile
    private var currentSampleRateHz: Int = SdrConstants.DEFAULT_SAMPLE_RATE_HZ

    @Volatile
    private var currentGainDb: Double = 29.7

    @Volatile
    private var currentSamplingMode: SamplingMode = SamplingMode.AUTO

    private var receiverRegistered = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                permissionAction -> {
                    val device = intent.usbDeviceExtra()
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    updateUsbSummary()
                    if (granted && device != null) {
                        openUsbDevice(device)
                    } else {
                        _lastError.value = "USB permission denied for RTL-SDR V3."
                        _connectionState.value = if (device != null) {
                            UsbConnectionState.PermissionRequired(
                                deviceName = device.productName ?: device.deviceName,
                                vendorId = device.vendorId,
                                productId = device.productId
                            )
                        } else {
                            UsbConnectionState.Disconnected
                        }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    updateUsbSummary()
                    scanAndConnectUsb()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    updateUsbSummary()
                    val device = intent.usbDeviceExtra()
                    if (device != null && isRtlSdrDevice(device)) {
                        disconnect()
                    }
                }
            }
        }
    }

    fun configureInitialParams(
        freqHz: Long,
        sampleRateHz: Int,
        gainDb: Double,
        samplingMode: SamplingMode = currentSamplingMode
    ) {
        currentFreqHz = freqHz.coerceIn(SdrConstants.MIN_FREQ_HZ, SdrConstants.MAX_FREQ_HZ)
        currentSampleRateHz = if (sampleRateHz in SdrConstants.SAMPLE_RATES_HZ) sampleRateHz else SdrConstants.DEFAULT_SAMPLE_RATE_HZ
        currentGainDb = gainDb.coerceIn(0.0, 49.6)
        currentSamplingMode = samplingMode
    }

    fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(permissionAction)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(usbReceiver, filter)
        }
        receiverRegistered = true
        updateUsbSummary()
        scanForExistingDevices()
    }

    fun unregisterReceiver() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(usbReceiver) }
        receiverRegistered = false
    }

    fun scanForExistingDevices() {
        updateUsbSummary()
        val device = findRtlSdrDevice()
        if (device == null) {
            if (_connectionState.value !is UsbConnectionState.Connected &&
                _connectionState.value !is UsbConnectionState.Connecting
            ) {
                _connectionState.value = UsbConnectionState.Disconnected
            }
            return
        }
        if (usbManager.hasPermission(device)) {
            if (_connectionState.value is UsbConnectionState.Disconnected ||
                _connectionState.value is UsbConnectionState.PermissionRequired
            ) {
                openUsbDevice(device)
            }
        } else {
            _connectionState.value = UsbConnectionState.PermissionRequired(
                deviceName = device.productName ?: "RTL-SDR V3",
                vendorId = device.vendorId,
                productId = device.productId
            )
        }
    }

    fun scanAndConnectUsb() {
        _lastError.value = null
        updateUsbSummary()
        val device = findRtlSdrDevice()
        if (device == null) {
            _lastError.value = "No RTL-SDR V3 USB-OTG device detected (VID 0x0BDA, PID 0x2838)."
            if (_connectionState.value !is UsbConnectionState.Connected) {
                _connectionState.value = UsbConnectionState.Disconnected
            }
            return
        }
        if (usbManager.hasPermission(device)) {
            openUsbDevice(device)
        } else {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val permissionIntent = PendingIntent.getBroadcast(
                context,
                0,
                Intent(permissionAction).setPackage(context.packageName),
                flags
            )
            _connectionState.value = UsbConnectionState.PermissionRequired(
                deviceName = device.productName ?: "RTL-SDR V3",
                vendorId = device.vendorId,
                productId = device.productId
            )
            usbManager.requestPermission(device, permissionIntent)
        }
    }

    private fun openUsbDevice(device: UsbDevice) {
        stopStreamingOnly()
        _connectionState.value = UsbConnectionState.Connecting("USB-OTG")
        val conn = try {
            usbManager.openDevice(device)
        } catch (se: SecurityException) {
            val msg = "USB permission revoked while opening device: ${se.message}"
            _lastError.value = msg
            _connectionState.value = UsbConnectionState.Error(msg)
            return
        }
        if (conn == null) {
            val msg = "Failed to open USB descriptor for ${device.deviceName}."
            _lastError.value = msg
            _connectionState.value = UsbConnectionState.Error(msg)
            return
        }
        activeUsbConnection?.close()
        activeUsbConnection = conn
        val fd = conn.fileDescriptor
        val deviceLabel = device.productName ?: "RTL-SDR V3"

        if (RtlSdrNativeBridge.isNativeLibraryLoaded) {
            val rc = RtlSdrNativeBridge.nativeOpenFd(fd, currentSampleRateHz, currentFreqHz)
            if (rc == 0) {
                RtlSdrNativeBridge.nativeSetManualGainMode(true)
                RtlSdrNativeBridge.nativeSetTunerGain((currentGainDb * 10.0).roundToInt())
                _connectionState.value = UsbConnectionState.Connected(
                    transport = "USB-OTG JNI",
                    deviceName = deviceLabel,
                    sampleRateHz = currentSampleRateHz,
                    tunerGainDb = currentGainDb,
                    agcDisabled = true,
                    fileDescriptor = fd,
                    isStreamingIq = true
                )
                startNativeReadLoop()
                return
            }
        }

        // Primary zero-dependency path: pure-Kotlin direct USB-OTG RTL2832U + R820T2/R860 driver
        _connectionState.value = UsbConnectionState.Connecting("USB-OTG Direct")
        streamJob = scope.launch(Dispatchers.IO) {
            val driver = RtlSdrDirectDriver(device, conn)
            val initResult = driver.open(
                sampleRateHz = currentSampleRateHz,
                freqHz = currentFreqHz,
                gainDb = currentGainDb,
                samplingMode = currentSamplingMode
            )
            if (!initResult.success) {
                driver.close()
                val msg = initResult.errorMessage ?: "RTL-SDR V3 USB-OTG init failed. Check OTG cable."
                _lastError.value = msg
                _connectionState.value = UsbConnectionState.UsbClaimedPendingStream(
                    deviceName = deviceLabel,
                    vendorId = device.vendorId,
                    productId = device.productId,
                    fileDescriptor = fd
                )
                return@launch
            }

            directDriver = driver
            _lastError.value = null
            _connectionState.value = UsbConnectionState.Connected(
                transport = "USB-OTG Direct",
                deviceName = "$deviceLabel (${initResult.tunerName})",
                sampleRateHz = currentSampleRateHz,
                tunerGainDb = currentGainDb,
                agcDisabled = true,
                fileDescriptor = fd,
                isStreamingIq = true,
                activeSamplingMode = initResult.activeSamplingMode
            )

            // Read 16 KB bulk chunks (multiple of USB max packet 512 bytes) and emit FFT frames
            val bulkBuffer = ByteArray(16_384)
            val frameSize = SdrConstants.FFT_SIZE * 2
            var consecutiveTimeouts = 0
            try {
                while (isActive) {
                    val read = driver.readIqBulk(bulkBuffer, bulkBuffer.size, timeoutMs = 1_500)
                    if (read >= frameSize) {
                        consecutiveTimeouts = 0
                        // Copy latest full aligned FFT window to keep latency ultra-low
                        val alignedOffset = (read - frameSize) and 0x1.inv()
                        val frame = ByteArray(frameSize)
                        System.arraycopy(bulkBuffer, alignedOffset, frame, 0, frameSize)
                        _iqBufferFlow.tryEmit(frame)
                    } else if (read == 0) {
                        consecutiveTimeouts++
                        if (consecutiveTimeouts >= 6) {
                            val msg = "USB-OTG I/Q stream timed out (no samples)."
                            _lastError.value = msg
                            _connectionState.value = UsbConnectionState.Error(msg)
                            break
                        }
                    } else {
                        val msg = "USB-OTG bulk transfer error (code $read). Check cable connection."
                        _lastError.value = msg
                        _connectionState.value = UsbConnectionState.Error(msg)
                        break
                    }
                }
            } catch (_: CancellationException) {
                // Clean disconnect/reconnect
            } finally {
                if (directDriver === driver) {
                    directDriver = null
                }
                driver.close()
            }
        }
    }

    private fun startNativeReadLoop() {
        streamJob = scope.launch(Dispatchers.IO) {
            val bufferSize = SdrConstants.FFT_SIZE * 2
            val buffer = ByteArray(bufferSize)
            try {
                while (isActive) {
                    val read = RtlSdrNativeBridge.nativeReadSync(buffer, buffer.size)
                    if (read == bufferSize) {
                        _iqBufferFlow.tryEmit(buffer.copyOf(read))
                    } else if (read < 0) {
                        val msg = "USB bulk read failed (code $read)."
                        _lastError.value = msg
                        _connectionState.value = UsbConnectionState.Error(msg)
                        break
                    }
                }
            } catch (_: CancellationException) {
                // Clean cancellation on disconnect/reconnect
            }
        }
    }

    /**
     * Connects to a real rtl_tcp server speaking the osmocom binary protocol:
     * 12-byte header ("RTL0" + tunerType + gainCount), followed by unsigned 8-bit I/Q stream.
     */
    fun connectRtlTcp(host: String, port: Int) {
        val cleanHost = host.trim().ifBlank { SdrConstants.DEFAULT_RTL_TCP_HOST }
        val cleanPort = port.coerceIn(1, 65535)
        stopStreamingOnly()
        _lastError.value = null
        _connectionState.value = UsbConnectionState.Connecting("rtl_tcp $cleanHost:$cleanPort")

        streamJob = scope.launch(Dispatchers.IO) {
            var socket: Socket? = null
            try {
                socket = Socket().apply {
                    tcpNoDelay = true
                    keepAlive = true
                    soTimeout = 5_000
                }
                socket.connect(InetSocketAddress(cleanHost, cleanPort), 3_000)
                tcpSocket = socket
                val input = BufferedInputStream(socket.getInputStream(), 32_768)
                val output = DataOutputStream(socket.getOutputStream())
                tcpOut = output

                // Parse 12-byte dongle info header
                val header = ByteArray(12)
                var headerRead = 0
                while (headerRead < 12 && isActive) {
                    val n = input.read(header, headerRead, 12 - headerRead)
                    if (n < 0) throw IllegalStateException("rtl_tcp closed before sending header")
                    headerRead += n
                }
                if (!isActive) return@launch

                val magic = String(header, 0, 4, Charsets.US_ASCII)
                val tunerType = ByteBuffer.wrap(header, 4, 4).order(ByteOrder.BIG_ENDIAN).int
                val gainCount = ByteBuffer.wrap(header, 8, 4).order(ByteOrder.BIG_ENDIAN).int
                if (magic != "RTL0") {
                    throw IllegalStateException("Unexpected rtl_tcp header magic: $magic")
                }

                val resolvedMode = currentSamplingMode.resolveForFrequency(currentFreqHz)
                // Force AGC OFF (manual gain mode = 1, RTL2832 digital AGC = 0)
                sendTcpCommand(output, CMD_SET_SAMPLE_RATE, currentSampleRateHz)
                sendTcpCommand(output, CMD_SET_DIRECT_SAMPLING, resolvedMode.code)
                sendTcpCommand(output, CMD_SET_FREQ, currentFreqHz.toInt())
                sendTcpCommand(output, CMD_SET_AGC_MODE, 0)
                sendTcpCommand(output, CMD_SET_GAIN_MODE, 1)
                sendTcpCommand(output, CMD_SET_GAIN, (currentGainDb * 10.0).roundToInt())

                _connectionState.value = UsbConnectionState.Connected(
                    transport = "rtl_tcp",
                    deviceName = "RTL-SDR ($cleanHost:$cleanPort • T$tunerType/$gainCount)",
                    sampleRateHz = currentSampleRateHz,
                    tunerGainDb = currentGainDb,
                    agcDisabled = true,
                    isStreamingIq = true,
                    activeSamplingMode = resolvedMode
                )

                val iqChunk = ByteArray(SdrConstants.FFT_SIZE * 2)
                while (isActive) {
                    var offset = 0
                    while (offset < iqChunk.size && isActive) {
                        val n = input.read(iqChunk, offset, iqChunk.size - offset)
                        if (n < 0) throw IllegalStateException("rtl_tcp stream ended")
                        offset += n
                    }
                    if (offset == iqChunk.size && isActive) {
                        _iqBufferFlow.tryEmit(iqChunk.copyOf())
                    }
                }
            } catch (_: CancellationException) {
                // Clean disconnect or reconnect; do not overwrite state with Error
            } catch (e: Exception) {
                if (isActive) {
                    val msg = "rtl_tcp error at $cleanHost:$cleanPort (${e.message ?: "connection refused"})"
                    _lastError.value = msg
                    _connectionState.value = UsbConnectionState.Error(msg)
                }
            } finally {
                if (tcpSocket === socket) {
                    closeTcpSocket()
                } else {
                    runCatching { socket?.close() }
                }
            }
        }
    }

    fun setFrequencyHz(freqHz: Long) {
        val clamped = freqHz.coerceIn(SdrConstants.MIN_FREQ_HZ, SdrConstants.MAX_FREQ_HZ)
        val prevResolved = currentSamplingMode.resolveForFrequency(currentFreqHz)
        val nextResolved = currentSamplingMode.resolveForFrequency(clamped)
        currentFreqHz = clamped

        if (RtlSdrNativeBridge.isNativeLibraryLoaded && activeUsbConnection != null && directDriver == null) {
            RtlSdrNativeBridge.nativeSetFrequency(clamped)
        }
        directDriver?.let { drv ->
            scope.launch(Dispatchers.IO) {
                val ok = drv.setFrequency(clamped)
                if (!ok) _lastError.value = "Failed to tune RTL-SDR V3 to ${clamped / 1_000_000.0} MHz."
            }
        }
        val current = _connectionState.value
        if (current is UsbConnectionState.Connected && current.activeSamplingMode != nextResolved) {
            _connectionState.value = current.copy(activeSamplingMode = nextResolved)
        }
        val out = tcpOut
        if (out != null) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    if (prevResolved != nextResolved) {
                        sendTcpCommand(out, CMD_SET_DIRECT_SAMPLING, nextResolved.code)
                    }
                    sendTcpCommand(out, CMD_SET_FREQ, clamped.toInt())
                }.onFailure { err ->
                    handleTcpWriteFailure(err)
                }
            }
        }
    }

    fun setSamplingMode(mode: SamplingMode) {
        currentSamplingMode = mode
        val resolved = mode.resolveForFrequency(currentFreqHz)
        directDriver?.let { drv ->
            scope.launch(Dispatchers.IO) {
                val ok = drv.setSamplingMode(mode)
                if (!ok) _lastError.value = "Failed to switch RTL-SDR V3 to ${resolved.label}."
            }
        }
        val current = _connectionState.value
        if (current is UsbConnectionState.Connected) {
            _connectionState.value = current.copy(activeSamplingMode = resolved)
        }
        val out = tcpOut
        if (out != null) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    sendTcpCommand(out, CMD_SET_DIRECT_SAMPLING, resolved.code)
                    sendTcpCommand(out, CMD_SET_FREQ, currentFreqHz.toInt())
                }.onFailure { err ->
                    handleTcpWriteFailure(err)
                }
            }
        }
    }

    fun setSampleRateHz(sampleRateHz: Int) {
        val validRate = if (sampleRateHz in SdrConstants.SAMPLE_RATES_HZ) sampleRateHz else SdrConstants.DEFAULT_SAMPLE_RATE_HZ
        currentSampleRateHz = validRate
        if (RtlSdrNativeBridge.isNativeLibraryLoaded && activeUsbConnection != null && directDriver == null) {
            RtlSdrNativeBridge.nativeSetSampleRate(validRate)
        }
        directDriver?.let { drv ->
            scope.launch(Dispatchers.IO) {
                drv.setSampleRate(validRate)
                drv.resetBuffer()
            }
        }
        val current = _connectionState.value
        if (current is UsbConnectionState.Connected) {
            _connectionState.value = current.copy(sampleRateHz = validRate)
        }
        sendTcpCommandAsync(CMD_SET_SAMPLE_RATE, validRate)
    }

    fun setTunerGainDb(gainDb: Double) {
        val clamped = gainDb.coerceIn(0.0, 49.6)
        currentGainDb = clamped
        val tenths = (clamped * 10.0).roundToInt()
        if (RtlSdrNativeBridge.isNativeLibraryLoaded && activeUsbConnection != null && directDriver == null) {
            RtlSdrNativeBridge.nativeSetManualGainMode(true)
            RtlSdrNativeBridge.nativeSetTunerGain(tenths)
        }
        directDriver?.let { drv ->
            scope.launch(Dispatchers.IO) {
                drv.setManualGain(tenths)
            }
        }
        val current = _connectionState.value
        if (current is UsbConnectionState.Connected) {
            _connectionState.value = current.copy(tunerGainDb = clamped, agcDisabled = true)
        }
        val out = tcpOut ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                sendTcpCommand(out, CMD_SET_GAIN_MODE, 1)
                sendTcpCommand(out, CMD_SET_GAIN, tenths)
            }.onFailure { err ->
                handleTcpWriteFailure(err)
            }
        }
    }

    private fun sendTcpCommandAsync(cmd: Int, param: Int) {
        val out = tcpOut ?: return
        scope.launch(Dispatchers.IO) {
            runCatching { sendTcpCommand(out, cmd, param) }
                .onFailure { err -> handleTcpWriteFailure(err) }
        }
    }

    private fun handleTcpWriteFailure(err: Throwable) {
        if (_connectionState.value is UsbConnectionState.Connected) {
            val msg = "rtl_tcp command failed (${err.message ?: "pipe broken"})."
            _lastError.value = msg
            _connectionState.value = UsbConnectionState.Error(msg)
            stopStreamingOnly()
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    fun disconnect() {
        stopStreamingOnly()
        directDriver?.let { runCatching { it.close() } }
        directDriver = null
        activeUsbConnection?.let {
            if (RtlSdrNativeBridge.isNativeLibraryLoaded) {
                runCatching { RtlSdrNativeBridge.nativeClose() }
            }
            runCatching { it.close() }
        }
        activeUsbConnection = null
        _connectionState.value = UsbConnectionState.Disconnected
    }

    private fun stopStreamingOnly() {
        val job = streamJob
        streamJob = null
        job?.cancel()
        directDriver?.let { runCatching { it.close() } }
        directDriver = null
        closeTcpSocket()
    }

    private fun closeTcpSocket() {
        val out = tcpOut
        val sock = tcpSocket
        tcpOut = null
        tcpSocket = null
        runCatching { out?.close() }
        runCatching { sock?.close() }
    }

    private fun sendTcpCommand(output: DataOutputStream, cmd: Int, param: Int) {
        synchronized(output) {
            output.writeByte(cmd)
            output.writeInt(param)
            output.flush()
        }
    }

    private fun updateUsbSummary() {
        val list = usbManager.deviceList.values
        _detectedUsbSummary.value = if (list.isEmpty()) {
            "No USB-OTG devices attached"
        } else {
            list.joinToString(" • ") { dev ->
                String.format(
                    Locale.US,
                    "%s (0x%04X:0x%04X)",
                    dev.productName ?: "USB Device",
                    dev.vendorId,
                    dev.productId
                )
            }
        }
    }

    private fun findRtlSdrDevice(): UsbDevice? {
        return usbManager.deviceList.values.firstOrNull { isRtlSdrDevice(it) }
    }

    private fun isRtlSdrDevice(device: UsbDevice): Boolean {
        return (device.vendorId to device.productId) in SdrConstants.SUPPORTED_USB_IDS
    }

    @Suppress("DEPRECATION")
    private fun Intent.usbDeviceExtra(): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    companion object {
        // Standard osmocom rtl_tcp command bytes
        private const val CMD_SET_FREQ = 0x01
        private const val CMD_SET_SAMPLE_RATE = 0x02
        private const val CMD_SET_GAIN_MODE = 0x03
        private const val CMD_SET_GAIN = 0x04
        private const val CMD_SET_AGC_MODE = 0x08
        private const val CMD_SET_DIRECT_SAMPLING = 0x09
    }
}
