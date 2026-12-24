package com.aetherdsp.audio.nativebridge

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class OutputMode(val wireName: String, val displayName: String) {
    @SerialName("speaker")
    SPEAKER("speaker", "Phone Speaker"),

    @SerialName("wired_headphones")
    WIRED_HEADPHONES("wired_headphones", "Wired Headphones"),

    @SerialName("bluetooth")
    BLUETOOTH("bluetooth", "Wireless Bluetooth"),

    @SerialName("usb_dac")
    USB_DAC("usb_dac", "USB-C DAC")
}

@Serializable
enum class SoundMode(val wireName: String, val displayName: String, val subtitle: String) {
    @SerialName("dynamic")
    DYNAMIC("dynamic", "Dynamic", "Adaptive Atmos balance"),

    @SerialName("music")
    MUSIC("music", "Music", "Hi-Fi lush stage"),

    @SerialName("cinema")
    CINEMA("cinema", "Cinema", "3D Surround & rumble"),

    @SerialName("gaming")
    GAMING("gaming", "Gaming", "Footstep precision"),

    @SerialName("vocal")
    VOCAL("vocal", "Vocal", "Crystal voice clarity"),

    @SerialName("max_loudness")
    MAX_LOUDNESS("max_loudness", "Max Loud", "Turbo safe volume"),

    @SerialName("studio")
    STUDIO("studio", "Studio", "Pure flat reference"),

    @SerialName("custom")
    CUSTOM("custom", "Custom", "Your signature tune")
}

@Serializable
enum class VocalFocusMode(val wireName: String, val displayName: String, val subtitle: String) {
    @SerialName("balanced")
    BALANCED("balanced", "Balanced", "Original vocal & music balance"),

    @SerialName("vocal_boost")
    VOCAL_BOOST("vocal_boost", "Vocal Boost", "Bring singer & voice forward"),

    @SerialName("voice_only")
    VOICE_ONLY("voice_only", "Voice Only", "Heavy backing music reduction"),

    @SerialName("instrumental_focus")
    INSTRUMENTAL_FOCUS("instrumental_focus", "Instrumental", "Boost music & soften vocals"),

    @SerialName("karaoke_cut")
    KARAOKE_CUT("karaoke_cut", "Karaoke Cut", "Deep vocal scoop + wide backing")
}

@Serializable
enum class FilterType(val wireName: String, val shortLabel: String) {
    @SerialName("peaking")
    PEAKING("peaking", "Peak"),

    @SerialName("low_shelf")
    LOW_SHELF("low_shelf", "Low Shelf"),

    @SerialName("high_shelf")
    HIGH_SHELF("high_shelf", "High Shelf"),

    @SerialName("low_pass")
    LOW_PASS("low_pass", "Low Pass"),

    @SerialName("high_pass")
    HIGH_PASS("high_pass", "High Pass"),

    @SerialName("notch")
    NOTCH("notch", "Notch"),

    @SerialName("band_pass")
    BAND_PASS("band_pass", "Band Pass")
}

@Serializable
enum class ReverbSpace(val wireName: String, val displayName: String) {
    @SerialName("none")
    NONE("none", "Dry / Off"),

    @SerialName("studio_room")
    STUDIO_ROOM("studio_room", "Studio Room"),

    @SerialName("small_hall")
    SMALL_HALL("small_hall", "Theater Hall"),

    @SerialName("concert_hall")
    CONCERT_HALL("concert_hall", "Concert Hall"),

    @SerialName("arena")
    ARENA("arena", "Live Arena"),

    @SerialName("cathedral")
    CATHEDRAL("cathedral", "Cathedral Plate")
}

@Serializable
enum class TestSignalType(val wireName: String, val displayName: String, val description: String) {
    @SerialName("warm_chord")
    WARM_CHORD("warm_chord", "Studio Chord", "Full-range musical pad (65Hz–5kHz)"),

    @SerialName("pink_noise")
    PINK_NOISE("pink_noise", "Pink Noise", "Equal energy per octave calibration"),

