package com.aetherdsp.audio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aetherdsp.audio.engine.AcousticLabState
import com.aetherdsp.audio.engine.ActiveOutputDevice
import com.aetherdsp.audio.engine.EngineRuntimeStatus
import com.aetherdsp.audio.engine.EngineSettings
import com.aetherdsp.audio.nativebridge.EngineInfo
import com.aetherdsp.audio.nativebridge.OutputMode
import com.aetherdsp.audio.nativebridge.RustDspBridge
import com.aetherdsp.audio.nativebridge.TestSignalType
import com.aetherdsp.audio.ui.components.SectionCard
import com.aetherdsp.audio.ui.components.SettingToggleRow
import com.aetherdsp.audio.ui.components.outputModeIcon
import com.aetherdsp.audio.ui.theme.AetherColors

/**
 * Per-Device Auto-Switch Manager, Deep Android System Integration (Quick Settings Tile,
 * Sound Settings, Low-Latency Buffer, Live FFT Visualizer, Optional DUMP Scanner),
 * Built-in Rust 64-bit Acoustic Test Lab, and JSON Backup/Restore.
 */
@Composable
fun LabProfilesScreen(
    device: ActiveOutputDevice,
    runtimeStatus: EngineRuntimeStatus,
    settings: EngineSettings,
    labState: AcousticLabState,
    engineInfo: EngineInfo,
    onSelectManualMode: (OutputMode?) -> Unit,
    onResetProfile: () -> Unit,
    onUpdateSettings: ((EngineSettings) -> EngineSettings) -> Unit,
    onReattachEngine: () -> Unit,
    onRequestAddQuickTile: () -> Unit,
    onOpenSystemSoundSettings: () -> Unit,
    onToggleLiveSpectrum: (Boolean) -> Unit,
    onToggleTestLab: () -> Unit,
    onSelectTestSignal: (TestSignalType) -> Unit,
    onSetTestLabBypass: (Boolean) -> Unit,
    onExportJson: () -> String,
    onImportJson: (String) -> Boolean,
    onShowMessage: (String) -> Unit
) {
    var showBackupDialog by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val dumpAdbCmd = "adb shell pm grant com.aetherdsp.audio android.permission.DUMP"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Deep Android OS Integration (Quick Settings Tile, Live Spectrum, Latency Buffer)
        item {
            SectionCard(
                title = "Deep Android OS Integration",
                subtitle = "Pin AetherDSP into your top Quick Settings Panel, tune response latency & live FFT spectrum"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRequestAddQuickTile,
                        colors = ButtonDefaults.buttonColors(containerColor = AetherColors.Cyan),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1.15f)
                    ) {
                        Icon(
                            Icons.Rounded.AddToHomeScreen,
                            contentDescription = null,
                            tint = Color(0xFF041421),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Add Quick Tile",
                            color = Color(0xFF041421),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenSystemSoundSettings,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Phone Sound", fontSize = 11.5.sp)
                    }
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = "Live Audio Processing Buffer (Latency vs Precision)",
                    color = AetherColors.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        5f to "5ms Ultra-Low",
                        10f to "10ms Fast",
                        20f to "20ms Studio"
                    ).forEach { (ms, label) ->
                        val selected = kotlin.math.abs(settings.frameDurationMs - ms) < 1f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) AetherColors.Cyan.copy(alpha = 0.16f)
                                    else AetherColors.SurfaceElevated
                                )
                                .border(
                                    1.dp,
                                    if (selected) AetherColors.Cyan else AetherColors.Border,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    onUpdateSettings { it.copy(frameDurationMs = ms) }
                                    onShowMessage("Audio buffer set to $label")
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (selected) AetherColors.Cyan else AetherColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                SettingToggleRow(
                    title = "Live 24-Band Audio Spectrum Visualizer",
                    subtitle = "Draws real-time dancing FFT bars behind the EQ curve (uses Visualizer API)",
                    checked = settings.liveSpectrumEnabled,
                    accentColor = AetherColors.Violet,
                    onCheckedChange = onToggleLiveSpectrum
                )

                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0D121B))
                        .border(1.dp, AetherColors.Border, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (runtimeStatus.dumpPermissionGranted) {
                                "ENHANCED SESSION SCANNER (DUMP): GRANTED ✓"
                            } else {
                                "ENHANCED SESSION SCANNER (OPTIONAL ADB/SHIZUKU)"
                            },
                            color = if (runtimeStatus.dumpPermissionGranted) AetherColors.Emerald else AetherColors.Amber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = if (runtimeStatus.dumpPermissionGranted) {
                            "AetherDSP can detect & hook Chrome, TikTok, Instagram, and YouTube sessions automatically."
                        } else {
                            "Optional (same method as Poweramp EQ & Wavelet): grants direct session detection for apps like Chrome, TikTok & YouTube."
                        },
                        color = AetherColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    if (!runtimeStatus.dumpPermissionGranted) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(AetherColors.SurfaceElevated)
                                .clickable {
                                    clipboard.setText(AnnotatedString(dumpAdbCmd))
                                    onShowMessage("ADB DUMP command copied to clipboard")
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dumpAdbCmd,
                                color = AetherColors.Cyan,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "Copy command",
                                tint = AetherColors.TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Per-Device Automatic Profile Switching
        item {
            SectionCard(
                title = "Output Mode & Per-Device Profiles",
                subtitle = "Separate saved tuning for Bluetooth, Wired, USB DAC & Speaker — switches automatically",
                trailing = {
                    if (device.isManualOverride) {
                        TextButton(onClick = { onSelectManualMode(null) }) {
                            Text("Auto-Detect", color = AetherColors.Cyan, fontSize = 12.sp)
                        }
                    }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutputMode.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { mode ->
                                val isCurrent = device.mode == mode
                                val accent = if (isCurrent) AetherColors.Cyan else AetherColors.TextSecondary
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isCurrent) AetherColors.Cyan.copy(alpha = 0.14f)
                                            else AetherColors.SurfaceElevated
                                        )
                                        .border(
                                            if (isCurrent) 1.5.dp else 1.dp,
                                            if (isCurrent) AetherColors.Cyan else AetherColors.Border,
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable {
                                            if (device.isManualOverride && isCurrent) {
                                                onSelectManualMode(null)
                                                onShowMessage("Returned to automatic device detection")
                                            } else {
                                                onSelectManualMode(mode)
                                                onShowMessage("Editing ${mode.displayName} profile")
                                            }
                                        }
                                        .padding(horizontal = 11.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = outputModeIcon(mode),
                                        contentDescription = mode.displayName,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = mode.displayName,
                                            color = AetherColors.TextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                        )
                                        Text(
                                            text = if (isCurrent) {
                                                if (device.isManualOverride) "Manual Preview" else "Active Route"
                                            } else {
                                                "Tap to tune"
                                            },
                                            color = if (isCurrent) AetherColors.Cyan else AetherColors.TextMuted,
                                            fontSize = 10.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                SettingToggleRow(
                    title = "Auto-Switch Profile on Device Connect",
                    subtitle = "Instant profile recall per Bluetooth name, Wired, USB DAC & Speaker",
                    checked = settings.autoSwitchPerDevice,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(autoSwitchPerDevice = checked) }
                    }
                )

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onResetProfile()
                            onShowMessage("Profile reset to optimized default")
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset Profile", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { showBackupDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("JSON Backup", fontSize = 12.sp)
                    }
                }
            }
        }

        // 3. Built-in Rust 64-Bit Acoustic Test Lab
        item {
            SectionCard(
                title = "Rust 64-Bit Acoustic Test Lab",
                subtitle = "Synthesizes studio reference audio directly inside Rust & runs live through your DSP chain"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onToggleTestLab,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (labState.isPlaying) AetherColors.Coral else AetherColors.Cyan
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (labState.isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color(0xFF041421),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (labState.isPlaying) "Stop Audio" else "Play Test Audio",
                            color = Color(0xFF041421),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        )
                    }

                    OutlinedButton(
                        onClick = { onSetTestLabBypass(!labState.bypassDsp) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.CompareArrows,
                            contentDescription = null,
                            tint = if (labState.bypassDsp) AetherColors.Amber else AetherColors.Emerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (labState.bypassDsp) "A/B: RAW DRY" else "A/B: TUNED",
                            color = if (labState.bypassDsp) AetherColors.Amber else AetherColors.Emerald,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TestSignalType.entries.forEach { sig ->
                        val selected = labState.signalType == sig
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) AetherColors.Cyan.copy(alpha = 0.14f)
                                    else AetherColors.SurfaceElevated
                                )
                                .border(
                                    1.dp,
                                    if (selected) AetherColors.Cyan else AetherColors.Border,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectTestSignal(sig) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = sig.displayName,
                                    color = AetherColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = sig.description,
                                    color = AetherColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            if (selected) {
                                Text(
                                    text = "SELECTED",
                                    color = AetherColors.Cyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. System-Wide Audio Engine Controls & Telemetry
        item {
            SectionCard(
                title = "System-Wide Audio Engine",
                subtitle = "Controls how AetherDSP attaches to YouTube Music, Spotify, Chrome & games",
                trailing = {
                    OutlinedButton(
                        onClick = onReattachEngine,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Re-hook", fontSize = 11.sp)
                    }
                }
            ) {
                SettingToggleRow(
                    title = "Global Output Mix (Session 0)",
                    subtitle = "Tunes ALL apps system-wide including YouTube, Chrome & games",
                    checked = settings.globalMixEnabled,
                    accentColor = AetherColors.Cyan,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(globalMixEnabled = checked) }
                    }
                )
                SettingToggleRow(
                    title = "Per-App Media Session Tracking",
                    subtitle = "Hooks YouTube Music, Spotify, VLC & Poweramp directly via dynamic receiver",
                    checked = settings.sessionTrackingEnabled,
                    accentColor = AetherColors.Emerald,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(sessionTrackingEnabled = checked) }
                    }
                )
                SettingToggleRow(
                    title = "Classic Global EQ Compatibility Mode",
                    subtitle = "Use universal Android Equalizer + Loudness + Bass + 3D if your phone ignores DynamicsProcessing on Session 0",
                    checked = settings.legacyEqMode,
                    accentColor = AetherColors.Amber,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(legacyEqMode = checked) }
                    }
                )
                SettingToggleRow(
                    title = "Keep Background Engine Alive",
                    subtitle = "Runs lightweight foreground service so Android never kills tuning",
                    checked = settings.keepForegroundServiceAlive,
                    accentColor = AetherColors.Cyan,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(keepForegroundServiceAlive = checked) }
                    }
                )
                SettingToggleRow(
                    title = "Auto-Start After Reboot",
                    subtitle = "Restores your sound tuning automatically when your phone boots",
                    checked = settings.startOnBoot,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(startOnBoot = checked) }
                    }
                )

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0D121B))
                        .border(1.dp, AetherColors.Border, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "ENGINE TELEMETRY",
                        color = AetherColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "${engineInfo.engine} v${engineInfo.version} • Native JNI: ${if (RustDspBridge.isNativeLoaded) "LOADED" else "FALLBACK"}",
                        color = AetherColors.Cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "DSP Math: ${engineInfo.precision}",
                        color = AetherColors.TextSecondary,
                        fontSize = 11.5.sp
                    )
                    Text(
                        text = "Android Pipeline: ${runtimeStatus.backendName}",
                        color = AetherColors.TextSecondary,
                        fontSize = 11.5.sp
                    )
                    Text(
                        text = "Global Mix: ${if (runtimeStatus.globalHasControl) "Active & In Control" else if (runtimeStatus.globalMixAttached) "Attached (No Control / OEM Override)" else "Off"} • Media Playing: ${if (runtimeStatus.isMediaPlaying) "Yes" else "No"}",
                        color = if (runtimeStatus.globalHasControl) AetherColors.Emerald else AetherColors.Amber,
                        fontSize = 11.sp
                    )
                    val sessionSummary = if (runtimeStatus.activeSessions.isEmpty()) {
                        "None yet (pause & resume YouTube Music or open Equalizer from YT Music Settings)"
                    } else {
                        runtimeStatus.activeSessions.joinToString {
                            "${it.friendlyName} (#${it.sessionId}, ${it.backendLabel}, ctrl=${if (it.hasControl) "OK" else "LOST"})"
                        }
                    }
                    Text(
                        text = "Hooked App Sessions: $sessionSummary",
                        color = AetherColors.TextMuted,
                        fontSize = 11.sp
                    )
                    runtimeStatus.warningDetail?.let { warn ->
                        Text(
                            text = "Diagnostic: $warn",
                            color = AetherColors.Amber,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showBackupDialog) {
        JsonBackupDialog(
            initialJson = onExportJson(),
            onDismiss = { showBackupDialog = false },
            onImport = { raw ->
                val ok = onImportJson(raw)
                onShowMessage(if (ok) "Profile JSON imported!" else "Invalid profile JSON")
                if (ok) showBackupDialog = false
            }
        )
    }
}

@Composable
private fun JsonBackupDialog(
    initialJson: String,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialJson) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AetherColors.Surface,
        title = {
            Text(
                "Profile JSON Backup / Restore",
                color = AetherColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                Text(
                    "Copy this JSON to save/share your exact tuning, or paste a saved profile JSON to restore it.",
                    color = AetherColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(text) },
                colors = ButtonDefaults.buttonColors(containerColor = AetherColors.Cyan)
            ) {
                Text("Restore JSON", color = Color(0xFF041421), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = AetherColors.TextSecondary)
            }
        }
    )
}
