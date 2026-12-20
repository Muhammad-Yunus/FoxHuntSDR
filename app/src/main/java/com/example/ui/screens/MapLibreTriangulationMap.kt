package com.example.ui.screens

import android.graphics.Color as AndroidColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.sensor.OrientationSensorProvider
import com.example.triangulation.LatLon
import com.example.triangulation.TriangulationEngine
import com.example.ui.FoxHuntUiState
import com.example.ui.components.formatHeading
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.max

private const val OPENFREEMAP_POSITRON = "https://tiles.openfreemap.org/styles/positron"
private const val OPENFREEMAP_LIBERTY = "https://tiles.openfreemap.org/styles/liberty"

private const val SRC_WEDGES = "foxhunt-wedges-src"
private const val SRC_BACK_RAYS = "foxhunt-back-rays-src"
private const val SRC_BREADCRUMBS = "foxhunt-breadcrumbs-src"
private const val SRC_TX_OUTER = "foxhunt-tx-outer-src"
private const val SRC_TX_INNER = "foxhunt-tx-inner-src"
private const val SRC_BEARING_PTS = "foxhunt-bearing-pts-src"
private const val SRC_TX_PT = "foxhunt-tx-pt-src"
private const val SRC_GPS_PT = "foxhunt-gps-pt-src"

/**
 * Watermark-free, zero-API-key vector map powered by MapLibre Native Android + OpenFreeMap.
 * Renders crisp Positron Light (or Liberty color) vector tiles with sleek sky-blue bearing
 * wedges, dashed bidirectional rays, white-halo dot markers, pill labels, and TX bullseye.
 */