    @SerialName("sub_bass_pulse")
    SUB_BASS_PULSE("sub_bass_pulse", "Sub-Bass Kick", "55Hz punchy low-end test"),

    @SerialName("log_sweep")
    LOG_SWEEP("log_sweep", "20–18kHz Sweep", "Continuous logarithmic frequency sweep"),

    @SerialName("stereo_check")
    STEREO_CHECK("stereo_check", "L/R Stereo Check", "Alternating Left, Right & Center")
}

@Serializable
data class ParametricBand(
    val id: Int,
    val enabled: Boolean = true,
    @SerialName("filter_type") val filterType: FilterType = FilterType.PEAKING,
    val frequency: Double = 1000.0,
    @SerialName("gain_db") val gainDb: Double = 0.0,
    val q: Double = 1.0
)

@Serializable
data class MbcBandConfig(
    val enabled: Boolean = true,
    val label: String = "Band",
    @SerialName("cutoff_hz") val cutoffHz: Float = 1000f,
    @SerialName("threshold_db") val thresholdDb: Float = -18f,
    val ratio: Float = 2.0f,
    @SerialName("attack_ms") val attackMs: Float = 10f,
    @SerialName("release_ms") val releaseMs: Float = 120f,
    @SerialName("knee_width_db") val kneeWidthDb: Float = 6f,
    @SerialName("pre_gain_db") val preGainDb: Float = 0f,
    @SerialName("post_gain_db") val postGainDb: Float = 0f
)

@Serializable
data class LimiterConfig(
    val enabled: Boolean = true,
    @SerialName("threshold_db") val thresholdDb: Float = -0.8f,
    val ratio: Float = 14f,
    @SerialName("attack_ms") val attackMs: Float = 1f,
    @SerialName("release_ms") val releaseMs: Float = 65f,
    @SerialName("post_gain_db") val postGainDb: Float = 0f
)

@Serializable
data class SoundProfile(
    val id: String = "default_speaker",
    val name: String = "Default Profile",
    @SerialName("output_mode") val outputMode: OutputMode = OutputMode.SPEAKER,
    @SerialName("sound_mode") val soundMode: SoundMode = SoundMode.MUSIC,
    @SerialName("master_enabled") val masterEnabled: Boolean = true,
    @SerialName("preamp_db") val preampDb: Float = 0f,
    @SerialName("auto_preamp") val autoPreamp: Boolean = true,
    @SerialName("volume_boost_db") val volumeBoostDb: Float = 0f,
    @SerialName("volume_leveler") val volumeLeveler: Boolean = false,
    @SerialName("deep_bass_db") val deepBassDb: Float = 2f,
    @SerialName("vocal_clarity_db") val vocalClarityDb: Float = 1f,
    @SerialName("surround_stage") val surroundStage: Float = 0.35f,
    @SerialName("vocal_focus_mode") val vocalFocusMode: VocalFocusMode = VocalFocusMode.BALANCED,
    @SerialName("vocal_level_db") val vocalLevelDb: Float = 0f,
    @SerialName("instrumental_level_db") val instrumentalLevelDb: Float = 0f,
    @SerialName("de_harshness") val deHarshness: Float = 0f,
    @SerialName("night_mode") val nightMode: Boolean = false,
    @SerialName("studio_master_mode") val studioMasterMode: Boolean = false,
    @SerialName("headphone_model_id") val headphoneModelId: String? = null,
    @SerialName("graphic_eq_enabled") val graphicEqEnabled: Boolean = true,
    @SerialName("graphic_gains_db") val graphicGainsDb: List<Float> = List(10) { 0f },
    @SerialName("parametric_eq_enabled") val parametricEqEnabled: Boolean = true,
    @SerialName("parametric_bands") val parametricBands: List<ParametricBand> = emptyList(),
    @SerialName("bass_boost_strength") val bassBoostStrength: Float = 0.25f,
    @SerialName("virtualizer_strength") val virtualizerStrength: Float = 0.30f,
    @SerialName("stereo_width") val stereoWidth: Float = 1.15f,
    @SerialName("crossfeed_strength") val crossfeedStrength: Float = 0.15f,
    @SerialName("tube_warmth") val tubeWarmth: Float = 0.15f,
    @SerialName("sub_bass_exciter") val subBassExciter: Float = 0.20f,
    @SerialName("reverb_space") val reverbSpace: ReverbSpace = ReverbSpace.NONE,
    @SerialName("channel_balance") val channelBalance: Float = 0f,
    @SerialName("speaker_protection") val speakerProtection: Boolean = true,
    @SerialName("mbc_enabled") val mbcEnabled: Boolean = true,
    @SerialName("mbc_bands") val mbcBands: List<MbcBandConfig> = emptyList(),
    val limiter: LimiterConfig = LimiterConfig()
)

