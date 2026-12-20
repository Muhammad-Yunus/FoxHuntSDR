package com.example.sdr

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Real-time AudioTrack Geiger pitch tone generator proportional to live RSSI.
 * Supports Peak hunting (higher signal = higher pitch/faster pulse) and Null hunting (inverted).
 */
class GeigerAudioEngine(
    private val scope: CoroutineScope
) {
    private var audioJob: Job? = null
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var targetRssiDbm: Float? = null

    @Volatile
    private var huntMode: HuntMode = HuntMode.PEAK

    fun updateSignal(rssiDbm: Float?, mode: HuntMode) {
        targetRssiDbm = rssiDbm
        huntMode = mode
    }

    fun start() {
        if (audioJob?.isActive == true) return
        audioJob = scope.launch(Dispatchers.Default) {
            val sampleRate = 22_050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                runCatching { track.release() }
                return@launch
            }

            audioTrack = track
            runCatching { track.play() }.onFailure {
                runCatching { track.release() }
                audioTrack = null
                return@launch
            }

            val chunk = ShortArray(512)
            var phase = 0.0
            var pulsePhase = 0.0

            try {
                while (isActive) {
                    val rssi = targetRssiDbm
                    if (rssi == null) {
                        chunk.fill(0)
                        track.write(chunk, 0, chunk.size)
                        continue
                    }

                    // Normalize [-100 dBm .. -10 dBm] -> [0 .. 1]
                    val normalizedRaw = ((rssi + 100f) / 90f).coerceIn(0f, 1f)
                    val intensity = if (huntMode == HuntMode.PEAK) normalizedRaw else (1f - normalizedRaw)

                    val freqHz = 280.0 + intensity * 1400.0
                    val pulseRateHz = 1.2 + intensity * 10.0

                    for (i in chunk.indices) {
                        phase += (2.0 * PI * freqHz) / sampleRate
                        pulsePhase += pulseRateHz / sampleRate
                        if (pulsePhase >= 1.0) pulsePhase -= 1.0

                        val gate = if (pulsePhase < 0.38 || intensity > 0.85f) 1.0 else 0.0
                        val sample = (sin(phase) * gate * 0.25 * Short.MAX_VALUE).toInt()
                        chunk[i] = sample.toShort()
                    }
                    track.write(chunk, 0, chunk.size)
                }
            } finally {
                runCatching {
                    track.stop()
                    track.release()
                }
                audioTrack = null
            }
        }
    }

    fun stop() {
        audioJob?.cancel()
        audioJob = null
    }
}
