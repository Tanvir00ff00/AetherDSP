use serde::{Deserialize, Serialize};

use crate::types::{
    FilterType, LimiterConfig, MbcBandConfig, OutputMode, ParametricBand, ReverbSpace, SoundMode,
    SoundProfile,
};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EqPresetSummary {
    pub id: String,
    pub name: String,
    pub category: String,
    pub description: String,
}

pub fn default_mbc_bands() -> Vec<MbcBandConfig> {
    vec![
        MbcBandConfig {
            enabled: true,
            label: "Sub & Bass".to_string(),
            cutoff_hz: 180.0,
            threshold_db: -18.0,
            ratio: 2.2,
            attack_ms: 12.0,
            release_ms: 140.0,
            knee_width_db: 6.0,
            pre_gain_db: 0.0,
            post_gain_db: 1.0,
        },
        MbcBandConfig {
            enabled: true,
            label: "Low Mids".to_string(),
            cutoff_hz: 850.0,
            threshold_db: -16.0,
            ratio: 1.8,
            attack_ms: 10.0,
            release_ms: 120.0,
            knee_width_db: 6.0,
            pre_gain_db: 0.0,
            post_gain_db: 0.5,
        },
        MbcBandConfig {
            enabled: true,
            label: "Vocals & High Mids".to_string(),
            cutoff_hz: 4500.0,
            threshold_db: -15.0,
            ratio: 2.0,
            attack_ms: 6.0,
            release_ms: 90.0,
            knee_width_db: 6.0,
            pre_gain_db: 0.0,
            post_gain_db: 1.0,
        },
        MbcBandConfig {
            enabled: true,
            label: "Air & Treble".to_string(),
            cutoff_hz: 20000.0,
            threshold_db: -16.0,
            ratio: 2.0,
            attack_ms: 4.0,
            release_ms: 80.0,
            knee_width_db: 5.0,
            pre_gain_db: 0.0,
            post_gain_db: 0.5,
        },
    ]
}

pub fn default_limiter() -> LimiterConfig {
    LimiterConfig {
        enabled: true,
        threshold_db: -0.8,
        ratio: 14.0,
        attack_ms: 1.0,
        release_ms: 65.0,
        post_gain_db: 0.0,
    }
}

pub fn default_parametric_bands() -> Vec<ParametricBand> {
    vec![
        ParametricBand {
            id: 1,
            enabled: true,
            filter_type: FilterType::LowShelf,
            frequency: 75.0,
            gain_db: 2.5,
            q: 0.71,
        },
        ParametricBand {
            id: 2,
            enabled: true,
            filter_type: FilterType::Peaking,
            frequency: 240.0,
            gain_db: -1.0,
            q: 1.1,
        },
        ParametricBand {
            id: 3,
            enabled: true,
            filter_type: FilterType::Peaking,
            frequency: 2800.0,
            gain_db: 1.5,
            q: 1.0,
        },
        ParametricBand {
            id: 4,
            enabled: true,
            filter_type: FilterType::HighShelf,
            frequency: 10000.0,
            gain_db: 1.8,
            q: 0.71,
        },
    ]
}

