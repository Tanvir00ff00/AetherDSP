# AetherDSP — System-Wide Android Sound Tuning Engine (Rust + Jetpack Compose)

[![Auto Build Latest APK](https://github.com/Tanvir00ff00/AetherDSP/actions/workflows/build-apk.yml/badge.svg)](https://github.com/Tanvir00ff00/AetherDSP/actions/workflows/build-apk.yml)

> **Download Latest Auto-Built APK**: Every push to `main` automatically runs Rust + Android unit tests, cross-compiles all 3 native Rust ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`), builds the APKs, and publishes them to the rolling **[Latest Release](https://github.com/Tanvir00ff00/AetherDSP/releases/tag/latest)**.

AetherDSP is a powerful, clean, non-root Android system-wide audio tuning application combining a **native 64-bit Rust DSP core** (`libaether_dsp.so`) with a **Material 3 Jetpack Compose** interface.

## Core Capabilities

### 1. System-Wide Audio Processing (All Apps, All Output Modes)
- **Global Output Mix (`audioSessionId = 0`)**: Applies tuning across the entire Android media stream (YouTube, Chrome, TikTok, Games, Spotify, etc.).
- **Active App Session Tracking**: Automatically hooks into individual media player audio sessions via `ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` / `ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION` (Spotify, YouTube Music, Poweramp, VLC, etc.).
- **Android `DynamicsProcessing` Pipeline (API 28+)**:
  - Independent stereo channel Input Gain & L/R Balance
  - **31-band** high-resolution Pre-EQ (compiled in Rust from your Graphic + Parametric EQ)
  - **4-band Multi-Band Compressor (MBC)** (Sub/Bass, Low-Mid, Vocals/High-Mid, Air/Treble)
  - **10-band** Post-EQ (Quick Tone macro controls + Analog tilt + Speaker protection)
  - **Soft-Knee Master Limiter** to prevent clipping at high loudness
- **Hardware & HAL Audio Effects**: `LoudnessEnhancer` (up to +18 dB safe Volume Maximizer), `BassBoost`, `Virtualizer` (3D Spatial Stage), and `PresetReverb`.

### 2. Automatic Per-Device Profile Switching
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
