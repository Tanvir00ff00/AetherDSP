use crate::biquad::{cascade_magnitude_db, BiquadCoeffs};
use crate::types::{
    CompiledAndroidEnginePlan, CompiledEqBand, CurveAnalysis, FilterType, FrequencyPoint,
    MbcBandConfig, OutputMode, SoundProfile, VocalFocusMode, GRAPHIC_EQ_FREQS,
    THIRTY_ONE_BAND_FREQS,
};

const DESIGN_SAMPLE_RATE: f64 = 48_000.0;

/// Builds the cascade of biquad filters for user EQ (Graphic + Parametric EQ).
pub fn build_pre_eq_filters(profile: &SoundProfile, sample_rate: f64) -> Vec<BiquadCoeffs> {
    let mut filters = Vec::new();

    if profile.graphic_eq_enabled {
        for (i, &gain_db) in profile.graphic_gains_db.iter().enumerate() {
            if gain_db.abs() > 0.01 {
                filters.push(BiquadCoeffs::design(
                    FilterType::Peaking,
                    sample_rate,
                    GRAPHIC_EQ_FREQS[i],
                    gain_db as f64,
                    1.414,
                ));
            }
        }
    }

    if profile.parametric_eq_enabled {
        for band in &profile.parametric_bands {
            if band.enabled {
                filters.push(BiquadCoeffs::from_band(band, sample_rate));
            }
        }
    }

    filters
}

/// Builds tonal, vocal/instrumental, de-harshness, warmth, and speaker-protection filters.
pub fn build_post_eq_filters(profile: &SoundProfile, sample_rate: f64) -> Vec<BiquadCoeffs> {
    let mut filters = Vec::new();

    // === Studio Master Reference Mode (True Original Sound / Anti-Fatigue Monitor) ===
    // Removes consumer headphone mid-bass mud (210 Hz), smooths fatiguing ear-canal spikes
    // (3.8 kHz & 6.8 kHz), recovers studio micro-detail air (13.5 kHz) and keeps deep bass tight.
    if profile.studio_master_mode {
        filters.push(BiquadCoeffs::design(
            FilterType::LowShelf,
            sample_rate,
            58.0,
            1.4,
            0.71,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            210.0,
            -2.8,
            0.95,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            1400.0,
            0.9,
            1.1,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            3800.0,
            -1.4,
            1.6,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            6800.0,
            -2.8,
            2.0,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::HighShelf,
            sample_rate,
            13500.0,
            2.1,
            0.71,
        ));

        // Still respect speaker protection on phone speaker
        if profile.speaker_protection && profile.output_mode == OutputMode::Speaker {
            filters.push(BiquadCoeffs::design(
                FilterType::HighPass,
                sample_rate,
                72.0,
                0.0,
                0.707,
            ));
        }
        return filters;
    }

    // Quick Tone macro sliders
    if profile.deep_bass_db.abs() > 0.05 {
        filters.push(BiquadCoeffs::design(
            FilterType::LowShelf,
            sample_rate,
            95.0,
            profile.deep_bass_db as f64,
            0.71,
        ));
    }

    if profile.vocal_clarity_db.abs() > 0.05 {
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            2800.0,
            profile.vocal_clarity_db as f64,
            0.9,
        ));
    }

    // === Vocal vs Background Music / Instrumental Sculptor ===
    let (mode_vocal_db, mode_inst_db) = match profile.vocal_focus_mode {
        VocalFocusMode::Balanced => (0.0_f64, 0.0_f64),
        VocalFocusMode::VocalBoost => (5.5, -2.5),
        VocalFocusMode::VoiceOnly => (7.5, -10.0),
        VocalFocusMode::InstrumentalFocus => (-5.0, 5.0),
        VocalFocusMode::KaraokeCut => (-12.0, 4.5),
    };

    let vocal_db = (profile.vocal_level_db as f64 + mode_vocal_db).clamp(-18.0, 15.0);
    let inst_db = (profile.instrumental_level_db as f64 + mode_inst_db).clamp(-18.0, 15.0);

    if vocal_db.abs() > 0.05 {
        // Core singing/speech formant presence (850 Hz body + 2.6 kHz articulation)
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            900.0,
            vocal_db * 0.55,
            0.95,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            2650.0,
            vocal_db * 0.90,
            0.85,
        ));
    }

    if inst_db.abs() > 0.05 {
        // Background instruments: drums/bass foundation (<180 Hz) & cymbals/synths (>6.5 kHz)
        filters.push(BiquadCoeffs::design(
            FilterType::LowShelf,
            sample_rate,
            165.0,
            inst_db * 0.85,
            0.71,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::HighShelf,
            sample_rate,
            6200.0,
            inst_db * 0.78,
            0.71,
        ));
    }

    // In Voice-Only mode, roll off extreme sub-bass rumble cleanly
    if profile.vocal_focus_mode == VocalFocusMode::VoiceOnly {
        filters.push(BiquadCoeffs::design(
            FilterType::HighPass,
            sample_rate,
            120.0,
            0.0,
            0.707,
        ));
    }

    // De-Esser / Sibilance & Harshness Smoother (tames piercing 5.8-8.2 kHz ear fatigue)
    if profile.de_harshness > 0.03 {
        let d = profile.de_harshness.clamp(0.0, 1.0) as f64;
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            6400.0,
            -d * 7.5,
            1.8,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            3900.0,
            -d * 2.5,
            1.6,
        ));
    }

    // Night / Cinema Whisper Mode: gently tames booming sub-bass & lifts quiet dialogue
    if profile.night_mode {
        filters.push(BiquadCoeffs::design(
            FilterType::LowShelf,
            sample_rate,
            75.0,
            -4.0,
            0.71,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            2400.0,
            3.5,
            0.9,
        ));
    }

    // Subtle analog tube warmth tilt (warm low-mid bloom + gentle ultra-high sheen softening)
    if profile.tube_warmth > 0.05 {
        let w = profile.tube_warmth.clamp(0.0, 1.0) as f64;
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            190.0,
            w * 2.2,
            0.75,
        ));
        filters.push(BiquadCoeffs::design(
            FilterType::HighShelf,
            sample_rate,
            11500.0,
            -w * 1.4,
            0.71,
        ));
    }

    // Sub-bass psychoacoustic upper-bass punch for clarity on smaller drivers
    if profile.sub_bass_exciter > 0.05 {
        let s = profile.sub_bass_exciter.clamp(0.0, 1.0) as f64;
        filters.push(BiquadCoeffs::design(
            FilterType::Peaking,
            sample_rate,
            115.0,
            s * 3.0,
            1.2,
        ));
    }

    // Speaker protection high-pass: removes inaudible sub-72Hz excursion that causes speaker rattle
    if profile.speaker_protection && profile.output_mode == OutputMode::Speaker {
        filters.push(BiquadCoeffs::design(
            FilterType::HighPass,
            sample_rate,
            72.0,
            0.0,
            0.707,
        ));
    }

    filters
}

