package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.sdr.AntennaType
import com.example.sdr.UsbConnectionState
import com.example.sensor.OrientationSensorProvider
import com.example.ui.FoxHuntUiState
import com.example.ui.components.BorderlessCard
import com.example.ui.components.CircularHeaderButton
import com.example.ui.components.PillStatusToggle
import com.example.ui.components.SoftPillChip
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatFrequencyMhz
import com.example.ui.components.formatHeading
import com.example.ui.components.formatSnr
import com.example.ui.theme.IconCircleBg
import com.example.ui.theme.ShadowAmbientBlue
import com.example.ui.theme.ShadowSpotSoft
import com.example.ui.theme.SkyBlueGradientEnd
import com.example.ui.theme.SkyBluePrimary
import com.example.ui.theme.SkyBlueSoftTint
import com.example.ui.theme.SlatePrimary
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.SurfacePureWhite
import com.example.ui.theme.TabularNumericStyle
import java.util.Locale

@Composable
fun HomeScreen(
    uiState: FoxHuntUiState,
    onFilterSelected: (String) -> Unit,
    onQuickFreqSelected: (Long) -> Unit,
    onToggleBreadcrumbLogging: (Boolean) -> Unit,
    onSelectAntenna: (AntennaType) -> Unit,
    onConnectUsbClick: () -> Unit,
    onToggleAttenuator: (Boolean) -> Unit,
    onCycleAttenuatorStep: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenSettings: () -> Unit,
    onNavigateToSweep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isStreaming = uiState.usbState is UsbConnectionState.Connected && uiState.usbState.isStreamingIq
    val isUsbFdPending = uiState.usbState is UsbConnectionState.UsbClaimedPendingStream
    val hasAlert = uiState.dspMetrics.isOverloaded || uiState.orientation.isMagneticAnomaly || uiState.lastError != null
    val freqLabel = formatFrequencyMhz(uiState.settings.frequencyHz)
    val headingText = "${formatHeading(uiState.orientation.adjustedBearingDeg)} ${
        OrientationSensorProvider.cardinalLabel(uiState.orientation.adjustedBearingDeg)
    }"
    val sampleRateLabel = "${uiState.settings.sampleRateHz / 1_000} kSPS"

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(SkyBlueSoftTint, Color(0xFFD0E9FA)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = stringResource(R.string.cd_operator_avatar),
                            tint = SkyBluePrimary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.greeting_operator),
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateSecondary
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = SlatePrimary
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(IconCircleBg)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularHeaderButton(
                        icon = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.cd_search),
                        onClick = onOpenSearch,
                        containerColor = Color.Transparent,
                        modifier = Modifier.testTag("home_search_button")
                    )
                    CircularHeaderButton(
                        icon = Icons.Rounded.NotificationsNone,
                        contentDescription = stringResource(R.string.cd_alerts),
                        onClick = onOpenAlerts,
                        containerColor = Color.Transparent,
                        badgeDotColor = if (hasAlert) StatusWarning else null,
                        modifier = Modifier.testTag("home_alerts_button")
                    )
                    CircularHeaderButton(
                        icon = Icons.Rounded.Menu,
                        contentDescription = stringResource(R.string.cd_menu),
                        onClick = onOpenSettings,
                        containerColor = SurfacePureWhite.copy(alpha = 0.72f),
                        modifier = Modifier.testTag("home_menu_button")
                    )
                }
            }
        }

        // Hero Headline
        item {
            Column(modifier = Modifier.padding(top = 4.dp)) {
                Text(
                    text = stringResource(R.string.hero_headline),
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 31.sp, lineHeight = 36.sp),
                    color = SlatePrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.hero_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = SlateSecondary
                )
            }
        }

        // Functional Quick-Tune Strip (every pill performs a real action)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val freq2mSelected = uiState.settings.frequencyHz == 145_500_000L
                val freq70cmSelected = uiState.settings.frequencyHz == 433_920_000L
                SoftPillChip(
                    text = "145.500 MHz",
                    selected = freq2mSelected,
                    onClick = {
                        onFilterSelected("145.500 MHz")
                        onQuickFreqSelected(145_500_000L)
                    },
                    modifier = Modifier.testTag("filter_145_500")
                )
                SoftPillChip(
                    text = "433.92 MHz",
                    selected = freq70cmSelected,
                    onClick = {
                        onFilterSelected("433.92 MHz")
                        onQuickFreqSelected(433_920_000L)
                    },
                    modifier = Modifier.testTag("filter_433_92")
                )
                SoftPillChip(
                    text = "446.000 MHz",
                    selected = uiState.settings.frequencyHz == 446_000_000L,
                    onClick = {
                        onFilterSelected("446.000 MHz")
                        onQuickFreqSelected(446_000_000L)
                    },
                    modifier = Modifier.testTag("filter_446_000")
                )
                SoftPillChip(
                    text = "Custom Tune",
                    selected = false,
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("filter_custom_tune")
                )
            }
        }

        // Primary Sky-Blue Rounded Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .shadow(
                        elevation = 16.dp,
                        shape = RoundedCornerShape(46.dp),
                        ambientColor = SkyBluePrimary.copy(alpha = 0.35f),
                        spotColor = ShadowSpotSoft
                    )
                    .clip(RoundedCornerShape(46.dp))
                    .background(Brush.horizontalGradient(listOf(SkyBluePrimary, SkyBlueGradientEnd)))
                    .clickable(onClick = onNavigateToSweep)
                    .testTag("home_freq_banner")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width * 0.88f, size.height * 0.5f)
                    listOf(55f, 95f, 135f, 175f).forEachIndexed { idx, radius ->
                        drawCircle(
                            color = Color.White.copy(alpha = 0.14f - idx * 0.02f),
                            radius = radius * density * 0.45f,
                            center = center,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(SurfacePureWhite),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CellTower,
                            contentDescription = null,
                            tint = SkyBluePrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = freqLabel,
                                style = TabularNumericStyle.copy(
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "MHz",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                        Text(
                            text = when (val usb = uiState.usbState) {
                                is UsbConnectionState.Connected -> "Live ${usb.activeSamplingMode.shortLabel} • ${uiState.settings.modulation}"
                                is UsbConnectionState.UsbClaimedPendingStream -> "USB init failed • Tap Setup"
                                is UsbConnectionState.Connecting -> "Opening ${usb.transport}..."
                                is UsbConnectionState.PermissionRequired -> "USB Permission Required"
                                is UsbConnectionState.Error -> "Tap to configure RTL-SDR V3"
                                UsbConnectionState.Disconnected -> "Standby • Tap to Sweep"
                            },
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPillBadge(
                        text = stringResource(R.string.agc_off_badge),
                        backgroundColor = Color.White.copy(alpha = 0.9f),
                        textColor = SlatePrimary
                    )
                }
            }
        }

        // Active Mission Card (with track logging toggle + real antenna & SDR hardware cards)
        item {
            BorderlessCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 30.dp,
                elevation = 16.dp
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = uiState.activeMission?.name ?: "FoxHunt Mission #1",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (uiState.breadcrumbLoggingEnabled) "GPS track logging active" else "GPS track logging paused",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateSecondary
                            )
                        }
                        PillStatusToggle(
                            checked = uiState.breadcrumbLoggingEnabled,
                            onCheckedChange = onToggleBreadcrumbLogging,
                            modifier = Modifier.testTag("mission_log_toggle")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "${uiState.bearings.size}/${maxOf(3, uiState.bearings.size)}",
                                style = TabularNumericStyle.copy(
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SlatePrimary
                                )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Bearings Locked",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateSecondary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPillBadge(
                                    text = "SNR ${formatSnr(uiState.dspMetrics.snrDb)}",
                                    backgroundColor = SkyBlueSoftTint,
                                    textColor = SkyBluePrimary
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFFF3F7FC))
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text(
                                        text = headingText,
                                        style = TabularNumericStyle.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SlatePrimary
                                        )
                                    )
                                    Text(
                                        text = when {
                                            uiState.orientation.isMagneticAnomaly -> "Mag Anomaly"
                                            uiState.orientation.isCalibrated -> "Calibrated"
                                            else -> "Rotate fig-8"
                                        },
                                        fontSize = 11.sp,
                                        color = if (uiState.orientation.isMagneticAnomaly) StatusWarning else SlateSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Canvas(modifier = Modifier.size(26.dp)) {
                                    drawCircle(
                                        color = Color(0xFFD0DEEC),
                                        style = Stroke(width = 2.5.dp.toPx())
                                    )
                                    val rad = Math.toRadians((uiState.orientation.adjustedBearingDeg - 90f).toDouble())
                                    val end = Offset(
                                        center.x + (size.minDimension * 0.42f * kotlin.math.cos(rad)).toFloat(),
                                        center.y + (size.minDimension * 0.42f * kotlin.math.sin(rad)).toFloat()
                                    )
                                    drawLine(
                                        color = SkyBluePrimary,
                                        start = center,
                                        end = end,
                                        strokeWidth = 2.5.dp.toPx()
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Explicit Mutual-Exclusion Antenna Selector Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Select Antenna Type",
                            style = MaterialTheme.typography.labelLarge,
                            color = SlatePrimary
                        )
                        Text(
                            text = "Choose 1 active",
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AntennaSelectorCard(
                            type = AntennaType.YAGI_3EL,
                            imageRes = R.drawable.img_yagi_antenna,
                            imageDesc = stringResource(R.string.cd_yagi_antenna),
                            selected = uiState.antennaType == AntennaType.YAGI_3EL,
                            onSelect = { onSelectAntenna(AntennaType.YAGI_3EL) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("card_yagi_3el")
                        )
                        AntennaSelectorCard(
                            type = AntennaType.DIPOLE_LOOP,
                            imageRes = R.drawable.img_dipole_loop,
                            imageDesc = "Dipole / Magnetic Loop foxhunting antenna",
                            selected = uiState.antennaType == AntennaType.DIPOLE_LOOP,
                            onSelect = { onSelectAntenna(AntennaType.DIPOLE_LOOP) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("card_dipole_loop")
                        )
                    }
                }
            }
        }

        // RF Hardware Row: RTL-SDR V3 Dongle + Inline RF Attenuator (Radiall 3dB steps)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .shadow(
                            elevation = 12.dp,
                            shape = RoundedCornerShape(26.dp),
                            ambientColor = ShadowAmbientBlue,
                            spotColor = ShadowSpotSoft
                        )
                        .clip(RoundedCornerShape(26.dp))
                        .background(Brush.verticalGradient(listOf(SkyBlueGradientEnd, SkyBluePrimary)))
                        .clickable(onClick = onOpenSettings)
                        .testTag("card_rtlsdr_v3")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.hardware_rtlsdr),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            PillStatusToggle(
                                checked = isStreaming,
                                onCheckedChange = { if (isStreaming) onOpenSettings() else onConnectUsbClick() },
                                onBlueCard = true
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_rtlsdr_dongle),
                                contentDescription = stringResource(R.string.cd_rtlsdr_dongle),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp)
                            )
                        }
                        Text(
                            text = when {
                                isStreaming -> {
                                    val mode = (uiState.usbState as UsbConnectionState.Connected).activeSamplingMode.shortLabel
                                    "$mode • $sampleRateLabel"
                                }
                                isUsbFdPending -> "INIT FAILED • TAP"
                                uiState.usbState is UsbConnectionState.PermissionRequired -> "USB PERM REQ."
                                else -> "OFFLINE • TAP SETUP"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                BorderlessCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onCycleAttenuatorStep)
                        .testTag("card_rf_attenuator"),
                    cornerRadius = 26.dp,
                    elevation = 12.dp
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.hardware_attenuator),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = SlatePrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            PillStatusToggle(
                                checked = uiState.attenuatorEnabled,
                                onCheckedChange = onToggleAttenuator
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_rf_attenuator),
                                contentDescription = stringResource(R.string.cd_rf_attenuator),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp)
                            )
                        }
                        Text(
                            text = "${uiState.settings.attenuatorDb.toInt()} dB • Tap to step",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SlateSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Honest Connection Diagnostics Row
        if (!isStreaming && uiState.lastError != null) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(SkyBlueSoftTint)
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(StatusWarning)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = uiState.lastError,
                            style = MaterialTheme.typography.bodySmall,
                            color = SlatePrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Setup",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = SkyBluePrimary
                        )
                    }
                }
            }
        } else if (isStreaming) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(StatusSuccess)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = String.format(
                            Locale.US,
                            "Live 1024-pt DC-corrected FFT • Gain %.1f dB",
                            uiState.settings.tunerGainDb
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun AntennaSelectorCard(
    type: AntennaType,
    imageRes: Int,
    imageDesc: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(22.dp)
    val bgColor = if (selected) SkyBlueSoftTint else Color(0xFFF6F9FC)

    Box(
        modifier = modifier
            .shadow(
                elevation = if (selected) 10.dp else 4.dp,
                shape = shape,
                ambientColor = if (selected) SkyBluePrimary.copy(alpha = 0.25f) else ShadowAmbientBlue,
                spotColor = ShadowSpotSoft
            )
            .clip(shape)
            .background(bgColor)
            .then(
                if (selected) Modifier.border(2.dp, SkyBluePrimary, shape)
                else Modifier
            )
            .clickable(onClick = onSelect)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = type.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SlatePrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected antenna",
                        tint = SkyBluePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .border(1.8.dp, Color(0xFFCBD5E1), CircleShape)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = imageRes),
                    contentDescription = imageDesc,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = type.shortSpec,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) SkyBluePrimary else SlateSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
