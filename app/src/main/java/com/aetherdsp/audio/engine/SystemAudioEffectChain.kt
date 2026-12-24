package com.aetherdsp.audio.engine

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

data class TrackedAudioSession(
    val sessionId: Int,
    val packageName: String
)

data class EngineRuntimeStatus(
    val globalMixAttached: Boolean = false,
    val activeSessions: List<TrackedAudioSession> = emptyList(),
    val backendName: String = "Standby",
    val lastDiagnostic: String = "Ready"
)

/**
 * Applies a Rust-compiled [CompiledAndroidEnginePlan] across Android's system audio stack:
 * - Global Output Mix (audioSessionId = 0) for universal app coverage (YouTube, Chrome, Games, etc.)
 * - Per-App Media Sessions captured via ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION (Spotify, YT Music, VLC, etc.)
 *
 * Each session runs a synchronized chain:
 *   DynamicsProcessing (2-ch InputGain/Balance -> 31-band Pre-EQ -> 4-band MBC -> 10-band Post-EQ -> Limiter)
 *   + LoudnessEnhancer (safe turbo volume boost up to +18 dB)
 *   + BassBoost + Virtualizer (3D Spatial Stage) + PresetReverb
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

    private val _status = MutableStateFlow(EngineRuntimeStatus())
    val status: StateFlow<EngineRuntimeStatus> = _status.asStateFlow()

    @Synchronized
    fun configureModes(globalMix: Boolean, sessionTracking: Boolean) {
        globalMixEnabled = globalMix
        sessionTrackingEnabled = sessionTracking

        if (globalMix) {
            ensureSessionAttached(0, "System Global Mix")
        } else {
            detachSession(0)
        }

        if (!sessionTracking) {
            val nonGlobalIds = sessions.keys.filter { it != 0 }
            nonGlobalIds.forEach { detachSession(it) }
        }
        applyPlan(latestPlan)
    }

    @Synchronized
    fun onAppSessionOpened(sessionId: Int, packageName: String) {
        if (sessionId <= 0 || !sessionTrackingEnabled) return
        trackedPackages[sessionId] = packageName
        ensureSessionAttached(sessionId, packageName)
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
        val holder = EffectSessionHolder(sessionId, label)
        holder.attach()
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
            TrackedAudioSession(id, pkg)
        }.sortedBy { it.packageName }

        val activeHolders = sessions.values.toList()
        val backend = when {
            activeHolders.any { it.usingDynamicsProcessing } ->
                "DynamicsProcessing (31-Band + 4-Band MBC + Limiter)"
            activeHolders.any { it.usingFallbackEqualizer } ->
                "Standard Equalizer + Loudness + Spatial"
            else -> "Standby (Waiting for Audio Session)"
        }

        val diag = when {
            globalHolder != null && appSessions.isNotEmpty() ->
                "Global Mix + ${appSessions.size} active app session(s)"
            globalHolder != null ->
                "Active on System Global Output Mix"
            appSessions.isNotEmpty() ->
                "Active on ${appSessions.size} media app session(s)"
            else ->
                "No active session yet — play music or enable Global Mix"
        }

        _status.value = EngineRuntimeStatus(
            globalMixAttached = globalHolder != null,
            activeSessions = appSessions,
            backendName = backend,
            lastDiagnostic = diag
        )
    }

    companion object {
        private const val TAG = "AetherEffectChain"
    }
}

private class EffectSessionHolder(
    val sessionId: Int,
    val label: String
) {
    private var dynamics: DynamicsProcessing? = null
    private var fallbackEq: Equalizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null

    val usingDynamicsProcessing: Boolean get() = dynamics != null
    val usingFallbackEqualizer: Boolean get() = fallbackEq != null
    val hasAnyEffect: Boolean
        get() = dynamics != null || fallbackEq != null || loudness != null ||
            bassBoost != null || virtualizer != null

    fun attach() {
        // 1. Primary 31-Band Pre-EQ + 4-Band MBC + 10-Band Post-EQ + Limiter engine
        dynamics = runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,       // Stereo channels for independent L/R balance
                true,    // Pre-EQ
                31,      // 31-band 1/3-octave high-resolution Pre-EQ
                true,    // Multi-Band Compressor
                4,       // 4-band MBC
                true,    // Post-EQ
                10,      // 10-band tonal shaping & speaker protection Post-EQ
                true     // Master anti-clipping Limiter
            ).build()
            DynamicsProcessing(PRIORITY, sessionId, config)
        }.onFailure { e ->
            Log.w(TAG, "DynamicsProcessing unavailable on session $sessionId ($label): ${e.message}")
        }.getOrNull()

        // Fallback to standard 5-band Android Equalizer if OEM HAL blocks DynamicsProcessing
        if (dynamics == null) {
            fallbackEq = runCatching {
                Equalizer(PRIORITY, sessionId)
            }.getOrNull()
        }

        // 2. Power Volume Maximizer (LoudnessEnhancer up to +18 dB)
        loudness = runCatching {
            LoudnessEnhancer(sessionId)
        }.getOrNull()

        // 3. Hardware/HAL BassBoost
        bassBoost = runCatching {
            BassBoost(PRIORITY, sessionId)
        }.getOrNull()

        // 4. 3D Spatial Virtualizer
        virtualizer = runCatching {
            @Suppress("DEPRECATION")
            Virtualizer(PRIORITY, sessionId)
        }.getOrNull()

        // 5. Room / Concert Hall Reverb (best supported on per-app sessions; safe-wrapped on session 0)
        reverb = runCatching {
            PresetReverb(PRIORITY, sessionId)
        }.getOrNull()
    }

    fun applyPlan(plan: CompiledAndroidEnginePlan) {
        val enabled = plan.masterEnabled

        // Apply DynamicsProcessing
        dynamics?.let { dp ->
            runCatching {
                dp.enabled = enabled
                if (enabled) {
                    // Stereo channel input gain & L/R Balance
                    dp.setInputGainbyChannel(0, plan.leftInputGainDb)
                    dp.setInputGainbyChannel(1, plan.rightInputGainDb)

                    // 31-band Pre-EQ
                    val preEq = DynamicsProcessing.Eq(true, true, 31)
                    plan.preEqBands.take(31).forEachIndexed { idx, band ->
                        preEq.setBand(
                            idx,
                            DynamicsProcessing.EqBand(true, band.cutoffHz, band.gainDb)
                        )
                    }
                    dp.setPreEqAllChannelsTo(preEq)

                    // 4-band Multi-Band Compressor
                    val mbc = DynamicsProcessing.Mbc(true, plan.mbcEnabled, 4)
                    plan.mbcBands.take(4).forEachIndexed { idx, band ->
                        mbc.setBand(
                            idx,
                            DynamicsProcessing.MbcBand(
                                band.enabled && plan.mbcEnabled,
                                band.cutoffHz,
                                band.attackMs,
                                band.releaseMs,
                                band.ratio.coerceAtLeast(1.0f),
                                band.thresholdDb,
                                band.kneeWidthDb,
                                -90f, // Noise gate disabled by default
                                1.0f, // Expander ratio 1:1
                                band.preGainDb,
                                band.postGainDb
                            )
                        )
                    }
                    dp.setMbcAllChannelsTo(mbc)

                    // 10-band Post-EQ
                    val postEq = DynamicsProcessing.Eq(true, true, 10)
                    plan.postEqBands.take(10).forEachIndexed { idx, band ->
                        postEq.setBand(
                            idx,
                            DynamicsProcessing.EqBand(true, band.cutoffHz, band.gainDb)
                        )
                    }
                    dp.setPostEqAllChannelsTo(postEq)

                    // Master Safety Limiter
                    val lim = DynamicsProcessing.Limiter(
                        true,
                        plan.limiter.enabled,
                        0,
                        plan.limiter.attackMs,
                        plan.limiter.releaseMs,
                        plan.limiter.ratio.coerceAtLeast(1.0f),
                        plan.limiter.thresholdDb,
                        plan.limiter.postGainDb
                    )
                    dp.setLimiterAllChannelsTo(lim)
                }
            }.onFailure { e ->
                Log.w(TAG, "DynamicsProcessing apply error ($label): ${e.message}")
            }
        }

        // Fallback Equalizer update if DynamicsProcessing wasn't created
        fallbackEq?.let { eq ->
            runCatching {
                eq.enabled = enabled
                if (enabled && plan.preEqBands.isNotEmpty()) {
                    val count = eq.numberOfBands.toInt()
                    val range = eq.bandLevelRange
                    val minMb = range[0].toInt()
                    val maxMb = range[1].toInt()
                    for (i in 0 until count) {
                        val centerHz = eq.getCenterFreq(i.toShort()) / 1000f
                        val nearest = plan.preEqBands.minByOrNull {
                            kotlin.math.abs(it.cutoffHz - centerHz)
                        }
                        val targetMb = ((nearest?.gainDb ?: 0f) * 100f).toInt().coerceIn(minMb, maxMb)
                        eq.setBandLevel(i.toShort(), targetMb.toShort())
                    }
                }
            }
        }

        // LoudnessEnhancer (Volume Maximizer)
        loudness?.let { le ->
            runCatching {
                val active = enabled && plan.loudnessEnhancerMb > 0
                le.enabled = active
                if (active) {
                    le.setTargetGain(plan.loudnessEnhancerMb.coerceIn(0, 1800))
                } else {
                    le.setTargetGain(0)
                }
            }
        }

        // BassBoost
        bassBoost?.let { bb ->
            runCatching {
                val active = enabled && plan.bassBoostPerMille > 0
                bb.enabled = active
                if (bb.strengthSupported) {
                    bb.setStrength(if (active) plan.bassBoostPerMille else 0)
                }
            }
        }

        // 3D Virtualizer
        virtualizer?.let { vz ->
            runCatching {
                val active = enabled && plan.virtualizerPerMille > 0
                vz.enabled = active
                @Suppress("DEPRECATION")
                if (vz.strengthSupported) {
                    vz.setStrength(if (active) plan.virtualizerPerMille else 0)
                }
            }
        }

        // Acoustic Space Reverb
        reverb?.let { rv ->
            runCatching {
                val active = enabled && plan.reverbPresetId > 0
                rv.enabled = active
                rv.preset = if (active) plan.reverbPresetId else PresetReverb.PRESET_NONE
            }
        }
    }

    fun release() {
        runCatching { dynamics?.release() }
        runCatching { fallbackEq?.release() }
        runCatching { loudness?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { reverb?.release() }
        dynamics = null
        fallbackEq = null
        loudness = null
        bassBoost = null
        virtualizer = null
        reverb = null
    }

    companion object {
        private const val TAG = "EffectSessionHolder"
        private const val PRIORITY = 100
    }
}
