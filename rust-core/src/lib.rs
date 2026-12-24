pub mod autoeq;
pub mod biquad;
pub mod compiler;
pub mod dsp_pipeline;
pub mod presets;
pub mod test_lab;
pub mod types;

use std::sync::{Mutex, OnceLock};

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jshortArray, jstring};
use jni::JNIEnv;

use crate::autoeq::{export_autoeq_text, parse_autoeq_text};
use crate::compiler::{compile_android_plan, evaluate_curve};
use crate::presets::{apply_eq_preset, apply_sound_mode, default_profile_for_output, list_eq_presets};
use crate::test_lab::AcousticTestLab;
use crate::types::{OutputMode, SoundMode, SoundProfile, TestSignalType};

static TEST_LAB: OnceLock<Mutex<AcousticTestLab>> = OnceLock::new();

fn lab() -> &'static Mutex<AcousticTestLab> {
    TEST_LAB.get_or_init(|| Mutex::new(AcousticTestLab::new(48_000.0)))
}

fn to_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    env.new_string(s)
        .map(|js| js.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

fn from_jstring(env: &mut JNIEnv, input: &JString) -> Option<String> {
    env.get_string(input).ok().map(|s| s.into())
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeGetEngineInfo(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let info = serde_json::json!({
        "engine": "AetherDSP Rust Core",
        "version": env!("CARGO_PKG_VERSION"),
        "precision": "64-bit IEEE-754 Biquad Cascade",
        "pre_eq_resolution_bands": 31,
        "mbc_bands": 4
    });
    to_jstring(&mut env, &info.to_string())
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeDefaultProfileJson(
    mut env: JNIEnv,
    _class: JClass,
    output_mode: JString,
) -> jstring {
    let mode_str = from_jstring(&mut env, &output_mode).unwrap_or_else(|| "speaker".into());
    let mode: OutputMode =
        serde_json::from_str(&format!("\"{}\"", mode_str)).unwrap_or(OutputMode::Speaker);
    let profile = default_profile_for_output(mode);
    let json = serde_json::to_string(&profile).unwrap_or_else(|_| "{}".into());
    to_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeApplySoundModeJson(
    mut env: JNIEnv,
    _class: JClass,
    profile_json: JString,
    sound_mode: JString,
) -> jstring {
    let p_str = from_jstring(&mut env, &profile_json).unwrap_or_default();
    let m_str = from_jstring(&mut env, &sound_mode).unwrap_or_else(|| "dynamic".into());
    let mut profile: SoundProfile =
        serde_json::from_str(&p_str).unwrap_or_else(|_| default_profile_for_output(OutputMode::Speaker));
    let mode: SoundMode =
        serde_json::from_str(&format!("\"{}\"", m_str)).unwrap_or(SoundMode::Dynamic);

    apply_sound_mode(&mut profile, mode);
    let json = serde_json::to_string(&profile).unwrap_or_else(|_| "{}".into());
    to_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeListEqPresetsJson(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let presets = list_eq_presets();
    let json = serde_json::to_string(&presets).unwrap_or_else(|_| "[]".into());
    to_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeApplyEqPresetJson(
    mut env: JNIEnv,
    _class: JClass,
    profile_json: JString,
    preset_id: JString,
) -> jstring {
    let p_str = from_jstring(&mut env, &profile_json).unwrap_or_default();
    let id_str = from_jstring(&mut env, &preset_id).unwrap_or_default();
    let mut profile: SoundProfile =
        serde_json::from_str(&p_str).unwrap_or_else(|_| default_profile_for_output(OutputMode::Speaker));

    apply_eq_preset(&mut profile, &id_str);
    let json = serde_json::to_string(&profile).unwrap_or_else(|_| "{}".into());
    to_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeCompileAndroidPlanJson(
    mut env: JNIEnv,
    _class: JClass,
    profile_json: JString,
) -> jstring {
    let p_str = from_jstring(&mut env, &profile_json).unwrap_or_default();
    let profile: SoundProfile =
        serde_json::from_str(&p_str).unwrap_or_else(|_| default_profile_for_output(OutputMode::Speaker));

    // Also keep the Rust real-time test lab pipeline synchronized!
    if let Ok(mut guard) = lab().lock() {
        guard.update_profile(&profile);
    }

    let plan = compile_android_plan(&profile);
    let json = serde_json::to_string(&plan).unwrap_or_else(|_| "{}".into());
    to_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeEvaluateCurveJson(
    mut env: JNIEnv,
    _class: JClass,
    profile_json: JString,
    num_points: jint,
) -> jstring {
    let p_str = from_jstring(&mut env, &profile_json).unwrap_or_default();
    let profile: SoundProfile =
        serde_json::from_str(&p_str).unwrap_or_else(|_| default_profile_for_output(OutputMode::Speaker));
    let analysis = evaluate_curve(&profile, num_points.max(32) as usize);
    let json = serde_json::to_string(&analysis).unwrap_or_else(|_| "{}".into());
    to_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeParseAutoEqJson(
    mut env: JNIEnv,
    _class: JClass,
    raw_text: JString,
) -> jstring {
    let text = from_jstring(&mut env, &raw_text).unwrap_or_default();
    let result = parse_autoeq_text(&text);
    let json = serde_json::to_string(&result).unwrap_or_else(|_| "{}".into());
    to_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeExportAutoEqText(
    mut env: JNIEnv,
    _class: JClass,
    profile_json: JString,
) -> jstring {
    let p_str = from_jstring(&mut env, &profile_json).unwrap_or_default();
    let profile: SoundProfile =
        serde_json::from_str(&p_str).unwrap_or_else(|_| default_profile_for_output(OutputMode::Speaker));
    let text = export_autoeq_text(&profile);
    to_jstring(&mut env, &text)
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeConfigureTestLab(
    mut env: JNIEnv,
    _class: JClass,
    signal_type: JString,
    bypass_dsp: jboolean,
    profile_json: JString,
) {
    let sig_str = from_jstring(&mut env, &signal_type).unwrap_or_else(|| "warm_chord".into());
    let sig: TestSignalType =
        serde_json::from_str(&format!("\"{}\"", sig_str)).unwrap_or(TestSignalType::WarmChord);
    let p_str = from_jstring(&mut env, &profile_json).unwrap_or_default();

    if let Ok(mut guard) = lab().lock() {
        guard.set_signal_type(sig);
        guard.set_bypass(bypass_dsp != 0);
        if let Ok(profile) = serde_json::from_str::<SoundProfile>(&p_str) {
            guard.update_profile(&profile);
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_aetherdsp_audio_nativebridge_RustDspBridge_nativeRenderTestLabPcm16(
    env: JNIEnv,
    _class: JClass,
    num_frames: jint,
) -> jshortArray {
    let frames = num_frames.clamp(64, 16384) as usize;
    let pcm = if let Ok(mut guard) = lab().lock() {
        guard.render_pcm16(frames)
    } else {
        vec![0_i16; frames * 2]
    };

    match env.new_short_array(pcm.len() as i32) {
        Ok(arr) => {
            let _ = env.set_short_array_region(&arr, 0, &pcm);
            arr.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::biquad::BiquadCoeffs;
    use crate::dsp_pipeline::DspPipeline;
    use crate::types::{FilterType, ParametricBand};

    #[test]
    fn peaking_biquad_hits_exact_center_gain() {
        let coeffs = BiquadCoeffs::design(FilterType::Peaking, 48_000.0, 1000.0, 6.0, 1.414);
        let mag = coeffs.magnitude_db(1000.0, 48_000.0);
        assert!((mag - 6.0).abs() < 0.05, "Expected ~6.0 dB, got {mag}");
        let far_mag = coeffs.magnitude_db(20.0, 48_000.0);
        assert!(far_mag.abs() < 0.1, "Expected ~0.0 dB far from center, got {far_mag}");
    }

    #[test]
    fn compiler_generates_strictly_ascending_31_bands_and_auto_preamp() {
        let mut profile = default_profile_for_output(OutputMode::Bluetooth);
        profile.auto_preamp = true;
        profile.parametric_bands = vec![ParametricBand {
            id: 1,
            enabled: true,
            filter_type: FilterType::Peaking,
            frequency: 1000.0,
            gain_db: 8.0,
            q: 1.0,
        }];
        profile.graphic_gains_db = [0.0; 10];
        profile.deep_bass_db = 0.0;
        profile.vocal_clarity_db = 0.0;

        let plan = compile_android_plan(&profile);
        assert_eq!(plan.pre_eq_bands.len(), 31);
        assert_eq!(plan.post_eq_bands.len(), 10);
        for pair in plan.pre_eq_bands.windows(2) {
            assert!(pair[1].cutoff_hz > pair[0].cutoff_hz);
        }
        assert!(plan.auto_preamp_offset_db <= -7.5, "Auto-preamp should offset peak boost");
    }

    #[test]
    fn channel_balance_attenuates_opposite_channel() {
        let mut profile = default_profile_for_output(OutputMode::WiredHeadphones);
        profile.auto_preamp = false;
        profile.preamp_db = 0.0;
        profile.volume_boost_db = 0.0;
        profile.channel_balance = 0.5; // Pan right -> attenuate left

        let plan = compile_android_plan(&profile);
        assert!(plan.left_input_gain_db < plan.right_input_gain_db - 10.0);
    }

    #[test]
    fn autoeq_parses_parametric_and_graphic_formats() {
        let text = r#"
            # Sony WH-1000XM5 AutoEQ
            Preamp: -6.2 dB
            Filter 1: ON LSC Fc 105 Hz Gain 4.5 dB Q 0.71
            Filter 2: ON PK Fc 250 Hz Gain -3.8 dB Q 1.15
            Filter 3: OFF HSC Fc 10000 Hz Gain 2.0 dB Q 0.70
        "#;
        let res = parse_autoeq_text(text);
        assert!(res.success);
        assert_eq!(res.preamp_db, Some(-6.2));
        assert_eq!(res.bands.len(), 3);
        assert_eq!(res.bands[0].filter_type, FilterType::LowShelf);
        assert!(!res.bands[2].enabled);

        let graphic = "GraphicEQ: 25 -2.0; 63 3.5; 1000 1.2; 8000 -1.5";
        let gres = parse_autoeq_text(graphic);
        assert!(gres.success);
        assert_eq!(gres.bands.len(), 4);
    }

    #[test]
    fn speaker_protection_attenuates_subsonic_rumble() {
        let mut profile = default_profile_for_output(OutputMode::Speaker);
        profile.speaker_protection = true;
        profile.graphic_gains_db = [0.0; 10];
        profile.parametric_bands.clear();
        profile.deep_bass_db = 0.0;
        profile.vocal_clarity_db = 0.0;
        profile.tube_warmth = 0.0;
        profile.sub_bass_exciter = 0.0;

        let curve = evaluate_curve(&profile, 128);
        let at_20hz = curve.points.first().unwrap().magnitude_db;
        assert!(at_20hz < -12.0, "Speaker HPF should attenuate 20 Hz, got {at_20hz} dB");
    }

    #[test]
    fn test_lab_and_pipeline_produce_bounded_clean_audio() {
        let mut lab = AcousticTestLab::new(48_000.0);
        let mut profile = default_profile_for_output(OutputMode::Bluetooth);
        apply_sound_mode(&mut profile, SoundMode::MaxLoudness);
        lab.update_profile(&profile);

        for signal in [
            TestSignalType::WarmChord,
            TestSignalType::PinkNoise,
            TestSignalType::LogSweep,
            TestSignalType::SubBassPulse,
            TestSignalType::StereoCheck,
        ] {
            lab.set_signal_type(signal);
            let samples = lab.render_pcm16(1024);
            assert_eq!(samples.len(), 2048);
            let max_abs = samples.iter().map(|s| s.unsigned_abs()).max().unwrap_or(0);
            assert!(max_abs > 100, "Signal {signal:?} should not be silent");
            assert!(max_abs <= 32760, "Limiter must prevent clipping");
        }

        // Direct pipeline check
        let mut pipe = DspPipeline::new(48_000.0);
        pipe.update_profile(&profile);
        let mut buf = vec![0.5_f32; 256];
        pipe.process_interleaved_f32(&mut buf);
        assert!(buf.iter().all(|x| x.is_finite() && x.abs() <= 1.0));
    }
}
