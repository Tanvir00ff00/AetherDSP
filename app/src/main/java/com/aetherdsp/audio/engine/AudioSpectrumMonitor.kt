package com.aetherdsp.audio.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

/**
 * Live 24-band logarithmic FFT spectrum analyzer powered by Android's [Visualizer] API.
 * Only activates when explicitly enabled by the user and `RECORD_AUDIO` permission is granted.
 */
class AudioSpectrumMonitor(private val context: Context) {
    private var visualizer: Visualizer? = null
    private var attachedSessionId: Int = -1
    private val smoothed = FloatArray(BAR_COUNT)

    private val _bars = MutableStateFlow(List(BAR_COUNT) { 0f })
    val bars: StateFlow<List<Float>> = _bars.asStateFlow()

    fun hasPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    @Synchronized
    fun start(sessionId: Int) {
        if (!hasPermission()) {
            stop()
            return
        }
        if (visualizer != null && attachedSessionId == sessionId) return
        stop()

        val targetSession = sessionId.coerceAtLeast(0)
        visualizer = runCatching {
            Visualizer(targetSession).apply {
                val range = Visualizer.getCaptureSizeRange()
                captureSize = 512.coerceIn(range[0], range[1])
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            v: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) {
                            // Using FFT capture only
                        }

                        override fun onFftDataCapture(
                            v: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (fft != null && fft.size >= 8) {
                                processFft(fft)
                            }
                        }
                    },
                    (Visualizer.getMaxCaptureRate() / 2).coerceAtLeast(10000),
                    false,
                    true
                )
                enabled = true
            }
        }.getOrNull()
        attachedSessionId = if (visualizer != null) targetSession else -1
    }

    @Synchronized
    fun stop() {
        runCatching { visualizer?.enabled = false }
        runCatching { visualizer?.release() }
        visualizer = null
        attachedSessionId = -1
        smoothed.fill(0f)
        _bars.value = List(BAR_COUNT) { 0f }
    }

    private fun processFft(fft: ByteArray) {
        val bins = fft.size / 2
        if (bins < 4) return

        // Map FFT bins logarithmically across BAR_COUNT visual bars (bass on left, treble on right)
        val out = ArrayList<Float>(BAR_COUNT)
        for (i in 0 until BAR_COUNT) {
            val t0 = i.toDouble() / BAR_COUNT.toDouble()
            val t1 = (i + 1).toDouble() / BAR_COUNT.toDouble()
            val b0 = (1.0 * (bins - 1).toDouble().pow(t0)).toInt().coerceIn(1, bins - 1)
            val b1 = (1.0 * (bins - 1).toDouble().pow(t1)).toInt().coerceIn(b0, bins - 1)

            var maxMag = 0.0
            for (b in b0..b1) {
                val re = fft[b * 2].toDouble()
                val im = fft[b * 2 + 1].toDouble()
                val mag = hypot(re, im)
                if (mag > maxMag) maxMag = mag
            }

            // Compress dynamic range logarithmically into [0f, 1f]
            val normalized = (ln(1.0 + maxMag) / ln(1.0 + 128.0)).toFloat().coerceIn(0f, 1f)
            // Fast attack, smooth decay for pleasing studio meter motion
            val prev = smoothed[i]
            val next = if (normalized > prev) {
                prev * 0.35f + normalized * 0.65f
            } else {
                prev * 0.78f + normalized * 0.22f
            }
            smoothed[i] = next
            out.add(next)
        }
        _bars.value = out
    }

    companion object {
        const val BAR_COUNT = 24
    }
}
