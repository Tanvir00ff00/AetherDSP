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
import com.aetherdsp.audio.nativebridge.HeadphoneAutoEqSummary
import com.aetherdsp.audio.nativebridge.OutputMode
import com.aetherdsp.audio.nativebridge.ParametricBand
import com.aetherdsp.audio.nativebridge.RustDspBridge
import com.aetherdsp.audio.nativebridge.SavedUserPreset
import com.aetherdsp.audio.nativebridge.SoundMode
import com.aetherdsp.audio.nativebridge.SoundProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Zero-lag application-scoped DSP coordinator:
 * - Instant Main-Thread UI state updates (120 FPS sliders with zero blocking!)
 * - Dedicated CONFLATED background DSP worker (`Channel.CONFLATED`) that drops stale
 *   intermediate slider drags and pushes minimal Binder diffs directly to AudioFlinger
 * - Debounced disk persistence (400 ms on Dispatchers.IO)
 * - Throttled notification & Quick Settings Tile synchronization
 * - Dynamic RECEIVER_EXPORTED audio session hooks + optional DUMP enhanced scanner
 * - Optional real-time 24-band FFT Audio Spectrum Visualizer
 */
class AetherEngineController(private val appContext: Context) {
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dspScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val deviceMonitor = AudioDeviceMonitor(appContext)
    val repository = ProfileRepository(appContext)
    val effectChain = SystemAudioEffectChain()
    val labPlayer = AcousticLabPlayer()
    val dumpScanner = DumpSessionScanner(appContext)
    val spectrumMonitor = AudioSpectrumMonitor(appContext)

    val engineInfo: EngineInfo = RustDspBridge.getEngineInfo()
    val eqPresets: List<EqPresetSummary> = RustDspBridge.listEqPresets()
    val headphoneModels: List<HeadphoneAutoEqSummary> = RustDspBridge.listHeadphoneModels()

    private val _settings = MutableStateFlow(repository.loadSettings())
    val settings: StateFlow<EngineSettings> = _settings.asStateFlow()

    private val _activeProfile = MutableStateFlow(
        repository.loadProfileForDevice(deviceMonitor.activeDevice.value)
    )
    val activeProfile: StateFlow<SoundProfile> = _activeProfile.asStateFlow()

    private val _curveAnalysis = MutableStateFlow(
        RustDspBridge.evaluateCurve(_activeProfile.value, 112)
    )
    val curveAnalysis: StateFlow<CurveAnalysis> = _curveAnalysis.asStateFlow()

    private val _compiledPlan = MutableStateFlow(
        RustDspBridge.compileAndroidPlan(_activeProfile.value)
    )
    val compiledPlan: StateFlow<CompiledAndroidEnginePlan> = _compiledPlan.asStateFlow()

    private val _userPresets = MutableStateFlow(repository.loadUserPresets())
    val userPresets: StateFlow<List<SavedUserPreset>> = _userPresets.asStateFlow()

    val activeDevice: StateFlow<ActiveOutputDevice> = deviceMonitor.activeDevice
    val runtimeStatus: StateFlow<EngineRuntimeStatus> = effectChain.status
    val labState: StateFlow<AcousticLabState> = labPlayer.state
    val spectrumBars: StateFlow<List<Float>> = spectrumMonitor.bars

    /**
     * Conflated channel guarantees zero backlog: if the user drags a slider 120 times/sec,
     * the background DSP worker always compiles and pushes only the latest value immediately.
     */
    private val dspDispatchChannel = Channel<SoundProfile>(Channel.CONFLATED)
    private var persistJob: Job? = null
    private var notifyJob: Job? = null

