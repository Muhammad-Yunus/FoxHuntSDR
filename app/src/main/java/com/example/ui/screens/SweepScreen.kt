package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.sdr.HuntMode
import com.example.sdr.UsbConnectionState
import com.example.sensor.OrientationSensorProvider
import com.example.ui.FoxHuntUiState
import com.example.ui.components.BorderlessCard
import com.example.ui.components.CircularHeaderButton
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatDbm
import com.example.ui.components.formatFrequencyMhz
import com.example.ui.components.formatHeading
import com.example.ui.components.formatSnr
import com.example.ui.theme.SkyBlueGradientEnd
import com.example.ui.theme.SkyBluePrimary
import com.example.ui.theme.SkyBlueSoftTint
import com.example.ui.theme.SlatePrimary
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningSoft
import com.example.ui.theme.SurfacePureWhite
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TrackIceBlue
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SweepScreen(
    uiState: FoxHuntUiState,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectHuntMode: (HuntMode) -> Unit,
    onToggleAudio: () -> Unit,
    onNavigateToAr: () -> Unit,
    onLockBearing: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onStepGainDb: (Double) -> Unit,
    onCycleModulation: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isConnected = uiState.usbState is UsbConnectionState.Connected
    val liveRssi = uiState.dspMetrics.rssiDbm
    val peakRssi = uiState.dspMetrics.peakRssiDbm
    val nullRssi = uiState.dspMetrics.nullRssiDbm
    val normalizedFraction = ((liveRssi ?: -100f) + 100f).div(100f).coerceIn(0f, 1f)
    val headingDeg = uiState.orientation.adjustedBearingDeg
    val headingCard = OrientationSensorProvider.cardinalLabel(headingDeg)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 176.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                CircularHeaderButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    onClick = onBack,
                    modifier = Modifier.testTag("sweep_back_button")
                )
                Text(
                    text = stringResource(R.string.sweep_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = SlatePrimary
                )
                CircularHeaderButton(
                    icon = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.cd_settings),
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("sweep_settings_button")
                )
            }
        }

        // Main Gauge Card
        item {
            BorderlessCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 32.dp,
                elevation = 16.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column {
                            Text(
                                text = "${formatFrequencyMhz(uiState.settings.frequencyHz)} MHz",
                                style = TabularNumericStyle.copy(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SlatePrimary
                                )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(SkyBlueSoftTint)
                                    .clickable(onClick = onCycleModulation)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("sweep_modulation_chip")
                            ) {
                                Text(
                                    text = "${uiState.settings.modulation} • Tap to switch",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SkyBluePrimary
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            StatusPillBadge(
                                text = if (uiState.dspMetrics.hasLiveSignal) "LIVE" else "STANDBY",
                                backgroundColor = if (uiState.dspMetrics.hasLiveSignal) SkyBlueSoftTint else Color(0xFFF1F5F9),
                                textColor = if (uiState.dspMetrics.hasLiveSignal) SkyBluePrimary else SlateSecondary,
                                dotColor = if (uiState.dspMetrics.hasLiveSignal) StatusSuccess else SlateSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = when (val st = uiState.usbState) {
                                    is UsbConnectionState.Connected -> "${st.activeSamplingMode.shortLabel} • ${st.transport}"
                                    is UsbConnectionState.Connecting -> "Opening ${st.transport}..."
                                    is UsbConnectionState.UsbClaimedPendingStream -> "V3 init failed • Tap gear"
                                    is UsbConnectionState.PermissionRequired -> "USB Permission Needed"
                                    is UsbConnectionState.Error -> st.message.take(28)
                                    else -> "Connect RTL-SDR V3 USB-OTG"
                                },
                                fontSize = 11.sp,
                                color = SlateSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Semicircular Arc Gauge with generous inner clearance so text never overlaps ticks
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(215.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        RssiArcGauge(
                            progress = normalizedFraction,
                            hasLiveData = uiState.dspMetrics.hasLiveSignal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(215.dp)
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            Text(
                                text = formatDbm(liveRssi),
                                style = TabularNumericStyle.copy(
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SlatePrimary
                                )
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (uiState.huntMode == HuntMode.PEAK) {
                                    "Peak RSSI (Max: ${formatDbm(peakRssi)})"
                                } else {
                                    "Null RSSI (Min: ${formatDbm(nullRssi)})"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateSecondary
                            )
                            Text(
                                text = "SNR: ${formatSnr(uiState.dspMetrics.snrDb)}",
                                style = TabularNumericStyle.copy(
                                    fontSize = 12.sp,
                                    color = SlateSecondary
                                )
                            )
                        }
                    }

                    // Live FFT spectrum ribbon when streaming real I/Q
                    if (uiState.dspMetrics.spectrumBins.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        MiniSpectrumStrip(
                            bins = uiState.dspMetrics.spectrumBins,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Horizontal RSSI / Gain Scale Slider
                    Slider(
                        value = uiState.settings.tunerGainDb.toFloat(),
                        onValueChange = { desired ->
                            val nearest = uiState.tunerGainsDb.minByOrNull { kotlin.math.abs(it - desired) } ?: desired.toDouble()
                            onStepGainDb(nearest)
                        },
                        valueRange = 0f..49.6f,
                        colors = SliderDefaults.colors(
                            thumbColor = SkyBluePrimary,
                            activeTrackColor = SkyBluePrimary,
                            inactiveTrackColor = TrackIceBlue
                        ),
                        modifier = Modifier.testTag("sweep_gain_slider")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("0.0 dB", style = TabularNumericStyle.copy(fontSize = 11.sp, color = SlateSecondary))
                        Text(
                            String.format(Locale.US, "RF Gain: %.1f dB (AGC OFF)", uiState.settings.tunerGainDb),
                            style = TabularNumericStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SlatePrimary)
                        )
                        Text("49.6 dB", style = TabularNumericStyle.copy(fontSize = 11.sp, color = SlateSecondary))
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // 4 Square Borderless Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SweepActionTile(
                            label = stringResource(R.string.action_peak),
                            icon = Icons.Rounded.ShowChart,
                            selected = uiState.huntMode == HuntMode.PEAK,
                            onClick = { onSelectHuntMode(HuntMode.PEAK) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sweep_mode_peak")
                        )
                        SweepActionTile(
                            label = stringResource(R.string.action_null),
                            icon = Icons.Rounded.RadioButtonUnchecked,
                            selected = uiState.huntMode == HuntMode.NULL,
                            onClick = { onSelectHuntMode(HuntMode.NULL) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sweep_mode_null")
                        )
                        SweepActionTile(
                            label = stringResource(R.string.action_audio),
                            icon = Icons.Rounded.GraphicEq,
                            selected = uiState.audioGeigerEnabled,
                            onClick = onToggleAudio,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sweep_audio_toggle")
                        )
                        SweepActionTile(
                            label = stringResource(R.string.action_ar),
                            icon = Icons.Rounded.CenterFocusWeak,
                            selected = false,
                            onClick = onNavigateToAr,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sweep_jump_ar")
                        )
                    }
                }
            }
        }

        // Overload or Magnetic Anomaly Inline Warning
        if (uiState.dspMetrics.isOverloaded || uiState.orientation.isMagneticAnomaly) {
            item {
                val warnText = if (uiState.dspMetrics.isOverloaded) {
                    String.format(
                        Locale.US,
                        "ADC Overload %.1f%% clipping — lower RF gain to keep bearing peak sharp.",
                        uiState.dspMetrics.overloadPercent
                    )
                } else {
                    String.format(
                        Locale.US,
                        "Magnetic anomaly detected (%.0f µT). Move away from steel/vehicles.",
                        uiState.orientation.magneticFieldUt
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(StatusWarningSoft)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = StatusWarning,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = warnText, style = MaterialTheme.typography.bodySmall, color = SlatePrimary)
                }
            }
        }

        // Antenna & Sensor Section
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.section_antenna_sensor),
                    style = MaterialTheme.typography.titleLarge,
                    color = SlatePrimary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BorderlessCard(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 24.dp,
                        elevation = 10.dp
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Explore,
                                    contentDescription = null,
                                    tint = SlateSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${formatHeading(headingDeg)} $headingCard",
                                    style = TabularNumericStyle.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SlatePrimary
                                    )
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("True North", style = MaterialTheme.typography.titleSmall, color = SlatePrimary)
                            Text(
                                text = if (uiState.orientation.isMagneticAnomaly) "Anomaly" else if (uiState.orientation.isCalibrated) "Calibrated" else "Live sensor",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.orientation.isMagneticAnomaly) StatusWarning else SlateSecondary
                            )
                        }
                    }

                    BorderlessCard(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onRequestLocationPermission),
                        cornerRadius = 24.dp,
                        elevation = 10.dp
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = SlateSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                val acc = uiState.gpsLocation.accuracyMeters
                                Text(
                                    text = if (acc != null) String.format(Locale.US, "±%.1f m", acc) else "Waiting",
                                    style = TabularNumericStyle.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SlatePrimary
                                    )
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (uiState.gpsLocation.isLocked) {
                                    if ((uiState.gpsLocation.accuracyMeters ?: 99f) <= 10f) "High Accuracy" else "Standard Fix"
                                } else "Enable GPS",
                                style = MaterialTheme.typography.titleSmall,
                                color = SlatePrimary
                            )
                            Text(
                                text = if (uiState.gpsLocation.isLocked) "GPS Locked" else "Tap to grant",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateSecondary
                            )
                        }
                    }
                }
            }
        }

        // Full-width Solid Blue Pill Button: Lock Bearing
        item {
            Button(
                onClick = onLockBearing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .shadow(
                        elevation = 14.dp,
                        shape = CircleShape,
                        ambientColor = SkyBluePrimary.copy(alpha = 0.4f),
                        spotColor = SkyBluePrimary.copy(alpha = 0.25f)
                    )
                    .testTag("lock_bearing_button"),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SkyBluePrimary,
                    contentColor = Color.White
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Explore,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.action_lock_bearing),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Tip: Press hardware Volume Down to quick-lock a bearing.",
                style = MaterialTheme.typography.bodySmall,
                color = SlateSecondary,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun RssiArcGauge(
    progress: Float,
    hasLiveData: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokeOuter = 18.dp.toPx()
        val maxDiameterByWidth = size.width - strokeOuter * 1.4f
        val maxDiameterByHeight = (size.height - strokeOuter * 1.1f) * 2f
        val arcDiameter = minOf(maxDiameterByWidth, maxDiameterByHeight).coerceAtLeast(120f)
        val topLeft = Offset(
            x = (size.width - arcDiameter) / 2f,
            y = size.height - arcDiameter / 2f - strokeOuter * 0.45f
        )
        val arcSize = Size(arcDiameter, arcDiameter)

        // Track background arc
        drawArc(
            color = SkyBlueSoftTint,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeOuter, cap = StrokeCap.Round)
        )

        // Inner tick marks (60 ticks across 180 deg, shorter so center dBm reading sits in open space)
        val center = Offset(topLeft.x + arcDiameter / 2f, topLeft.y + arcDiameter / 2f)
        val outerR = arcDiameter / 2f - strokeOuter * 0.82f
        val innerR = outerR - 10.dp.toPx()
        val tickCount = 60
        for (i in 0..tickCount) {
            val frac = i.toFloat() / tickCount
            val angleDeg = 180.0 + frac * 180.0
            val rad = Math.toRadians(angleDeg)
            val p1 = Offset(
                center.x + (innerR * cos(rad)).toFloat(),
                center.y + (innerR * sin(rad)).toFloat()
            )
            val p2 = Offset(
                center.x + (outerR * cos(rad)).toFloat(),
                center.y + (outerR * sin(rad)).toFloat()
            )
            val isActive = hasLiveData && frac <= progress
            drawLine(
                color = if (isActive) SkyBluePrimary.copy(alpha = 0.85f) else Color(0xFFD6E4F0),
                start = p1,
                end = p2,
                strokeWidth = if (i % 10 == 0) 2.2.dp.toPx() else 1.2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Active sweep arc
        val activeSweep = if (hasLiveData) (progress * 180f).coerceIn(4f, 180f) else 0f
        if (activeSweep > 0f) {
            drawArc(
                brush = Brush.horizontalGradient(listOf(SkyBluePrimary, SkyBlueGradientEnd)),
                startAngle = 180f,
                sweepAngle = activeSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeOuter, cap = StrokeCap.Round)
            )
            // Circular indicator handle at tip
            val tipRad = Math.toRadians(180.0 + activeSweep)
            val tipR = arcDiameter / 2f
            val tip = Offset(
                center.x + (tipR * cos(tipRad)).toFloat(),
                center.y + (tipR * sin(tipRad)).toFloat()
            )
            drawCircle(color = SurfacePureWhite, radius = 12.dp.toPx(), center = tip)
            drawCircle(color = SkyBluePrimary, radius = 6.dp.toPx(), center = tip)
        }
    }
}

