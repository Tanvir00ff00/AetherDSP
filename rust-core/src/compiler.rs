use crate::biquad::{cascade_magnitude_db, BiquadCoeffs};
use crate::types::{
    CompiledAndroidEnginePlan, CompiledEqBand, CurveAnalysis, FilterType, FrequencyPoint,
    MbcBandConfig, OutputMode, SoundProfile, GRAPHIC_EQ_FREQS, THIRTY_ONE_BAND_FREQS,
};

const DESIGN_SAMPLE_RATE: f64 = 48_000.0;

/// Builds the cascade of biquad filters for the Pre-EQ stage (Graphic + Parametric EQ).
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

/// Builds the Post-EQ tonal shaping filters (Quick Tone Trio + Speaker Protection + Warmth tilt).
pub fn build_post_eq_filters(profile: &SoundProfile, sample_rate: f64) -> Vec<BiquadCoeffs> {
    let mut filters = Vec::new();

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

    // Speaker protection high-pass: removes inaudible sub-65Hz excursion that causes speaker rattle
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
pub fn compile_android_plan(profile: &SoundProfile) -> CompiledAndroidEnginePlan {
    let pre_filters = build_pre_eq_filters(profile, DESIGN_SAMPLE_RATE);
    let post_filters = build_post_eq_filters(profile, DESIGN_SAMPLE_RATE);
    let curve = evaluate_curve(profile, 160);

    // 31-band high-resolution Pre-EQ for Android DynamicsProcessing
    let pre_eq_bands: Vec<CompiledEqBand> = THIRTY_ONE_BAND_FREQS
        .iter()
        .map(|&freq| {
            let gain = if profile.master_enabled {
                cascade_magnitude_db(&pre_filters, freq, DESIGN_SAMPLE_RATE).clamp(-24.0, 24.0)
            } else {
                0.0
            };
            CompiledEqBand {
                cutoff_hz: freq as f32,
                gain_db: gain as f32,
            }
        })
        .collect();

    // 10-band Post-EQ for quick tone shaping, tube tilt & speaker protection
    let post_eq_bands: Vec<CompiledEqBand> = GRAPHIC_EQ_FREQS
        .iter()
        .map(|&freq| {
            let gain = if profile.master_enabled {
                cascade_magnitude_db(&post_filters, freq, DESIGN_SAMPLE_RATE).clamp(-24.0, 24.0)
            } else {
                0.0
            };
            CompiledEqBand {
                cutoff_hz: freq as f32,
                gain_db: gain as f32,
            }
        })
        .collect();

    // Headroom calculation
    let auto_preamp_offset_db = if profile.auto_preamp && curve.peak_boost_db > 0.1 {
        -curve.peak_boost_db.min(18.0)
    } else {
        0.0
    };

    // Split volume boost cleanly: up to +6 dB goes into DynamicsProcessing input gain (caught by
    // MBC + Limiter for clean punch), and the full range feeds LoudnessEnhancer (up to 1800 mB).
    let boost_clamped = profile.volume_boost_db.clamp(0.0, 18.0);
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

    let loudness_enhancer_mb = if profile.master_enabled {
        (boost_clamped * 100.0).round().clamp(0.0, 1800.0) as i32
    } else {
        0
    };

    // Combine explicit spatial controls with quick-tune sliders
    let effective_bass = profile.bass_boost_strength.clamp(0.0, 1.0);
    let effective_virtualizer = profile
        .virtualizer_strength
        .max(profile.surround_stage)
        .clamp(0.0, 1.0);

    let bass_boost_per_mille = if profile.master_enabled {
        (effective_bass * 1000.0).round() as i16
    } else {
        0
    };
    let virtualizer_per_mille = if profile.master_enabled {
        (effective_virtualizer * 1000.0).round() as i16
    } else {
        0
    };
    let reverb_preset_id = if profile.master_enabled {
        profile.reverb_space.android_preset_id()
    } else {
        0
    };

    // Multi-Band Compressor bands — enhanced automatically when Dolby-style Volume Leveler is ON
    let mbc_enabled = profile.master_enabled && (profile.mbc_enabled || profile.volume_leveler);
    let mut mbc_bands: Vec<MbcBandConfig> = if profile.mbc_bands.is_empty() {
        crate::presets::default_mbc_bands()
    } else {
        profile.mbc_bands.clone()
    };

    // Guarantee strictly ascending cutoffs & safe bounds for Android DynamicsProcessing
    let mut prev_cutoff = 40.0_f32;
    for band in &mut mbc_bands {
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
    }

    // Always engage anti-clipping limiter when volume boost or leveler is active
    let mut limiter = profile.limiter.clone();
    if profile.master_enabled && (boost_clamped > 0.5 || profile.volume_leveler) {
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