    private var started = false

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
            dspScope.launch {
                effectChain.setMediaPlaying(playing)
                if (playing) {
                    runDumpScanIfPermitted()
                    syncSpectrumState()
                }
            }
        }
    }

    fun start() {
        if (started) return
        started = true

        // Start dedicated zero-lag conflated DSP background worker
        dspScope.launch {
            for (profile in dspDispatchChannel) {
                val plan = RustDspBridge.compileAndroidPlan(profile)
                val curve = RustDspBridge.evaluateCurve(profile, 112)
                _compiledPlan.value = plan
                _curveAnalysis.value = curve
                effectChain.applyPlan(plan)
                if (labPlayer.state.value.isPlaying) {
                    labPlayer.updateProfile(profile)
                }
            }
        }

        // Dynamic RECEIVER_EXPORTED registration for YouTube Music / Spotify / VLC / Poweramp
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

        // Live media playback callback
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
        dspScope.launch {
            effectChain.setDumpPermissionStatus(dumpScanner.isDumpPermissionGranted())
            effectChain.configureModes(
                globalMix = s.globalMixEnabled,
                sessionTracking = s.sessionTrackingEnabled,
                legacyMode = s.legacyEqMode,
                preferredFrameMs = s.frameDurationMs
            )
            runDumpScanIfPermitted()
            dspDispatchChannel.trySend(_activeProfile.value)
            syncSpectrumState()
        }

        mainScope.launch {
            deviceMonitor.activeDevice.collect { device ->
                if (_settings.value.autoSwitchPerDevice || device.isManualOverride) {
                    val loaded = repository.loadProfileForDevice(device)
                    _activeProfile.value = loaded
                    scheduleEngineUpdate(loaded, persist = false)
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
        scheduleEngineUpdate(updated, persist = true)
    }

    fun toggleMasterPower() {
        updateProfile(markCustom = false) { it.copy(masterEnabled = !it.masterEnabled) }
    }

    fun cycleSoundMode() {
        val order = listOf(
            SoundMode.MUSIC,
            SoundMode.CINEMA,
            SoundMode.VOCAL,
            SoundMode.GAMING,
            SoundMode.MAX_LOUDNESS,
            SoundMode.DYNAMIC,
            SoundMode.STUDIO
        )
        val idx = order.indexOf(_activeProfile.value.soundMode)
        val next = order[(idx + 1) % order.size]
        applySoundMode(next)
    }

    fun applySoundMode(mode: SoundMode) {
        val updated = RustDspBridge.applySoundMode(_activeProfile.value, mode)
        _activeProfile.value = updated
        scheduleEngineUpdate(updated, persist = true)
    }

    fun applyEqPreset(presetId: String) {
        val updated = RustDspBridge.applyEqPreset(_activeProfile.value, presetId)
        _activeProfile.value = updated
        scheduleEngineUpdate(updated, persist = true)
    }

    fun applyHeadphoneModel(modelId: String) {
        val updated = RustDspBridge.applyHeadphoneModel(_activeProfile.value, modelId)
        _activeProfile.value = updated
        scheduleEngineUpdate(updated, persist = true)
    }

    fun saveCurrentAsUserPreset(name: String) {
        val cleanName = name.trim().ifBlank { "My Custom Tune" }
        val entry = SavedUserPreset(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            profile = _activeProfile.value.copy(name = cleanName)
        )
        val next = listOf(entry) + _userPresets.value
        _userPresets.value = next
        ioScope.launch { repository.saveUserPresets(next) }
    }

    fun applyUserPreset(preset: SavedUserPreset) {
        val adapted = preset.profile.copy(outputMode = activeDevice.value.mode)
        _activeProfile.value = adapted
        scheduleEngineUpdate(adapted, persist = true)
    }

    fun deleteUserPreset(presetId: String) {
        val next = _userPresets.value.filterNot { it.id == presetId }
        _userPresets.value = next
        ioScope.launch { repository.saveUserPresets(next) }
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
        scheduleEngineUpdate(adapted, persist = true)
        return true
    }

    fun resetCurrentProfile() {
        val dev = activeDevice.value
        val fresh = repository.resetProfileForMode(dev.mode, dev.deviceKey)
        _activeProfile.value = fresh
        scheduleEngineUpdate(fresh, persist = false)
    }

    fun selectManualOutputMode(mode: OutputMode?) {
        deviceMonitor.setManualOverride(mode)
    }

    fun reattachEngine() {
        dspScope.launch {
            effectChain.setDumpPermissionStatus(dumpScanner.isDumpPermissionGranted())
            effectChain.reattachAll()
            runDumpScanIfPermitted()
            dspDispatchChannel.trySend(_activeProfile.value)
            syncSpectrumState()
        }
    }

    fun updateSettings(transform: (EngineSettings) -> EngineSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        ioScope.launch { repository.saveSettings(next) }
        dspScope.launch {
            effectChain.configureModes(
                globalMix = next.globalMixEnabled,
                sessionTracking = next.sessionTrackingEnabled,
                legacyMode = next.legacyEqMode,
                preferredFrameMs = next.frameDurationMs
            )
            syncSpectrumState()
        }
        if (next.keepForegroundServiceAlive) {
            AetherForegroundService.startOrUpdate(appContext)
        } else {
            AetherForegroundService.stop(appContext)
        }
    }

    fun syncSpectrumState() {
        val want = _settings.value.liveSpectrumEnabled && _activeProfile.value.masterEnabled
        if (want && spectrumMonitor.hasPermission()) {
            spectrumMonitor.start(effectChain.primaryActiveSessionId())
        } else {
            spectrumMonitor.stop()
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
        dspScope.launch {
            effectChain.onAppSessionOpened(sessionId, packageName)
            syncSpectrumState()
        }
        scheduleSystemUiSync()
    }

    fun onAppSessionClosed(sessionId: Int) {
        dspScope.launch {
            effectChain.onAppSessionClosed(sessionId)
            syncSpectrumState()
        }
    }

    private fun runDumpScanIfPermitted() {
        if (!dumpScanner.isDumpPermissionGranted()) return
        val discovered = dumpScanner.scanActiveSessions()
        for (sess in discovered) {
            effectChain.onAppSessionOpened(sess.sessionId, sess.packageName)
        }
    }

    /**
     * Non-blocking update pipeline:
     * 1. Sends immediately to conflated background DSP worker (< 0.05 ms on UI thread)
     * 2. Debounces disk write by 400 ms on IO thread
     * 3. Throttles notification + Quick Settings Tile refresh by 350 ms
     */
    private fun scheduleEngineUpdate(profile: SoundProfile, persist: Boolean) {
        dspDispatchChannel.trySend(profile)

        if (persist) {
            val devKey = activeDevice.value.deviceKey
            persistJob?.cancel()
            persistJob = ioScope.launch {
                delay(400)
                repository.saveProfile(devKey, profile)
            }
        }

        scheduleSystemUiSync()
    }

    private fun scheduleSystemUiSync() {
        notifyJob?.cancel()
        notifyJob = mainScope.launch {
            delay(350)
            if (_settings.value.keepForegroundServiceAlive) {
                AetherForegroundService.updateNotificationQuietly(appContext)
            }
            AetherTileService.requestSync(appContext)
        }
    }
}