@Serializable
data class HeadphoneAutoEqSummary(
    val id: String,
    val brand: String,
    val model: String,
    @SerialName("form_factor") val formFactor: String,
    val target: String
)

@Serializable
data class SavedUserPreset(
    val id: String,
    val name: String,
    val profile: SoundProfile
)

@Serializable
data class CompiledEqBand(
    @SerialName("cutoff_hz") val cutoffHz: Float,
    @SerialName("gain_db") val gainDb: Float
)

@Serializable
data class CompiledAndroidEnginePlan(
    @SerialName("master_enabled") val masterEnabled: Boolean = true,
    @SerialName("left_input_gain_db") val leftInputGainDb: Float = 0f,
    @SerialName("right_input_gain_db") val rightInputGainDb: Float = 0f,
    @SerialName("peak_boost_db") val peakBoostDb: Float = 0f,
    @SerialName("auto_preamp_offset_db") val autoPreampOffsetDb: Float = 0f,
    @SerialName("loudness_enhancer_mb") val loudnessEnhancerMb: Int = 0,
    @SerialName("bass_boost_per_mille") val bassBoostPerMille: Short = 0,
    @SerialName("virtualizer_per_mille") val virtualizerPerMille: Short = 0,
    @SerialName("reverb_preset_id") val reverbPresetId: Short = 0,
    @SerialName("pre_eq_bands") val preEqBands: List<CompiledEqBand> = emptyList(),
    @SerialName("post_eq_bands") val postEqBands: List<CompiledEqBand> = emptyList(),
    @SerialName("mbc_enabled") val mbcEnabled: Boolean = true,
    @SerialName("mbc_bands") val mbcBands: List<MbcBandConfig> = emptyList(),
    val limiter: LimiterConfig = LimiterConfig()
)

@Serializable
data class FrequencyPoint(
    @SerialName("frequency_hz") val frequencyHz: Float,
    @SerialName("magnitude_db") val magnitudeDb: Float
)

@Serializable
data class CurveAnalysis(
    val points: List<FrequencyPoint> = emptyList(),
    @SerialName("peak_boost_db") val peakBoostDb: Float = 0f,
    @SerialName("recommended_preamp_db") val recommendedPreampDb: Float = 0f,
    @SerialName("min_gain_db") val minGainDb: Float = 0f
)

@Serializable
data class EqPresetSummary(
    val id: String,
    val name: String,
    val category: String,
    val description: String
)

@Serializable
data class AutoEqImportResult(
    val success: Boolean,
    val message: String,
    @SerialName("preamp_db") val preampDb: Float? = null,
    val bands: List<ParametricBand> = emptyList()
)

@Serializable
data class EngineInfo(
    val engine: String = "AetherDSP Rust Core",
    val version: String = "2.0.0",
    val precision: String = "64-bit IEEE-754 Biquad + M/S Vocal Engine",
    @SerialName("pre_eq_resolution_bands") val preEqResolutionBands: Int = 31,
    @SerialName("mbc_bands") val mbcBands: Int = 4
)

val GRAPHIC_EQ_LABELS = listOf(
    "31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"
)
