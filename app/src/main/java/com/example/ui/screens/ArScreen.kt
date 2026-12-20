package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.sdr.RssiHistoryPoint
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
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningSoft
import com.example.ui.theme.SurfacePureWhite
import com.example.ui.theme.TabularNumericStyle
import com.google.ar.core.ArCoreApk
import java.util.Locale
import kotlin.math.abs

@Composable
fun ArScreen(
    uiState: FoxHuntUiState,
    onBack: () -> Unit,
    onRecalibrate: () -> Unit,
    onSelectGainDb: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var arAvailabilityLabel by remember { mutableStateOf("Checking ARCore...") }
    var gainMenuExpanded by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        val isArCoreInstalled = runCatching {
            context.packageManager.getPackageInfo("com.google.ar.core", 0)
            true
        }.getOrDefault(false)

        if (!isArCoreInstalled) {
            arAvailabilityLabel = "Sensor-Fused Horizon"
            return@LaunchedEffect
        }

        val avail = runCatching { ArCoreApk.getInstance().checkAvailability(context) }.getOrNull()
        arAvailabilityLabel = when (avail) {
            ArCoreApk.Availability.SUPPORTED_INSTALLED -> "ARCore Ready"
            ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD,
            ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED -> "ARCore Optional • Sensor Fusion"
            else -> "Sensor-Fused Horizon"
        }
    }

    val headingDeg = uiState.orientation.adjustedBearingDeg
    val targetAzimuth = uiState.bearingToEstimateDeg ?: uiState.bearings.lastOrNull()?.bearingTrueDeg ?: headingDeg
    val relativeAngle = ((targetAzimuth - headingDeg + 540f) % 360f) - 180f
    val cardinal = OrientationSensorProvider.cardinalLabel(headingDeg)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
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
                    modifier = Modifier.testTag("ar_back_button")
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.ar_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = SlatePrimary
                    )
                    Text(
                        text = "${uiState.activeMission?.name ?: "Mission #1"} • ${formatFrequencyMhz(uiState.settings.frequencyHz)} MHz",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateSecondary
                    )
                }
                CircularHeaderButton(
                    icon = Icons.Rounded.MyLocation,
                    contentDescription = stringResource(R.string.cd_recalibrate),
                    onClick = onRecalibrate,
                    tint = SkyBluePrimary,
                    modifier = Modifier.testTag("ar_recalibrate_button")
                )
            }
        }

        // Rounded AR Camera Viewport Card
        item {
            BorderlessCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(310.dp),
                cornerRadius = 32.dp,
                elevation = 16.dp
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (hasCameraPermission) {
                        CameraXPreview(
                            lifecycleOwner = lifecycleOwner,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        // Graceful soft horizon fallback with camera permission CTA
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF335C81), Color(0xFF6B9AC4), Color(0xFFD5E6F3))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.rationale_camera),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { cameraLauncher.launch(Manifest.permission.CAMERA) },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                                    modifier = Modifier.testTag("ar_enable_camera_button")
                                ) {
                                    Text("Enable Camera", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Top subtle scrim for crisp compass ticks legibility
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.42f), Color.Transparent)
                                )
                            )
                    )
                    // Bottom subtle scrim for pills & readout
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f))
                                )
                            )
                    )

                    // Top Compass Horizon Strip
                    CompassHorizonStrip(
                        headingDeg = headingDeg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp, start = 16.dp, end = 16.dp)
                    )

                    // Center Target Crosshair & Rotating Spatial Arrow
                    if (hasCameraPermission) {
                        Box(
                            modifier = Modifier.align(Alignment.Center),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(106.dp)) {
                                val r = size.minDimension * 0.36f
                                drawCircle(
                                    color = Color(0xFFB3E0FF).copy(alpha = 0.3f),
                                    radius = r * 1.15f,
                                    center = center
                                )
                                drawCircle(
                                    color = Color(0xFFB3E0FF),
                                    radius = r,
                                    center = center,
                                    style = Stroke(width = 3.dp.toPx())
                                )
                                // Crosshair ticks
                                val tick = 10.dp.toPx()
                                drawLine(Color.White, Offset(center.x, center.y - r - tick), Offset(center.x, center.y - r + tick * 0.6f), 2.5.dp.toPx(), StrokeCap.Round)
                                drawLine(Color.White, Offset(center.x, center.y + r - tick * 0.6f), Offset(center.x, center.y + r + tick), 2.5.dp.toPx(), StrokeCap.Round)
                                drawLine(Color.White, Offset(center.x - r - tick, center.y), Offset(center.x - r + tick * 0.6f, center.y), 2.5.dp.toPx(), StrokeCap.Round)
                                drawLine(Color.White, Offset(center.x + r - tick * 0.6f, center.y), Offset(center.x + r + tick, center.y), 2.5.dp.toPx(), StrokeCap.Round)
                            }
                            Icon(
                                imageVector = Icons.Rounded.Navigation,
                                contentDescription = "Target direction",
                                tint = Color.White,
                                modifier = Modifier
                                    .size(34.dp)
                                    .rotate(relativeAngle)
                            )
                        }
                    }

                    // Distance / Bearing Readout + Bottom Pills
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val distLabel = uiState.distanceToEstimateMeters?.let {
                            String.format(Locale.US, "Est. %.0f m • %s", it, formatHeading(targetAzimuth))
                        } ?: "Target ${formatHeading(targetAzimuth)}"
                        Text(
                            text = distLabel,
                            style = TabularNumericStyle.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        )
                        Text(
                            text = if (uiState.txEstimate != null) "Fox #1 TX Estimate • $arAvailabilityLabel" else "Lock 2+ bearings for range • $arAvailabilityLabel",
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 11.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            ArDarkPill("Freq: ${formatFrequencyMhz(uiState.settings.frequencyHz)} MHz • ${uiState.settings.modulation}")
                            ArDarkPill("Heading: ${formatHeading(headingDeg)} $cardinal")
                        }
                    }
                }
            }
        }

        // Signal History (RSSI) Bar Chart Card
        item {
            BorderlessCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 28.dp,
                elevation = 14.dp
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.section_signal_history),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Live 1s interval",
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        SignalHistoryBarChart(
                            history = uiState.rssiHistory.takeLast(5),
                            modifier = Modifier
                                .weight(1f)
                                .height(118.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.width(96.dp)
                        ) {
                            Text("Current:", fontSize = 12.sp, color = SlateSecondary)
                            StatusPillBadge(
                                text = formatDbm(uiState.dspMetrics.rssiDbm),
                                backgroundColor = SkyBlueSoftTint,
                                textColor = SkyBluePrimary
                            )
                            Text("SNR:", fontSize = 12.sp, color = SlateSecondary)
                            Text(
                                text = formatSnr(uiState.dspMetrics.snrDb),
                                style = TabularNumericStyle.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SlatePrimary
                                )
                            )
                            Text("Confidence:", fontSize = 12.sp, color = SlateSecondary)
                            val confPct = uiState.txEstimate?.let {
                                when (it.confidenceLabel) {
                                    "High" -> "92%"
                                    "Med" -> "70%"
                                    else -> "42%"
                                }
                            } ?: "—"
                            Text(
                                text = confPct,
                                style = TabularNumericStyle.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SlatePrimary
                                )
                            )
                        }
                    }
                }
            }
        }

        // ADC Overload Hint & Gain Control Card
        item {
            val isOver = uiState.dspMetrics.isOverloaded
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(26.dp), ambientColor = SkyBluePrimary.copy(alpha = 0.14f))
                    .clip(RoundedCornerShape(26.dp))
                    .background(if (isOver) StatusWarningSoft else SkyBlueSoftTint)
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = if (isOver) StatusWarning else SkyBluePrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isOver) "ADC Overload Active" else stringResource(R.string.adc_overload_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = SlatePrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isOver) {
                                String.format(
                                    Locale.US,
                                    "%.1f%% samples clipping ±127. Lower RF Gain immediately.",
                                    uiState.dspMetrics.overloadPercent
                                )
                            } else {
                                String.format(
                                    Locale.US,
                                    "Clipping %.2f%% • Close-in attenuation %s",
                                    uiState.dspMetrics.overloadPercent,
                                    if (uiState.attenuatorEnabled) "active (20 dB)" else "standby"
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(SurfacePureWhite.copy(alpha = 0.9f))
                                    .clickable { gainMenuExpanded = true }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                                    .testTag("ar_gain_dropdown"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = String.format(Locale.US, "Gain Control: %.1f dB", uiState.settings.tunerGainDb),
                                    style = TabularNumericStyle.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SlatePrimary
                                    )
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = SlateSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = gainMenuExpanded,
                                onDismissRequest = { gainMenuExpanded = false }
                            ) {
                                uiState.tunerGainsDb.filter {
                                    it in listOf(0.0, 7.7, 12.5, 14.4, 19.7, 25.4, 29.7, 36.4, 42.1, 49.6)
                                }.forEach { gain ->
                                    DropdownMenuItem(
                                        text = { Text(String.format(Locale.US, "%.1f dB", gain)) },
                                        onClick = {
                                            gainMenuExpanded = false
                                            onSelectGainDb(gain)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraXPreview(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                runCatching {
                    val provider = future.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview
                    )
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = modifier
    )
}

@Composable
private fun CompassHorizonStrip(
    headingDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val midX = size.width / 2f
        val pxPerDeg = size.width / 110f
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = 12.sp.toPx()
            isAntiAlias = true
            isFakeBoldText = true
        }
        val startDeg = (headingDeg - 55f).toInt()
        val endDeg = (headingDeg + 55f).toInt()
        for (d in startDeg..endDeg) {
            val norm = ((d % 360) + 360) % 360
            val x = midX + (d - headingDeg) * pxPerDeg
            if (x < 0f || x > size.width) continue
            val isMajor = norm % 30 == 0
            val isTick = norm % 5 == 0
            if (isTick) {
                val topY = if (isMajor) 26.dp.toPx() else 32.dp.toPx()
                val bottomY = 44.dp.toPx()
                val alpha = (1f - (abs(x - midX) / midX)).coerceIn(0.25f, 1f)
                drawLine(
                    color = Color.White.copy(alpha = alpha),
                    start = Offset(x, topY),
                    end = Offset(x, bottomY),
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.2.dp.toPx()
                )
            }
            if (isMajor) {
                val label = when (norm) {
                    0 -> "N"
                    90 -> "E"
                    180 -> "S"
                    270 -> "W"
                    else -> String.format(Locale.US, "%03d°", norm)
                }
                drawContext.canvas.nativeCanvas.drawText(label, x, 18.dp.toPx(), paint)
            }
        }
        // Center indicator notch
        drawLine(
            color = Color.White,
            start = Offset(midX, 22.dp.toPx()),
            end = Offset(midX, 50.dp.toPx()),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun SignalHistoryBarChart(
    history: List<RssiHistoryPoint>,
    modifier: Modifier = Modifier
) {
    if (history.isEmpty()) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(18.dp))
                .background(SkyBlueSoftTint.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Waiting for live I/Q stream...",
                style = MaterialTheme.typography.bodySmall,
                color = SlateSecondary
            )
        }
        return
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        history.forEachIndexed { idx, point ->
            val frac = ((point.rssiDbm + 100f) / 70f).coerceIn(0.18f, 1f)
            val isLatest = idx == history.lastIndex
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    text = if (isLatest) "${point.rssiDbm.toInt()} dBm" else "${point.rssiDbm.toInt()}",
                    style = TabularNumericStyle.copy(
                        fontSize = 10.sp,
                        fontWeight = if (isLatest) FontWeight.Bold else FontWeight.Medium,
                        color = if (isLatest) SlatePrimary else SlateSecondary
                    ),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((88 * frac).dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.verticalGradient(
                                if (isLatest) listOf(SkyBlueGradientEnd, SkyBluePrimary)
                                else listOf(Color(0xFF91CFFA), Color(0xFF6BBBF4))
                            )
                        )
                )
            }
        }
    }
}

@Composable
private fun ArDarkPill(text: String) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.48f))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            style = TabularNumericStyle.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White
            ),
            maxLines = 1
        )
    }
}