/// Generates an optimized default profile tailored for each Android output route.
pub fn default_profile_for_output(mode: OutputMode) -> SoundProfile {
    let mut profile = SoundProfile {
        id: format!("default_{:?}", mode).to_lowercase(),
        name: format!("{} Profile", mode.display_name()),
        output_mode: mode,
        sound_mode: SoundMode::Music,
        master_enabled: true,
        preamp_db: 0.0,
        auto_preamp: true,
        volume_boost_db: 0.0,
        volume_leveler: false,
        deep_bass_db: 2.0,
        vocal_clarity_db: 1.0,
        surround_stage: 0.35,
        vocal_focus_mode: crate::types::VocalFocusMode::Balanced,
        vocal_level_db: 0.0,
        instrumental_level_db: 0.0,
        de_harshness: 0.0,
        night_mode: false,
        studio_master_mode: false,
        headphone_model_id: None,
        graphic_eq_enabled: true,
        graphic_gains_db: [0.0; 10],
        parametric_eq_enabled: true,
        parametric_bands: default_parametric_bands(),
        bass_boost_strength: 0.25,
        virtualizer_strength: 0.30,
        stereo_width: 1.15,
        crossfeed_strength: 0.15,
        tube_warmth: 0.15,
        sub_bass_exciter: 0.20,
        reverb_space: ReverbSpace::None,
        channel_balance: 0.0,
        speaker_protection: mode == OutputMode::Speaker,
        mbc_enabled: true,
        mbc_bands: default_mbc_bands(),
        limiter: default_limiter(),
    };

    match mode {
        OutputMode::Speaker => {
            profile.sound_mode = SoundMode::Dynamic;
            profile.volume_boost_db = 4.0;
            profile.volume_leveler = true;
            profile.deep_bass_db = 1.5;
            profile.vocal_clarity_db = 2.5;
            profile.surround_stage = 0.25;
            profile.bass_boost_strength = 0.20;
            profile.virtualizer_strength = 0.20;
            profile.crossfeed_strength = 0.0;
            profile.sub_bass_exciter = 0.45; // Psychoacoustic bass harmonics for small speakers
            profile.speaker_protection = true;
            profile.graphic_gains_db = [0.0, 1.5, 2.5, 1.0, 0.5, 1.5, 2.5, 2.0, 1.5, 1.0];
        }
        OutputMode::Bluetooth => {
            profile.sound_mode = SoundMode::Music;
            profile.deep_bass_db = 3.0;
            profile.vocal_clarity_db = 1.5;
            profile.surround_stage = 0.45;
            profile.bass_boost_strength = 0.35;
            profile.virtualizer_strength = 0.40;
            profile.crossfeed_strength = 0.20;
            profile.graphic_gains_db = [2.5, 2.0, 0.8, -0.5, 0.0, 0.5, 1.5, 2.0, 2.5, 2.0];
        }
        OutputMode::WiredHeadphones => {
            profile.sound_mode = SoundMode::Music;
            profile.deep_bass_db = 2.0;
            profile.vocal_clarity_db = 1.0;
            profile.surround_stage = 0.35;
            profile.bass_boost_strength = 0.25;
            profile.virtualizer_strength = 0.30;
            profile.crossfeed_strength = 0.25;
            profile.graphic_gains_db = [1.5, 1.5, 0.5, 0.0, 0.0, 0.5, 1.0, 1.2, 1.5, 1.0];
        }
        OutputMode::UsbDac => {
            profile.sound_mode = SoundMode::Studio;
            profile.deep_bass_db = 0.0;
            profile.vocal_clarity_db = 0.0;
            profile.surround_stage = 0.10;
            profile.bass_boost_strength = 0.0;
            profile.virtualizer_strength = 0.0;
            profile.stereo_width = 1.0;
            profile.crossfeed_strength = 0.15;
            profile.tube_warmth = 0.0;
            profile.sub_bass_exciter = 0.0;
            profile.mbc_enabled = false;
            profile.graphic_gains_db = [0.0; 10];
            profile.parametric_bands = vec![];
        }
    }

    profile
}

