use crate::biquad::{BiquadCoeffs, StereoBiquad};
use crate::compiler::{build_post_eq_filters, build_pre_eq_filters, evaluate_curve};
use crate::types::{FilterType, SoundProfile};

/// Full 64-bit stereo real-time Rust DSP processing pipeline.
///
/// Used directly by the built-in Acoustic Test Lab and available for direct PCM
/// stream processing. Stages:
/// 1. Input Preamp + Auto-Preamp headroom + Volume Boost drive
/// 2. 64-bit Cascaded Pre-EQ (Graphic + Parametric Biquads) & Post-EQ
/// 3. Sub-Bass Psychoacoustic Harmonic Exciter (2nd/3rd harmonics of <100 Hz)
/// 4. Analog Tube Warmth asymmetric soft-clipping saturator
/// 5. Mid-Side (M/S) Stereo Width + Bauer Headphone Crossfeed
/// 6. Left/Right Channel Balance
/// 7. Soft-Knee Peak Limiter & Safety Ceiling
pub struct DspPipeline {
    sample_rate: f64,
    enabled: bool,
    filters: Vec<StereoBiquad>,
    sub_lp: StereoBiquad,
    crossfeed_lp: StereoBiquad,

    input_gain_lin: f64,
    left_balance_lin: f64,
    right_balance_lin: f64,
    stereo_width: f64,
    crossfeed: f64,
    tube_warmth: f64,
    sub_exciter: f64,

    limiter_enabled: bool,
    limiter_threshold_lin: f64,
    limiter_env: f64,
    limiter_attack_coeff: f64,
    limiter_release_coeff: f64,
}

impl DspPipeline {
    pub fn new(sample_rate: f64) -> Self {
        let sr = sample_rate.max(8000.0);
        let sub_lp = StereoBiquad::new(BiquadCoeffs::design(
            FilterType::LowPass,
            sr,
            100.0,
            0.0,
            0.707,
        ));
        let crossfeed_lp = StereoBiquad::new(BiquadCoeffs::design(
            FilterType::LowPass,
            sr,
            700.0,
            0.0,
            0.707,
        ));

        Self {
            sample_rate: sr,
            enabled: true,
            filters: Vec::new(),
            sub_lp,
            crossfeed_lp,
            input_gain_lin: 1.0,
            left_balance_lin: 1.0,
            right_balance_lin: 1.0,
            stereo_width: 1.0,
            crossfeed: 0.0,
            tube_warmth: 0.0,
            sub_exciter: 0.0,
            limiter_enabled: true,
            limiter_threshold_lin: 0.92,
            limiter_env: 0.0,
            limiter_attack_coeff: (-1.0 / (0.001 * sr)).exp(),
            limiter_release_coeff: (-1.0 / (0.065 * sr)).exp(),
        }
    }

    pub fn update_profile(&mut self, profile: &SoundProfile) {
        self.enabled = profile.master_enabled;

        let mut coeffs = build_pre_eq_filters(profile, self.sample_rate);
        coeffs.extend(build_post_eq_filters(profile, self.sample_rate));

        // Reuse filter states if count matches to minimize zipper noise
        if coeffs.len() == self.filters.len() {
            for (filt, c) in self.filters.iter_mut().zip(coeffs.into_iter()) {
                filt.set_coeffs(c);
            }
        } else {
            self.filters = coeffs.into_iter().map(StereoBiquad::new).collect();
        }

        let curve = evaluate_curve(profile, 96);
        let auto_preamp = if profile.auto_preamp && curve.peak_boost_db > 0.1 {
            -(curve.peak_boost_db.min(18.0) as f64)
        } else {
            0.0
        };
        let total_gain_db = (profile.preamp_db as f64
            + auto_preamp
            + (profile.volume_boost_db.clamp(0.0, 18.0) as f64 * 0.5))
            .clamp(-24.0, 18.0);
        self.input_gain_lin = db_to_lin(total_gain_db);

        let bal = profile.channel_balance.clamp(-1.0, 1.0) as f64;
        self.left_balance_lin = if bal > 0.0 { 1.0 - bal * 0.92 } else { 1.0 };
        self.right_balance_lin = if bal < 0.0 { 1.0 + bal * 0.92 } else { 1.0 };

        // Combine explicit stereo width with surround stage for expansive feel
        let stage_boost = profile.surround_stage.clamp(0.0, 1.0) as f64 * 0.45;
        self.stereo_width = (profile.stereo_width as f64 + stage_boost).clamp(0.0, 2.2);
        self.crossfeed = profile.crossfeed_strength.clamp(0.0, 1.0) as f64;
        self.tube_warmth = profile.tube_warmth.clamp(0.0, 1.0) as f64;
        self.sub_exciter = profile.sub_bass_exciter.clamp(0.0, 1.0) as f64;

        self.limiter_enabled = profile.limiter.enabled || profile.volume_boost_db > 0.5;
        self.limiter_threshold_lin = db_to_lin(profile.limiter.threshold_db.clamp(-12.0, -0.1) as f64);
        let atk_s = (profile.limiter.attack_ms.clamp(0.2, 50.0) as f64) * 0.001;
        let rel_s = (profile.limiter.release_ms.clamp(10.0, 500.0) as f64) * 0.001;
        self.limiter_attack_coeff = (-1.0 / (atk_s * self.sample_rate)).exp();
        self.limiter_release_coeff = (-1.0 / (rel_s * self.sample_rate)).exp();
    }

