package com.aetherdsp.audio.engine

import android.content.Context
import com.aetherdsp.audio.nativebridge.OutputMode
import com.aetherdsp.audio.nativebridge.RustDspBridge
import com.aetherdsp.audio.nativebridge.SoundProfile

data class EngineSettings(
    val globalMixEnabled: Boolean = true,
    val sessionTrackingEnabled: Boolean = true,
    val legacyEqMode: Boolean = false,
    val autoSwitchPerDevice: Boolean = true,
    val keepForegroundServiceAlive: Boolean = true,
    val startOnBoot: Boolean = false
)

/**
 * Persists per-output-mode profiles, device-specific Bluetooth/USB profiles, and engine settings.
 */
class ProfileRepository(context: Context) {
    private val prefs = context.getSharedPreferences("aetherdsp_profiles_v1", Context.MODE_PRIVATE)

    fun loadSettings(): EngineSettings {
        return EngineSettings(
            globalMixEnabled = prefs.getBoolean("set_global_mix", true),
            sessionTrackingEnabled = prefs.getBoolean("set_session_tracking", true),
            legacyEqMode = prefs.getBoolean("set_legacy_eq_mode", false),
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
            .putBoolean("set_auto_switch", settings.autoSwitchPerDevice)
            .putBoolean("set_keep_alive", settings.keepForegroundServiceAlive)
            .putBoolean("set_boot", settings.startOnBoot)
            .apply()
    }

    /**
     * Loads the profile saved for a specific hardware device key (e.g. a particular pair of
     * Bluetooth headphones), falling back to the output mode's saved profile or Rust default.
     */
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

    fun listSavedDeviceKeys(): List<String> {
        return prefs.all.keys
            .filter { it.startsWith("profile_") }
            .map { it.removePrefix("profile_") }
            .sorted()
    }
}