/// Applies a one-tap Dolby Atmos-inspired Sound Mode onto a profile cleanly.
pub fn apply_sound_mode(profile: &mut SoundProfile, mode: SoundMode) {
    profile.sound_mode = mode;
    match mode {
        SoundMode::Dynamic => {
            profile.deep_bass_db = 2.5;
            profile.vocal_clarity_db = 2.0;
            profile.surround_stage = 0.45;
            profile.bass_boost_strength = 0.30;
            profile.virtualizer_strength = 0.45;
            profile.stereo_width = 1.25;
            profile.tube_warmth = 0.15;
            profile.sub_bass_exciter = 0.25;
            profile.reverb_space = ReverbSpace::None;
            profile.volume_leveler = true;
            profile.mbc_enabled = true;
            profile.graphic_gains_db = [2.0, 2.0, 1.0, -0.5, 0.5, 1.0, 2.0, 2.0, 2.0, 1.5];
        }
        SoundMode::Music => {
            profile.deep_bass_db = 3.0;
            profile.vocal_clarity_db = 1.2;
            profile.surround_stage = 0.40;
            profile.bass_boost_strength = 0.30;
            profile.virtualizer_strength = 0.35;
            profile.stereo_width = 1.20;
            profile.crossfeed_strength = 0.20;
            profile.tube_warmth = 0.20;
            profile.sub_bass_exciter = 0.20;
            profile.reverb_space = ReverbSpace::None;
            profile.volume_leveler = false;
            profile.mbc_enabled = true;
            profile.graphic_gains_db = [3.0, 2.5, 1.0, -0.5, 0.0, 0.5, 1.5, 2.0, 2.5, 2.0];
        }
        SoundMode::Cinema => {
            profile.deep_bass_db = 5.5;
            profile.vocal_clarity_db = 3.5;
            profile.surround_stage = 0.85;
            profile.bass_boost_strength = 0.55;
            profile.virtualizer_strength = 0.85;
            profile.stereo_width = 1.55;
            profile.crossfeed_strength = 0.30;
            profile.tube_warmth = 0.25;
            profile.sub_bass_exciter = 0.45;
            profile.reverb_space = ReverbSpace::SmallHall;
            profile.volume_leveler = true;
            profile.mbc_enabled = true;
            profile.graphic_gains_db = [5.0, 4.0, 1.5, -1.5, 0.5, 2.0, 3.5, 2.5, 2.0, 2.5];
        }
        SoundMode::Gaming => {
            profile.deep_bass_db = 2.0;
            profile.vocal_clarity_db = 4.5;
            profile.surround_stage = 0.80;
            profile.bass_boost_strength = 0.25;
            profile.virtualizer_strength = 0.80;
            profile.stereo_width = 1.45;
            profile.crossfeed_strength = 0.10;
            profile.tube_warmth = 0.0;
            profile.sub_bass_exciter = 0.20;
            profile.reverb_space = ReverbSpace::None;
            profile.volume_leveler = true;
            profile.mbc_enabled = true;
            profile.graphic_gains_db = [2.0, 1.0, -1.5, -2.0, 0.0, 1.5, 4.0, 5.0, 4.0, 2.0];
        }
        SoundMode::Vocal => {
            profile.deep_bass_db = -1.0;
            profile.vocal_clarity_db = 5.0;
            profile.surround_stage = 0.20;
            profile.bass_boost_strength = 0.0;
            profile.virtualizer_strength = 0.15;
            profile.stereo_width = 1.0;
            profile.tube_warmth = 0.15;
            profile.sub_bass_exciter = 0.0;
            profile.reverb_space = ReverbSpace::None;
            profile.volume_leveler = true;
            profile.mbc_enabled = true;
            profile.graphic_gains_db = [-3.0, -2.0, -1.0, 0.5, 2.5, 4.0, 4.5, 3.0, 1.0, 0.0];
        }
        SoundMode::MaxLoudness => {
            profile.volume_boost_db = profile.volume_boost_db.max(11.0);
            profile.deep_bass_db = 4.0;
            profile.vocal_clarity_db = 3.0;
            profile.surround_stage = 0.50;
            profile.bass_boost_strength = 0.50;
            profile.virtualizer_strength = 0.45;
            profile.stereo_width = 1.30;
            profile.tube_warmth = 0.30;
            profile.sub_bass_exciter = 0.50;
            profile.reverb_space = ReverbSpace::None;
            profile.volume_leveler = true;
            profile.mbc_enabled = true;
            profile.auto_preamp = false; // Allow full loudness while master limiter catches peaks
            profile.limiter.enabled = true;
            profile.limiter.threshold_db = -0.5;
            profile.limiter.ratio = 18.0;
            profile.graphic_gains_db = [3.5, 3.5, 2.0, 0.5, 1.0, 2.0, 3.0, 3.5, 3.0, 2.5];
        }
        SoundMode::Studio => {
            profile.volume_boost_db = 0.0;
            profile.deep_bass_db = 0.0;
            profile.vocal_clarity_db = 0.0;
            profile.surround_stage = 0.0;
            profile.bass_boost_strength = 0.0;
            profile.virtualizer_strength = 0.0;
            profile.stereo_width = 1.0;
            profile.crossfeed_strength = 0.10;
            profile.tube_warmth = 0.0;
            profile.sub_bass_exciter = 0.0;
            profile.reverb_space = ReverbSpace::None;
            profile.volume_leveler = false;
            profile.mbc_enabled = false;
            profile.auto_preamp = true;
            profile.graphic_gains_db = [0.0; 10];
            profile.parametric_bands = vec![];
        }
        SoundMode::Custom => {}
    }
}