@Composable
fun MapLibreTriangulationMap(
    uiState: FoxHuntUiState,
    showWedges: Boolean,
    showBreadcrumbs: Boolean,
    useDetailedStyle: Boolean,
    onMapReady: (MapLibreMap) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember(context.applicationContext) {
        MapLibre.getInstance(context.applicationContext)
        true
    }

    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    var activeStyle by remember { mutableStateOf<Style?>(null) }
    var didCenterOnce by remember { mutableStateOf(false) }

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
            getMapAsync { map ->
                map.uiSettings.apply {
                    isAttributionEnabled = true
                    isLogoEnabled = false
                    isCompassEnabled = false
                    isRotateGesturesEnabled = true
                    isTiltGesturesEnabled = false
                }
                mapInstance = map
                onMapReady(map)
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    val styleUrl = if (useDetailedStyle) OPENFREEMAP_LIBERTY else OPENFREEMAP_POSITRON

    LaunchedEffect(mapInstance, styleUrl) {
        val map = mapInstance ?: return@LaunchedEffect
        activeStyle = null
        map.setStyle(styleUrl) { style ->
            installTriangulationLayers(style)
            activeStyle = style
        }
    }

    val targetLatLng = remember(uiState.txEstimate, uiState.bearings, uiState.gpsLocation) {
        when {
            uiState.txEstimate != null -> LatLng(uiState.txEstimate.estimatedLat, uiState.txEstimate.estimatedLon)
            uiState.bearings.isNotEmpty() -> LatLng(uiState.bearings.last().latitude, uiState.bearings.last().longitude)
            uiState.gpsLocation.latitude != null && uiState.gpsLocation.longitude != null ->
                LatLng(uiState.gpsLocation.latitude, uiState.gpsLocation.longitude)
            else -> LatLng(-6.2088, 106.8456)
        }
    }

    // Center camera on first valid GPS / bearing fix
    LaunchedEffect(mapInstance, uiState.gpsLocation.isLocked, uiState.bearings.size) {
        val map = mapInstance ?: return@LaunchedEffect
        if (!didCenterOnce) {
            map.cameraPosition = CameraPosition.Builder()
                .target(targetLatLng)
                .zoom(16.0)
                .build()
            if (uiState.gpsLocation.isLocked || uiState.bearings.isNotEmpty()) {
                didCenterOnce = true
            }
        } else if (uiState.bearings.isNotEmpty()) {
            map.animateCamera(CameraUpdateFactory.newLatLng(targetLatLng), 450)
        }
    }

    // Push live triangulation GeoJSON data into vector layers without recreating markers
    LaunchedEffect(
        activeStyle,
        uiState.bearings,
        uiState.breadcrumbs,
        uiState.txEstimate,
        uiState.gpsLocation,
        showWedges,
        showBreadcrumbs
    ) {
        val style = activeStyle ?: return@LaunchedEffect
        updateTriangulationSources(style, uiState, showWedges, showBreadcrumbs)
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier
    )
}

private fun installTriangulationLayers(style: Style) {
    val empty = FeatureCollection.fromFeatures(emptyList())

    style.addSource(GeoJsonSource(SRC_WEDGES, empty))
    style.addSource(GeoJsonSource(SRC_BACK_RAYS, empty))
    style.addSource(GeoJsonSource(SRC_BREADCRUMBS, empty))
    style.addSource(GeoJsonSource(SRC_TX_OUTER, empty))
    style.addSource(GeoJsonSource(SRC_TX_INNER, empty))
    style.addSource(GeoJsonSource(SRC_BEARING_PTS, empty))
    style.addSource(GeoJsonSource(SRC_TX_PT, empty))
    style.addSource(GeoJsonSource(SRC_GPS_PT, empty))

    // 1. Bearing wedges (soft translucent #1E98E8 cones)
    style.addLayer(
        FillLayer("foxhunt-wedges-fill", SRC_WEDGES).withProperties(
            PropertyFactory.fillColor(AndroidColor.parseColor("#1E98E8")),
            PropertyFactory.fillOpacity(0.16f)
        )
    )
    style.addLayer(
        LineLayer("foxhunt-wedges-line", SRC_WEDGES).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#1E98E8")),
            PropertyFactory.lineOpacity(0.45f),
            PropertyFactory.lineWidth(1.5f)
        )
    )

    // 2. Dipole / Loop 180° dashed ambiguity ray
    style.addLayer(
        LineLayer("foxhunt-back-rays-line", SRC_BACK_RAYS).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#1E98E8")),
            PropertyFactory.lineOpacity(0.60f),
            PropertyFactory.lineWidth(2.0f),
            PropertyFactory.lineDasharray(arrayOf(4f, 3f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND)
        )
    )

    // 3. GPS Breadcrumb trail
    style.addLayer(
        LineLayer("foxhunt-breadcrumbs-line", SRC_BREADCRUMBS).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#0EA5E9")),
            PropertyFactory.lineOpacity(0.85f),
            PropertyFactory.lineWidth(3.5f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
        )
    )

    // 4. TX Estimate radial heat zones
    style.addLayer(
        FillLayer("foxhunt-tx-outer-fill", SRC_TX_OUTER).withProperties(
            PropertyFactory.fillColor(AndroidColor.parseColor("#1E98E8")),
            PropertyFactory.fillOpacity(0.14f)
        )
    )
    style.addLayer(
        FillLayer("foxhunt-tx-inner-fill", SRC_TX_INNER).withProperties(
            PropertyFactory.fillColor(AndroidColor.parseColor("#F59E0B")),
            PropertyFactory.fillOpacity(0.28f)
        )
    )
    style.addLayer(
        LineLayer("foxhunt-tx-inner-line", SRC_TX_INNER).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#EF4444")),
            PropertyFactory.lineOpacity(0.70f),
            PropertyFactory.lineWidth(1.8f)
        )
    )

    // 5. Bearing station dots (clean white halo + sky blue core + crisp label)
    style.addLayer(
        CircleLayer("foxhunt-bearing-pts-halo", SRC_BEARING_PTS).withProperties(
            PropertyFactory.circleRadius(8.5f),
            PropertyFactory.circleColor(AndroidColor.WHITE),
            PropertyFactory.circleOpacity(0.96f),
            PropertyFactory.circleStrokeColor(AndroidColor.parseColor("#1E98E8")),
            PropertyFactory.circleStrokeWidth(1.0f),
            PropertyFactory.circleStrokeOpacity(0.25f)
        )
    )
    style.addLayer(
        CircleLayer("foxhunt-bearing-pts-dot", SRC_BEARING_PTS).withProperties(
            PropertyFactory.circleRadius(5.5f),
            PropertyFactory.circleColor(AndroidColor.parseColor("#1E98E8"))
        )
    )
    style.addLayer(
        SymbolLayer("foxhunt-bearing-pts-label", SRC_BEARING_PTS).withProperties(
            PropertyFactory.textField(Expression.get("label")),
            PropertyFactory.textSize(11.5f),
            PropertyFactory.textColor(AndroidColor.parseColor("#0F172A")),
            PropertyFactory.textHaloColor(AndroidColor.WHITE),
            PropertyFactory.textHaloWidth(2.4f),
            PropertyFactory.textOffset(arrayOf(0f, -1.55f)),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_BOTTOM),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true)
        )
    )

    // 6. Live observer GPS dot (soft green halo + white rim + emerald core)
    style.addLayer(
        CircleLayer("foxhunt-gps-pulse", SRC_GPS_PT).withProperties(
            PropertyFactory.circleRadius(14f),
            PropertyFactory.circleColor(AndroidColor.parseColor("#10B981")),
            PropertyFactory.circleOpacity(0.20f)
        )
    )
    style.addLayer(
        CircleLayer("foxhunt-gps-halo", SRC_GPS_PT).withProperties(
            PropertyFactory.circleRadius(7.5f),
            PropertyFactory.circleColor(AndroidColor.WHITE)
        )
    )
    style.addLayer(
        CircleLayer("foxhunt-gps-dot", SRC_GPS_PT).withProperties(
            PropertyFactory.circleRadius(4.8f),
            PropertyFactory.circleColor(AndroidColor.parseColor("#10B981"))
        )
    )

    // 7. TX Estimate bullseye reticle + label
    style.addLayer(
        CircleLayer("foxhunt-tx-halo", SRC_TX_PT).withProperties(
            PropertyFactory.circleRadius(12f),
            PropertyFactory.circleColor(AndroidColor.WHITE)
        )
    )
    style.addLayer(
        CircleLayer("foxhunt-tx-ring", SRC_TX_PT).withProperties(
            PropertyFactory.circleRadius(7.5f),
            PropertyFactory.circleColor(AndroidColor.TRANSPARENT),
            PropertyFactory.circleStrokeColor(AndroidColor.parseColor("#EF4444")),
            PropertyFactory.circleStrokeWidth(2.6f)
        )
    )
    style.addLayer(
        CircleLayer("foxhunt-tx-core", SRC_TX_PT).withProperties(
            PropertyFactory.circleRadius(3.2f),
            PropertyFactory.circleColor(AndroidColor.parseColor("#EF4444"))
        )
    )
    style.addLayer(
        SymbolLayer("foxhunt-tx-label", SRC_TX_PT).withProperties(
            PropertyFactory.textField("TX ESTIMATE"),
            PropertyFactory.textSize(11f),
            PropertyFactory.textColor(AndroidColor.parseColor("#B91C1C")),
            PropertyFactory.textHaloColor(AndroidColor.WHITE),
            PropertyFactory.textHaloWidth(2.6f),
            PropertyFactory.textOffset(arrayOf(0f, 1.45f)),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true)
        )
    )
}

