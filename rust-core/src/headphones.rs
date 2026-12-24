use crate::types::{FilterType, HeadphoneAutoEqSummary, ParametricBand, SoundMode, SoundProfile};

struct HeadphoneEntry {
    id: &'static str,
    brand: &'static str,
    model: &'static str,
    form_factor: &'static str,
    target: &'static str,
    preamp_db: f32,
    /// (FilterType, freq_hz, gain_db, q)
    filters: &'static [(FilterType, f64, f64, f64)],
}

const HEADPHONE_DB: &[HeadphoneEntry] = &[
    HeadphoneEntry {
        id: "sony_wh1000xm5",
        brand: "Sony",
        model: "WH-1000XM5",
        form_factor: "Over-Ear ANC",
        target: "Harman 2018",
        preamp_db: -4.2,
        filters: &[
            (FilterType::LowShelf, 105.0, -3.4, 0.71),
            (FilterType::Peaking, 190.0, -3.2, 0.90),
            (FilterType::Peaking, 580.0, 1.8, 1.40),
            (FilterType::Peaking, 2800.0, 4.2, 1.30),
            (FilterType::Peaking, 5400.0, -2.1, 2.20),
            (FilterType::HighShelf, 10000.0, 2.6, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "sony_wh1000xm4",
        brand: "Sony",
        model: "WH-1000XM4",
        form_factor: "Over-Ear ANC",
        target: "Harman 2018",
        preamp_db: -4.8,
        filters: &[
            (FilterType::LowShelf, 95.0, -3.8, 0.71),
            (FilterType::Peaking, 210.0, -4.1, 0.85),
            (FilterType::Peaking, 1600.0, 2.0, 1.20),
            (FilterType::Peaking, 3100.0, 4.6, 1.40),
            (FilterType::HighShelf, 10500.0, 3.0, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "sony_wf1000xm5",
        brand: "Sony",
        model: "WF-1000XM5",
        form_factor: "TWS Earbuds",
        target: "Harman IE 2019",
        preamp_db: -3.5,
        filters: &[
            (FilterType::LowShelf, 85.0, 1.5, 0.71),
            (FilterType::Peaking, 230.0, -2.6, 1.10),
            (FilterType::Peaking, 3200.0, 3.2, 1.50),
            (FilterType::HighShelf, 9500.0, 2.8, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "apple_airpods_pro_2",
        brand: "Apple",
        model: "AirPods Pro 2",
        form_factor: "TWS ANC",
        target: "Harman IE 2019",
        preamp_db: -2.4,
        filters: &[
            (FilterType::LowShelf, 75.0, 2.1, 0.71),
            (FilterType::Peaking, 280.0, -1.6, 1.20),
            (FilterType::Peaking, 2900.0, 1.5, 1.40),
            (FilterType::Peaking, 6200.0, -1.8, 2.40),
            (FilterType::HighShelf, 11500.0, 1.8, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "samsung_buds2_pro",
        brand: "Samsung",
        model: "Galaxy Buds2 Pro",
        form_factor: "TWS ANC",
        target: "Harman Refined",
        preamp_db: -2.0,
        filters: &[
            (FilterType::LowShelf, 80.0, 1.2, 0.71),
            (FilterType::Peaking, 300.0, 0.8, 1.00),
            (FilterType::Peaking, 4600.0, -2.4, 2.20),
            (FilterType::Peaking, 7800.0, -2.8, 2.80),
        ],
    },
    HeadphoneEntry {
        id: "samsung_buds3_pro",
        brand: "Samsung",
        model: "Galaxy Buds3 Pro",
        form_factor: "TWS ANC",
        target: "Harman IE 2019",
        preamp_db: -2.5,
        filters: &[
            (FilterType::LowShelf, 90.0, -1.2, 0.71),
            (FilterType::Peaking, 250.0, -1.5, 1.10),
            (FilterType::Peaking, 2600.0, 2.2, 1.40),
            (FilterType::Peaking, 6800.0, -2.2, 2.50),
        ],
    },
    HeadphoneEntry {
        id: "oneplus_buds_pro_2",
        brand: "OnePlus",
        model: "Buds Pro 2",
        form_factor: "TWS ANC",
        target: "Harman IE 2019",
        preamp_db: -3.2,
        filters: &[
            (FilterType::LowShelf, 100.0, -3.5, 0.71),
            (FilterType::Peaking, 220.0, -2.0, 1.00),
            (FilterType::Peaking, 1200.0, 2.0, 1.20),
            (FilterType::Peaking, 3000.0, 2.8, 1.50),
            (FilterType::Peaking, 7500.0, -2.5, 2.20),
        ],
    },
    HeadphoneEntry {
        id: "realme_buds_air_5_pro",
        brand: "Realme",
        model: "Buds Air 5 Pro",
        form_factor: "TWS ANC",
        target: "Harman IE 2019",
        preamp_db: -3.0,
        filters: &[
            (FilterType::LowShelf, 95.0, -2.8, 0.71),
            (FilterType::Peaking, 260.0, -1.8, 1.10),
            (FilterType::Peaking, 2700.0, 2.8, 1.30),
            (FilterType::Peaking, 6500.0, -2.4, 2.40),
            (FilterType::HighShelf, 11000.0, 1.5, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "redmi_buds_5_pro",
        brand: "Xiaomi",
        model: "Redmi Buds 5 Pro",
        form_factor: "TWS ANC",
        target: "Harman IE 2019",
        preamp_db: -2.8,
        filters: &[
            (FilterType::LowShelf, 100.0, -2.5, 0.71),
            (FilterType::Peaking, 240.0, -1.9, 1.00),
            (FilterType::Peaking, 2900.0, 2.6, 1.40),
            (FilterType::Peaking, 7200.0, -2.0, 2.20),
        ],
    },
    HeadphoneEntry {
        id: "nothing_ear_2",
        brand: "Nothing",
        model: "Ear (2) / Ear 2024",
        form_factor: "TWS ANC",
        target: "Harman IE 2019",
        preamp_db: -2.8,
        filters: &[
            (FilterType::LowShelf, 90.0, -2.0, 0.71),
            (FilterType::Peaking, 220.0, -1.8, 1.10),
            (FilterType::Peaking, 2800.0, 2.6, 1.40),
            (FilterType::Peaking, 5800.0, -2.2, 2.50),
        ],
    },
    HeadphoneEntry {
        id: "soundcore_q30",
        brand: "Anker Soundcore",
        model: "Life Q30 / Q35",
        form_factor: "Over-Ear ANC",
        target: "Harman 2018",
        preamp_db: -4.5,
        filters: &[
            (FilterType::LowShelf, 110.0, -4.5, 0.71),
            (FilterType::Peaking, 230.0, -3.5, 0.90),
            (FilterType::Peaking, 1400.0, 2.4, 1.10),
            (FilterType::Peaking, 3300.0, 4.2, 1.30),
            (FilterType::HighShelf, 10000.0, 2.0, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "soundcore_q45",
        brand: "Anker Soundcore",
        model: "Space Q45",
        form_factor: "Over-Ear ANC",
        target: "Harman 2018",
        preamp_db: -3.8,
        filters: &[
            (FilterType::LowShelf, 100.0, -2.8, 0.71),
            (FilterType::Peaking, 200.0, -2.2, 1.00),
            (FilterType::Peaking, 1800.0, 3.2, 1.20),
            (FilterType::Peaking, 6800.0, -3.0, 2.40),
        ],
    },
    HeadphoneEntry {
        id: "jbl_tune_720bt",
        brand: "JBL",
        model: "Tune 720BT / 770NC",
        form_factor: "Over-Ear BT",
        target: "Harman 2018",
        preamp_db: -2.2,
        filters: &[
            (FilterType::LowShelf, 85.0, -1.2, 0.71),
            (FilterType::Peaking, 250.0, -1.4, 1.10),
            (FilterType::Peaking, 2600.0, 2.0, 1.30),
            (FilterType::HighShelf, 10000.0, 1.6, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "bose_qc_ultra",
        brand: "Bose",
        model: "QuietComfort Ultra",
        form_factor: "Over-Ear ANC",
        target: "Harman 2018",
        preamp_db: -3.0,
        filters: &[
            (FilterType::LowShelf, 95.0, -2.0, 0.71),
            (FilterType::Peaking, 220.0, -2.1, 1.00),
            (FilterType::Peaking, 2800.0, 2.8, 1.40),
            (FilterType::Peaking, 7000.0, -2.0, 2.20),
        ],
    },
    HeadphoneEntry {
        id: "sennheiser_momentum_4",
        brand: "Sennheiser",
        model: "Momentum 4 Wireless",
        form_factor: "Over-Ear ANC",
        target: "Harman 2018",
        preamp_db: -3.2,
        filters: &[
            (FilterType::LowShelf, 95.0, -3.2, 0.71),
            (FilterType::Peaking, 210.0, -2.0, 1.00),
            (FilterType::Peaking, 2600.0, 3.0, 1.30),
            (FilterType::HighShelf, 10500.0, 1.5, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "sennheiser_hd600",
        brand: "Sennheiser",
        model: "HD 600 / HD 650",
        form_factor: "Open-Back Wired",
        target: "Harman 2018",
        preamp_db: -5.5,
        filters: &[
            (FilterType::LowShelf, 95.0, 5.5, 0.71),
            (FilterType::Peaking, 220.0, -1.5, 1.00),
            (FilterType::Peaking, 3400.0, -2.2, 1.80),
            (FilterType::HighShelf, 10000.0, 2.0, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "ath_m50x",
        brand: "Audio-Technica",
        model: "ATH-M50x",
        form_factor: "Studio Wired",
        target: "Harman 2018",
        preamp_db: -3.5,
        filters: &[
            (FilterType::LowShelf, 85.0, -1.8, 0.71),
            (FilterType::Peaking, 190.0, -3.0, 1.10),
            (FilterType::Peaking, 2400.0, 3.2, 1.40),
            (FilterType::Peaking, 4400.0, -2.8, 2.20),
            (FilterType::HighShelf, 10000.0, 1.8, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "moondrop_chu_2",
        brand: "Moondrop",
        model: "Chu II",
        form_factor: "Wired IEM",
        target: "Harman IE 2019",
        preamp_db: -2.0,
        filters: &[
            (FilterType::LowShelf, 70.0, 1.8, 0.71),
            (FilterType::Peaking, 240.0, -1.0, 1.10),
            (FilterType::Peaking, 4800.0, -1.8, 2.40),
            (FilterType::HighShelf, 11000.0, 1.5, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "kz_zsn_pro_x",
        brand: "KZ",
        model: "ZSN Pro X / EDX Pro",
        form_factor: "Wired IEM",
        target: "Smooth Harman",
        preamp_db: -3.0,
        filters: &[
            (FilterType::LowShelf, 90.0, -1.5, 0.71),
            (FilterType::Peaking, 500.0, 2.2, 1.00),
            (FilterType::Peaking, 2600.0, -3.5, 1.80),
            (FilterType::Peaking, 5200.0, -4.8, 2.20),
            (FilterType::Peaking, 8200.0, -4.0, 2.60),
        ],
    },
    HeadphoneEntry {
        id: "kz_castor_bass",
        brand: "KZ",
        model: "Castor (Improved Bass)",
        form_factor: "Wired IEM",
        target: "Balanced Harman",
        preamp_db: -2.5,
        filters: &[
            (FilterType::LowShelf, 105.0, -2.4, 0.71),
            (FilterType::Peaking, 230.0, -1.6, 1.10),
            (FilterType::Peaking, 2800.0, 2.2, 1.40),
            (FilterType::Peaking, 6500.0, -2.5, 2.40),
        ],
    },
    HeadphoneEntry {
        id: "generic_bright_iem",
        brand: "Universal",
        model: "Tame Harsh / Bright Earbuds",
        form_factor: "Any Earbuds",
        target: "Warm Smooth",
        preamp_db: -2.0,
        filters: &[
            (FilterType::LowShelf, 90.0, 2.5, 0.71),
            (FilterType::Peaking, 3500.0, -2.2, 1.40),
            (FilterType::Peaking, 6500.0, -4.2, 2.00),
            (FilterType::HighShelf, 10000.0, -2.0, 0.71),
        ],
    },
    HeadphoneEntry {
        id: "generic_muddy_bt",
        brand: "Universal",
        model: "Clean Up Muddy / Boomy BT",
        form_factor: "Any Bluetooth",
        target: "Clear Hi-Fi",
        preamp_db: -3.5,
        filters: &[
            (FilterType::LowShelf, 65.0, 2.0, 0.71),
            (FilterType::Peaking, 220.0, -4.5, 0.90),
            (FilterType::Peaking, 2900.0, 3.2, 1.20),
            (FilterType::HighShelf, 9500.0, 2.8, 0.71),
        ],
    },
];

pub fn list_headphone_models() -> Vec<HeadphoneAutoEqSummary> {
    HEADPHONE_DB
        .iter()
        .map(|h| HeadphoneAutoEqSummary {
            id: h.id.to_string(),
            brand: h.brand.to_string(),
            model: h.model.to_string(),
            form_factor: h.form_factor.to_string(),
            target: h.target.to_string(),
        })
        .collect()
}

pub fn apply_headphone_model(profile: &mut SoundProfile, model_id: &str) -> bool {
    let Some(entry) = HEADPHONE_DB.iter().find(|h| h.id == model_id) else {
        return false;
    };

    profile.headphone_model_id = Some(entry.id.to_string());
    profile.parametric_eq_enabled = true;
    profile.preamp_db = entry.preamp_db;
    profile.parametric_bands = entry
        .filters
        .iter()
        .enumerate()
        .map(|(i, &(ft, freq, gain, q))| ParametricBand {
            id: (i + 1) as u32,
            enabled: true,
            filter_type: ft,
            frequency: freq,
            gain_db: gain,
            q,
        })
        .collect();
    profile.sound_mode = SoundMode::Custom;
    true
}
