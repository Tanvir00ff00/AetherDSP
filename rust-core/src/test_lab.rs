use std::f64::consts::PI;

use crate::dsp_pipeline::DspPipeline;
use crate::types::{SoundProfile, TestSignalType};

/// Real-time acoustic test & calibration synthesizer running in Rust.
///
/// Generates stereo PCM audio (Pink Noise, Lush Warm Chord, 20Hz-20kHz Log Sweep,
/// 55Hz Sub-Bass Pulse, Stereo L/R Check) and routes it through `DspPipeline`
/// with zero-latency A/B bypass comparison.
pub struct AcousticTestLab {
    sample_rate: f64,
    signal_type: TestSignalType,
    bypass_dsp: bool,
    phase: f64,
    sample_counter: u64,
    rng_state: u64,
    // Paul Kellet pink-noise filter state (L & R independent for spacious noise)
    pink_l: [f64; 7],
    pink_r: [f64; 7],
    pipeline: DspPipeline,
}

impl AcousticTestLab {
    pub fn new(sample_rate: f64) -> Self {
        let sr = sample_rate.max(8000.0);
        Self {
            sample_rate: sr,
            signal_type: TestSignalType::WarmChord,
            bypass_dsp: false,
            phase: 0.0,
            sample_counter: 0,
            rng_state: 0x9E37_79B9_7F4A_7C15,
            pink_l: [0.0; 7],
            pink_r: [0.0; 7],
            pipeline: DspPipeline::new(sr),
        }
    }

    pub fn set_signal_type(&mut self, signal_type: TestSignalType) {
        if self.signal_type != signal_type {
            self.signal_type = signal_type;
            self.phase = 0.0;
            self.sample_counter = 0;
        }
    }

    pub fn set_bypass(&mut self, bypass: bool) {
        self.bypass_dsp = bypass;
    }

    pub fn update_profile(&mut self, profile: &SoundProfile) {
        self.pipeline.update_profile(profile);
    }

    /// Renders `num_frames` stereo frames as interleaved 16-bit PCM samples (`len == num_frames * 2`).
    pub fn render_pcm16(&mut self, num_frames: usize) -> Vec<i16> {
        let mut float_buf = vec![0.0_f32; num_frames * 2];

        for i in 0..num_frames {
            let (l, r) = self.next_dry_sample();
            float_buf[i * 2] = l as f32;
            float_buf[i * 2 + 1] = r as f32;
        }

        if !self.bypass_dsp {
            self.pipeline.process_interleaved_f32(&mut float_buf);
        }

        float_buf
            .into_iter()
            .map(|s| (s.clamp(-1.0, 1.0) * 32760.0).round() as i16)
            .collect()
    }

