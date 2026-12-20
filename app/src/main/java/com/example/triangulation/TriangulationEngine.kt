package com.example.triangulation

import com.example.data.BearingEntity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class EnuPoint(val eastM: Double, val northM: Double)

data class LatLon(val lat: Double, val lon: Double)

data class TriangulationEstimate(
    val estimatedLat: Double,
    val estimatedLon: Double,
    val cepRadiusMeters: Double,
    val semiMajorMeters: Double,
    val semiMinorMeters: Double,
    val ellipseAngleDeg: Double,
    val confidenceLabel: String,
    val isWeakGeometry: Boolean,
    val geometryWarning: String? = null,
    val bearingCountUsed: Int
)

/**
 * Pure Kotlin flat-earth ENU (East-North-Up) Least-Squares RF Triangulation Engine.
 * - 2 bearings: exact ray intersection + angle check (warns "Weak Geometry" if <15° or >165°).
 * - 3+ bearings: SNR- and GPS-accuracy-weighted least-squares line intersection minimizing
 *   perpendicular distance to all bearing rays, plus error ellipse covariance estimation.
 */
object TriangulationEngine {
    private const val EARTH_RADIUS_M = 6_378_137.0

    fun toEnu(origin: LatLon, target: LatLon): EnuPoint {
        val dLat = Math.toRadians(target.lat - origin.lat)
        val dLon = Math.toRadians(target.lon - origin.lon)
        val meanLatRad = Math.toRadians(origin.lat)
        val north = dLat * EARTH_RADIUS_M
        val east = dLon * EARTH_RADIUS_M * cos(meanLatRad)
        return EnuPoint(east, north)
    }

    fun fromEnu(origin: LatLon, point: EnuPoint): LatLon {
        val meanLatRad = Math.toRadians(origin.lat)
        val lat = origin.lat + Math.toDegrees(point.northM / EARTH_RADIUS_M)
        val lon = origin.lon + Math.toDegrees(point.eastM / (EARTH_RADIUS_M * max(cos(meanLatRad), 1e-6)))
        return LatLon(lat, lon)
    }

    /**
     * Projects a bearing ray from [origin] along [azimuthDeg] (0° = North, clockwise)
     * by [distanceMeters].
     */
    fun projectPoint(origin: LatLon, azimuthDeg: Double, distanceMeters: Double): LatLon {
        val rad = Math.toRadians(azimuthDeg)
        val east = distanceMeters * sin(rad)
        val north = distanceMeters * cos(rad)
        return fromEnu(origin, EnuPoint(east, north))
    }

    fun haversineMeters(from: LatLon, to: LatLon): Double {
        val dLat = Math.toRadians(to.lat - from.lat)
        val dLon = Math.toRadians(to.lon - from.lon)
        val lat1 = Math.toRadians(from.lat)
        val lat2 = Math.toRadians(to.lat)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
        return EARTH_RADIUS_M * c
    }

    fun bearingDegrees(from: LatLon, to: LatLon): Float {
        val enu = toEnu(from, to)
        val raw = Math.toDegrees(atan2(enu.eastM, enu.northM))
        var deg = raw % 360.0
        if (deg < 0.0) deg += 360.0
        return deg.toFloat()
    }

    fun estimate(bearings: List<BearingEntity>): TriangulationEstimate? {
        if (bearings.size < 2) return null

        val origin = LatLon(bearings.first().latitude, bearings.first().longitude)
        if (bearings.size == 2) {
            return solveTwoBearings(origin, bearings[0], bearings[1])
        }
        return solveWeightedLeastSquares(origin, bearings)
    }

    private fun solveTwoBearings(
        origin: LatLon,
        b1: BearingEntity,
        b2: BearingEntity
    ): TriangulationEstimate? {
        val p1 = toEnu(origin, LatLon(b1.latitude, b1.longitude))
        val p2 = toEnu(origin, LatLon(b2.latitude, b2.longitude))
        val t1 = Math.toRadians(b1.bearingTrueDeg.toDouble())
        val t2 = Math.toRadians(b2.bearingTrueDeg.toDouble())

        val d1 = EnuPoint(sin(t1), cos(t1))
        val d2 = EnuPoint(sin(t2), cos(t2))

        val cross = d1.eastM * d2.northM - d1.northM * d2.eastM
        val rawAngleDiff = abs(((b1.bearingTrueDeg - b2.bearingTrueDeg + 540f) % 360f) - 180f)
        val isWeak = rawAngleDiff < 15f || rawAngleDiff > 165f

        if (abs(cross) < 1e-4) {
            return null
        }

        val dx = p2.eastM - p1.eastM
        val dy = p2.northM - p1.northM
        val s = (dx * d2.northM - dy * d2.eastM) / cross
        val u = (dx * d1.northM - dy * d1.eastM) / cross

        // Reject completely behind-ray intersections for directional antennas
        val intersect = EnuPoint(p1.eastM + s * d1.eastM, p1.northM + s * d1.northM)
        val latLon = fromEnu(origin, intersect)
        val dist = max(s, u).coerceIn(10.0, 10_000.0)
        val angularSpreadM = dist * sin(Math.toRadians(5.0))
        val avgGpsAcc = (b1.gpsAccuracyM + b2.gpsAccuracyM) / 2.0
        val sinAngle = max(abs(sin(Math.toRadians(rawAngleDiff.toDouble()))), 0.15)
        val cep = ((avgGpsAcc + angularSpreadM) / sinAngle).coerceIn(5.0, 1_500.0)

        val warn = when {
            s < 0 && u < 0 && !b1.isBidirectional && !b2.isBidirectional ->
                "Rays diverge behind observers — move laterally for a forward fix."
            isWeak ->
                "Weak Geometry (${rawAngleDiff.toInt()}° crossing angle). Aim for 60°–120°."
            else -> null
        }

        return TriangulationEstimate(
            estimatedLat = latLon.lat,
            estimatedLon = latLon.lon,
            cepRadiusMeters = cep,
            semiMajorMeters = cep * (if (isWeak) 2.2 else 1.25),
            semiMinorMeters = cep * 0.75,
            ellipseAngleDeg = ((b1.bearingTrueDeg + b2.bearingTrueDeg) / 2.0) % 180.0,
            confidenceLabel = if (isWeak || warn != null) "Low" else if (cep < 35.0) "High" else "Med",
            isWeakGeometry = isWeak || warn != null,
            geometryWarning = warn,
            bearingCountUsed = 2
        )
    }

