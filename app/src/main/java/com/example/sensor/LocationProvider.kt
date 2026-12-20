package com.example.sensor

import android.annotation.SuppressLint
import android.content.Context
import android.os.Looper
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GpsLocationState(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitudeMeters: Double = 0.0,
    val accuracyMeters: Float? = null,
    val timestampMs: Long = 0L,
    val isLocked: Boolean = false
)

/**
 * Real high-accuracy GPS provider powered by FusedLocationProviderClient.
 */
class LocationProvider(context: Context) {
    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    private val _state = MutableStateFlow(GpsLocationState())
    val state: StateFlow<GpsLocationState> = _state.asStateFlow()

    private var updatesActive = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            _state.value = GpsLocationState(
                latitude = loc.latitude,
                longitude = loc.longitude,
                altitudeMeters = loc.altitude,
                accuracyMeters = loc.accuracy,
                timestampMs = loc.time,
                isLocked = true
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startUpdates() {
        if (updatesActive) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_500L)
            .setMinUpdateIntervalMillis(1_000L)
            .setWaitForAccurateLocation(false)
            .build()
        runCatching {
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null && !_state.value.isLocked) {
                    _state.value = GpsLocationState(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        altitudeMeters = loc.altitude,
                        accuracyMeters = loc.accuracy,
                        timestampMs = loc.time,
                        isLocked = true
                    )
                }
            }
            fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
            updatesActive = true
        }
    }

    fun stopUpdates() {
        if (!updatesActive) return
        runCatching { fusedClient.removeLocationUpdates(locationCallback) }
        updatesActive = false
    }
}