    fn next_dry_sample(&mut self) -> (f64, f64) {
        let t = self.sample_counter as f64 / self.sample_rate;
        self.sample_counter = self.sample_counter.wrapping_add(1);

        match self.signal_type {
            TestSignalType::PinkNoise => {
                let wl = self.next_white_noise();
                let wr = self.next_white_noise();
                let pl = filter_pink(&mut self.pink_l, wl) * 0.14;
                let pr = filter_pink(&mut self.pink_r, wr) * 0.14;
                (pl, pr)
            }
            TestSignalType::WarmChord => {
                // Full-spectrum musical reference pad:
                // Deep C2 bass (65.4Hz), C3 (130.8Hz), G3 (196Hz), E4 (329.6Hz),
                // B4 (493.9Hz), D5 (587.3Hz), gentle sparkling overtones (2.6kHz, 5.2kHz)
                // with subtle stereo detune and rhythmic pulse so EQ, Bass, Vocal & 3D Stage pop!
                let pulse = 0.72 + 0.28 * (2.0 * PI * 1.25 * t).sin();
                let bass = 0.30 * (2.0 * PI * 65.41 * t).sin()
                    + 0.18 * (2.0 * PI * 130.81 * t).sin();
                let mid_l = 0.14 * (2.0 * PI * 196.00 * t).sin()
                    + 0.12 * (2.0 * PI * 329.63 * t).sin()
                    + 0.09 * (2.0 * PI * 493.88 * t + 0.3).sin();
                let mid_r = 0.14 * (2.0 * PI * 196.45 * t + 0.5).sin()
                    + 0.12 * (2.0 * PI * 329.10 * t + 0.9).sin()
                    + 0.09 * (2.0 * PI * 587.33 * t).sin();
                let shimmer_l = 0.05 * (2.0 * PI * 2637.0 * t).sin()
                    + 0.03 * (2.0 * PI * 5274.0 * t).sin();
                let shimmer_r = 0.05 * (2.0 * PI * 2642.0 * t + 0.8).sin()
                    + 0.03 * (2.0 * PI * 5280.0 * t + 0.4).sin();

                let l = (bass + mid_l * pulse + shimmer_l * pulse) * 0.48;
                let r = (bass + mid_r * pulse + shimmer_r * pulse) * 0.48;
                (l, r)
            }
            TestSignalType::LogSweep => {
                // Smooth 6-second logarithmic sweep from 20 Hz to 18 kHz
                let cycle_sec = 6.0;
                let pos = (t % cycle_sec) / cycle_sec;
                let freq = 20.0 * (18_000.0_f64 / 20.0).powf(pos);
                self.phase = (self.phase + 2.0 * PI * freq / self.sample_rate) % (2.0 * PI);
                let env = if pos < 0.02 {
                    pos / 0.02
                } else if pos > 0.98 {
                    (1.0 - pos) / 0.02
                } else {
                    1.0
                };
                let s = self.phase.sin() * 0.35 * env;
                (s, s)
            }
            TestSignalType::SubBassPulse => {
                // Punchy 55 Hz sub-bass + 110 Hz harmonic kick pulse at 120 BPM (0.5 s period)
                let beat_pos = t % 0.5;
                let env = (-beat_pos * 7.5).exp();
                let pitch = 55.0 + 35.0 * (-beat_pos * 28.0).exp();
                self.phase = (self.phase + 2.0 * PI * pitch / self.sample_rate) % (2.0 * PI);
                let s = (self.phase.sin() + 0.25 * (2.0 * self.phase).sin()) * env * 0.55;
                (s, s)
            }
            TestSignalType::StereoCheck => {
                // 3-second cycle: 1s Left only -> 1s Right only -> 1s Center stereo image
                let seg = ((t % 3.0) as usize).min(2);
                let tone = (2.0 * PI * 440.0 * t).sin() * 0.25
                    + (2.0 * PI * 880.0 * t).sin() * 0.12;
                let pulse = 0.6 + 0.4 * (2.0 * PI * 4.0 * t).sin();
                let sig = tone * pulse;
                match seg {
                    0 => (sig, 0.0),
                    1 => (0.0, sig),
                    _ => (sig * 0.75, sig * 0.75),
                }
            }
        }
    }

    fn next_white_noise(&mut self) -> f64 {
        // Fast xorshift64* PRNG
        let mut x = self.rng_state;
        x ^= x >> 12;
        x ^= x << 25;
        x ^= x >> 27;
        self.rng_state = x;
        let v = x.wrapping_mul(0x2545_F491_4F6C_DD1D);
        // Map to [-1.0, 1.0]
        ((v >> 11) as f64) * (1.0 / ((1_u64 << 52) as f64)) - 1.0
    }
}

/// Paul Kellet's refined 7-stage Voss-McCartney pink noise approximation (-3 dB/octave).
#[inline]
fn filter_pink(b: &mut [f64; 7], white: f64) -> f64 {
    b[0] = 0.99886 * b[0] + white * 0.0555179;
    b[1] = 0.99332 * b[1] + white * 0.0750759;
    b[2] = 0.96900 * b[2] + white * 0.1538520;
    b[3] = 0.86650 * b[3] + white * 0.3104856;
    b[4] = 0.55000 * b[4] + white * 0.5329522;
    b[5] = -0.7616 * b[5] - white * 0.0168980;
    let out = b[0] + b[1] + b[2] + b[3] + b[4] + b[5] + b[6] + white * 0.5362;
    b[6] = white * 0.115926;
    out * 0.25
}