    pub fn reset(&mut self) {
        for f in &mut self.filters {
            f.reset();
        }
        self.sub_lp.reset();
        self.crossfeed_lp.reset();
        self.limiter_env = 0.0;
    }

    /// Processes an interleaved stereo f32 buffer `[L0, R0, L1, R1, ...]` in-place.
    pub fn process_interleaved_f32(&mut self, buffer: &mut [f32]) {
        if !self.enabled {
            return;
        }

        for frame in buffer.chunks_exact_mut(2) {
            let mut l = frame[0] as f64 * self.input_gain_lin;
            let mut r = frame[1] as f64 * self.input_gain_lin;

            // 1. Cascaded 64-bit Biquad EQ (Graphic + Parametric + Post Tone)
            for filt in &mut self.filters {
                let (nl, nr) = filt.process_stereo(l, r);
                l = nl;
                r = nr;
            }

            // 2. Sub-Bass Harmonic Exciter: generates warm 2nd/3rd harmonics from <100 Hz
            if self.sub_exciter > 0.01 {
                let (sub_l, sub_r) = self.sub_lp.process_stereo(l, r);
                let harm_l = (sub_l * 2.4).tanh() - sub_l;
                let harm_r = (sub_r * 2.4).tanh() - sub_r;
                let amt = self.sub_exciter * 0.35;
                l += harm_l * amt;
                r += harm_r * amt;
            }

            // 3. Analog Tube Warmth (subtle even+odd asymmetric harmonic saturation)
            if self.tube_warmth > 0.01 {
                let drive = 1.0 + self.tube_warmth * 2.2;
                let wet = self.tube_warmth * 0.45;
                let sat_l = ((l * drive + 0.08 * l * l).tanh()) / drive.tanh();
                let sat_r = ((r * drive + 0.08 * r * r).tanh()) / drive.tanh();
                l = l * (1.0 - wet) + sat_l * wet;
                r = r * (1.0 - wet) + sat_r * wet;
            }

            // 4. Mid-Side Stereo Width Expansion
            if (self.stereo_width - 1.0).abs() > 0.01 {
                let mid = 0.5 * (l + r);
                let side = 0.5 * (l - r) * self.stereo_width;
                l = mid + side;
                r = mid - side;
            }

            // 5. Bauer-style Headphone Crossfeed (low-passed opposite channel bleed)
            if self.crossfeed > 0.01 {
                let (lp_l, lp_r) = self.crossfeed_lp.process_stereo(l, r);
                let cf = self.crossfeed * 0.28;
                let new_l = l * (1.0 - cf * 0.5) + lp_r * cf;
                let new_r = r * (1.0 - cf * 0.5) + lp_l * cf;
                l = new_l;
                r = new_r;
            }

            // 6. Left / Right Channel Balance
            l *= self.left_balance_lin;
            r *= self.right_balance_lin;

            // 7. Smooth Peak Limiter & Safety Soft-Clip Ceiling
            if self.limiter_enabled {
                let peak = l.abs().max(r.abs());
                let coeff = if peak > self.limiter_env {
                    self.limiter_attack_coeff
                } else {
                    self.limiter_release_coeff
                };
                self.limiter_env = coeff * self.limiter_env + (1.0 - coeff) * peak;

                if self.limiter_env > self.limiter_threshold_lin {
                    let gain_red = self.limiter_threshold_lin / self.limiter_env.max(1e-9);
                    l *= gain_red;
                    r *= gain_red;
                }
            }

            // Absolute safety ceiling to prevent harsh DAC wrap/clipping
            frame[0] = (l.clamp(-1.0, 1.0)) as f32;
            frame[1] = (r.clamp(-1.0, 1.0)) as f32;
        }
    }
}

#[inline]
fn db_to_lin(db: f64) -> f64 {
    10.0_f64.powf(db / 20.0)
}