pub fn list_eq_presets() -> Vec<EqPresetSummary> {
    vec![
        EqPresetSummary {
            id: "harman_2019".into(),
            name: "Harman Target 2019".into(),
            category: "Audiophile".into(),
            description: "Gold-standard headphone target with deep sub-bass and silky upper mids.".into(),
        },
        EqPresetSummary {
            id: "deep_sub_bass".into(),
            name: "Deep Sub-Bass Thunder".into(),
            category: "Bass".into(),
            description: "Massive clean sub-bass punch without muddying vocals.".into(),
        },
        EqPresetSummary {
            id: "atmos_concert".into(),
            name: "Atmos Concert Hall".into(),
            category: "Spatial".into(),
            description: "Expansive 3D stage with live concert brilliance and deep lows.".into(),
        },
        EqPresetSummary {
            id: "crystal_vocal".into(),
            name: "Crystal Vocals & Acoustic".into(),
            category: "Vocal".into(),
            description: "Forward, intimate vocals and sparkling acoustic strings.".into(),
        },
        EqPresetSummary {
            id: "edm_club".into(),
            name: "EDM & Club Energy".into(),
            category: "Electronic".into(),
            description: "High-impact club V-curve with punchy kick and crisp hi-hats.".into(),
        },
        EqPresetSummary {
            id: "lofi_tube".into(),
            name: "Analog Tube Warmth".into(),
            category: "Warm".into(),
            description: "Lush vintage tube harmonics, smooth rolled-off highs, warm mids.".into(),
        },
        EqPresetSummary {
            id: "gaming_fps".into(),
            name: "FPS Footstep Radar".into(),
            category: "Gaming".into(),
            description: "Pinpoint 2–8 kHz directional cues with controlled explosions.".into(),
        },
        EqPresetSummary {
            id: "speaker_turbo".into(),
            name: "Phone Speaker Turbo".into(),
            category: "Speaker".into(),
            description: "Maximizes phone speaker loudness and clarity with rattle protection.".into(),
        },
        EqPresetSummary {
            id: "flat_reference".into(),
            name: "Flat Studio Reference".into(),
            category: "Studio".into(),
            description: "Zero coloration transparent baseline.".into(),
        },
    ]
}