private fun updateTriangulationSources(
    style: Style,
    uiState: FoxHuntUiState,
    showWedges: Boolean,
    showBreadcrumbs: Boolean
) {
    val wedgeFeatures = mutableListOf<Feature>()
    val backRayFeatures = mutableListOf<Feature>()
    val pointFeatures = mutableListOf<Feature>()

    if (showWedges) {
        uiState.bearings.forEachIndexed { idx, b ->
            val origin = LatLon(b.latitude, b.longitude)
            val halfBw = b.beamwidthDeg / 2.0
            val rayLen = 450.0
            val arcSteps = 8
            val ring = mutableListOf<Point>()
            ring.add(Point.fromLngLat(origin.lon, origin.lat))
            for (s in 0..arcSteps) {
                val az = b.bearingTrueDeg - halfBw + (b.beamwidthDeg * (s.toDouble() / arcSteps))
                val p = TriangulationEngine.projectPoint(origin, az, rayLen)
                ring.add(Point.fromLngLat(p.lon, p.lat))
            }
            ring.add(Point.fromLngLat(origin.lon, origin.lat))
            wedgeFeatures.add(Feature.fromGeometry(Polygon.fromLngLats(listOf(ring))))

            if (b.isBidirectional) {
                val back = TriangulationEngine.projectPoint(
                    origin,
                    (b.bearingTrueDeg + 180.0) % 360.0,
                    rayLen
                )
                backRayFeatures.add(
                    Feature.fromGeometry(
                        LineString.fromLngLats(
                            listOf(
                                Point.fromLngLat(origin.lon, origin.lat),
                                Point.fromLngLat(back.lon, back.lat)
                            )
                        )
                    )
                )
            }

            val cardinal = OrientationSensorProvider.cardinalLabel(b.bearingTrueDeg)
            val shortTag = "P${idx + 1} · ${formatHeading(b.bearingTrueDeg)} $cardinal"
            pointFeatures.add(
                Feature.fromGeometry(Point.fromLngLat(origin.lon, origin.lat)).apply {
                    addStringProperty("label", shortTag)
                }
            )
        }
    }

    val crumbFeatures = if (showBreadcrumbs && uiState.breadcrumbs.size >= 2) {
        listOf(
            Feature.fromGeometry(
                LineString.fromLngLats(
                    uiState.breadcrumbs.map { Point.fromLngLat(it.longitude, it.latitude) }
                )
            )
        )
    } else emptyList()

    val outerZone = mutableListOf<Feature>()
    val innerZone = mutableListOf<Feature>()
    val txPt = mutableListOf<Feature>()
    uiState.txEstimate?.let { est ->
        val center = LatLon(est.estimatedLat, est.estimatedLon)
        val rOuter = max(14.0, est.cepRadiusMeters * 1.4)
        val rInner = max(7.0, est.cepRadiusMeters * 0.7)
        outerZone.add(Feature.fromGeometry(buildCirclePolygon(center, rOuter)))
        innerZone.add(Feature.fromGeometry(buildCirclePolygon(center, rInner)))
        txPt.add(Feature.fromGeometry(Point.fromLngLat(center.lon, center.lat)))
    }

    val gpsPt = if (uiState.gpsLocation.latitude != null && uiState.gpsLocation.longitude != null) {
        listOf(
            Feature.fromGeometry(
                Point.fromLngLat(uiState.gpsLocation.longitude, uiState.gpsLocation.latitude)
            )
        )
    } else emptyList()

    style.getSourceAs<GeoJsonSource>(SRC_WEDGES)?.setGeoJson(FeatureCollection.fromFeatures(wedgeFeatures))
    style.getSourceAs<GeoJsonSource>(SRC_BACK_RAYS)?.setGeoJson(FeatureCollection.fromFeatures(backRayFeatures))
    style.getSourceAs<GeoJsonSource>(SRC_BREADCRUMBS)?.setGeoJson(FeatureCollection.fromFeatures(crumbFeatures))
    style.getSourceAs<GeoJsonSource>(SRC_TX_OUTER)?.setGeoJson(FeatureCollection.fromFeatures(outerZone))
    style.getSourceAs<GeoJsonSource>(SRC_TX_INNER)?.setGeoJson(FeatureCollection.fromFeatures(innerZone))
    style.getSourceAs<GeoJsonSource>(SRC_BEARING_PTS)?.setGeoJson(FeatureCollection.fromFeatures(pointFeatures))
    style.getSourceAs<GeoJsonSource>(SRC_TX_PT)?.setGeoJson(FeatureCollection.fromFeatures(txPt))
    style.getSourceAs<GeoJsonSource>(SRC_GPS_PT)?.setGeoJson(FeatureCollection.fromFeatures(gpsPt))
}

private fun buildCirclePolygon(center: LatLon, radiusMeters: Double, segments: Int = 36): Polygon {
    val ring = MutableList(segments + 1) { i ->
        val az = (360.0 * i) / segments
        val pt = TriangulationEngine.projectPoint(center, az, radiusMeters)
        Point.fromLngLat(pt.lon, pt.lat)
    }
    return Polygon.fromLngLats(listOf(ring))
}
