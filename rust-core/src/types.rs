use serde::{Deserialize, Serialize};

/// Audio output route categories detected on Android.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum OutputMode {
    Speaker,
    WiredHeadphones,
    Bluetooth,
    UsbDac,
}

impl OutputMode {
    pub fn display_name(&self) -> &'static str {
        match self {
            OutputMode::Speaker => "Phone Speaker",
            OutputMode::WiredHeadphones => "Wired Headphones",
            OutputMode::Bluetooth => "Wireless Bluetooth",
            OutputMode::UsbDac => "USB-C DAC",
        }
    }
}

/// Dolby Atmos-inspired high-level sound tuning modes.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SoundMode {
    Dynamic,
    Music,
    Cinema,
    Gaming,
    Vocal,
    MaxLoudness,
    Studio,
    Custom,
}

/// Biquad filter topologies following Robert Bristow-Johnson's Audio EQ Cookbook.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum FilterType {
    Peaking,
    LowShelf,
    HighShelf,
    LowPass,
    HighPass,
    Notch,
    BandPass,
}

/// A single parametric equalizer band.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ParametricBand {
    pub id: u32,
    pub enabled: bool,
    pub filter_type: FilterType,
    /// Center / corner frequency in Hz (20.0 ..= 20000.0).
    pub frequency: f64,
    /// Gain in dB (-24.0 ..= +24.0).
    pub gain_db: f64,
    /// Quality factor Q (0.1 ..= 18.0).
    pub q: f64,
}

/// Reverb acoustic space presets.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ReverbSpace {
    None,
    StudioRoom,
    SmallHall,
    ConcertHall,
    Arena,
    Cathedral,
}

impl ReverbSpace {
    /// Maps to Android `PresetReverb` constant IDs.
    pub fn android_preset_id(&self) -> i16 {
        match self {
            ReverbSpace::None => 0,        // PRESET_NONE
            ReverbSpace::StudioRoom => 1,  // PRESET_SMALLROOM
            ReverbSpace::SmallHall => 2,   // PRESET_MEDIUMROOM
            ReverbSpace::ConcertHall => 5, // PRESET_LARGEHALL
            ReverbSpace::Arena => 4,       // PRESET_MEDIUMHALL
            ReverbSpace::Cathedral => 6,   // PRESET_PLATE
        }
    }
}

/// Multi-band compressor band settings.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MbcBandConfig {
    pub enabled: bool,
    pub label: String,
    /// Upper cutoff frequency of this compressor band in Hz.
    pub cutoff_hz: f32,
    /// Threshold in dBFS (-60.0 ..= 0.0).
    pub threshold_db: f32,
    /// Compression ratio (1.0 ..= 20.0).
    pub ratio: f32,
    /// Attack time in milliseconds (1.0 ..= 200.0).
    pub attack_ms: f32,
    /// Release time in milliseconds (10.0 ..= 1000.0).
    pub release_ms: f32,
    /// Soft knee width in dB (0.0 ..= 24.0).
    pub knee_width_db: f32,
    /// Pre-gain into detector in dB (-12.0 ..= +12.0).
    pub pre_gain_db: f32,
    /// Makeup post-gain in dB (-12.0 ..= +18.0).
    pub post_gain_db: f32,
}

/// Master soft-knee lookahead limiter settings.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LimiterConfig {
    pub enabled: bool,
    /// Ceiling threshold in dBFS (-12.0 ..= 0.0).
    pub threshold_db: f32,
    /// Limiting ratio (1.0 ..= 20.0).
    pub ratio: f32,
    pub attack_ms: f32,
    pub release_ms: f32,
    pub post_gain_db: f32,
}