pub fn apply_eq_preset(profile: &mut SoundProfile, preset_id: &str) -> bool {
    match preset_id {
        "harman_2019" => {
            profile.graphic_gains_db = [3.5, 3.0, 1.2, -0.8, 0.0, 0.5, 2.2, 2.8, 1.5, 0.8];
            profile.parametric_bands = vec![
                ParametricBand {
                    id: 1,
                    enabled: true,
                    filter_type: FilterType::LowShelf,
                    frequency: 105.0,
                    gain_db: 3.5,
                    q: 0.71,
                },
                ParametricBand {
                    id: 2,
                    enabled: true,
                    filter_type: FilterType::Peaking,
                    frequency: 220.0,
                    gain_db: -1.4,
                    q: 1.0,
                },
                ParametricBand {
                    id: 3,
                    enabled: true,
                    filter_type: FilterType::Peaking,
                    frequency: 3100.0,
                    gain_db: 2.0,
                    q: 1.2,
                },
                ParametricBand {
                    id: 4,
                    enabled: true,
                    filter_type: FilterType::HighShelf,
                    frequency: 11000.0,
                    gain_db: 1.0,
                    q: 0.71,
                },
            ];
            profile.deep_bass_db = 2.0;
            profile.vocal_clarity_db = 1.0;
            profile.sound_mode = SoundMode::Music;
            true
        }
        "deep_sub_bass" => {
            profile.graphic_gains_db = [7.5, 6.5, 3.5, -1.0, -0.5, 0.5, 1.5, 2.0, 2.5, 2.0];
            profile.parametric_bands = vec![
                ParametricBand {
                    id: 1,
                    enabled: true,
                    filter_type: FilterType::LowShelf,
                    frequency: 80.0,
                    gain_db: 5.0,
                    q: 0.75,
                },
                ParametricBand {
                    id: 2,
                    enabled: true,
                    filter_type: FilterType::Peaking,
                    frequency: 260.0,
                    gain_db: -2.2,
                    q: 1.2,
                },
            ];
            profile.bass_boost_strength = 0.75;
            profile.sub_bass_exciter = 0.55;
            profile.deep_bass_db = 5.0;
            profile.sound_mode = SoundMode::Custom;
            true
        }
        "atmos_concert" => {
            apply_sound_mode(profile, SoundMode::Cinema);
            profile.reverb_space = ReverbSpace::ConcertHall;
            profile.surround_stage = 0.90;
            profile.virtualizer_strength = 0.90;
            true
        }
        "crystal_vocal" => {
            apply_sound_mode(profile, SoundMode::Vocal);
            profile.parametric_bands = vec![
                ParametricBand {
                    id: 1,
                    enabled: true,
                    filter_type: FilterType::Peaking,
                    frequency: 300.0,
                    gain_db: -2.0,
                    q: 1.1,
                },
                ParametricBand {
                    id: 2,
                    enabled: true,
                    filter_type: FilterType::Peaking,
                    frequency: 2600.0,
                    gain_db: 3.5,
                    q: 1.0,
                },
                ParametricBand {
                    id: 3,
                    enabled: true,
                    filter_type: FilterType::HighShelf,
                    frequency: 9500.0,
                    gain_db: 2.0,
                    q: 0.71,
                },
            ];
            true
        }
        "edm_club" => {
            profile.graphic_gains_db = [6.0, 5.5, 3.0, 0.0, -1.0, 0.5, 2.0, 3.5, 4.5, 4.0];
            profile.parametric_bands = vec![
                ParametricBand {
                    id: 1,
                    enabled: true,
                    filter_type: FilterType::LowShelf,
                    frequency: 90.0,
                    gain_db: 4.0,
                    q: 0.71,
                },
                ParametricBand {
                    id: 2,
                    enabled: true,
                    filter_type: FilterType::HighShelf,
                    frequency: 8500.0,
                    gain_db: 3.0,
                    q: 0.71,
                },
            ];
            profile.bass_boost_strength = 0.65;
            profile.surround_stage = 0.60;
            profile.virtualizer_strength = 0.60;
            profile.mbc_enabled = true;
            profile.sound_mode = SoundMode::Custom;
            true
        }
        "lofi_tube" => {
            profile.graphic_gains_db = [2.0, 3.0, 2.5, 1.5, 1.0, 0.0, -1.0, -2.0, -3.5, -4.5];
            profile.parametric_bands = vec![
                ParametricBand {
                    id: 1,
                    enabled: true,
                    filter_type: FilterType::Peaking,
                    frequency: 160.0,
                    gain_db: 2.5,
                    q: 0.8,
                },
                ParametricBand {
                    id: 2,
                    enabled: true,
                    filter_type: FilterType::HighShelf,
                    frequency: 7500.0,
                    gain_db: -3.0,
                    q: 0.71,
                },
            ];
            profile.tube_warmth = 0.75;
            profile.reverb_space = ReverbSpace::StudioRoom;
            profile.sound_mode = SoundMode::Custom;
            true
        }
        "gaming_fps" => {
            apply_sound_mode(profile, SoundMode::Gaming);
            profile.parametric_bands = vec![
                ParametricBand {
                    id: 1,
                    enabled: true,
                    filter_type: FilterType::Peaking,
                    frequency: 180.0,
                    gain_db: -2.5,
                    q: 1.0,
                },
                ParametricBand {
                    id: 2,
                    enabled: true,
                    filter_type: FilterType::Peaking,
                    frequency: 4200.0,
                    gain_db: 4.0,
                    q: 1.3,
                },
            ];
            true
        }
        "speaker_turbo" => {
            apply_sound_mode(profile, SoundMode::MaxLoudness);
            profile.speaker_protection = true;
            profile.sub_bass_exciter = 0.65;
            profile.volume_boost_db = 12.0;
            profile.graphic_gains_db = [-2.0, 1.5, 3.5, 2.0, 1.5, 2.5, 3.5, 3.5, 2.5, 2.0];
            true
        }
        "flat_reference" => {
            apply_sound_mode(profile, SoundMode::Studio);
            true
        }
        _ => false,
    }
}
