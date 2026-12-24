use serde::{Deserialize, Serialize};

use crate::types::{FilterType, ParametricBand, SoundProfile};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AutoEqImportResult {
    pub success: bool,
    pub message: String,
    pub preamp_db: Option<f32>,
    pub bands: Vec<ParametricBand>,
}

/// Parses AutoEQ / Equalizer APO `.txt` filter specifications (both ParametricEQ and GraphicEQ).
///
/// Supported formats:
/// - `Preamp: -4.2 dB`
/// - `Filter 1: ON PK Fc 105 Hz Gain 3.2 dB Q 0.71`
/// - `Filter 2: ON LSC Fc 105 Hz Gain 4.0 dB Q 0.71`
/// - `Filter 3: ON HSC Fc 10000 Hz Gain -2.1 dB Q 0.70`
/// - `GraphicEQ: 25 -1.2; 40 0.5; 63 2.1; ...`
pub fn parse_autoeq_text(input: &str) -> AutoEqImportResult {
    let mut preamp_db: Option<f32> = None;
    let mut bands: Vec<ParametricBand> = Vec::new();
    let mut next_id: u32 = 1;

    for raw_line in input.lines() {
        let line = raw_line.trim();
        if line.is_empty() || line.starts_with('#') || line.starts_with("//") {
            continue;
        }

        // Parse Preamp line
        if let Some(rest) = strip_prefix_ci(line, "preamp:") {
            let token = rest.split_whitespace().next().unwrap_or("");
            if let Ok(val) = token.parse::<f32>() {
                preamp_db = Some(val.clamp(-15.0, 15.0));
            }
            continue;
        }

        // Parse GraphicEQ single-line format: GraphicEQ: freq gain; freq gain; ...
        if let Some(rest) = strip_prefix_ci(line, "graphiceq:") {
            for pair in rest.split(';') {
                let parts: Vec<&str> = pair.split_whitespace().collect();
                if parts.len() >= 2 {
                    if let (Ok(freq), Ok(gain)) = (parts[0].parse::<f64>(), parts[1].parse::<f64>())
                    {
                        if (20.0..=20000.0).contains(&freq) && gain.abs() > 0.05 {
                            bands.push(ParametricBand {
                                id: next_id,
                                enabled: true,
                                filter_type: FilterType::Peaking,
                                frequency: freq,
                                gain_db: gain.clamp(-24.0, 24.0),
                                q: 4.3, // Narrow 1/3-octave approximation for dense GraphicEQ points
                            });
                            next_id += 1;
                        }
                    }
                }
            }
            continue;
        }

        // Parse Equalizer APO Filter line
        if strip_prefix_ci(line, "filter").is_some() {
            if let Some(colon_idx) = line.find(':') {
                let tokens: Vec<&str> = line[colon_idx + 1..].split_whitespace().collect();
                if let Some(band) = parse_filter_tokens(&tokens, next_id) {
                    bands.push(band);
                    next_id += 1;
                }
            }
        }
    }

    if bands.is_empty() && preamp_db.is_none() {
        AutoEqImportResult {
            success: false,
            message: "No valid AutoEQ or Equalizer APO filters found. Expected lines like: Filter 1: ON PK Fc 105 Hz Gain 3.2 dB Q 0.71".into(),
            preamp_db: None,
            bands: vec![],
        }
    } else {
        AutoEqImportResult {
            success: true,
            message: format!(
                "Imported {} parametric band{} successfully.",
                bands.len(),
                if bands.len() == 1 { "" } else { "s" }
            ),
            preamp_db,
            bands,
        }
    }
}

fn parse_filter_tokens(tokens: &[&str], id: u32) -> Option<ParametricBand> {
    if tokens.len() < 4 {
        return None;
    }

    let mut idx = 0;
    let enabled = match tokens[idx].to_ascii_uppercase().as_str() {
        "ON" => {
            idx += 1;
            true
        }
        "OFF" => {
            idx += 1;
            false
        }
        _ => true,
    };

    if idx >= tokens.len() {
        return None;
    }

    let filter_type = match tokens[idx].to_ascii_uppercase().as_str() {
        "PK" | "PEQ" | "PEAKING" => FilterType::Peaking,
        "LS" | "LSC" | "LSQ" | "LOWSHELF" => FilterType::LowShelf,
        "HS" | "HSC" | "HSQ" | "HIGHSHELF" => FilterType::HighShelf,
        "LP" | "LPQ" | "LOWPASS" => FilterType::LowPass,
        "HP" | "HPQ" | "HIGHPASS" => FilterType::HighPass,
        "NO" | "NOTCH" => FilterType::Notch,
        "BP" | "BANDPASS" => FilterType::BandPass,
        _ => return None,
    };
    idx += 1;

    let mut frequency: Option<f64> = None;
    let mut gain_db: f64 = 0.0;
    let mut q: f64 = 0.71;

    while idx < tokens.len() {
        let key = tokens[idx].to_ascii_uppercase();
        match key.as_str() {
            "FC" => {
                if idx + 1 < tokens.len() {
                    if let Ok(f) = tokens[idx + 1].parse::<f64>() {
                        frequency = Some(f.clamp(20.0, 20000.0));
                    }
                    idx += 2;
                    continue;
                }
            }
            "GAIN" => {
                if idx + 1 < tokens.len() {
                    if let Ok(g) = tokens[idx + 1].parse::<f64>() {
                        gain_db = g.clamp(-24.0, 24.0);
                    }
                    idx += 2;
                    continue;
                }
            }
            "Q" => {
                if idx + 1 < tokens.len() {
                    if let Ok(qv) = tokens[idx + 1].parse::<f64>() {
                        q = qv.clamp(0.1, 18.0);
                    }
                    idx += 2;
                    continue;
                }
            }
            _ => {}
        }
        idx += 1;
    }

    let freq = frequency?;
    Some(ParametricBand {
        id,
        enabled,
        filter_type,
        frequency: freq,
        gain_db,
        q,
    })
}

/// Exports a `SoundProfile`'s parametric EQ bands as standard Equalizer APO / AutoEQ text.
pub fn export_autoeq_text(profile: &SoundProfile) -> String {
    let mut out = String::new();
    out.push_str(&format!("# AetherDSP Profile: {}\n", profile.name));
    out.push_str(&format!("Preamp: {:.2} dB\n", profile.preamp_db));

    for (i, band) in profile.parametric_bands.iter().enumerate() {
        let state = if band.enabled { "ON" } else { "OFF" };
        let kind = match band.filter_type {
            FilterType::Peaking => "PK",
            FilterType::LowShelf => "LSC",
            FilterType::HighShelf => "HSC",
            FilterType::LowPass => "LPQ",
            FilterType::HighPass => "HPQ",
            FilterType::Notch => "NO",
            FilterType::BandPass => "BP",
        };
        out.push_str(&format!(
            "Filter {}: {} {} Fc {:.1} Hz Gain {:.2} dB Q {:.2}\n",
            i + 1,
            state,
            kind,
            band.frequency,
            band.gain_db,
            band.q
        ));
    }

    out
}

fn strip_prefix_ci<'a>(s: &'a str, prefix_lower: &str) -> Option<&'a str> {
    if s.len() >= prefix_lower.len() && s[..prefix_lower.len()].eq_ignore_ascii_case(prefix_lower) {
        Some(&s[prefix_lower.len()..])
    } else {
        None
    }
}
