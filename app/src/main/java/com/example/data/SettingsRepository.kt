package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.sdr.SamplingMode
import com.example.sdr.SdrConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "foxhunt_settings")

data class SdrSettings(
    val frequencyHz: Long = SdrConstants.DEFAULT_FREQ_HZ,
    val sampleRateHz: Int = SdrConstants.DEFAULT_SAMPLE_RATE_HZ,
    val tunerGainDb: Double = 29.7,
    val calibrationOffsetDb: Float = SdrConstants.DEFAULT_CALIBRATION_OFFSET_DB,
    val antennaOffsetDeg: Float = 0f,
    val attenuatorDb: Float = 0f,
    val rtlTcpHost: String = SdrConstants.DEFAULT_RTL_TCP_HOST,
    val rtlTcpPort: Int = SdrConstants.DEFAULT_RTL_TCP_PORT,
    val modulation: String = "NFM",
    val channelBandwidthHz: Int = SdrConstants.DEFAULT_CHANNEL_BW_HZ,
    val samplingMode: String = SamplingMode.AUTO.name
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val FREQ_HZ = longPreferencesKey("freq_hz")
        val SAMPLE_RATE_HZ = intPreferencesKey("sample_rate_hz")
        val TUNER_GAIN_DB = doublePreferencesKey("tuner_gain_db")
        val CAL_OFFSET_DB = floatPreferencesKey("cal_offset_db")
        val ANTENNA_OFFSET_DEG = floatPreferencesKey("antenna_offset_deg")
        val ATTENUATOR_DB = floatPreferencesKey("attenuator_db")
        val RTL_TCP_HOST = stringPreferencesKey("rtl_tcp_host")
        val RTL_TCP_PORT = intPreferencesKey("rtl_tcp_port")
        val MODULATION = stringPreferencesKey("modulation")
        val CHANNEL_BW_HZ = intPreferencesKey("channel_bw_hz")
        val SAMPLING_MODE = stringPreferencesKey("sampling_mode")
    }

    val settings: Flow<SdrSettings> = context.dataStore.data.map { prefs ->
        SdrSettings(
            frequencyHz = prefs[Keys.FREQ_HZ] ?: SdrConstants.DEFAULT_FREQ_HZ,
            sampleRateHz = prefs[Keys.SAMPLE_RATE_HZ] ?: SdrConstants.DEFAULT_SAMPLE_RATE_HZ,
            tunerGainDb = prefs[Keys.TUNER_GAIN_DB] ?: 29.7,
            calibrationOffsetDb = prefs[Keys.CAL_OFFSET_DB] ?: SdrConstants.DEFAULT_CALIBRATION_OFFSET_DB,
            antennaOffsetDeg = prefs[Keys.ANTENNA_OFFSET_DEG] ?: 0f,
            attenuatorDb = prefs[Keys.ATTENUATOR_DB] ?: 0f,
            rtlTcpHost = prefs[Keys.RTL_TCP_HOST] ?: SdrConstants.DEFAULT_RTL_TCP_HOST,
            rtlTcpPort = prefs[Keys.RTL_TCP_PORT] ?: SdrConstants.DEFAULT_RTL_TCP_PORT,
            modulation = prefs[Keys.MODULATION] ?: "NFM",
            channelBandwidthHz = prefs[Keys.CHANNEL_BW_HZ] ?: SdrConstants.DEFAULT_CHANNEL_BW_HZ,
            samplingMode = prefs[Keys.SAMPLING_MODE] ?: SamplingMode.AUTO.name
        )
    }

    suspend fun updateFrequency(freqHz: Long) {
        context.dataStore.edit { it[Keys.FREQ_HZ] = freqHz }
    }

    suspend fun updateSampleRate(rateHz: Int) {
        context.dataStore.edit { it[Keys.SAMPLE_RATE_HZ] = rateHz }
    }

    suspend fun updateTunerGain(gainDb: Double) {
        context.dataStore.edit { it[Keys.TUNER_GAIN_DB] = gainDb }
    }

    suspend fun updateCalibrationOffset(offsetDb: Float) {
        context.dataStore.edit { it[Keys.CAL_OFFSET_DB] = offsetDb }
    }

    suspend fun updateAntennaOffset(offsetDeg: Float) {
        context.dataStore.edit { it[Keys.ANTENNA_OFFSET_DEG] = offsetDeg }
    }

    suspend fun updateAttenuatorDb(attDb: Float) {
        context.dataStore.edit { it[Keys.ATTENUATOR_DB] = attDb }
    }

    suspend fun updateRtlTcpEndpoint(host: String, port: Int) {
        context.dataStore.edit {
            it[Keys.RTL_TCP_HOST] = host.trim().ifBlank { SdrConstants.DEFAULT_RTL_TCP_HOST }
            it[Keys.RTL_TCP_PORT] = port.coerceIn(1, 65535)
        }
    }

    suspend fun updateModulation(modulation: String, bandwidthHz: Int) {
        context.dataStore.edit {
            it[Keys.MODULATION] = modulation
            it[Keys.CHANNEL_BW_HZ] = bandwidthHz
        }
    }

    suspend fun updateSamplingMode(mode: SamplingMode) {
        context.dataStore.edit {
            it[Keys.SAMPLING_MODE] = mode.name
        }
    }
}
