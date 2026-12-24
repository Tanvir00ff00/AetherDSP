package com.aetherdsp.audio.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.aetherdsp.audio.nativebridge.AutoEqImportResult
import com.aetherdsp.audio.nativebridge.CompiledAndroidEnginePlan
import com.aetherdsp.audio.nativebridge.CurveAnalysis
import com.aetherdsp.audio.nativebridge.EngineInfo
import com.aetherdsp.audio.nativebridge.EqPresetSummary
import com.aetherdsp.audio.nativebridge.OutputMode
import com.aetherdsp.audio.nativebridge.ParametricBand
import com.aetherdsp.audio.nativebridge.RustDspBridge
import com.aetherdsp.audio.nativebridge.SoundMode
import com.aetherdsp.audio.nativebridge.SoundProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Application-scoped controller coordinating:
 * - Dynamic RECEIVER_EXPORTED registration for system-wide audio sessions (YouTube Music, Spotify, etc.)
 * - Real-time media playback monitoring via [AudioManager.AudioPlaybackCallback]
 * - Real-time hardware output routing ([AudioDeviceMonitor])
 * - Native 64-bit Rust DSP compilation & curve synthesis ([RustDspBridge])
 * - System-wide Android audio effect application ([SystemAudioEffectChain])
 * - Per-device profile persistence ([ProfileRepository])
 * - Live Rust acoustic calibration player ([AcousticLabPlayer])
 */