/// Complete sound tuning profile for a specific output mode or device.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SoundProfile {
    pub id: String,
    pub name: String,
    pub output_mode: OutputMode,
    pub sound_mode: SoundMode,
    pub master_enabled: bool,

    /// Master preamp gain in dB (-15.0 ..= +15.0).
    pub preamp_db: f32,
    /// Automatically subtract positive EQ peak to prevent clipping.
    pub auto_preamp: bool,
    /// Volume Maximizer / Loudness Enhancer boost in dB (0.0 ..= 18.0).
    pub volume_boost_db: f32,
    /// Intelligent loudness leveling (Dolby Volume-style dynamic compression).
    pub volume_leveler: bool,

    /// Quick-tune easy sliders (-12.0 ..= +12.0 dB or 0.0 ..= 1.0).
    pub deep_bass_db: f32,
    pub vocal_clarity_db: f32,
    pub surround_stage: f32, // 0.0 ..= 1.0

    /// 10-band Graphic EQ gains (31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz) in dB.
    pub graphic_eq_enabled: bool,
    pub graphic_gains_db: [f32; 10],

    /// Pro Parametric EQ bands.
    pub parametric_eq_enabled: bool,
    pub parametric_bands: Vec<ParametricBand>,

    /// Spatial & Harmonic FX.
    pub bass_boost_strength: f32,    // 0.0 ..= 1.0
    pub virtualizer_strength: f32,   // 0.0 ..= 1.0
    pub stereo_width: f32,           // 0.0 ..= 2.0 (1.0 = natural)
    pub crossfeed_strength: f32,     // 0.0 ..= 1.0
    pub tube_warmth: f32,            // 0.0 ..= 1.0
    pub sub_bass_exciter: f32,       // 0.0 ..= 1.0
    pub reverb_space: ReverbSpace,
    /// Left/Right channel balance (-1.0 = full Left, 0.0 = center, +1.0 = full Right).
    pub channel_balance: f32,

    /// Speaker safe sub-sonic filter (rolls off ultra-low frequencies on phone speakers).
    pub speaker_protection: bool,

    /// 4-band Multi-Band Compressor.
    pub mbc_enabled: bool,
    pub mbc_bands: Vec<MbcBandConfig>,

    /// Output Limiter.
    pub limiter: LimiterConfig,
}

/// Compiled parameter snapshot ready to push directly into Android's `DynamicsProcessing`
/// and `AudioEffect` APIs with zero math on the JVM side.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CompiledAndroidEnginePlan {
    pub master_enabled: bool,
    /// Left channel input gain (dB) incorporating preamp, auto-preamp & L/R balance.
    pub left_input_gain_db: f32,
    /// Right channel input gain (dB) incorporating preamp, auto-preamp & L/R balance.
    pub right_input_gain_db: f32,
    /// Computed peak positive EQ boost (dB) before headroom compensation.
    pub peak_boost_db: f32,
    /// Applied auto-preamp attenuation (dB, <= 0.0).
    pub auto_preamp_offset_db: f32,
    /// LoudnessEnhancer target gain in millibels (0 ..= 1800).
    pub loudness_enhancer_mb: i32,
    /// BassBoost strength (0 ..= 1000).
    pub bass_boost_per_mille: i16,
    /// Virtualizer strength (0 ..= 1000).
    pub virtualizer_per_mille: i16,
    /// PresetReverb preset ID (0 ..= 6).
    pub reverb_preset_id: i16,
    /// 31 high-resolution Pre-EQ bands (cutoff Hz, gain dB) compiled from Graphic + Parametric EQ.
    pub pre_eq_bands: Vec<CompiledEqBand>,
    /// 10 Post-EQ bands compiled from Sound Mode signature + Quick Tone + Speaker Protection.
    pub post_eq_bands: Vec<CompiledEqBand>,
    /// 4 Multi-Band Compressor bands (with Volume Leveler adjustments baked in).
    pub mbc_enabled: bool,
    pub mbc_bands: Vec<MbcBandConfig>,
    /// Final safety limiter.
    pub limiter: LimiterConfig,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CompiledEqBand {
    pub cutoff_hz: f32,
    pub gain_db: f32,
}

/// Frequency response point returned to Jetpack Compose for smooth interactive curve plotting.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FrequencyPoint {
    pub frequency_hz: f32,
    pub magnitude_db: f32,
}

/// Complete response payload for UI curve rendering.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CurveAnalysis {
    pub points: Vec<FrequencyPoint>,
    pub peak_boost_db: f32,
    pub recommended_preamp_db: f32,
    pub min_gain_db: f32,
}

/// Acoustic test lab signal types synthesized in Rust.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum TestSignalType {
    PinkNoise,
    WarmChord,
    LogSweep,
    SubBassPulse,
    StereoCheck,
}

/// Standard 10-band ISO graphic EQ center frequencies.
pub const GRAPHIC_EQ_FREQS: [f64; 10] = [
    31.25, 62.5, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0,
];

/// Standard 31-band 1/3-octave ISO center/cutoff frequencies for high-res Android DynamicsProcessing.
pub const THIRTY_ONE_BAND_FREQS: [f64; 31] = [
    20.0, 25.0, 31.5, 40.0, 50.0, 63.0, 80.0, 100.0, 125.0, 160.0, 200.0, 250.0, 315.0, 400.0,
    500.0, 630.0, 800.0, 1000.0, 1250.0, 1600.0, 2000.0, 2500.0, 3150.0, 4000.0, 5000.0, 6300.0,
    8000.0, 10000.0, 12500.0, 16000.0, 20000.0,
];
