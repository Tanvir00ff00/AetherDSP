package com.aetherdsp.audio.engine

import android.content.Context
import com.aetherdsp.audio.nativebridge.OutputMode
import com.aetherdsp.audio.nativebridge.RustDspBridge
import com.aetherdsp.audio.nativebridge.SavedUserPreset
import com.aetherdsp.audio.nativebridge.SoundProfile

data class EngineSettings(
    val globalMixEnabled: Boolean = true,
    val sessionTrackingEnabled: Boolean = true,
    val legacyEqMode: Boolean = false,
    /** Processing frame duration in milliseconds (5f = Ultra-Low Latency, 10f = Fast, 20f = High Precision). */
    val frameDurationMs: Float = 10f,
    val liveSpectrumEnabled: Boolean = false,
    val autoSwitchPerDevice: Boolean = true,
    val keepForegroundServiceAlive: Boolean = true,
    val startOnBoot: Boolean = false
)

/**
 * Persists per-output-mode profiles, device-specific Bluetooth/USB profiles,
 * custom named user presets, and engine settings.
 */
class ProfileRepository(context: Context) {
    private val prefs = context.getSharedPreferences("aetherdsp_profiles_v1", Context.MODE_PRIVATE)

    fun loadSettings(): EngineSettings {
        return EngineSettings(
            globalMixEnabled = prefs.getBoolean("set_global_mix", true),
            sessionTrackingEnabled = prefs.getBoolean("set_session_tracking", true),
            legacyEqMode = prefs.getBoolean("set_legacy_eq_mode", false),
            frameDurationMs = prefs.getFloat("set_frame_duration_ms", 10f).coerceIn(5f, 30f),
            liveSpectrumEnabled = prefs.getBoolean("set_live_spectrum", false),
            autoSwitchPerDevice = prefs.getBoolean("set_auto_switch", true),
            keepForegroundServiceAlive = prefs.getBoolean("set_keep_alive", true),
            startOnBoot = prefs.getBoolean("set_boot", false)
        )
    }

    fun saveSettings(settings: EngineSettings) {
        prefs.edit()
            .putBoolean("set_global_mix", settings.globalMixEnabled)
            .putBoolean("set_session_tracking", settings.sessionTrackingEnabled)
            .putBoolean("set_legacy_eq_mode", settings.legacyEqMode)
            .putFloat("set_frame_duration_ms", settings.frameDurationMs)
            .putBoolean("set_live_spectrum", settings.liveSpectrumEnabled)
            .putBoolean("set_auto_switch", settings.autoSwitchPerDevice)
            .putBoolean("set_keep_alive", settings.keepForegroundServiceAlive)
            .putBoolean("set_boot", settings.startOnBoot)
            .apply()
    }

    fun loadProfileForDevice(device: ActiveOutputDevice): SoundProfile {
        val exactJson = prefs.getString("profile_${device.deviceKey}", null)
        if (exactJson != null) {
            RustDspBridge.decodeProfileJson(exactJson)?.let { return it }
        }
        return loadProfileForMode(device.mode)
    }

    fun loadProfileForMode(mode: OutputMode): SoundProfile {
        val modeJson = prefs.getString("profile_mode:${mode.wireName}", null)
        if (modeJson != null) {
            RustDspBridge.decodeProfileJson(modeJson)?.let { return it }
        }
        return RustDspBridge.defaultProfile(mode)
    }

    fun saveProfile(deviceKey: String, profile: SoundProfile) {
        val encoded = RustDspBridge.encodeProfileJson(profile)
        prefs.edit()
            .putString("profile_$deviceKey", encoded)
            .putString("profile_mode:${profile.outputMode.wireName}", encoded)
            .apply()
    }

    fun resetProfileForMode(mode: OutputMode, deviceKey: String): SoundProfile {
        val fresh = RustDspBridge.defaultProfile(mode)
        saveProfile(deviceKey, fresh)
        return fresh
    }

    fun loadUserPresets(): List<SavedUserPreset> {
        val raw = prefs.getString("user_presets_json", null) ?: return emptyList()
        return RustDspBridge.decodeUserPresetsJson(raw)
    }

    fun saveUserPresets(presets: List<SavedUserPreset>) {
        prefs.edit()
            .putString("user_presets_json", RustDspBridge.encodeUserPresetsJson(presets))
            .apply()
    }
}
