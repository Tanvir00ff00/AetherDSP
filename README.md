# AetherDSP — System-Wide Android Sound Tuning Engine (Rust + Jetpack Compose)

[![Auto Build Latest APK](https://github.com/Tanvir00ff00/AetherDSP/actions/workflows/build-apk.yml/badge.svg)](https://github.com/Tanvir00ff00/AetherDSP/actions/workflows/build-apk.yml)

> **Download Latest Auto-Built APK**: Every push to `main` automatically runs Rust + Android unit tests, cross-compiles all 3 native Rust ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`), builds the APKs, and publishes them to the rolling **[Latest Release](https://github.com/Tanvir00ff00/AetherDSP/releases/tag/latest)**.

AetherDSP is a powerful, clean, non-root Android system-wide audio tuning application combining a **native 64-bit Rust DSP core** (`libaether_dsp.so`) with a **Material 3 Jetpack Compose** interface.

## Core Capabilities

### 1. Zero-Lag System-Wide Audio Engine (All Apps, All Output Modes)
- **120 FPS Zero-Lag Conflated Pipeline**: Sliders update UI state instantaneously while a dedicated `Channel.CONFLATED` background DSP worker sends minimal diff-based incremental Binder IPC updates to `AudioFlinger` (with configurable **5ms / 10ms / 20ms** low-latency `setPreferredFrameDuration`).
- **Android 15/16 AIDL-Safe 31-Band Unified Pre-EQ**: Folds Graphic EQ, Parametric EQ, Quick Tone, Vocal/Instrumental Sculptor, De-Harshness, and Studio Master into 31 unified bands (`<= 32` AIDL cap) + 4-band MBC + Soft-Knee Limiter.
- **Deep Android Integration**:
  - **Quick Settings Tile (`AetherTileService`)** with 1-tap `StatusBarManager.requestAddTileService()` pinning & live mode/device subtitle.
  - **Home Screen App Shortcuts** (`Toggle Sound`, `Cinema Atmos`, `Vocal Boost`, `Max Loudness`).
  - **Dynamic `RECEIVER_EXPORTED` Session Listener** + `ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL` + optional **Poweramp/Wavelet-style `DUMP` Enhanced Session Scanner** for Chrome, TikTok, Instagram, and YouTube.
  - **Live 24-Band FFT Audio Spectrum Visualizer** (`android.media.audiofx.Visualizer`).

### 2. Signature v2.0 Acoustic & Mastering Features
- **Studio Master Reference (True Original Sound)**: Clears consumer mid-bass mud (210 Hz), smooths fatiguing ear-canal resonance spikes (3.8 kHz & 6.8 kHz), recovers studio micro-detail air (13.5 kHz), disables artificial coloration/compression, and engages natural nearfield crossfeed for zero listening fatigue.
- **Vocal & Background Music / Instrumental Mixer**: Independent **Vocal Level** & **Background Music / Instrumental Level** sliders (`-12 dB` to `+12 dB`), plus 1-tap modes (`Balanced`, `Vocal Boost`, `Voice Only`, `Instrumental`, and bass-preserving Mid-Side `Karaoke Cut`).
- **Built-in 22-Model Headphone AutoEQ Database**: 1-tap studio-measured correction curves for Sony WH/WF-1000XM5/XM4, AirPods Pro 2, Galaxy Buds2/3 Pro, OnePlus, Realme, Redmi, Nothing, Soundcore, JBL, Bose, Sennheiser, ATH-M50x, Moondrop, and KZ.
- **De-Esser / Harshness Smoother**, **Late-Night Whisper Mode**, **Power Volume Maximizer (+18 dB)**, and **Custom Named User Presets**.

### 3. Automatic Per-Device Profile Switching
Monitors hardware output changes in real time via `AudioDeviceCallback`:
- **Wireless Bluetooth** (remembers separate profiles per Bluetooth device name!)
- **Wired Headphones / Aux**
- **USB-C Audio DACs**
- **Built-in Phone Speaker** (includes sub-72 Hz anti-rattle speaker protection)

### 3. Native 64-Bit Rust DSP Core (`rust-core/`)
- **64-bit IEEE-754 RBJ Biquad Filter Engine** (`Peaking`, `LowShelf`, `HighShelf`, `LowPass`, `HighPass`, `Notch`, `BandPass`)
- **Live 20 Hz – 20 kHz Complex Frequency Response Evaluator** for smooth real-time curve plotting
- **Auto-Preamp Anti-Clipping Solver** calculating exact peak headroom across the spectrum
- **AutoEQ / Equalizer APO (`.txt`) Parser & Exporter** (supports both `ParametricEQ` and `GraphicEQ` files)
- **Real-Time Rust 64-bit Stereo DSP Pipeline & Acoustic Test Lab** (synthesizes Studio Chord, Pink Noise, 55 Hz Sub-Bass Kick, 20–18 kHz Log Sweep, and L/R Stereo Check with instant A/B Bypass!)

### 4. Easy & Clean Material 3 UI
- **Tune (Home)**: Power Volume Maximizer (+18 dB + Dolby-style Volume Leveler), 1-tap Atmos-inspired Sound Modes (`Dynamic`, `Music`, `Cinema`, `Gaming`, `Vocal`, `Max Loud`, `Studio`), and Quick Tone Trio (`Deep Bass`, `Vocal Clarity`, `3D Surround Stage`).
- **EQ**: Live Rust frequency graph, 10-Band Graphic EQ, unlimited Pro Parametric EQ, Signature Presets, and AutoEQ `.txt` import.
- **Spatial**: 3D Surround Virtualizer, Mid-Side Stereo Width, Bauer Headphone Crossfeed, Acoustic Space Reverb, Sub-Bass Harmonic Exciter, Analog Tube Warmth, L/R Channel Balance, 4-Band MBC, and Soft-Knee Limiter.
- **Devices**: Auto-switch device profile manager, Rust 64-bit Acoustic Test Lab, system engine toggles, and JSON backup/restore.

## Build Instructions

### Prerequisites
- Rust toolchain with Android targets (`aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`)
- Android SDK (API 35) & Android NDK
- JDK 17+ & Gradle 8.8+

### 1. Build Native Rust Libraries
```bash
./scripts/build-rust-android.sh
```
This compiles release `.so` binaries for `arm64-v8a`, `armeabi-v7a`, and `x86_64` into `app/src/main/jniLibs/`.

### 2. Build Android Debug APK
```bash
gradle assembleDebug
```
The installable APK is generated at:
`app/build/outputs/apk/debug/app-debug.apk`

### 3. Run Tests
```bash
# Rust DSP core unit tests
cd rust-core && cargo test

# Android JVM unit tests
gradle testDebugUnitTest
```