    private fun solveWeightedLeastSquares(
        origin: LatLon,
        bearings: List<BearingEntity>
    ): TriangulationEstimate? {
        // Each bearing ray yields normal equation: nx*x + ny*y = c
        // where normal n = (cos(theta), -sin(theta)) is perpendicular to ray direction (sin(theta), cos(theta))
        var a00 = 0.0
        var a01 = 0.0
        var a11 = 0.0
        var rhs0 = 0.0
        var rhs1 = 0.0

        val weights = DoubleArray(bearings.size)
        val normals = Array(bearings.size) { EnuPoint(0.0, 0.0) }
        val offsets = DoubleArray(bearings.size)

        for (i in bearings.indices) {
            val b = bearings[i]
            val p = toEnu(origin, LatLon(b.latitude, b.longitude))
            val theta = Math.toRadians(b.bearingTrueDeg.toDouble())
            val nx = cos(theta)
            val ny = -sin(theta)
            val c = nx * p.eastM + ny * p.northM

            // Weight by SNR quality and inverse squared GPS error
            val snrWeight = (b.snrDb.coerceIn(1f, 40f) / 10f).toDouble()
            val gpsErr = max(b.gpsAccuracyM.toDouble(), 2.0)
            val w = (snrWeight * 100.0) / (gpsErr * gpsErr)

            weights[i] = w
            normals[i] = EnuPoint(nx, ny)
            offsets[i] = c

            a00 += w * nx * nx
            a01 += w * nx * ny
            a11 += w * ny * ny
            rhs0 += w * nx * c
            rhs1 += w * ny * c
        }

        val det = a00 * a11 - a01 * a01
        if (abs(det) < 1e-9) return null

        val inv00 = a11 / det
        val inv01 = -a01 / det
        val inv11 = a00 / det

        val estE = inv00 * rhs0 + inv01 * rhs1
        val estN = inv01 * rhs0 + inv11 * rhs1
        val latLon = fromEnu(origin, EnuPoint(estE, estN))

        // Residual perpendicular distance RMS
        var weightedResidualSq = 0.0
        var sumW = 0.0
        for (i in bearings.indices) {
            val r = normals[i].eastM * estE + normals[i].northM * estN - offsets[i]
            weightedResidualSq += weights[i] * r * r
            sumW += weights[i]
        }
        val rmsResidual = sqrt(weightedResidualSq / max(sumW, 1e-6))

        // Check max crossing angle spread for geometry quality
        val maxCrossAngle = maxCrossingAngleDeg(bearings)
        val isWeak = maxCrossAngle < 15.0

        // Eigenvalues of covariance matrix for confidence ellipse
        val trace = inv00 + inv11
        val disc = sqrt(max(0.0, ((inv00 - inv11) / 2.0) * ((inv00 - inv11) / 2.0) + inv01 * inv01))
        val lambda1 = max(1.0, trace / 2.0 + disc)
        val lambda2 = max(1.0, trace / 2.0 - disc)
        val scale = max(10.0, rmsResidual * 1.4).coerceIn(8.0, 250.0)
        val semiMajor = (sqrt(lambda1) * scale * 0.45).coerceIn(rmsResidual.coerceAtLeast(8.0), 400.0)
        val semiMinor = (sqrt(lambda2) * scale * 0.45).coerceIn(6.0, semiMajor)
        val cep = ((semiMajor + semiMinor) / 2.0).coerceIn(5.0, 400.0)
        val angleRad = 0.5 * atan2(2.0 * inv01, inv00 - inv11)
        val angleDeg = ((Math.toDegrees(angleRad) + 180.0) % 180.0)

        val confidence = when {
            isWeak -> "Low"
            cep <= 25.0 -> "High"
            cep <= 70.0 -> "Med"
            else -> "Low"
        }

        return TriangulationEstimate(
            estimatedLat = latLon.lat,
            estimatedLon = latLon.lon,
            cepRadiusMeters = cep,
            semiMajorMeters = semiMajor,
            semiMinorMeters = semiMinor,
            ellipseAngleDeg = angleDeg,
            confidenceLabel = confidence,
            isWeakGeometry = isWeak,
            geometryWarning = if (isWeak) {
                "Weak Geometry (${maxCrossAngle.toInt()}° max spread). Walk further around the signal."
            } else null,
            bearingCountUsed = bearings.size
        )
    }

    private fun maxCrossingAngleDeg(bearings: List<BearingEntity>): Double {
        var maxAngle = 0.0
        for (i in bearings.indices) {
            for (j in i + 1 until bearings.size) {
                var diff = abs(bearings[i].bearingTrueDeg - bearings[j].bearingTrueDeg) % 180.0
                if (diff > 90.0) diff = 180.0 - diff
                if (diff > maxAngle) maxAngle = diff
            }
        }
        return maxAngle
    }
}
