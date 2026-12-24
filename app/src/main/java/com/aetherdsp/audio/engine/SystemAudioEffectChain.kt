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
import com.aetherdsp.audio.nativebridge.CompiledEqBand
import com.aetherdsp.audio.nativebridge.MbcBandConfig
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
    val dumpPermissionGranted: Boolean = false,
    val activeSessions: List<TrackedAudioSession> = emptyList(),
    val backendName: String = "Standby",
    val lastDiagnostic: String = "Initializing audio engine...",
    val warningDetail: String? = null
)

/**
 * Ultra-low-latency diff-based Android system audio effect manager.
 *
 * Key v2.0 latency & compatibility improvements:
 * - Unified 31-band Pre-EQ (`postEqInUse = false`, strictly <= 32 bands for Android 15/16 AIDL safety)
 * - Configurable `setPreferredFrameDuration(frameDurationMs)` (5ms / 10ms / 20ms) for instant live slider response
 * - Diff-based incremental updates: only changed EQ bands / stages send Binder IPC calls,
 *   and `setEnabled()` is only invoked on actual power state transitions (eliminating audio hitching & delay!)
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
    private var frameDurationMs: Float = 10f

    @Volatile
    private var mediaPlaying: Boolean = false

    @Volatile
    private var dumpGranted: Boolean = false

    private val _status = MutableStateFlow(EngineRuntimeStatus())
    val status: StateFlow<EngineRuntimeStatus> = _status.asStateFlow()

    fun primaryActiveSessionId(): Int {
        return sessions.keys.firstOrNull { it > 0 } ?: 0
    }

    @Synchronized
    fun setDumpPermissionStatus(granted: Boolean) {
        dumpGranted = granted
        publishStatus()
    }

    @Synchronized
    fun configureModes(
        globalMix: Boolean,
        sessionTracking: Boolean,
        legacyMode: Boolean,
        preferredFrameMs: Float
    ) {
        val rebuildNeeded = legacyEqMode != legacyMode || abs(frameDurationMs - preferredFrameMs) > 0.5f
        globalMixEnabled = globalMix
        sessionTrackingEnabled = sessionTracking
        legacyEqMode = legacyMode
        frameDurationMs = preferredFrameMs.coerceIn(5f, 30f)

        if (rebuildNeeded) {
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
            if (playing) {
                // Force full refresh on playback start to wake idle HALs
                sessions.values.forEach { it.invalidateDiffCache() }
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
        // Avoid tearing down an already-attached identical session (e.g. from periodic DUMP scan)
        if (sessions.containsKey(sessionId) && trackedPackages[sessionId] == pkg) {
            return
        }
        trackedPackages[sessionId] = pkg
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
            frameDurationMs = frameDurationMs,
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
                "DynamicsProcessing (${dpHolder.preEqBandCount}-Band • ${frameDurationMs.toInt()}ms + MBC + Limiter)"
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
            globalOk -> "Global Mix Active • ${frameDurationMs.toInt()}ms Low-Latency"
            globalHolder != null && !globalHolder.primaryHasControl ->
                "Global Mix: Control taken by system EQ"
            globalHolder != null ->
                "Global Mix Ready (${globalHolder.lastError ?: "Standby"})"
            else -> "Waiting for active media session"
        }

        val warning = when {
            activeHolders.isEmpty() ->
                "Audio HAL rejected session 0. Play music in YouTube Music or open Equalizer in your music player's settings."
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
            dumpPermissionGranted = dumpGranted,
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
        pkg.contains("instagram", ignoreCase = true) -> "Instagram"
        pkg.contains("tiktok", ignoreCase = true) || pkg.contains("musically", ignoreCase = true) -> "TikTok"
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
    private val frameDurationMs: Float,
    private val onControlChanged: () -> Unit
) {
    private var dynamics: DynamicsProcessing? = null
    private var classicEq: Equalizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null

    private var lastAppliedPlan: CompiledAndroidEnginePlan? = null
    private var lastSampledPreEq: List<CompiledEqBand> = emptyList()

    var preEqBandCount: Int = 31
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

    fun invalidateDiffCache() {
        lastAppliedPlan = null
        lastSampledPreEq = emptyList()
    }

    fun attach(initialPlan: CompiledAndroidEnginePlan) {
        if (!preferLegacyEq) {
            dynamics = createDynamicsWithFallback(initialPlan)
        }

        if (dynamics == null) {
            classicEq = createWithPriority { prio -> Equalizer(prio, sessionId) }
        }

        loudness = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        bassBoost = createWithPriority { prio -> BassBoost(prio, sessionId) }

        @Suppress("DEPRECATION")
        virtualizer = createWithPriority { prio -> Virtualizer(prio, sessionId) }

        val primary: AudioEffect? = dynamics ?: classicEq ?: loudness
        runCatching {
            primary?.setControlStatusListener { _, _ -> onControlChanged() }
            primary?.setEnableStatusListener { _, _ -> onControlChanged() }
        }
    }

    private fun createDynamicsWithFallback(plan: CompiledAndroidEnginePlan): DynamicsProcessing? {
        // Unified Pre-EQ only (postEqInUse=false): strictly <= 31 bands for Android 15/16 AIDL safety & 2x speed!
        val attempts = listOf(
            Pair(2, 31),
            Pair(1, 31),
            Pair(1, 15),
            Pair(1, 10)
        )

        for ((ch, preBands) in attempts) {
            val created = createWithPriority { prio ->
                val builder = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    ch,
                    true,
                    preBands,
                    true,
                    4,
                    false, // Post-EQ unified into Rust-compiled Pre-EQ for zero double-work
                    0,
                    true
                )
                // Critical for live responsiveness while dragging sliders!
                builder.setPreferredFrameDuration(frameDurationMs)

                val initPreEq = DynamicsProcessing.Eq(true, true, preBands)
                val sampledPre = resampleBands(plan.preEqBands, preBands)
                sampledPre.forEachIndexed { idx, b ->
                    initPreEq.setBand(idx, DynamicsProcessing.EqBand(true, b.cutoffHz, b.gainDb))
                }
                builder.setPreEqAllChannelsTo(initPreEq)

                val initMbc = DynamicsProcessing.Mbc(true, plan.mbcEnabled, 4)
                ensureFourMbcBands(plan).forEachIndexed { idx, b ->
                    initMbc.setBand(idx, toAndroidMbcBand(b, plan.mbcEnabled))
                }
                builder.setMbcAllChannelsTo(initMbc)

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
                lastError = null
                return created
            }
        }
        return null
    }

    private fun <T> createWithPriority(factory: (Int) -> T): T? {
        for (prio in listOf(Int.MAX_VALUE, 1000, 0)) {
            val res = runCatching { factory(prio) }
            if (res.isSuccess) return res.getOrNull()
        }
        return null
    }

    /**
     * Diff-based ultra-fast parameter application:
     * Only pushes the specific bands/stages that actually changed since [lastAppliedPlan].
     */
    fun applyPlan(plan: CompiledAndroidEnginePlan) {
        val prev = lastAppliedPlan
        val enabled = plan.masterEnabled
        val powerChanged = prev == null || prev.masterEnabled != enabled
        lastError = null

        // 1. DynamicsProcessing (incremental per-band & per-stage updates)
        dynamics?.let { dp ->
            if (enabled) {
                // Input Gain / L-R Balance (only if changed > 0.03 dB)
                val gainChanged = prev == null ||
                    abs(prev.leftInputGainDb - plan.leftInputGainDb) > 0.03f ||
                    abs(prev.rightInputGainDb - plan.rightInputGainDb) > 0.03f
                if (gainChanged) {
                    runCatching {
                        if (channelCount >= 2) {
                            dp.setInputGainbyChannel(0, plan.leftInputGainDb)
                            dp.setInputGainbyChannel(1, plan.rightInputGainDb)
                        } else {
                            dp.setInputGainAllChannelsTo((plan.leftInputGainDb + plan.rightInputGainDb) * 0.5f)
                        }
                    }
                }

                // Unified Pre-EQ: ONLY push individual bands whose gain moved > 0.04 dB!
                runCatching {
                    val sampled = resampleBands(plan.preEqBands, preEqBandCount)
                    if (lastSampledPreEq.size != sampled.size) {
                        val preEq = DynamicsProcessing.Eq(true, true, preEqBandCount)
                        sampled.forEachIndexed { idx, b ->
                            preEq.setBand(idx, DynamicsProcessing.EqBand(true, b.cutoffHz, b.gainDb))
                        }
                        dp.setPreEqAllChannelsTo(preEq)
                    } else {
                        for (idx in sampled.indices) {
                            val nextBand = sampled[idx]
                            val oldBand = lastSampledPreEq[idx]
                            if (abs(nextBand.gainDb - oldBand.gainDb) > 0.04f ||
                                abs(nextBand.cutoffHz - oldBand.cutoffHz) > 0.5f
                            ) {
                                dp.setPreEqBandAllChannelsTo(
                                    idx,
                                    DynamicsProcessing.EqBand(true, nextBand.cutoffHz, nextBand.gainDb)
                                )
                            }
                        }
                    }
                    lastSampledPreEq = sampled
                }.onFailure { e ->
                    lastError = "Pre-EQ: ${e.message}"
                    Log.w(TAG, "Pre-EQ update failed ($label): ${e.message}")
                }

                // 4-Band Multi-Band Compressor (only if MBC settings changed)
                val mbcChanged = prev == null ||
                    prev.mbcEnabled != plan.mbcEnabled ||
                    prev.mbcBands != plan.mbcBands
                if (mbcChanged) {
                    runCatching {
                        val mbc = DynamicsProcessing.Mbc(true, plan.mbcEnabled, 4)
                        ensureFourMbcBands(plan).forEachIndexed { idx, b ->
                            mbc.setBand(idx, toAndroidMbcBand(b, plan.mbcEnabled))
                        }
                        dp.setMbcAllChannelsTo(mbc)
                    }
                }

                // Master Limiter (only if Limiter settings changed)
                val limChanged = prev == null || prev.limiter != plan.limiter
                if (limChanged) {
                    runCatching {
                        dp.setLimiterAllChannelsTo(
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
                    }
                }
            }

            // Only toggle setEnabled when master power actually flipped (avoids resetting HAL smoothing!)
            if (powerChanged) {
                runCatching {
                    val rc = dp.setEnabled(enabled)
                    if (rc != AudioEffect.SUCCESS && rc != AudioEffect.ALREADY_EXISTS) {
                        lastError = "HAL enable error ($rc) — try Classic Global Compat"
                    }
                }
            }
        }

        // 2. Classic Equalizer (only when active as compatibility fallback)
        classicEq?.let { eq ->
            val eqChanged = prev == null || powerChanged || prev.postEqBands != plan.postEqBands
            if (eqChanged) {
                runCatching {
                    if (enabled) {
                        val count = eq.numberOfBands.toInt()
                        val range = eq.bandLevelRange
                        val minMb = range[0].toInt()
                        val maxMb = range[1].toInt()
                        val refBands = if (plan.postEqBands.isNotEmpty()) plan.postEqBands else plan.preEqBands
                        for (i in 0 until count) {
                            val centerHz = eq.getCenterFreq(i.toShort()) / 1000f
                            val nearest = refBands.minByOrNull { abs(it.cutoffHz - centerHz) }?.gainDb ?: 0f
                            val targetMb = (nearest.coerceIn(-15f, 15f) * 100f).toInt().coerceIn(minMb, maxMb)
                            eq.setBandLevel(i.toShort(), targetMb.toShort())
                        }
                    }
                    if (powerChanged) {
                        eq.setEnabled(enabled)
                    }
                }
            }
        }

        // 3. LoudnessEnhancer (instant diff update)
        loudness?.let { le ->
            val targetMb = if (enabled) plan.loudnessEnhancerMb.coerceIn(0, 1800) else 0
            val prevMb = if (prev?.masterEnabled == true) prev.loudnessEnhancerMb else -1
            if (targetMb != prevMb || powerChanged) {
                runCatching {
                    le.setTargetGain(targetMb)
                    val wantActive = targetMb > 0
                    val wasActive = prevMb > 0
                    if (prev == null || wantActive != wasActive || powerChanged) {
                        le.setEnabled(wantActive)
                    }
                }
            }
        }

        // 4. Hardware BassBoost (instant diff update)
        bassBoost?.let { bb ->
            val target = if (enabled) plan.bassBoostPerMille else 0.toShort()
            val prevVal = if (prev?.masterEnabled == true) prev.bassBoostPerMille else (-1).toShort()
            if (target != prevVal || powerChanged) {
                runCatching {
                    if (bb.strengthSupported) bb.setStrength(target)
                    val wantActive = target > 0
                    val wasActive = prevVal > 0
                    if (prev == null || wantActive != wasActive || powerChanged) {
                        bb.setEnabled(wantActive)
                    }
                }
            }
        }

        // 5. 3D Spatial Virtualizer (instant diff update)
        virtualizer?.let { vz ->
            val target = if (enabled) plan.virtualizerPerMille else 0.toShort()
            val prevVal = if (prev?.masterEnabled == true) prev.virtualizerPerMille else (-1).toShort()
            if (target != prevVal || powerChanged) {
                runCatching {
                    @Suppress("DEPRECATION")
                    if (vz.strengthSupported) vz.setStrength(target)
                    val wantActive = target > 0
                    val wasActive = prevVal > 0
                    if (prev == null || wantActive != wasActive || powerChanged) {
                        vz.setEnabled(wantActive)
                    }
                }
            }
        }

        // 6. Lazy Acoustic Reverb
        val targetRev = if (enabled) plan.reverbPresetId else 0.toShort()
        val prevRev = if (prev?.masterEnabled == true) prev.reverbPresetId else (-1).toShort()
        if (targetRev != prevRev || powerChanged) {
            val wantsReverb = targetRev > 0
            if (wantsReverb && reverb == null && sessionId != 0) {
                reverb = createWithPriority { prio -> PresetReverb(prio, sessionId) }
            }
            reverb?.let { rv ->
                runCatching {
                    rv.preset = if (wantsReverb) targetRev else PresetReverb.PRESET_NONE
                    rv.setEnabled(wantsReverb)
                }
            }
        }

        lastAppliedPlan = plan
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
        lastAppliedPlan = null
        lastSampledPreEq = emptyList()
    }

    private fun toAndroidMbcBand(b: MbcBandConfig, mbcEnabled: Boolean): DynamicsProcessing.MbcBand {
        return DynamicsProcessing.MbcBand(
            b.enabled && mbcEnabled,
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
    }

    private fun resampleBands(source: List<CompiledEqBand>, targetCount: Int): List<CompiledEqBand> {
        if (source.size == targetCount) return source
        if (source.isEmpty()) {
            return List(targetCount) { i ->
                val frac = if (targetCount <= 1) 1.0 else i.toDouble() / (targetCount - 1).toDouble()
                val hz = (32.0 * Math.pow(20000.0 / 32.0, frac)).toFloat()
                CompiledEqBand(hz, 0f)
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

    private fun ensureFourMbcBands(plan: CompiledAndroidEnginePlan): List<MbcBandConfig> {
        if (plan.mbcBands.size >= 4) return plan.mbcBands.take(4)
        val defaults = listOf(180f, 850f, 4500f, 20000f)
        return List(4) { idx ->
            plan.mbcBands.getOrElse(idx) {
                MbcBandConfig(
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