/// Evaluates the exact composite frequency response curve from 20 Hz to 20 kHz
/// on a smooth logarithmic grid for Jetpack Compose visualization & headroom analysis.
pub fn evaluate_curve(profile: &SoundProfile, num_points: usize) -> CurveAnalysis {
    let n = num_points.clamp(32, 512);
    let mut all_filters = build_pre_eq_filters(profile, DESIGN_SAMPLE_RATE);
    all_filters.extend(build_post_eq_filters(profile, DESIGN_SAMPLE_RATE));

    let log_min = 20.0_f64.log10();
    let log_max = 20_000.0_f64.log10();

    let mut points = Vec::with_capacity(n);
    let mut peak_boost = 0.0_f64;
    let mut min_gain = 0.0_f64;

    for i in 0..n {
        let t = i as f64 / (n - 1) as f64;
        let freq = 10.0_f64.powf(log_min + t * (log_max - log_min));
        let mag_db = if profile.master_enabled {
            cascade_magnitude_db(&all_filters, freq, DESIGN_SAMPLE_RATE).clamp(-30.0, 30.0)
        } else {
            0.0
        };

        if mag_db > peak_boost {
            peak_boost = mag_db;
        }
        if mag_db < min_gain {
            min_gain = mag_db;
        }

        points.push(FrequencyPoint {
            frequency_hz: freq as f32,
            magnitude_db: mag_db as f32,
        });
    }

    let recommended_preamp_db = if peak_boost > 0.1 {
        -(peak_boost as f32)
    } else {
        0.0
    };

    CurveAnalysis {
        points,
        peak_boost_db: peak_boost as f32,
        recommended_preamp_db,
        min_gain_db: min_gain as f32,
    }
}