@Composable
private fun MiniSpectrumStrip(
    bins: List<Float>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SkyBlueSoftTint.copy(alpha = 0.65f))
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        if (bins.isEmpty()) return@Canvas
        val barWidth = size.width / bins.size
        bins.forEachIndexed { idx, value ->
            val h = (value.coerceIn(0.05f, 1f)) * size.height
            val x = idx * barWidth
            drawRect(
                color = if (kotlin.math.abs(idx - bins.size / 2) <= 2) SkyBluePrimary else SkyBlueGradientEnd.copy(alpha = 0.55f),
                topLeft = Offset(x + 1f, size.height - h),
                size = Size((barWidth - 2f).coerceAtLeast(1f), h)
            )
        }
    }
}

@Composable
private fun SweepActionTile(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) {
        Brush.verticalGradient(listOf(SkyBlueGradientEnd, SkyBluePrimary))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFF6F9FC), Color(0xFFF0F5FA)))
    }
    val tint = if (selected) Color.White else SlateSecondary

    Column(
        modifier = modifier
            .height(68.dp)
            .shadow(
                elevation = if (selected) 10.dp else 4.dp,
                shape = RoundedCornerShape(18.dp),
                ambientColor = SkyBluePrimary.copy(alpha = if (selected) 0.35f else 0.08f)
            )
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = if (selected) Color.White else SlatePrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
