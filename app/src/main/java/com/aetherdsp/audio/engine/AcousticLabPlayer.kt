package com.aetherdsp.audio.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.aetherdsp.audio.nativebridge.RustDspBridge
import com.aetherdsp.audio.nativebridge.SoundProfile
import com.aetherdsp.audio.nativebridge.TestSignalType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AcousticLabState(
    val isPlaying: Boolean = false,
    val signalType: TestSignalType = TestSignalType.WARM_CHORD,
    val bypassDsp: Boolean = false
)

/**
 * Streams real-time 48 kHz stereo PCM audio generated and DSP-processed inside the
 * native 64-bit Rust engine (`AcousticTestLab` + `DspPipeline`) for instant A/B sound tuning.
 */
class AcousticLabPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var playbackJob: Job? = null

    private val _state = MutableStateFlow(AcousticLabState())
    val state: StateFlow<AcousticLabState> = _state.asStateFlow()

    @Volatile
    private var latestProfile: SoundProfile = SoundProfile()

    fun updateProfile(profile: SoundProfile) {
        latestProfile = profile
        RustDspBridge.configureTestLab(
            signalType = _state.value.signalType,
            bypassDsp = _state.value.bypassDsp,
            profile = profile
        )
    }

    fun selectSignal(signalType: TestSignalType) {
        _state.value = _state.value.copy(signalType = signalType)
        RustDspBridge.configureTestLab(
            signalType = signalType,
            bypassDsp = _state.value.bypassDsp,
            profile = latestProfile
        )
    }

    fun setBypass(bypass: Boolean) {
        _state.value = _state.value.copy(bypassDsp = bypass)
        RustDspBridge.configureTestLab(
            signalType = _state.value.signalType,
            bypassDsp = bypass,
            profile = latestProfile
        )
    }

    fun togglePlayback() {
        if (_state.value.isPlaying) {
            stop()
        } else {
            start()
        }
    }

    fun start() {
        if (_state.value.isPlaying) return
        _state.value = _state.value.copy(isPlaying = true)
        RustDspBridge.configureTestLab(
            signalType = _state.value.signalType,
            bypassDsp = _state.value.bypassDsp,
            profile = latestProfile
        )

        playbackJob = scope.launch {
            val sampleRate = 48_000
            val framesPerChunk = 1024
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(framesPerChunk * 4)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull()

            if (track == null) {
                _state.value = _state.value.copy(isPlaying = false)
                return@launch
            }

            try {
                track.play()
                while (isActive && _state.value.isPlaying) {
                    val pcm = RustDspBridge.renderTestLabPcm16(framesPerChunk)
                    val written = track.write(pcm, 0, pcm.size)
                    if (written < 0) break
                }
            } finally {
                runCatching { track.pause() }
                runCatching { track.flush() }
                runCatching { track.release() }
                _state.value = _state.value.copy(isPlaying = false)
            }
        }
    }

    fun stop() {
        _state.value = _state.value.copy(isPlaying = false)
        playbackJob?.cancel()
        playbackJob = null
    }
}