/// Compiles a full `SoundProfile` into an exact Android `DynamicsProcessing` + `AudioEffect` plan.
///
/// Folds ALL EQ, Vocal/Instrumental, De-Harshness, Night Mode, and Protection stages into a
/// single unified 31-band Pre-EQ (`<= 32` bands for Android 15/16 AIDL compatibility and ultra-fast
/// real-time Binder updates).
pub fn compile_android_plan(profile: &SoundProfile) -> CompiledAndroidEnginePlan {
    let mut unified_filters = build_pre_eq_filters(profile, DESIGN_SAMPLE_RATE);
    unified_filters.extend(build_post_eq_filters(profile, DESIGN_SAMPLE_RATE));
    let curve = evaluate_curve(profile, 140);

    // Unified 31-band high-resolution EQ for Android DynamicsProcessing Pre-EQ (<= 32 bands!)
    let pre_eq_bands: Vec<CompiledEqBand> = THIRTY_ONE_BAND_FREQS
        .iter()
        .map(|&freq| {
            let gain = if profile.master_enabled {
                cascade_magnitude_db(&unified_filters, freq, DESIGN_SAMPLE_RATE).clamp(-24.0, 24.0)
            } else {
                0.0
            };
            CompiledEqBand {
                cutoff_hz: freq as f32,
                gain_db: gain as f32,
            }
        })
        .collect();

    // 10-band summary used by Classic Global Compatibility Equalizer fallback
    let post_eq_bands: Vec<CompiledEqBand> = GRAPHIC_EQ_FREQS
        .iter()
        .map(|&freq| {
            let gain = if profile.master_enabled {
                cascade_magnitude_db(&unified_filters, freq, DESIGN_SAMPLE_RATE).clamp(-18.0, 18.0)
            } else {
                0.0
            };
            CompiledEqBand {
                cutoff_hz: freq as f32,
                gain_db: gain as f32,
            }
        })
        .collect();

    // Headroom calculation (Studio Master always enforces strict anti-clipping headroom)
    let auto_preamp_offset_db = if (profile.auto_preamp || profile.studio_master_mode)
        && curve.peak_boost_db > 0.1
    {
        -curve.peak_boost_db.min(18.0)
    } else {
        0.0
    };

    let boost_clamped = if profile.studio_master_mode {
        0.0
    } else {
        profile.volume_boost_db.clamp(0.0, 18.0)
    };
    let base_input_gain = (profile.preamp_db.clamp(-15.0, 15.0)
        + auto_preamp_offset_db
        + (boost_clamped * 0.35).min(6.0))
    .clamp(-24.0, 15.0);

    // L/R channel balance (-1.0 = full left, +1.0 = full right)
    let balance = profile.channel_balance.clamp(-1.0, 1.0);
    let left_atten = if balance > 0.0 { -balance * 24.0 } else { 0.0 };
    let right_atten = if balance < 0.0 { balance * 24.0 } else { 0.0 };

    let left_input_gain_db = if profile.master_enabled {
        (base_input_gain + left_atten).clamp(-36.0, 15.0)
    } else {
        0.0
    };
    let right_input_gain_db = if profile.master_enabled {
        (base_input_gain + right_atten).clamp(-36.0, 15.0)
    } else {
        0.0
    };

    let loudness_enhancer_mb = if profile.master_enabled && !profile.studio_master_mode {
        (boost_clamped * 100.0).round().clamp(0.0, 1800.0) as i32
    } else {
        0
    };

    let effective_bass = if profile.studio_master_mode {
        0.0
    } else {
        profile.bass_boost_strength.clamp(0.0, 1.0)
    };
    // Studio Master & Voice-Only disable artificial virtualizer coloration
    let effective_virtualizer = if profile.studio_master_mode
        || profile.vocal_focus_mode == VocalFocusMode::VoiceOnly
    {
        0.0
    } else if profile.vocal_focus_mode == VocalFocusMode::InstrumentalFocus
        || profile.vocal_focus_mode == VocalFocusMode::KaraokeCut
    {
        profile
            .virtualizer_strength
            .max(profile.surround_stage)
            .max(0.65)
            .clamp(0.0, 1.0)
    } else {
        profile
            .virtualizer_strength
            .max(profile.surround_stage)
            .clamp(0.0, 1.0)
    };

    let bass_boost_per_mille = if profile.master_enabled {
        let scaled = if profile.vocal_focus_mode == VocalFocusMode::VoiceOnly {
            0.0
        } else {
            effective_bass
        };
        (scaled * 1000.0).round() as i16
    } else {
        0
    };
    let virtualizer_per_mille = if profile.master_enabled {
        (effective_virtualizer * 1000.0).round() as i16
    } else {
        0
    };
    let reverb_preset_id = if profile.master_enabled && !profile.studio_master_mode {
        profile.reverb_space.android_preset_id()
    } else {
        0
    };

    // Multi-Band Compressor — disabled in Studio Master to preserve 100% original micro-dynamics!
    let mbc_enabled = !profile.studio_master_mode
        && profile.master_enabled
        && (profile.mbc_enabled
            || profile.volume_leveler
            || profile.night_mode
            || profile.vocal_focus_mode != VocalFocusMode::Balanced);
    let mut mbc_bands: Vec<MbcBandConfig> = if profile.mbc_bands.is_empty() {
        crate::presets::default_mbc_bands()
    } else {
        profile.mbc_bands.clone()
    };

    let mut prev_cutoff = 40.0_f32;
    for (idx, band) in mbc_bands.iter_mut().enumerate() {
        band.cutoff_hz = band.cutoff_hz.max(prev_cutoff + 20.0).min(20000.0);
        prev_cutoff = band.cutoff_hz;
        band.ratio = band.ratio.clamp(1.0, 20.0);
        band.attack_ms = band.attack_ms.clamp(0.5, 500.0);
        band.release_ms = band.release_ms.clamp(5.0, 2000.0);
        band.threshold_db = band.threshold_db.clamp(-60.0, 0.0);
        band.knee_width_db = band.knee_width_db.clamp(0.0, 24.0);
        band.pre_gain_db = band.pre_gain_db.clamp(-12.0, 12.0);
        band.post_gain_db = band.post_gain_db.clamp(-12.0, 18.0);

        if profile.volume_leveler {
            band.enabled = true;
            band.threshold_db = (band.threshold_db - 6.0).max(-36.0);
            band.ratio = (band.ratio + 1.2).min(6.0);
            band.post_gain_db = (band.post_gain_db + 2.5).min(12.0);
        }

        if profile.night_mode {
            band.enabled = true;
            band.threshold_db = (band.threshold_db - 10.0).max(-42.0);
            band.ratio = (band.ratio + 2.2).min(8.0);
            band.post_gain_db = (band.post_gain_db + if idx == 2 { 4.5 } else { 2.0 }).min(14.0);
        }

        // Dynamic multi-band separation boost for Vocal Focus vs Instrumental Focus
        match profile.vocal_focus_mode {
            VocalFocusMode::VocalBoost | VocalFocusMode::VoiceOnly => {
                band.enabled = true;
                if idx == 2 {
                    // Vocals & High-Mid band (850 Hz - 4.5 kHz): lift & compress cleanly
                    band.post_gain_db = (band.post_gain_db + 3.0).min(14.0);
                    band.ratio = band.ratio.max(2.6);
                } else if profile.vocal_focus_mode == VocalFocusMode::VoiceOnly {
                    band.post_gain_db = (band.post_gain_db - 4.5).max(-12.0);
                }
            }
            VocalFocusMode::InstrumentalFocus | VocalFocusMode::KaraokeCut => {
                band.enabled = true;
                if idx == 2 {
                    band.post_gain_db = (band.post_gain_db - 4.0).max(-12.0);
                } else {
                    band.post_gain_db = (band.post_gain_db + 2.0).min(12.0);
                }
            }
            VocalFocusMode::Balanced => {}
        }
    }

    let mut limiter = profile.limiter.clone();
    if profile.master_enabled && (boost_clamped > 0.5 || profile.volume_leveler || profile.night_mode)
    {
        limiter.enabled = true;
    }
    limiter.threshold_db = limiter.threshold_db.clamp(-12.0, -0.1);
    limiter.ratio = limiter.ratio.clamp(1.0, 20.0);
    limiter.attack_ms = limiter.attack_ms.clamp(0.2, 50.0);
    limiter.release_ms = limiter.release_ms.clamp(10.0, 500.0);
    limiter.post_gain_db = limiter.post_gain_db.clamp(-12.0, 12.0);

    CompiledAndroidEnginePlan {
        master_enabled: profile.master_enabled,
        left_input_gain_db,
        right_input_gain_db,
        peak_boost_db: curve.peak_boost_db,
        auto_preamp_offset_db,
        loudness_enhancer_mb,
        bass_boost_per_mille,
        virtualizer_per_mille,
        reverb_preset_id,
        pre_eq_bands,
        post_eq_bands,
        mbc_enabled,
        mbc_bands,
        limiter,
    }
}
