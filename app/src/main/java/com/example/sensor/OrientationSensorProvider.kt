package com.example.sensor

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

data class OrientationState(
    val magneticHeadingDeg: Float = 0f,
    val trueHeadingDeg: Float = 0f,
    val adjustedBearingDeg: Float = 0f,
    val declinationDeg: Float = 0f,
    val antennaOffsetDeg: Float = 0f,
    val magneticFieldUt: Float = 0f,
    val isMagneticAnomaly: Boolean = false,
    val isSensorAvailable: Boolean = true,
    val isCalibrated: Boolean = false,
    val pitchDeg: Float = 0f
)

/**
 * Real device orientation provider using Sensor.TYPE_ROTATION_VECTOR,
 * GeomagneticField declination (Magnetic -> True North), and raw magnetometer
 * anomaly detection (~40-50 µT expected Earth field).
 */
class OrientationSensorProvider(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val magneticSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    private var lastLat: Double? = null
    private var lastLon: Double? = null
    private var lastAlt: Double = 0.0
    private var antennaOffsetDeg: Float = 0f
    private var smoothedMagHeading: Float? = null

    private val _state = MutableStateFlow(
        OrientationState(isSensorAvailable = rotationSensor != null)
    )
    val state: StateFlow<OrientationState> = _state.asStateFlow()

    fun start() {
        rotationSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        magneticSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    fun updateLocation(lat: Double, lon: Double, alt: Double) {
        lastLat = lat
        lastLon = lon
        lastAlt = alt
    }

    fun setAntennaOffset(offsetDeg: Float) {
        antennaOffsetDeg = offsetDeg
        val current = _state.value
        _state.value = current.copy(
            antennaOffsetDeg = offsetDeg,
            adjustedBearingDeg = normalizeDegrees(current.trueHeadingDeg + offsetDeg)
        )
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)
                val rawAzimuthDeg = normalizeDegrees(Math.toDegrees(orientationAngles[0].toDouble()).toFloat())
                val pitchDeg = Math.toDegrees(orientationAngles[1].toDouble()).toFloat()

                // Shortest-angle low-pass smoothing
                val prev = smoothedMagHeading
                val smoothed = if (prev == null) {
                    rawAzimuthDeg
                } else {
                    val delta = ((rawAzimuthDeg - prev + 540f) % 360f) - 180f
                    normalizeDegrees(prev + delta * 0.22f)
                }
                smoothedMagHeading = smoothed

                val declination = computeDeclination()
                val trueHeading = normalizeDegrees(smoothed + declination)
                val adjusted = normalizeDegrees(trueHeading + antennaOffsetDeg)

                _state.value = _state.value.copy(
                    magneticHeadingDeg = smoothed,
                    trueHeadingDeg = trueHeading,
                    adjustedBearingDeg = adjusted,
                    declinationDeg = declination,
                    antennaOffsetDeg = antennaOffsetDeg,
                    isSensorAvailable = true,
                    pitchDeg = pitchDeg
                )
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val fieldUt = sqrt(x * x + y * y + z * z)
                val anomaly = fieldUt < 25f || fieldUt > 65f
                _state.value = _state.value.copy(
                    magneticFieldUt = fieldUt,
                    isMagneticAnomaly = anomaly,
                    isCalibrated = !anomaly && event.accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            _state.value = _state.value.copy(
                isCalibrated = accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM && !_state.value.isMagneticAnomaly
            )
        }
    }

    private fun computeDeclination(): Float {
        val lat = lastLat ?: return 0f
        val lon = lastLon ?: return 0f
        val field = GeomagneticField(
            lat.toFloat(),
            lon.toFloat(),
            lastAlt.toFloat(),
            System.currentTimeMillis()
        )
        return field.declination
    }

    companion object {
        fun normalizeDegrees(deg: Float): Float {
            var res = deg % 360f
            if (res < 0f) res += 360f
            return res
        }

        fun cardinalLabel(deg: Float): String {
            val d = normalizeDegrees(deg)
            return when {
                d >= 337.5f || d < 22.5f -> "N"
                d < 67.5f -> "NE"
                d < 112.5f -> "E"
                d < 157.5f -> "SE"
                d < 202.5f -> "S"
                d < 247.5f -> "SW"
                d < 292.5f -> "W"
                else -> "NW"
            }
        }
    }
}
