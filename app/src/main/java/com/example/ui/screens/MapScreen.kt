package com.example.ui.screens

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.BearingEntity
import com.example.sensor.OrientationSensorProvider
import com.example.triangulation.LatLon
import com.example.triangulation.TriangulationEngine
import com.example.ui.FoxHuntUiState
import com.example.ui.components.BorderlessCard
import com.example.ui.components.CircularHeaderButton
import com.example.ui.components.EmptyDataBanner
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatFrequencyMhz
import com.example.ui.components.formatHeading
import com.example.ui.theme.SkyBluePrimary
import com.example.ui.theme.SkyBlueSoftTint
import com.example.ui.theme.SlatePrimary
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningSoft
import com.example.ui.theme.SurfacePureWhite
import com.example.ui.theme.TabularNumericStyle
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polygon
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory as MlCameraUpdateFactory
import org.maplibre.android.geometry.LatLng as MlLatLng
import org.maplibre.android.maps.MapLibreMap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val LIGHT_MINIMAL_MAP_STYLE = """
[
  {"elementType":"geometry","stylers":[{"color":"#eef3f8"}]},
  {"elementType":"labels.text.fill","stylers":[{"color":"#64748b"}]},
  {"elementType":"labels.text.stroke","stylers":[{"color":"#f4f7fa"}]},
  {"featureType":"poi","stylers":[{"visibility":"off"}]},
  {"featureType":"road","elementType":"geometry","stylers":[{"color":"#ffffff"}]},
  {"featureType":"road.arterial","elementType":"geometry","stylers":[{"color":"#f8fafc"}]},
  {"featureType":"water","elementType":"geometry","stylers":[{"color":"#d4eaf9"}]},
  {"featureType":"landscape.natural","elementType":"geometry","stylers":[{"color":"#e8f1ee"}]}
]
"""

