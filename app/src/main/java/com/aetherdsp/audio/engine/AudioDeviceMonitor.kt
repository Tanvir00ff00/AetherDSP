package com.aetherdsp.audio.engine

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.aetherdsp.audio.nativebridge.OutputMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveOutputDevice(
    val mode: OutputMode = OutputMode.SPEAKER,
    val deviceName: String = "Built-in Speaker",
    val deviceKey: String = "mode:speaker",
    val isManualOverride: Boolean = false
)

/**
 * Monitors active Android audio output hardware in real time via [AudioDeviceCallback].
 * Automatically detects Bluetooth (A2DP / LE Audio), USB-C DACs, Wired Headphones, and Speaker.
 */
class AudioDeviceMonitor(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _activeDevice = MutableStateFlow(detectCurrentOutput())
    val activeDevice: StateFlow<ActiveOutputDevice> = _activeDevice.asStateFlow()

    private var manualOverrideMode: OutputMode? = null

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }
    }

    fun start() {
        refresh()
        runCatching {
            audioManager.registerAudioDeviceCallback(callback, mainHandler)
        }
    }

    fun stop() {
        runCatching {
            audioManager.unregisterAudioDeviceCallback(callback)
        }
    }

    fun setManualOverride(mode: OutputMode?) {
        manualOverrideMode = mode
        refresh()
    }

    fun refresh() {
        val override = manualOverrideMode
        if (override != null) {
            _activeDevice.value = ActiveOutputDevice(
                mode = override,
                deviceName = "${override.displayName} (Manual)",
                deviceKey = "mode:${override.wireName}",
                isManualOverride = true
            )
            return
        }
        _activeDevice.value = detectCurrentOutput()
    }

    private fun detectCurrentOutput(): ActiveOutputDevice {
        val devices = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrDefault(emptyArray())

        // Priority order matches Android media routing: USB DAC > Bluetooth > Wired > Speaker
        val usbDevice = devices.firstOrNull { isUsbAudio(it.type) }
        if (usbDevice != null) {
            val name = sanitizeName(usbDevice.productName?.toString(), "USB-C Audio DAC")
            return ActiveOutputDevice(
                mode = OutputMode.USB_DAC,
                deviceName = name,
                deviceKey = "usb:${name.lowercase()}"
            )
        }

        val btDevice = devices.firstOrNull { isBluetoothAudio(it.type) }
        if (btDevice != null) {
            val name = sanitizeName(btDevice.productName?.toString(), "Bluetooth Audio")
            return ActiveOutputDevice(
                mode = OutputMode.BLUETOOTH,
                deviceName = name,
                deviceKey = "bt:${name.lowercase()}"
            )
        }

        val wiredDevice = devices.firstOrNull { isWiredAudio(it.type) }
        if (wiredDevice != null) {
            val name = sanitizeName(wiredDevice.productName?.toString(), "Wired Headphones")
            return ActiveOutputDevice(
                mode = OutputMode.WIRED_HEADPHONES,
                deviceName = name,
                deviceKey = "mode:${OutputMode.WIRED_HEADPHONES.wireName}"
            )
        }

        return ActiveOutputDevice(
            mode = OutputMode.SPEAKER,
            deviceName = "Phone Speaker",
            deviceKey = "mode:${OutputMode.SPEAKER.wireName}"
        )
    }

    private fun isUsbAudio(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }

    private fun isBluetoothAudio(type: Int): Boolean {
        val leAudio = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    type == AudioDeviceInfo.TYPE_BLE_BROADCAST)
        } else {
            false
        }
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_HEARING_AID ||
            leAudio
    }

    private fun isWiredAudio(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
            type == AudioDeviceInfo.TYPE_AUX_LINE
    }

    private fun sanitizeName(raw: String?, fallback: String): String {
        val cleaned = raw?.trim().orEmpty()
        return if (cleaned.isEmpty() || cleaned.equals(Build.MODEL, ignoreCase = true)) {
            fallback
        } else {
            cleaned
        }
    }
}
