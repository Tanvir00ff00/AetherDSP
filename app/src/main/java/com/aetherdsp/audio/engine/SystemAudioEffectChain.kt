package com.aetherdsp.audio.engine

import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.util.Log
import com.aetherdsp.audio.nativebridge.CompiledAndroidEnginePlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class TrackedAudioSession(
    val sessionId: Int,
    val packageName: String,
    val friendlyName: String,
    val hasControl: Boolean = true,
    val backendLabel: String = ""
)

data class EngineRuntimeStatus(
    val globalMixAttached: Boolean = false,
    val globalHasControl: Boolean = false,
    val isMediaPlaying: Boolean = false,
    val activeSessions: List<TrackedAudioSession> = emptyList(),
    val backendName: String = "Standby",
    val lastDiagnostic: String = "Initializing audio engine...",
    val warningDetail: String? = null
)

/**
 * Applies a Rust-compiled [CompiledAndroidEnginePlan] across Android's system audio stack:
 * - Individual media player sessions (YouTube Music, Spotify, Poweramp, VLC, etc.) received via
 *   dynamic RECEIVER_EXPORTED broadcasts or ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL.
 * - Global Output Mix (audioSessionId = 0) for universal app coverage (YouTube, Chrome, games).
 *
 * Uses maximum effect priority to retain control over OEM sound enhancers, pre-populated
 * DynamicsProcessing configs with cascading fallback (31-band -> 15-band -> Classic Equalizer),
 * per-stage isolated error handling, and real control/enable verification.
 */
class SystemAudioEffectChain {
    private val sessions = ConcurrentHashMap<Int, EffectSessionHolder>()
    private val trackedPackages = ConcurrentHashMap<Int, String>()

    @Volatile
    private var latestPlan: CompiledAndroidEnginePlan = CompiledAndroidEnginePlan()

    @Volatile
    private var globalMixEnabled: Boolean = true

    @Volatile
    private var sessionTrackingEnabled: Boolean = true

    @Volatile
    private var legacyEqMode: Boolean = false

    @Volatile
    private var mediaPlaying: Boolean = false

    private val _status = MutableStateFlow(EngineRuntimeStatus())
    val status: StateFlow<EngineRuntimeStatus> = _status.asStateFlow()

    @Synchronized
    fun configureModes(globalMix: Boolean, sessionTracking: Boolean, legacyMode: Boolean) {
        val backendChanged = legacyEqMode != legacyMode
        globalMixEnabled = globalMix
        sessionTrackingEnabled = sessionTracking
        legacyEqMode = legacyMode

        if (backendChanged) {
            // Rebuild all holders cleanly on the newly selected backend
            val existingIds = sessions.keys.toList()
            existingIds.forEach { detachSession(it) }
            if (globalMixEnabled) {
                ensureSessionAttached(0, "System Global Mix")
            }
            if (sessionTrackingEnabled) {
                trackedPackages.forEach { (id, pkg) ->
                    if (id > 0) ensureSessionAttached(id, pkg)
                }
            }
        } else {
            if (globalMix) {
                ensureSessionAttached(0, "System Global Mix")
            } else {
                detachSession(0)
            }
            if (!sessionTracking) {
                sessions.keys.filter { it != 0 }.forEach { detachSession(it) }
            }
        }
        applyPlan(latestPlan)
    }

    @Synchronized
    fun setMediaPlaying(playing: Boolean) {
        if (mediaPlaying != playing) {
            mediaPlaying = playing
            // Re-apply active plan when playback starts so HALs wake up cleanly
            if (playing) {
                applyPlan(latestPlan)
            } else {
                publishStatus()
            }
        }
    }

    @Synchronized
    fun onAppSessionOpened(sessionId: Int, packageName: String) {
        if (sessionId <= 0 || !sessionTrackingEnabled) return
        val pkg = packageName.ifBlank { "Media Player" }
        trackedPackages[sessionId] = pkg
        // Always recreate fresh effect chain for newly opened session IDs
        detachSession(sessionId)
        ensureSessionAttached(sessionId, pkg)
        sessions[sessionId]?.applyPlan(latestPlan)
        publishStatus()
    }

    @Synchronized
    fun onAppSessionClosed(sessionId: Int) {
        if (sessionId <= 0) return
        trackedPackages.remove(sessionId)
        detachSession(sessionId)
        publishStatus()
    }