@Composable
fun MapScreen(
    uiState: FoxHuntUiState,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onDeleteBearing: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var showWedges by remember { mutableStateOf(true) }
    var showBreadcrumbs by remember { mutableStateOf(true) }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var useDetailedStyle by remember { mutableStateOf(false) }
    val hasValidMapsKey = remember {
        BuildConfig.MAPS_API_KEY.isNotBlank() && BuildConfig.MAPS_API_KEY != "MY_MAPS_API_KEY"
    }

    val defaultLatLng = remember(uiState.txEstimate, uiState.bearings, uiState.gpsLocation) {
        when {
            uiState.txEstimate != null -> LatLng(uiState.txEstimate.estimatedLat, uiState.txEstimate.estimatedLon)
            uiState.bearings.isNotEmpty() -> LatLng(uiState.bearings.last().latitude, uiState.bearings.last().longitude)
            uiState.gpsLocation.latitude != null && uiState.gpsLocation.longitude != null ->
                LatLng(uiState.gpsLocation.latitude, uiState.gpsLocation.longitude)
            else -> LatLng(-6.2088, 106.8456)
        }
    }

    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(defaultLatLng, 16f)
    }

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
                    modifier = Modifier.testTag("map_back_button")
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.map_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = SlatePrimary
                    )
                    Text(
                        text = "${uiState.activeMission?.name ?: "Mission #1"} • ${formatFrequencyMhz(uiState.settings.frequencyHz)} MHz",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SkyBlueSoftTint)
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CellTower,
                            contentDescription = null,
                            tint = SkyBluePrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "RTL-SDR",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlatePrimary
                        )
                    }
                }
            }
        }

        // Main Map Card
        item {
            BorderlessCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(410.dp),
                cornerRadius = 32.dp,
                elevation = 16.dp
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (hasValidMapsKey) {
                        GoogleMap(
                            modifier = Modifier.fillMaxSize(),
                            cameraPositionState = cameraState,
                            properties = MapProperties(
                                mapStyleOptions = MapStyleOptions(LIGHT_MINIMAL_MAP_STYLE),
                                isMyLocationEnabled = uiState.gpsLocation.isLocked
                            ),
                            uiSettings = MapUiSettings(
                                zoomControlsEnabled = false,
                                myLocationButtonEnabled = false,
                                compassEnabled = false
                            )
                        ) {
                            // Bearing wedges / bidirectional rays
                            if (showWedges) {
                                uiState.bearings.forEach { b ->
                                    val origin = LatLon(b.latitude, b.longitude)
                                    val halfBw = b.beamwidthDeg / 2.0
                                    val rayLen = 450.0
                                    val left = TriangulationEngine.projectPoint(origin, b.bearingTrueDeg - halfBw, rayLen)
                                    val right = TriangulationEngine.projectPoint(origin, b.bearingTrueDeg + halfBw, rayLen)
                                    val centerEnd = TriangulationEngine.projectPoint(origin, b.bearingTrueDeg.toDouble(), rayLen)

                                    Polygon(
                                        points = listOf(
                                            LatLng(origin.lat, origin.lon),
                                            LatLng(left.lat, left.lon),
                                            LatLng(centerEnd.lat, centerEnd.lon),
                                            LatLng(right.lat, right.lon)
                                        ),
                                        fillColor = SkyBluePrimary.copy(alpha = 0.16f),
                                        strokeColor = SkyBluePrimary.copy(alpha = 0.45f),
                                        strokeWidth = 2f
                                    )

                                    if (b.isBidirectional) {
                                        val backEnd = TriangulationEngine.projectPoint(
                                            origin,
                                            (b.bearingTrueDeg + 180.0) % 360.0,
                                            rayLen
                                        )
                                        Polyline(
                                            points = listOf(LatLng(origin.lat, origin.lon), LatLng(backEnd.lat, backEnd.lon)),
                                            color = SkyBluePrimary.copy(alpha = 0.55f),
                                            width = 3f,
                                            pattern = listOf(Dash(16f), Gap(10f))
                                        )
                                    }

                                    Marker(
                                        state = MarkerState(position = LatLng(b.latitude, b.longitude)),
                                        title = "${b.label} (${formatHeading(b.bearingTrueDeg)})",
                                        snippet = "SNR ${b.snrDb.toInt()} dB • ${b.confidenceLabel}"
                                    )
                                }
                            }

                            // GPS Breadcrumbs trail
                            if (showBreadcrumbs && uiState.breadcrumbs.size >= 2) {
                                Polyline(
                                    points = uiState.breadcrumbs.map { LatLng(it.latitude, it.longitude) },
                                    color = SkyBluePrimary.copy(alpha = 0.7f),
                                    width = 6f
                                )
                            }

                            // Confidence ellipse & heatmap circles at TX Estimate
                            uiState.txEstimate?.let { est ->
                                val center = LatLng(est.estimatedLat, est.estimatedLon)
                                Circle(
                                    center = center,
                                    radius = est.cepRadiusMeters * 1.4,
                                    fillColor = SkyBluePrimary.copy(alpha = 0.14f),
                                    strokeColor = Color.Transparent
                                )
                                Circle(
                                    center = center,
                                    radius = est.cepRadiusMeters * 0.7,
                                    fillColor = StatusWarning.copy(alpha = 0.25f),
                                    strokeColor = StatusDanger.copy(alpha = 0.65f),
                                    strokeWidth = 2f
                                )
                                Marker(
                                    state = MarkerState(position = center),
                                    title = "TX ESTIMATE",
                                    snippet = "CEP ±${est.cepRadiusMeters.toInt()} m • ${est.confidenceLabel}"
                                )
                            }
                        }
                    } else {
                        // Watermark-free OpenFreeMap vector tiles (MapLibre) fallback when MAPS_API_KEY is unset
                        MapLibreTriangulationMap(
                            uiState = uiState,
                            showWedges = showWedges,
                            showBreadcrumbs = showBreadcrumbs,
                            useDetailedStyle = useDetailedStyle,
                            onMapReady = { mapLibreMap = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Top Floating Accuracy Pill
                    val topText = when {
                        uiState.txEstimate != null ->
                            "${uiState.bearings.size} Bearings • Est. Accuracy: ${uiState.txEstimate.confidenceLabel} (±${uiState.txEstimate.cepRadiusMeters.toInt()}m)"
                        uiState.bearings.size == 1 ->
                            "1 Bearing Locked • Move laterally & lock #2"
                        else ->
                            "0 Bearings • Lock 2+ bearings to triangulate"
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 14.dp, start = 14.dp, end = 14.dp)
                            .shadow(8.dp, CircleShape, ambientColor = SkyBluePrimary.copy(alpha = 0.2f))
                            .clip(CircleShape)
                            .background(SurfacePureWhite.copy(alpha = 0.94f))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = SlatePrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = topText,
                            style = TabularNumericStyle.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SlatePrimary
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Floating Right Controls (+, -, recenter, layers)
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularHeaderButton(
                            icon = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.cd_zoom_in),
                            onClick = {
                                if (hasValidMapsKey) {
                                    scope.launch { cameraState.animate(CameraUpdateFactory.zoomIn()) }
                                } else {
                                    mapLibreMap?.animateCamera(MlCameraUpdateFactory.zoomIn(), 250)
                                }
                            },
                            containerColor = SurfacePureWhite.copy(alpha = 0.95f),
                            modifier = Modifier
                                .shadow(6.dp, CircleShape)
                                .testTag("map_zoom_in")
                        )
                        CircularHeaderButton(
                            icon = Icons.Rounded.Remove,
                            contentDescription = stringResource(R.string.cd_zoom_out),
                            onClick = {
                                if (hasValidMapsKey) {
                                    scope.launch { cameraState.animate(CameraUpdateFactory.zoomOut()) }
                                } else {
                                    mapLibreMap?.animateCamera(MlCameraUpdateFactory.zoomOut(), 250)
                                }
                            },
                            containerColor = SurfacePureWhite.copy(alpha = 0.95f),
                            modifier = Modifier
                                .shadow(6.dp, CircleShape)
                                .testTag("map_zoom_out")
                        )
                        CircularHeaderButton(
                            icon = Icons.Rounded.MyLocation,
                            contentDescription = stringResource(R.string.cd_recenter),
                            onClick = {
                                if (hasValidMapsKey) {
                                    scope.launch {
                                        cameraState.animate(CameraUpdateFactory.newLatLngZoom(defaultLatLng, 16f))
                                    }
                                } else {
                                    mapLibreMap?.animateCamera(
                                        MlCameraUpdateFactory.newLatLngZoom(
                                            MlLatLng(defaultLatLng.latitude, defaultLatLng.longitude),
                                            16.0
                                        ),
                                        400
                                    )
                                }
                            },
                            containerColor = SurfacePureWhite.copy(alpha = 0.95f),
                            modifier = Modifier
                                .shadow(6.dp, CircleShape)
                                .testTag("map_recenter")
                        )
                        CircularHeaderButton(
                            icon = Icons.Rounded.Layers,
                            contentDescription = stringResource(R.string.cd_layers),
                            onClick = {
                                showWedges = !showWedges
                                showBreadcrumbs = !showBreadcrumbs
                            },
                            containerColor = if (showWedges) SkyBlueSoftTint else SurfacePureWhite.copy(alpha = 0.95f),
                            tint = if (showWedges) SkyBluePrimary else SlatePrimary,
                            modifier = Modifier
                                .shadow(6.dp, CircleShape)
                                .testTag("map_layers")
                        )
                    }

                    // Bottom floating distance pill
                    val distText = uiState.distanceToEstimateMeters?.let {
                        String.format(Locale.US, "Est. %.0f m", it)
                    } ?: if (!hasValidMapsKey) {
                        if (useDetailedStyle) "OpenFreeMap Liberty" else "OpenFreeMap Light"
                    } else {
                        "Awaiting Fix"
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                            .shadow(6.dp, CircleShape)
                            .clip(CircleShape)
                            .background(SurfacePureWhite.copy(alpha = 0.94f))
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = distText,
                            style = TabularNumericStyle.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SlatePrimary
                            )
                        )
                    }
                }
            }
        }

        // Geometry warning or missing Maps key note
        if (uiState.txEstimate?.isWeakGeometry == true) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(StatusWarningSoft)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StatusWarning)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = uiState.txEstimate.geometryWarning ?: "Weak crossing angle geometry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlatePrimary
                    )
                }
            }
        } else if (!hasValidMapsKey) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(SkyBlueSoftTint)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.maps_key_missing_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(SurfacePureWhite)
                            .clickable { useDetailedStyle = !useDetailedStyle }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("map_style_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (useDetailedStyle) "Positron" else "Liberty",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SkyBluePrimary
                        )
                    }
                }
            }
        }

        // Locked Bearings Section
        item {
            Text(
                text = stringResource(R.string.section_locked_bearings),
                style = MaterialTheme.typography.titleLarge,
                color = SlatePrimary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (uiState.bearings.isEmpty()) {
            item {
                EmptyDataBanner(
                    title = "No locked bearings yet",
                    subtitle = "Head to Sweep & Lock, point your directional antenna for peak signal, and lock 2+ GPS positions to triangulate.",
                    icon = Icons.Rounded.Explore
                )
            }
        } else {
            itemsIndexed(uiState.bearings, key = { _, b -> b.id }) { _, bearing ->
                BearingHistoryRow(
                    bearing = bearing,
                    onDelete = { onDeleteBearing(bearing.id) }
                )
            }
        }
    }
}

@Composable
private fun BearingHistoryRow(
    bearing: BearingEntity,
    onDelete: () -> Unit
) {
    val timeStr = remember(bearing.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(bearing.timestampMs))
    }
    val cardinal = OrientationSensorProvider.cardinalLabel(bearing.bearingTrueDeg)

    BorderlessCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        elevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(SkyBlueSoftTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Navigation,
                    contentDescription = null,
                    tint = SlatePrimary,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(bearing.bearingTrueDeg)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${bearing.label} • ${formatHeading(bearing.bearingTrueDeg)} $cardinal",
                    style = TabularNumericStyle.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = SlatePrimary
                    )
                )
                Text(
                    text = "Conf. ${bearing.confidenceLabel} • ${bearing.snrDb.toInt()} dB • ±${bearing.gpsAccuracyM.toInt()}m",
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateSecondary
                )
            }
            Text(
                text = timeStr,
                style = TabularNumericStyle.copy(fontSize = 12.sp, color = SlateSecondary)
            )
            CircularHeaderButton(
                icon = Icons.Rounded.DeleteOutline,
                contentDescription = stringResource(R.string.cd_delete_bearing),
                onClick = onDelete,
                containerColor = Color.Transparent,
                tint = SlateSecondary
            )
        }
    }
}