class AetherEngineController(private val appContext: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val deviceMonitor = AudioDeviceMonitor(appContext)
    val repository = ProfileRepository(appContext)
    val effectChain = SystemAudioEffectChain()
    val labPlayer = AcousticLabPlayer()

    val engineInfo: EngineInfo = RustDspBridge.getEngineInfo()
    val eqPresets: List<EqPresetSummary> = RustDspBridge.listEqPresets()

    private val _settings = MutableStateFlow(repository.loadSettings())
    val settings: StateFlow<EngineSettings> = _settings.asStateFlow()

    private val _activeProfile = MutableStateFlow(
        repository.loadProfileForDevice(deviceMonitor.activeDevice.value)
    )
    val activeProfile: StateFlow<SoundProfile> = _activeProfile.asStateFlow()

    private val _curveAnalysis = MutableStateFlow(
        RustDspBridge.evaluateCurve(_activeProfile.value, 140)
    )
    val curveAnalysis: StateFlow<CurveAnalysis> = _curveAnalysis.asStateFlow()

    private val _compiledPlan = MutableStateFlow(
        RustDspBridge.compileAndroidPlan(_activeProfile.value)
    )
    val compiledPlan: StateFlow<CompiledAndroidEnginePlan> = _compiledPlan.asStateFlow()

    val activeDevice: StateFlow<ActiveOutputDevice> = deviceMonitor.activeDevice
    val runtimeStatus: StateFlow<EngineRuntimeStatus> = effectChain.status
    val labState: StateFlow<AcousticLabState> = labPlayer.state

    private var started = false

    /**
     * Dynamically registered broadcast receiver — required on Android 8+ (API 26+) so implicit
     * broadcasts from YouTube Music, Spotify, VLC, Poweramp, etc. are actually delivered.
     */
    private val dynamicSessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    val sessionId = intent.getIntExtra(
                        AudioEffect.EXTRA_AUDIO_SESSION,
                        AudioEffect.ERROR_BAD_VALUE
                    )
                    val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: "Media App"
                    if (sessionId > 0) {
                        onAppSessionOpened(sessionId, pkg)
                    }
                }

                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    val sessionId = intent.getIntExtra(
                        AudioEffect.EXTRA_AUDIO_SESSION,
                        AudioEffect.ERROR_BAD_VALUE
                    )
                    if (sessionId > 0) {
                        onAppSessionClosed(sessionId)
                    }
                }
            }
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            val playing = configs.orEmpty().any { cfg ->
                val usage = cfg.audioAttributes.usage
                usage == AudioAttributes.USAGE_MEDIA ||
                    usage == AudioAttributes.USAGE_GAME ||
                    usage == AudioAttributes.USAGE_UNKNOWN
            }
            effectChain.setMediaPlaying(playing)
        }
    }

    fun start() {
        if (started) return
        started = true

        // 1. Dynamically register audio session listener with RECEIVER_EXPORTED
        runCatching {
            val filter = IntentFilter().apply {
                addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            }
            ContextCompat.registerReceiver(
                appContext,
                dynamicSessionReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }

        // 2. Monitor active media playback so effects refresh when songs begin
        runCatching {
            audioManager.registerAudioPlaybackCallback(playbackCallback, mainHandler)
            val initialPlaying = audioManager.activePlaybackConfigurations.any { cfg ->
                cfg.audioAttributes.usage == AudioAttributes.USAGE_MEDIA ||
                    cfg.audioAttributes.usage == AudioAttributes.USAGE_GAME
            }
            effectChain.setMediaPlaying(initialPlaying)
        }

        deviceMonitor.start()
        val s = _settings.value
        effectChain.configureModes(
            globalMix = s.globalMixEnabled,
            sessionTracking = s.sessionTrackingEnabled,
            legacyMode = s.legacyEqMode
        )
        pushProfileToEngine(_activeProfile.value, persist = false)

        scope.launch {
            deviceMonitor.activeDevice.collect { device ->
                if (_settings.value.autoSwitchPerDevice || device.isManualOverride) {
                    val loaded = repository.loadProfileForDevice(device)
                    _activeProfile.value = loaded
                    pushProfileToEngine(loaded, persist = false)
                }
            }
        }
    }

    fun updateProfile(
        markCustom: Boolean = false,
        transform: (SoundProfile) -> SoundProfile
    ) {
        val current = _activeProfile.value
        var updated = transform(current)
        if (markCustom && updated.soundMode != SoundMode.CUSTOM) {
            updated = updated.copy(soundMode = SoundMode.CUSTOM)
        }
        _activeProfile.value = updated
        pushProfileToEngine(updated, persist = true)
    }

    fun toggleMasterPower() {
        updateProfile(markCustom = false) { it.copy(masterEnabled = !it.masterEnabled) }
    }

    fun applySoundMode(mode: SoundMode) {
        val updated = RustDspBridge.applySoundMode(_activeProfile.value, mode)
        _activeProfile.value = updated
        pushProfileToEngine(updated, persist = true)
    }

    fun applyEqPreset(presetId: String) {
        val updated = RustDspBridge.applyEqPreset(_activeProfile.value, presetId)
        _activeProfile.value = updated
        pushProfileToEngine(updated, persist = true)
    }

    fun importAutoEqText(rawText: String): AutoEqImportResult {
        val result = RustDspBridge.parseAutoEq(rawText)
        if (result.success) {
            updateProfile(markCustom = true) { p ->
                p.copy(
                    parametricEqEnabled = true,
                    parametricBands = result.bands,
                    preampDb = result.preampDb ?: p.preampDb
                )
            }
        }
        return result
    }

    fun exportAutoEqText(): String = RustDspBridge.exportAutoEq(_activeProfile.value)

    fun exportProfileJson(): String = RustDspBridge.encodeProfileJson(_activeProfile.value)

    fun importProfileJson(rawJson: String): Boolean {
        val decoded = RustDspBridge.decodeProfileJson(rawJson) ?: return false
        val adapted = decoded.copy(outputMode = activeDevice.value.mode)
        _activeProfile.value = adapted
        pushProfileToEngine(adapted, persist = true)
        return true
    }

    fun resetCurrentProfile() {
        val dev = activeDevice.value
        val fresh = repository.resetProfileForMode(dev.mode, dev.deviceKey)
        _activeProfile.value = fresh
        pushProfileToEngine(fresh, persist = false)
    }

    fun selectManualOutputMode(mode: OutputMode?) {
        deviceMonitor.setManualOverride(mode)
    }

    fun reattachEngine() {
        effectChain.reattachAll()
        pushProfileToEngine(_activeProfile.value, persist = false)
    }

    fun updateSettings(transform: (EngineSettings) -> EngineSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        repository.saveSettings(next)
        effectChain.configureModes(
            globalMix = next.globalMixEnabled,
            sessionTracking = next.sessionTrackingEnabled,
            legacyMode = next.legacyEqMode
        )
        if (next.keepForegroundServiceAlive) {
            AetherForegroundService.startOrUpdate(appContext)
        } else {
            AetherForegroundService.stop(appContext)
        }
    }

    fun addParametricBand(band: ParametricBand) {
        updateProfile(markCustom = true) { p ->
            val nextId = (p.parametricBands.maxOfOrNull { it.id } ?: 0) + 1
            p.copy(
                parametricEqEnabled = true,
                parametricBands = p.parametricBands + band.copy(id = nextId)
            )
        }
    }

    fun updateParametricBand(band: ParametricBand) {
        updateProfile(markCustom = true) { p ->
            p.copy(
                parametricBands = p.parametricBands.map { if (it.id == band.id) band else it }
            )
        }
    }

    fun removeParametricBand(bandId: Int) {
        updateProfile(markCustom = true) { p ->
            p.copy(parametricBands = p.parametricBands.filterNot { it.id == bandId })
        }
    }

    fun onAppSessionOpened(sessionId: Int, packageName: String) {
        effectChain.onAppSessionOpened(sessionId, packageName)
        if (_settings.value.keepForegroundServiceAlive) {
            AetherForegroundService.notifyStateChanged(appContext)
        }
    }

    fun onAppSessionClosed(sessionId: Int) {
        effectChain.onAppSessionClosed(sessionId)
    }

    private fun pushProfileToEngine(profile: SoundProfile, persist: Boolean) {
        if (persist) {
            repository.saveProfile(activeDevice.value.deviceKey, profile)
        }
        val curve = RustDspBridge.evaluateCurve(profile, 140)
        val plan = RustDspBridge.compileAndroidPlan(profile)
        _curveAnalysis.value = curve
        _compiledPlan.value = plan
        effectChain.applyPlan(plan)
        labPlayer.updateProfile(profile)

        if (_settings.value.keepForegroundServiceAlive) {
            AetherForegroundService.notifyStateChanged(appContext)
        }
    }
}