    /**
     * Releases and recreates every attached audio effect chain at maximum priority.
     * Useful when an OEM sound enhancer (Dolby/SoundAlive/Mi Sound) temporarily stole control.
     */
    @Synchronized
    fun reattachAll() {
        val savedPackages = HashMap(trackedPackages)
        sessions.values.forEach { it.release() }
        sessions.clear()

        if (globalMixEnabled) {
            ensureSessionAttached(0, "System Global Mix")
        }
        if (sessionTrackingEnabled) {
            savedPackages.forEach { (id, pkg) ->
                if (id > 0) ensureSessionAttached(id, pkg)
            }
        }
        applyPlan(latestPlan)
    }

    @Synchronized
    fun applyPlan(plan: CompiledAndroidEnginePlan) {
        latestPlan = plan
        if (globalMixEnabled && !sessions.containsKey(0)) {
            ensureSessionAttached(0, "System Global Mix")
        }
        for ((id, holder) in sessions) {
            runCatching { holder.applyPlan(plan) }
                .onFailure { e ->
                    Log.w(TAG, "Failed updating session $id: ${e.message}")
                }
        }
        publishStatus()
    }

    @Synchronized
    fun releaseAll() {
        for ((_, holder) in sessions) {
            holder.release()
        }
        sessions.clear()
        trackedPackages.clear()
        publishStatus()
    }

    private fun ensureSessionAttached(sessionId: Int, label: String) {
        if (sessions.containsKey(sessionId)) return
        val holder = EffectSessionHolder(
            sessionId = sessionId,
            label = label,
            preferLegacyEq = legacyEqMode,
            onControlChanged = { publishStatus() }
        )
        holder.attach(latestPlan)
        if (holder.hasAnyEffect) {
            sessions[sessionId] = holder
        }
    }

    private fun detachSession(sessionId: Int) {
        sessions.remove(sessionId)?.release()
    }

    private fun publishStatus() {
        val globalHolder = sessions[0]
        val appSessions = trackedPackages.entries.map { (id, pkg) ->
            val holder = sessions[id]
            TrackedAudioSession(
                sessionId = id,
                packageName = pkg,
                friendlyName = friendlyAppName(pkg),
                hasControl = holder?.primaryHasControl ?: false,
                backendLabel = holder?.backendSummary ?: "Detached"
            )
        }.sortedBy { it.friendlyName }

        val activeHolders = sessions.values.toList()
        val backend = when {
            activeHolders.any { it.usingDynamicsProcessing } -> {
                val dpHolder = activeHolders.first { it.usingDynamicsProcessing }
                "DynamicsProcessing (${dpHolder.preEqBandCount}-Band + MBC + Limiter)"
            }
            activeHolders.any { it.usingClassicEqualizer } ->
                "Classic Compatibility EQ + Loudness + Bass + 3D"
            activeHolders.any { it.hasLoudnessOnly } ->
                "LoudnessEnhancer + Spatial FX"
            else -> "No AudioEffect Available"
        }

        val globalOk = globalHolder != null && globalHolder.primaryEnabled && globalHolder.primaryHasControl
        val anyAppOk = appSessions.any { it.hasControl }

        val diag = when {
            appSessions.isNotEmpty() -> {
                val names = appSessions.joinToString(", ") { it.friendlyName }
                if (anyAppOk) "Locked onto $names" else "Attached to $names (control conflict)"
            }
            globalOk -> "Global Mix Active • Control OK"
            globalHolder != null && !globalHolder.primaryHasControl ->
                "Global Mix: Control taken by system EQ"
            globalHolder != null ->
                "Global Mix Ready (${globalHolder.lastError ?: "Standby"})"
            else -> "Waiting for active media session"
        }

        val warning = when {
            activeHolders.isEmpty() ->
                "Audio HAL rejected session 0. Play music in YouTube Music or tap Equalizer in your music player's settings."
            appSessions.isEmpty() && globalHolder != null && !globalHolder.primaryHasControl ->
                "Another system EQ (Dolby Atmos / SoundAlive / Mi Sound) has control. Turn off built-in phone EQ or pause & resume YouTube Music."
            activeHolders.any { it.lastError != null } ->
                activeHolders.firstNotNullOfOrNull { it.lastError }
            else -> null
        }

        _status.value = EngineRuntimeStatus(
            globalMixAttached = globalHolder != null,
            globalHasControl = globalOk,
            isMediaPlaying = mediaPlaying,
            activeSessions = appSessions,
            backendName = backend,
            lastDiagnostic = diag,
            warningDetail = warning
        )
    }

