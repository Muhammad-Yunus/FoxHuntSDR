package com.example.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.triangulation.LatLon
import com.example.triangulation.TriangulationEngine
import com.example.triangulation.TriangulationEstimate
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ExportFormat(val ext: String, val mimeType: String, val label: String) {
    JSON("json", "application/json", "JSON"),
    CSV("csv", "text/csv", "CSV"),
    KML("kml", "application/vnd.google-earth.kml+xml", "KML")
}

object MissionExporter {
    fun exportAndShare(
        context: Context,
        mission: MissionEntity,
        bearings: List<BearingEntity>,
        breadcrumbs: List<BreadcrumbEntity>,
        estimate: TriangulationEstimate?,
        format: ExportFormat
    ) {
        val content = when (format) {
            ExportFormat.JSON -> buildJson(mission, bearings, breadcrumbs, estimate)
            ExportFormat.CSV -> buildCsv(mission, bearings, estimate)
            ExportFormat.KML -> buildKml(mission, bearings, breadcrumbs, estimate)
        }

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = mission.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")
        val file = File(exportDir, "${safeName}_${System.currentTimeMillis()}.${format.ext}")
        file.writeText(content)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "FoxHunt SDR Export - ${mission.name}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export ${format.label}"))
    }

    private fun buildJson(
        mission: MissionEntity,
        bearings: List<BearingEntity>,
        breadcrumbs: List<BreadcrumbEntity>,
        estimate: TriangulationEstimate?
    ): String {
        val root = JSONObject()
        root.put("mission", JSONObject().apply {
            put("id", mission.id)
            put("name", mission.name)
            put("frequencyHz", mission.frequencyHz)
            put("modulation", mission.modulation)
            put("antennaType", mission.antennaType)
            put("createdAtMs", mission.createdAtMs)
        })
        if (estimate != null) {
            root.put("txEstimate", JSONObject().apply {
                put("latitude", estimate.estimatedLat)
                put("longitude", estimate.estimatedLon)
                put("cepRadiusMeters", estimate.cepRadiusMeters)
                put("confidence", estimate.confidenceLabel)
                put("weakGeometry", estimate.isWeakGeometry)
            })
        }
        val bArr = JSONArray()
        bearings.forEach { b ->
            bArr.put(JSONObject().apply {
                put("label", b.label)
                put("latitude", b.latitude)
                put("longitude", b.longitude)
                put("gpsAccuracyM", b.gpsAccuracyM)
                put("bearingTrueDeg", b.bearingTrueDeg)
                put("rssiDbm", b.rssiDbm)
                put("snrDb", b.snrDb)
                put("beamwidthDeg", b.beamwidthDeg)
                put("bidirectional", b.isBidirectional)
                put("timestampMs", b.timestampMs)
            })
        }
        root.put("bearings", bArr)

        val cArr = JSONArray()
        breadcrumbs.forEach { c ->
            cArr.put(JSONObject().apply {
                put("latitude", c.latitude)
                put("longitude", c.longitude)
                put("rssiDbm", c.rssiDbm ?: JSONObject.NULL)
                put("gpsAccuracyM", c.gpsAccuracyM)
                put("timestampMs", c.timestampMs)
            })
        }
        root.put("breadcrumbs", cArr)
        return root.toString(2)
    }

    private fun buildCsv(
        mission: MissionEntity,
        bearings: List<BearingEntity>,
        estimate: TriangulationEstimate?
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        return buildString {
            appendLine("mission,freq_hz,label,lat,lon,gps_acc_m,bearing_true_deg,rssi_dbm,snr_db,confidence,timestamp")
            bearings.forEach { b ->
                appendLine(
                    "\"${mission.name}\",${mission.frequencyHz},\"${b.label}\",${b.latitude},${b.longitude}," +
                        "${b.gpsAccuracyM},${b.bearingTrueDeg},${b.rssiDbm},${b.snrDb},${b.confidenceLabel},${fmt.format(Date(b.timestampMs))}"
                )
            }
            if (estimate != null) {
                appendLine(
                    "\"${mission.name}\",${mission.frequencyHz},\"TX ESTIMATE\",${estimate.estimatedLat},${estimate.estimatedLon}," +
                        "${estimate.cepRadiusMeters},,,${estimate.confidenceLabel},"
                )
            }
        }
    }

    private fun buildKml(
        mission: MissionEntity,
        bearings: List<BearingEntity>,
        breadcrumbs: List<BreadcrumbEntity>,
        estimate: TriangulationEstimate?
    ): String {
        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<kml xmlns="http://www.opengis.net/kml/2.2"><Document>""")
            appendLine("<name>${mission.name}</name>")
            bearings.forEach { b ->
                val end = TriangulationEngine.projectPoint(
                    LatLon(b.latitude, b.longitude),
                    b.bearingTrueDeg.toDouble(),
                    600.0
                )
                appendLine("<Placemark><name>${b.label} (${b.bearingTrueDeg.toInt()}°)</name>")
                appendLine("<LineString><coordinates>${b.longitude},${b.latitude},0 ${end.lon},${end.lat},0</coordinates></LineString>")
                appendLine("</Placemark>")
            }
            if (breadcrumbs.size >= 2) {
                val coords = breadcrumbs.joinToString(" ") { "${it.longitude},${it.latitude},0" }
                appendLine("<Placemark><name>GPS Trail</name><LineString><coordinates>$coords</coordinates></LineString></Placemark>")
            }
            if (estimate != null) {
                appendLine("<Placemark><name>TX Estimate (±${estimate.cepRadiusMeters.toInt()}m)</name>")
                appendLine("<Point><coordinates>${estimate.estimatedLon},${estimate.estimatedLat},0</coordinates></Point></Placemark>")
            }
            appendLine("</Document></kml>")
        }
    }
}
