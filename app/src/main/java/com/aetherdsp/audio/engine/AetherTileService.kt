package com.aetherdsp.audio.engine

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.aetherdsp.audio.AetherApp

/**
 * Android Quick Settings Tile (top pull-down Quick Panel).
 * - Single tap: Instantly toggles AetherDSP ON / OFF across the entire phone.
 * - Subtitle (Android 10+): Shows active Sound Mode & connected output device.
 * - Long press: Opens AetherDSP directly via ACTION_QS_TILE_PREFERENCES.
 */
class AetherTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val engine = (application as? AetherApp)?.engine ?: return
        engine.start()
        engine.toggleMasterPower()
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val engine = (application as? AetherApp)?.engine ?: return
        val profile = engine.activeProfile.value
        val device = engine.activeDevice.value

        tile.label = "AetherDSP"
        tile.state = if (profile.masterEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (profile.masterEnabled) {
                val shortDev = when (device.mode) {
                    com.aetherdsp.audio.nativebridge.OutputMode.BLUETOOTH -> "BT"
                    com.aetherdsp.audio.nativebridge.OutputMode.WIRED_HEADPHONES -> "Wired"
                    com.aetherdsp.audio.nativebridge.OutputMode.USB_DAC -> "USB"
                    com.aetherdsp.audio.nativebridge.OutputMode.SPEAKER -> "Speaker"
                }
                "${profile.soundMode.displayName} • $shortDev"
            } else {
                "Off"
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestSync(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, AetherTileService::class.java)
                )
            }
        }
    }
}