    private fun friendlyAppName(pkg: String): String = when {
        pkg.contains("youtube.music", ignoreCase = true) -> "YouTube Music"
        pkg.contains("google.android.youtube", ignoreCase = true) -> "YouTube"
        pkg.contains("spotify", ignoreCase = true) -> "Spotify"
        pkg.contains("apple.android.music", ignoreCase = true) -> "Apple Music"
        pkg.contains("poweramp", ignoreCase = true) -> "Poweramp"
        pkg.contains("videolan.vlc", ignoreCase = true) -> "VLC"
        pkg.contains("musicolet", ignoreCase = true) -> "Musicolet"
        pkg.contains("soundcloud", ignoreCase = true) -> "SoundCloud"
        pkg.contains("tidal", ignoreCase = true) -> "TIDAL"
        pkg.contains("chrome", ignoreCase = true) -> "Chrome"
        else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }

    companion object {
        private const val TAG = "AetherEffectChain"
    }
}

private class EffectSessionHolder(
    val sessionId: Int,
    val label: String,
    private val preferLegacyEq: Boolean,
    private val onControlChanged: () -> Unit
) {
    private var dynamics: DynamicsProcessing? = null
    private var classicEq: Equalizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null

    var preEqBandCount: Int = 31
        private set
    var postEqBandCount: Int = 10
        private set
    var mbcBandCount: Int = 4
        private set
    var channelCount: Int = 2
        private set
    var lastError: String? = null
        private set

    val usingDynamicsProcessing: Boolean get() = dynamics != null
    val usingClassicEqualizer: Boolean get() = classicEq != null
    val hasLoudnessOnly: Boolean get() = dynamics == null && classicEq == null && loudness != null
    val hasAnyEffect: Boolean
        get() = dynamics != null || classicEq != null || loudness != null ||
            bassBoost != null || virtualizer != null

    val primaryHasControl: Boolean
        get() = listOfNotNull(dynamics, classicEq, loudness, bassBoost).any {
            runCatching { it.hasControl() }.getOrDefault(false)
        }

    val primaryEnabled: Boolean
        get() = listOfNotNull(dynamics, classicEq, loudness).any {
            runCatching { it.enabled }.getOrDefault(false)
        }

    val backendSummary: String
        get() = when {
            dynamics != null -> "Dynamics ${preEqBandCount}b"
            classicEq != null -> "Classic EQ"
            loudness != null -> "Loudness"
            else -> "None"
        }

    fun attach(initialPlan: CompiledAndroidEnginePlan) {
        if (!preferLegacyEq) {
            dynamics = createDynamicsWithFallback(initialPlan)
        }

        // Fall back to universal Android Equalizer if Legacy Mode is selected or DynamicsProcessing failed
        if (dynamics == null) {
            classicEq = createWithPriority { prio -> Equalizer(prio, sessionId) }
        }

        // Power Volume Maximizer (LoudnessEnhancer up to +18 dB)
        loudness = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()

        // Hardware/HAL BassBoost
        bassBoost = createWithPriority { prio -> BassBoost(prio, sessionId) }

        // 3D Spatial Virtualizer
        @Suppress("DEPRECATION")
        virtualizer = createWithPriority { prio -> Virtualizer(prio, sessionId) }

        // Monitor control changes so UI immediately reflects OEM EQ conflicts
        val primary: AudioEffect? = dynamics ?: classicEq ?: loudness
        runCatching {
            primary?.setControlStatusListener { _, _ -> onControlChanged() }
            primary?.setEnableStatusListener { _, _ -> onControlChanged() }
        }
    }

    private fun createDynamicsWithFallback(plan: CompiledAndroidEnginePlan): DynamicsProcessing? {
        // Attempt configurations from highest precision down to widest OEM HAL compatibility
        val attempts = listOf(
            Triple(2, 31, 10), // Stereo, 31-band Pre-EQ, 10-band Post-EQ
            Triple(1, 31, 10), // Mono-linked config (wider HAL support)
            Triple(1, 15, 5),  // 15-band Pre-EQ fallback for MediaTek/budget HALs
            Triple(1, 10, 0)   // Minimal 10-band DynamicsProcessing
        )

        for ((ch, preBands, postBands) in attempts) {
            val created = createWithPriority { prio ->
                val usePost = postBands > 0
                val builder = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    ch,
                    true,
                    preBands,
                    true,
                    4,
                    usePost,
                    postBands,
                    true
                )

                // Pre-populate stages with enabled=true and valid ascending cutoffs
                val initPreEq = DynamicsProcessing.Eq(true, true, preBands)
                val sampledPre = resampleBands(plan.preEqBands, preBands)
                sampledPre.forEachIndexed { idx, b ->
                    initPreEq.setBand(idx, DynamicsProcessing.EqBand(true, b.cutoffHz, b.gainDb))
                }
                builder.setPreEqAllChannelsTo(initPreEq)

                val initMbc = DynamicsProcessing.Mbc(true, plan.mbcEnabled, 4)
                val mbcBands = ensureFourMbcBands(plan)
                mbcBands.forEachIndexed { idx, b ->
                    initMbc.setBand(
                        idx,
                        DynamicsProcessing.MbcBand(
                            b.enabled && plan.mbcEnabled,
                            b.cutoffHz,
                            b.attackMs,
                            b.releaseMs,
                            b.ratio.coerceAtLeast(1f),
                            b.thresholdDb,
                            b.kneeWidthDb,
                            -90f,
                            1f,
                            b.preGainDb,
                            b.postGainDb
                        )
                    )
                }
                builder.setMbcAllChannelsTo(initMbc)

                if (usePost) {
                    val initPostEq = DynamicsProcessing.Eq(true, true, postBands)
                    val sampledPost = resampleBands(plan.postEqBands, postBands)
                    sampledPost.forEachIndexed { idx, b ->
                        initPostEq.setBand(idx, DynamicsProcessing.EqBand(true, b.cutoffHz, b.gainDb))
                    }
                    builder.setPostEqAllChannelsTo(initPostEq)
                }

                builder.setLimiterAllChannelsTo(
                    DynamicsProcessing.Limiter(
                        true,
                        plan.limiter.enabled,
                        0,
                        plan.limiter.attackMs,
                        plan.limiter.releaseMs,
                        plan.limiter.ratio.coerceAtLeast(1f),
                        plan.limiter.thresholdDb,
                        plan.limiter.postGainDb
                    )
                )

                val dp = DynamicsProcessing(prio, sessionId, builder.build())
                // Test enabling right away — if HAL refuses enable, try next fallback
                val status = dp.setEnabled(plan.masterEnabled)
                if (status != AudioEffect.SUCCESS && status != AudioEffect.ALREADY_EXISTS) {
                    dp.release()
                    throw IllegalStateException("DynamicsProcessing.setEnabled returned $status")
                }
                dp
            }

            if (created != null) {
                channelCount = runCatching { created.channelCount }.getOrDefault(ch)
                preEqBandCount = preBands
                postEqBandCount = postBands
                mbcBandCount = 4
                lastError = null
                return created
            }
        }
        return null
    }

    private fun <T> createWithPriority(factory: (Int) -> T): T? {
        // Try Int.MAX_VALUE first to beat OEM stock EQs (Dolby/SoundAlive/Mi Sound), then 0
        for (prio in listOf(Int.MAX_VALUE, 1000, 0)) {
            val res = runCatching { factory(prio) }
            if (res.isSuccess) return res.getOrNull()
        }
        return null
    }

    fun applyPlan(plan: CompiledAndroidEnginePlan) {
        val enabled = plan.masterEnabled
        lastError = null

        // 1. DynamicsProcessing (each stage isolated so one quirk never blocks EQ or Limiter)
        dynamics?.let { dp ->
            if (enabled) {
                // Input Gain & L/R Channel Balance
                runCatching {
                    val actualChannels = runCatching { dp.channelCount }.getOrDefault(channelCount)
                    if (actualChannels >= 2) {
                        dp.setInputGainbyChannel(0, plan.leftInputGainDb)
                        dp.setInputGainbyChannel(1, plan.rightInputGainDb)
                    } else {
                        val avg = (plan.leftInputGainDb + plan.rightInputGainDb) * 0.5f
                        dp.setInputGainAllChannelsTo(avg)
                    }
                }.onFailure { e ->
                    Log.w(TAG, "InputGain update failed ($label): ${e.message}")
                }

                // Pre-EQ (band-by-band update + stage ensure enabled)
                runCatching {
                    val sampled = resampleBands(plan.preEqBands, preEqBandCount)
                    val preEq = DynamicsProcessing.Eq(true, true, preEqBandCount)
                    sampled.forEachIndexed { idx, band ->
                        val eqBand = DynamicsProcessing.EqBand(true, band.cutoffHz, band.gainDb)
                        preEq.setBand(idx, eqBand)
                    }
                    dp.setPreEqAllChannelsTo(preEq)
                }.onFailure { e ->
                    lastError = "Pre-EQ: ${e.message}"
                    Log.w(TAG, "Pre-EQ update failed ($label): ${e.message}")
                }

                // 4-Band Multi-Band Compressor
                runCatching {
                    val mbc = DynamicsProcessing.Mbc(true, plan.mbcEnabled, mbcBandCount)
                    ensureFourMbcBands(plan).take(mbcBandCount).forEachIndexed { idx, band ->
                        mbc.setBand(
                            idx,
                            DynamicsProcessing.MbcBand(
                                band.enabled && plan.mbcEnabled,
                                band.cutoffHz,
                                band.attackMs,
                                band.releaseMs,
                                band.ratio.coerceAtLeast(1f),
                                band.thresholdDb,
                                band.kneeWidthDb,
                                -90f,
                                1f,
                                band.preGainDb,
                                band.postGainDb
                            )
                        )
                    }
                    dp.setMbcAllChannelsTo(mbc)
                }.onFailure { e ->
                    Log.w(TAG, "MBC update failed ($label): ${e.message}")
                }

                // Post-EQ (Quick Tone Trio + Tube Warmth + Speaker Protection)
                if (postEqBandCount > 0) {
                    runCatching {
                        val sampledPost = resampleBands(plan.postEqBands, postEqBandCount)
                        val postEq = DynamicsProcessing.Eq(true, true, postEqBandCount)
                        sampledPost.forEachIndexed { idx, band ->
                            postEq.setBand(
                                idx,
                                DynamicsProcessing.EqBand(true, band.cutoffHz, band.gainDb)
                            )
                        }
                        dp.setPostEqAllChannelsTo(postEq)
                    }.onFailure { e ->
                        Log.w(TAG, "Post-EQ update failed ($label): ${e.message}")
                    }
                }

                // Master Safety Limiter
                runCatching {
                    val lim = DynamicsProcessing.Limiter(
                        true,
                        plan.limiter.enabled,
                        0,
                        plan.limiter.attackMs,
                        plan.limiter.releaseMs,
                        plan.limiter.ratio.coerceAtLeast(1f),
                        plan.limiter.thresholdDb,
                        plan.limiter.postGainDb
                    )
                    dp.setLimiterAllChannelsTo(lim)
                }.onFailure { e ->
                    Log.w(TAG, "Limiter update failed ($label): ${e.message}")
                }
            }

            // Enable/disable AFTER configuring all bands and verify status
            runCatching {
                val rc = dp.setEnabled(enabled)
                if (rc != AudioEffect.SUCCESS && rc != AudioEffect.ALREADY_EXISTS) {
                    lastError = "HAL enable error ($rc) — try Legacy EQ Mode"
                }
            }.onFailure { e ->
                lastError = "Enable error: ${e.message}"
            }
        }

        // 2. Classic Equalizer (active in Legacy Compatibility Mode or fallback)
        classicEq?.let { eq ->
            runCatching {
                if (enabled) {
                    val count = eq.numberOfBands.toInt()
                    val range = eq.bandLevelRange
                    val minMb = range[0].toInt()
                    val maxMb = range[1].toInt()
                    val combinedPre = plan.preEqBands
                    val combinedPost = plan.postEqBands
                    for (i in 0 until count) {
                        val centerHz = eq.getCenterFreq(i.toShort()) / 1000f
                        val preGain = combinedPre.minByOrNull { abs(it.cutoffHz - centerHz) }?.gainDb ?: 0f
                        val postGain = combinedPost.minByOrNull { abs(it.cutoffHz - centerHz) }?.gainDb ?: 0f
                        val totalDb = (preGain + postGain).coerceIn(-15f, 15f)
                        val targetMb = (totalDb * 100f).toInt().coerceIn(minMb, maxMb)
                        eq.setBandLevel(i.toShort(), targetMb.toShort())
                    }
                }
                val rc = eq.setEnabled(enabled)
                if (rc != AudioEffect.SUCCESS && rc != AudioEffect.ALREADY_EXISTS) {
                    lastError = "Equalizer enable error ($rc)"
                }
            }.onFailure { e ->
                lastError = "EQ error: ${e.message}"
            }
        }

        // 3. LoudnessEnhancer (Power Volume Maximizer — setTargetGain BEFORE setEnabled)
        loudness?.let { le ->
            runCatching {
                val active = enabled && plan.loudnessEnhancerMb > 0
                le.setTargetGain(if (active) plan.loudnessEnhancerMb.coerceIn(0, 1800) else 0)
                le.setEnabled(active)
            }
        }

        // 4. Hardware BassBoost (setStrength BEFORE setEnabled)
        bassBoost?.let { bb ->
            runCatching {
                val active = enabled && plan.bassBoostPerMille > 0
                if (bb.strengthSupported) {
                    bb.setStrength(if (active) plan.bassBoostPerMille else 0)
                }
                bb.setEnabled(active)
            }
        }

        // 5. 3D Spatial Virtualizer (setStrength BEFORE setEnabled)
        virtualizer?.let { vz ->
            runCatching {
                val active = enabled && plan.virtualizerPerMille > 0
                @Suppress("DEPRECATION")
                if (vz.strengthSupported) {
                    vz.setStrength(if (active) plan.virtualizerPerMille else 0)
                }
                vz.setEnabled(active)
            }
        }

        // 6. Acoustic Reverb — attach lazily ONLY when user enables a Reverb Space
        // (avoids polluting session 0 with unused auxiliary reverb on strict HALs)
        val wantsReverb = enabled && plan.reverbPresetId > 0
        if (wantsReverb && reverb == null && sessionId != 0) {
            reverb = createWithPriority { prio -> PresetReverb(prio, sessionId) }
        }
        reverb?.let { rv ->
            runCatching {
                rv.preset = if (wantsReverb) plan.reverbPresetId else PresetReverb.PRESET_NONE
                rv.setEnabled(wantsReverb)
            }
        }
    }

    fun release() {
        runCatching { dynamics?.release() }
        runCatching { classicEq?.release() }
        runCatching { loudness?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { reverb?.release() }
        dynamics = null
        classicEq = null
        loudness = null
        bassBoost = null
        virtualizer = null
        reverb = null
    }

    private fun resampleBands(
        source: List<com.aetherdsp.audio.nativebridge.CompiledEqBand>,
        targetCount: Int
    ): List<com.aetherdsp.audio.nativebridge.CompiledEqBand> {
        if (source.size == targetCount) return source
        if (source.isEmpty()) {
            // Strictly ascending fallback log-spaced cutoffs 32 Hz .. 20000 Hz
            return List(targetCount) { i ->
                val frac = if (targetCount <= 1) 1.0 else i.toDouble() / (targetCount - 1).toDouble()
                val hz = (32.0 * Math.pow(20000.0 / 32.0, frac)).toFloat()
                com.aetherdsp.audio.nativebridge.CompiledEqBand(hz, 0f)
            }
        }
        return List(targetCount) { i ->
            val srcIdx = if (targetCount <= 1) {
                source.lastIndex
            } else {
                ((i.toFloat() / (targetCount - 1).toFloat()) * source.lastIndex).toInt()
                    .coerceIn(0, source.lastIndex)
            }
            source[srcIdx]
        }
    }

    private fun ensureFourMbcBands(plan: CompiledAndroidEnginePlan): List<com.aetherdsp.audio.nativebridge.MbcBandConfig> {
        if (plan.mbcBands.size >= 4) return plan.mbcBands.take(4)
        val defaults = listOf(180f, 850f, 4500f, 20000f)
        return List(4) { idx ->
            plan.mbcBands.getOrElse(idx) {
                com.aetherdsp.audio.nativebridge.MbcBandConfig(
                    enabled = false,
                    label = "Band ${idx + 1}",
                    cutoffHz = defaults[idx]
                )
            }
        }
    }

    companion object {
        private const val TAG = "EffectSessionHolder"
    }
}
