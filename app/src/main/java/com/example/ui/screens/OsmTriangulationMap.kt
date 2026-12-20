package com.example.ui.screens

import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.triangulation.LatLon
import com.example.triangulation.TriangulationEngine
import com.example.ui.FoxHuntUiState
import com.example.ui.components.formatHeading
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import java.io.File

private val CartoPositronLightTileSource = XYTileSource(
    "CartoPositronLight",
    0,
    20,
    256,
    ".png",
    arrayOf(
        "https://a.basemaps.cartocdn.com/light_all/",
        "https://b.basemaps.cartocdn.com/light_all/",
        "https://c.basemaps.cartocdn.com/light_all/"
    ),
    "© OpenStreetMap contributors © CARTO"
)

/**
 * Native OpenStreetMap fallback powered by OSMDroid (zero API key required).
 * Renders CartoDB Positron light minimalist tiles matching #F4F7FA (or standard OSM Mapnik)
 * with real geographic bearing wedges, bidirectional dashed rays, GPS breadcrumbs,
 * confidence circle, and TX estimate marker.
 */
@Composable
fun OsmTriangulationMap(
    uiState: FoxHuntUiState,
    showWedges: Boolean,
    showBreadcrumbs: Boolean,
    useStandardOsmTiles: Boolean,
    onMapReady: (MapView) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val mapView = remember {
        Configuration.getInstance().apply {
            userAgentValue = "${BuildConfig.APPLICATION_ID}/${BuildConfig.VERSION_NAME}"
            osmdroidBasePath = File(context.cacheDir, "osmdroid").apply { mkdirs() }
            osmdroidTileCache = File(osmdroidBasePath, "tiles").apply { mkdirs() }
        }
        MapView(context).apply {
            setTileSource(CartoPositronLightTileSource)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 3.0
            maxZoomLevel = 20.0
            controller.setZoom(16.0)
            isTilesScaledToDpi = true
            setBackgroundColor(AndroidColor.parseColor("#EEF3F8"))
        }
    }

    LaunchedEffect(mapView) {
        onMapReady(mapView)
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    LaunchedEffect(useStandardOsmTiles) {
        mapView.setTileSource(
            if (useStandardOsmTiles) TileSourceFactory.MAPNIK else CartoPositronLightTileSource
        )
    }

    val initialCenter = remember(uiState.txEstimate, uiState.bearings, uiState.gpsLocation) {
        when {
            uiState.txEstimate != null -> GeoPoint(uiState.txEstimate.estimatedLat, uiState.txEstimate.estimatedLon)
            uiState.bearings.isNotEmpty() -> GeoPoint(uiState.bearings.last().latitude, uiState.bearings.last().longitude)
            uiState.gpsLocation.latitude != null && uiState.gpsLocation.longitude != null ->
                GeoPoint(uiState.gpsLocation.latitude, uiState.gpsLocation.longitude)
            else -> GeoPoint(-6.2088, 106.8456) // Sensible default before first GPS fix
        }
    }

    LaunchedEffect(uiState.gpsLocation.isLocked, uiState.bearings.size) {
        mapView.controller.setCenter(initialCenter)
    }

    AndroidView(
        factory = { mapView },
        update = { view ->
            view.overlays.clear()

            // 1. Bearing wedges & bidirectional Dipole/Loop rays
            if (showWedges) {
                uiState.bearings.forEach { b ->
                    val origin = LatLon(b.latitude, b.longitude)
                    val halfBw = b.beamwidthDeg / 2.0
                    val rayLen = 450.0
                    val left = TriangulationEngine.projectPoint(origin, b.bearingTrueDeg - halfBw, rayLen)
                    val right = TriangulationEngine.projectPoint(origin, b.bearingTrueDeg + halfBw, rayLen)
                    val mid = TriangulationEngine.projectPoint(origin, b.bearingTrueDeg.toDouble(), rayLen)

                    val wedge = Polygon(view).apply {
                        points = listOf(
                            GeoPoint(origin.lat, origin.lon),
                            GeoPoint(left.lat, left.lon),
                            GeoPoint(mid.lat, mid.lon),
                            GeoPoint(right.lat, right.lon)
                        )
                        fillPaint.color = AndroidColor.argb(42, 30, 152, 232)
                        outlinePaint.color = AndroidColor.argb(120, 30, 152, 232)
                        outlinePaint.strokeWidth = 2.5f
                    }
                    view.overlays.add(wedge)

                    if (b.isBidirectional) {
                        val back = TriangulationEngine.projectPoint(
                            origin,
                            (b.bearingTrueDeg + 180.0) % 360.0,
                            rayLen
                        )
                        val backRay = Polyline(view).apply {
                            setPoints(listOf(GeoPoint(origin.lat, origin.lon), GeoPoint(back.lat, back.lon)))
                            outlinePaint.color = AndroidColor.argb(150, 30, 152, 232)
                            outlinePaint.strokeWidth = 4f
                            outlinePaint.pathEffect = DashPathEffect(floatArrayOf(16f, 12f), 0f)
                        }
                        view.overlays.add(backRay)
                    }

                    val marker = Marker(view).apply {
                        position = GeoPoint(b.latitude, b.longitude)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        title = "${b.label} (${formatHeading(b.bearingTrueDeg)})"
                        snippet = "Conf. ${b.confidenceLabel} • SNR ${b.snrDb.toInt()} dB"
                    }
                    view.overlays.add(marker)
                }
            }

            // 2. GPS Breadcrumb trail
            if (showBreadcrumbs && uiState.breadcrumbs.size >= 2) {
                val trail = Polyline(view).apply {
                    setPoints(uiState.breadcrumbs.map { GeoPoint(it.latitude, it.longitude) })
                    outlinePaint.color = AndroidColor.argb(190, 30, 152, 232)
                    outlinePaint.strokeWidth = 6f
                }
                view.overlays.add(trail)
            }

            // 3. Confidence radius circles & TX Estimate pin
            uiState.txEstimate?.let { est ->
                val centerPt = GeoPoint(est.estimatedLat, est.estimatedLon)
                val outerCircle = Polygon(view).apply {
                    points = Polygon.pointsAsCircle(centerPt, est.cepRadiusMeters * 1.4)
                    fillPaint.color = AndroidColor.argb(38, 30, 152, 232)
                    outlinePaint.color = AndroidColor.TRANSPARENT
                }
                val innerCircle = Polygon(view).apply {
                    points = Polygon.pointsAsCircle(centerPt, est.cepRadiusMeters * 0.7)
                    fillPaint.color = AndroidColor.argb(64, 245, 158, 11)
                    outlinePaint.color = AndroidColor.argb(180, 239, 68, 68)
                    outlinePaint.strokeWidth = 3f
                }
                val txMarker = Marker(view).apply {
                    position = centerPt
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    title = "TX ESTIMATE"
                    snippet = "CEP ±${est.cepRadiusMeters.toInt()} m • ${est.confidenceLabel}"
                }
                view.overlays.add(outerCircle)
                view.overlays.add(innerCircle)
                view.overlays.add(txMarker)
            }

            // 4. Current live observer GPS marker
            if (uiState.gpsLocation.latitude != null && uiState.gpsLocation.longitude != null) {
                val me = GeoPoint(uiState.gpsLocation.latitude, uiState.gpsLocation.longitude)
                val accuracyCircle = Polygon(view).apply {
                    points = Polygon.pointsAsCircle(me, (uiState.gpsLocation.accuracyMeters ?: 5f).toDouble())
                    fillPaint.color = AndroidColor.argb(45, 16, 185, 129)
                    outlinePaint.color = AndroidColor.argb(160, 16, 185, 129)
                    outlinePaint.strokeWidth = 2f
                }
                view.overlays.add(accuracyCircle)
            }

            view.invalidate()
        },
        modifier = modifier
    )
}
