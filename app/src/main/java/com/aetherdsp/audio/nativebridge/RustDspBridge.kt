package com.aetherdsp.audio.nativebridge

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * High-performance JNI bridge to the native 64-bit Rust DSP core (`libaether_dsp.so`).
 */
object RustDspBridge {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    val isNativeLoaded: Boolean

    init {
        isNativeLoaded = try {
            System.loadLibrary("aether_dsp")
            true
        } catch (t: UnsatisfiedLinkError) {
            false
        }
    }

    @JvmStatic
    private external fun nativeGetEngineInfo(): String

    @JvmStatic
    private external fun nativeDefaultProfileJson(outputMode: String): String

    @JvmStatic
    private external fun nativeApplySoundModeJson(profileJson: String, soundMode: String): String

    @JvmStatic
    private external fun nativeListEqPresetsJson(): String

    @JvmStatic
    private external fun nativeApplyEqPresetJson(profileJson: String, presetId: String): String

    @JvmStatic
    private external fun nativeListHeadphonesJson(): String

    @JvmStatic
    private external fun nativeApplyHeadphoneModelJson(profileJson: String, modelId: String): String

    @JvmStatic
    private external fun nativeCompileAndroidPlanJson(profileJson: String): String

    @JvmStatic
    private external fun nativeEvaluateCurveJson(profileJson: String, numPoints: Int): String

    @JvmStatic
    private external fun nativeParseAutoEqJson(rawText: String): String

    @JvmStatic
    private external fun nativeExportAutoEqText(profileJson: String): String

    @JvmStatic
    private external fun nativeConfigureTestLab(
        signalType: String,
        bypassDsp: Boolean,
        profileJson: String
    )

    @JvmStatic
    private external fun nativeRenderTestLabPcm16(numFrames: Int): ShortArray

    fun getEngineInfo(): EngineInfo {
        if (!isNativeLoaded) return EngineInfo(engine = "AetherDSP (Fallback)")
        return runCatching {
            json.decodeFromString<EngineInfo>(nativeGetEngineInfo())
        }.getOrDefault(EngineInfo())
    }

    fun defaultProfile(outputMode: OutputMode): SoundProfile {
        if (!isNativeLoaded) return SoundProfile(outputMode = outputMode)
        return runCatching {
            json.decodeFromString<SoundProfile>(nativeDefaultProfileJson(outputMode.wireName))
        }.getOrDefault(SoundProfile(outputMode = outputMode))
    }

    fun applySoundMode(profile: SoundProfile, soundMode: SoundMode): SoundProfile {
        if (!isNativeLoaded) return profile.copy(soundMode = soundMode)
        return runCatching {
            val out = nativeApplySoundModeJson(json.encodeToString(profile), soundMode.wireName)
            json.decodeFromString<SoundProfile>(out)
        }.getOrDefault(profile.copy(soundMode = soundMode))
    }

    fun listEqPresets(): List<EqPresetSummary> {
        if (!isNativeLoaded) return emptyList()
        return runCatching {
            json.decodeFromString<List<EqPresetSummary>>(nativeListEqPresetsJson())
        }.getOrDefault(emptyList())
    }

    fun applyEqPreset(profile: SoundProfile, presetId: String): SoundProfile {
        if (!isNativeLoaded) return profile
        return runCatching {
            val out = nativeApplyEqPresetJson(json.encodeToString(profile), presetId)
            json.decodeFromString<SoundProfile>(out)
        }.getOrDefault(profile)
    }

    fun listHeadphoneModels(): List<HeadphoneAutoEqSummary> {
        if (!isNativeLoaded) return emptyList()
        return runCatching {
            json.decodeFromString<List<HeadphoneAutoEqSummary>>(nativeListHeadphonesJson())
        }.getOrDefault(emptyList())
    }

    fun applyHeadphoneModel(profile: SoundProfile, modelId: String): SoundProfile {
        if (!isNativeLoaded) return profile
        return runCatching {
            val out = nativeApplyHeadphoneModelJson(json.encodeToString(profile), modelId)
            json.decodeFromString<SoundProfile>(out)
        }.getOrDefault(profile)
    }

    fun compileAndroidPlan(profile: SoundProfile): CompiledAndroidEnginePlan {
        if (!isNativeLoaded) return CompiledAndroidEnginePlan(masterEnabled = profile.masterEnabled)
        return runCatching {
            val out = nativeCompileAndroidPlanJson(json.encodeToString(profile))
            json.decodeFromString<CompiledAndroidEnginePlan>(out)
        }.getOrDefault(CompiledAndroidEnginePlan(masterEnabled = profile.masterEnabled))
    }

    fun evaluateCurve(profile: SoundProfile, numPoints: Int = 120): CurveAnalysis {
        if (!isNativeLoaded) return CurveAnalysis()
        return runCatching {
            val out = nativeEvaluateCurveJson(json.encodeToString(profile), numPoints)
            json.decodeFromString<CurveAnalysis>(out)
        }.getOrDefault(CurveAnalysis())
    }

    fun parseAutoEq(rawText: String): AutoEqImportResult {
        if (!isNativeLoaded) {
            return AutoEqImportResult(false, "Native Rust engine not loaded")
        }
        return runCatching {
            json.decodeFromString<AutoEqImportResult>(nativeParseAutoEqJson(rawText))
        }.getOrDefault(AutoEqImportResult(false, "Failed to parse AutoEQ input"))
    }

    fun exportAutoEq(profile: SoundProfile): String {
        if (!isNativeLoaded) return ""
        return runCatching {
            nativeExportAutoEqText(json.encodeToString(profile))
        }.getOrDefault("")
    }

    fun configureTestLab(signalType: TestSignalType, bypassDsp: Boolean, profile: SoundProfile) {
        if (!isNativeLoaded) return
        runCatching {
            nativeConfigureTestLab(signalType.wireName, bypassDsp, json.encodeToString(profile))
        }
    }

    fun renderTestLabPcm16(numFrames: Int): ShortArray {
        if (!isNativeLoaded) return ShortArray(numFrames * 2)
        return runCatching {
            nativeRenderTestLabPcm16(numFrames)
        }.getOrDefault(ShortArray(numFrames * 2))
    }

    fun encodeProfileJson(profile: SoundProfile): String = json.encodeToString(profile)

    fun decodeProfileJson(raw: String): SoundProfile? =
        runCatching { json.decodeFromString<SoundProfile>(raw) }.getOrNull()

    fun encodeUserPresetsJson(presets: List<SavedUserPreset>): String = json.encodeToString(presets)

    fun decodeUserPresetsJson(raw: String): List<SavedUserPreset> =
        runCatching { json.decodeFromString<List<SavedUserPreset>>(raw) }.getOrDefault(emptyList())
}
