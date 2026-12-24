package com.aetherdsp.audio.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.aetherdsp.audio.AetherApp
import com.aetherdsp.audio.engine.AcousticLabState
import com.aetherdsp.audio.engine.ActiveOutputDevice
import com.aetherdsp.audio.engine.EngineRuntimeStatus
import com.aetherdsp.audio.engine.EngineSettings
import com.aetherdsp.audio.nativebridge.AutoEqImportResult
import com.aetherdsp.audio.nativebridge.CompiledAndroidEnginePlan
import com.aetherdsp.audio.nativebridge.CurveAnalysis
import com.aetherdsp.audio.nativebridge.EngineInfo
import com.aetherdsp.audio.nativebridge.EqPresetSummary
import com.aetherdsp.audio.nativebridge.HeadphoneAutoEqSummary
import com.aetherdsp.audio.nativebridge.OutputMode
import com.aetherdsp.audio.nativebridge.ParametricBand
import com.aetherdsp.audio.nativebridge.SavedUserPreset
import com.aetherdsp.audio.nativebridge.SoundMode
import com.aetherdsp.audio.nativebridge.SoundProfile
import com.aetherdsp.audio.nativebridge.TestSignalType
import com.aetherdsp.audio.nativebridge.VocalFocusMode
import kotlinx.coroutines.flow.StateFlow

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val engine = (application as AetherApp).engine

    val activeProfile: StateFlow<SoundProfile> = engine.activeProfile
    val activeDevice: StateFlow<ActiveOutputDevice> = engine.activeDevice
    val curveAnalysis: StateFlow<CurveAnalysis> = engine.curveAnalysis
    val compiledPlan: StateFlow<CompiledAndroidEnginePlan> = engine.compiledPlan
    val runtimeStatus: StateFlow<EngineRuntimeStatus> = engine.runtimeStatus
    val settings: StateFlow<EngineSettings> = engine.settings
    val labState: StateFlow<AcousticLabState> = engine.labState
    val userPresets: StateFlow<List<SavedUserPreset>> = engine.userPresets
    val spectrumBars: StateFlow<List<Float>> = engine.spectrumBars

    val engineInfo: EngineInfo = engine.engineInfo
    val eqPresets: List<EqPresetSummary> = engine.eqPresets
    val headphoneModels: List<HeadphoneAutoEqSummary> = engine.headphoneModels

    fun toggleMasterPower() = engine.toggleMasterPower()

    fun applySoundMode(mode: SoundMode) = engine.applySoundMode(mode)

    fun setVocalFocusMode(mode: VocalFocusMode) {
        engine.updateProfile(markCustom = true) { it.copy(vocalFocusMode = mode) }
    }

    fun applyEqPreset(presetId: String) = engine.applyEqPreset(presetId)

    fun applyHeadphoneModel(modelId: String) = engine.applyHeadphoneModel(modelId)

    fun saveUserPreset(name: String) = engine.saveCurrentAsUserPreset(name)

    fun applyUserPreset(preset: SavedUserPreset) = engine.applyUserPreset(preset)

    fun deleteUserPreset(id: String) = engine.deleteUserPreset(id)

    fun updateProfile(markCustom: Boolean = true, transform: (SoundProfile) -> SoundProfile) {
        engine.updateProfile(markCustom = markCustom, transform = transform)
    }

    fun updateGraphicBand(index: Int, gainDb: Float) {
        engine.updateProfile(markCustom = true) { p ->
            val next = p.graphicGainsDb.toMutableList()
            while (next.size < 10) next.add(0f)
            if (index in 0..9) next[index] = gainDb
            p.copy(graphicEqEnabled = true, graphicGainsDb = next)
        }
    }

    fun flattenGraphicEq() {
        engine.updateProfile(markCustom = true) { p ->
            p.copy(graphicGainsDb = List(10) { 0f })
        }
    }

    fun addParametricBand(band: ParametricBand) = engine.addParametricBand(band)

    fun updateParametricBand(band: ParametricBand) = engine.updateParametricBand(band)

    fun removeParametricBand(bandId: Int) = engine.removeParametricBand(bandId)

    fun importAutoEq(rawText: String): AutoEqImportResult = engine.importAutoEqText(rawText)

    fun exportAutoEq(): String = engine.exportAutoEqText()

    fun exportProfileJson(): String = engine.exportProfileJson()

    fun importProfileJson(rawJson: String): Boolean = engine.importProfileJson(rawJson)

    fun resetCurrentProfile() = engine.resetCurrentProfile()

    fun selectManualOutputMode(mode: OutputMode?) = engine.selectManualOutputMode(mode)

    fun reattachEngine() = engine.reattachEngine()

    fun syncSpectrum() = engine.syncSpectrumState()

    fun updateSettings(transform: (EngineSettings) -> EngineSettings) =
        engine.updateSettings(transform)

    fun toggleTestLabPlayback() = engine.labPlayer.togglePlayback()

    fun selectTestSignal(signal: TestSignalType) = engine.labPlayer.selectSignal(signal)

    fun setTestLabBypass(bypass: Boolean) = engine.labPlayer.setBypass(bypass)
}
