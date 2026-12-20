package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.sdr.ModulationPreset
import com.example.sdr.SamplingMode
import com.example.sdr.SdrConstants
import com.example.sdr.UsbConnectionState
import com.example.ui.FoxHuntUiState
import com.example.ui.components.CircularHeaderButton
import com.example.ui.components.SoftPillChip
import com.example.ui.components.formatFrequencyMhz
import com.example.ui.theme.SkyBluePrimary
import com.example.ui.theme.SkyBlueSoftTint
import com.example.ui.theme.SlatePrimary
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.SurfacePureWhite
import java.util.Locale

@Composable
fun SdrSettingsDialog(
    uiState: FoxHuntUiState,
    onDismiss: () -> Unit,
    onConnectUsb: () -> Unit,
    onConnectRtlTcp: (String, Int) -> Unit,
    onDisconnect: () -> Unit,
    onSetFrequencyHz: (Long) -> Unit,
    onSetSampleRateHz: (Int) -> Unit,
    onSetSamplingMode: (SamplingMode) -> Unit,
    onSetModulation: (ModulationPreset) -> Unit,
    onSetGainDb: (Double) -> Unit,
    onSetAttenuatorDb: (Float) -> Unit,
    onSetAntennaOffset: (Float) -> Unit,
    onSetCalibrationOffset: (Float) -> Unit
) {
    var freqText by remember(uiState.settings.frequencyHz) {
        mutableStateOf(formatFrequencyMhz(uiState.settings.frequencyHz))
    }
    var hostText by remember(uiState.settings.rtlTcpHost) {
        mutableStateOf(uiState.settings.rtlTcpHost)
    }
    var portText by remember(uiState.settings.rtlTcpPort) {
        mutableStateOf(uiState.settings.rtlTcpPort.toString())
    }
    var calText by remember(uiState.settings.calibrationOffsetDb) {
        mutableStateOf(String.format(Locale.US, "%.1f", uiState.settings.calibrationOffsetDb))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = SurfacePureWhite
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("RTL-SDR V3 Settings", style = MaterialTheme.typography.titleLarge)
                    CircularHeaderButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close settings",
                        onClick = onDismiss
                    )
                }

                // Real Hardware Diagnostics
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SkyBlueSoftTint.copy(alpha = 0.7f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "USB Bus: ${uiState.detectedUsbSummary}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = SlatePrimary
                    )
                    Text(
                        text = "Driver: ${if (uiState.isNativeLibLoaded) "Native librtlsdr_jni" else "Pure-Kotlin USB-OTG Direct (R820T2/R860)"}",
                        fontSize = 11.sp,
                        color = SlateSecondary
                    )
                    val selectedMode = SamplingMode.fromStoredName(uiState.settings.samplingMode)
                    val activeMode = selectedMode.resolveForFrequency(uiState.settings.frequencyHz)
                    Text(
                        text = "Sampling: ${selectedMode.shortLabel} → Active: ${activeMode.label}",
                        fontSize = 11.sp,
                        color = SlateSecondary
                    )
                }

                // USB-OTG Connect / Disconnect
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onConnectUsb,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Usb, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scan USB", fontWeight = FontWeight.SemiBold)
                    }
                    if (uiState.usbState is UsbConnectionState.Connected ||
                        uiState.usbState is UsbConnectionState.UsbClaimedPendingStream
                    ) {
                        Button(
                            onClick = onDisconnect,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SkyBlueSoftTint,
                                contentColor = SlatePrimary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Disconnect")
                        }
                    }
                }

                // rtl_tcp localhost fallback bridge
                Text("rtl_tcp Stream (Real Binary Protocol)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hostText,
                        onValueChange = { hostText = it },
                        label = { Text("Host") },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = {
                        onConnectRtlTcp(hostText, portText.toIntOrNull() ?: SdrConstants.DEFAULT_RTL_TCP_PORT)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SkyBlueSoftTint,
                        contentColor = SkyBluePrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Wifi, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Connect rtl_tcp", fontWeight = FontWeight.Bold)
                }

                // Frequency tuning (0.5 MHz Q-branch direct sampling – 1766 MHz R820T2/R860)
                Text("Center Frequency (0.5–1766 MHz • V3)", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = freqText,
                        onValueChange = { freqText = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            freqText.toDoubleOrNull()?.let { mhz ->
                                onSetFrequencyHz((mhz * 1_000_000.0).toLong())
                            }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary)
                    ) {
                        Text("Tune")
                    }
                }

                // Sampling Mode (Auto <30 MHz Q-Branch / >=30 MHz Quadrature)
                val currentSampling = SamplingMode.fromStoredName(uiState.settings.samplingMode)
                Text("Sampling Mode (RTL-SDR V3)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SamplingMode.entries.forEach { mode ->
                        SoftPillChip(
                            text = mode.shortLabel,
                            selected = currentSampling == mode,
                            onClick = { onSetSamplingMode(mode) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    text = "Auto uses Q-branch direct sampling below 30 MHz and R820T2 quadrature mixer at ≥ 30 MHz.",
                    fontSize = 11.sp,
                    color = SlateSecondary
                )

                // Modulation & DSP Channel Bandwidth
                Text("Demod / DSP Channel BW", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModulationPreset.entries.forEach { preset ->
                        SoftPillChip(
                            text = preset.code,
                            selected = uiState.settings.modulation == preset.code,
                            onClick = { onSetModulation(preset) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Sample rate chips
                Text("Sample Rate (Battery Friendly)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SdrConstants.SAMPLE_RATES_HZ.forEach { rate ->
                        val label = if (rate >= 1_000_000) "1.024M" else "${rate / 1_000}k"
                        SoftPillChip(
                            text = label,
                            selected = uiState.settings.sampleRateHz == rate,
                            onClick = { onSetSampleRateHz(rate) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // RF Attenuator Offset (Matches Radiall 3 dB BNC + higher pads)
                Text("Inline RF Attenuator Offset", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SdrConstants.ATTENUATOR_STEPS_DB.forEach { db ->
                        SoftPillChip(
                            text = "${db.toInt()}",
                            selected = kotlin.math.abs(uiState.settings.attenuatorDb - db) < 0.1f,
                            onClick = { onSetAttenuatorDb(db) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Antenna Offset Calibration
                Text("Antenna Boom Heading Offset", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0f to "0°", 90f to "+90°", -90f to "-90°").forEach { (deg, label) ->
                        SoftPillChip(
                            text = label,
                            selected = uiState.settings.antennaOffsetDeg == deg,
                            onClick = { onSetAntennaOffset(deg) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // RSSI calibration offset
                Text("RSSI Calibration Offset (dB)", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = calText,
                        onValueChange = { calText = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            calText.toFloatOrNull()?.let { onSetCalibrationOffset(it) }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = SkyBlueSoftTint, contentColor = SkyBluePrimary)
                    ) {
                        Text("Save")
                    }
                }

                // Manual gain shortcuts (AGC forced OFF)
                Text("Manual RF Gain (AGC OFF)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.0, 14.4, 29.7, 42.1).forEach { g ->
                        SoftPillChip(
                            text = "$g",
                            selected = kotlin.math.abs(uiState.settings.tunerGainDb - g) < 0.2,
                            onClick = { onSetGainDb(g) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun NewMissionDialog(
    defaultFreqMhz: String,
    onDismiss: () -> Unit,
    onCreate: (name: String, freqMhz: Double, modulation: String) -> Unit
) {
    var name by remember { mutableStateOf("FoxHunt Mission") }
    var freqText by remember { mutableStateOf(defaultFreqMhz) }
    var mod by remember { mutableStateOf("NFM") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = SurfacePureWhite) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("New FoxHunt Mission", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Mission Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = freqText,
                    onValueChange = { freqText = it },
                    label = { Text("Frequency (MHz)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("NFM", "AM", "CW").forEach { m ->
                        SoftPillChip(
                            text = m,
                            selected = mod == m,
                            onClick = { mod = m },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onDismiss,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = SkyBlueSoftTint, contentColor = SlatePrimary),
                        modifier = Modifier.weight(1f)
                    ) { Text("Cancel") }
                    Button(
                        onClick = {
                            val f = freqText.toDoubleOrNull() ?: 145.500
                            onCreate(name, f, mod)
                            onDismiss()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                        modifier = Modifier.weight(1f)
                    ) { Text("Create") }
                }
            }
        }
    }
}

@Composable
fun QuickAlertsDialog(
    uiState: FoxHuntUiState,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = SurfacePureWhite) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Hardware & RF Alerts", style = MaterialTheme.typography.titleLarge)
                    CircularHeaderButton(icon = Icons.Rounded.Close, contentDescription = "Close", onClick = onDismiss)
                }
                AlertRow(
                    label = "ADC Clipping",
                    value = String.format(
                        Locale.US,
                        "%.2f%% (%s)",
                        uiState.dspMetrics.overloadPercent,
                        if (uiState.dspMetrics.isOverloaded) "OVERLOAD" else "OK"
                    )
                )
                AlertRow(
                    label = "Magnetic Field",
                    value = String.format(
                        Locale.US,
                        "%.1f µT (%s)",
                        uiState.orientation.magneticFieldUt,
                        if (uiState.orientation.isMagneticAnomaly) "ANOMALY" else "Normal"
                    )
                )
                AlertRow(
                    label = "SDR Transport",
                    value = when (val u = uiState.usbState) {
                        is UsbConnectionState.Connected -> "${u.transport} • ${u.activeSamplingMode.shortLabel} (streaming=${u.isStreamingIq})"
                        is UsbConnectionState.UsbClaimedPendingStream -> "USB fd=${u.fileDescriptor} claimed (tuner init failed)"
                        is UsbConnectionState.Connecting -> "Connecting ${u.transport}..."
                        is UsbConnectionState.PermissionRequired -> "Permission Needed"
                        is UsbConnectionState.Error -> u.message
                        UsbConnectionState.Disconnected -> "Disconnected"
                    }
                )
                if (uiState.txEstimate?.isWeakGeometry == true) {
                    AlertRow("Geometry", uiState.txEstimate.geometryWarning ?: "Weak crossing angle")
                }
                Button(
                    onClick = {
                        onDismiss()
                        onOpenSettings()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Configure Hardware") }
            }
        }
    }
}

@Composable
private fun AlertRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SkyBlueSoftTint.copy(alpha = 0.7f))
            .padding(12.dp)
    ) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SlateSecondary)
        Text(value, fontSize = 13.sp, color = SlatePrimary)
    }
}
