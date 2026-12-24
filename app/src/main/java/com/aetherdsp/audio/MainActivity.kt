package com.aetherdsp.audio

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aetherdsp.audio.engine.AetherForegroundService
import com.aetherdsp.audio.engine.AetherTileService
import com.aetherdsp.audio.nativebridge.SoundMode
import com.aetherdsp.audio.nativebridge.VocalFocusMode
import com.aetherdsp.audio.ui.MainViewModel
import com.aetherdsp.audio.ui.components.TopDeviceHeader
import com.aetherdsp.audio.ui.screens.EqualizerScreen
import com.aetherdsp.audio.ui.screens.HomeScreen
import com.aetherdsp.audio.ui.screens.LabProfilesScreen
import com.aetherdsp.audio.ui.screens.SpatialDynamicsScreen
import com.aetherdsp.audio.ui.theme.AetherColors
import com.aetherdsp.audio.ui.theme.AetherTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val engine = (application as AetherApp).engine
        if (engine.settings.value.keepForegroundServiceAlive) {
            AetherForegroundService.startOrUpdate(this)
        }
        engine.deviceMonitor.refresh()
    }

    private val spectrumPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val engine = (application as AetherApp).engine
        if (granted) {
            engine.updateSettings { it.copy(liveSpectrumEnabled = true) }
            engine.syncSpectrumState()
            Toast.makeText(this, "Live 24-band FFT spectrum enabled!", Toast.LENGTH_SHORT).show()
        } else {
            engine.updateSettings { it.copy(liveSpectrumEnabled = false) }
            Toast.makeText(this, "Audio permission required for Live FFT Spectrum", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestRuntimePermissionsIfNeeded()

        val engine = (application as AetherApp).engine
        handleIncomingIntent(intent)
        if (engine.settings.value.keepForegroundServiceAlive) {
            AetherForegroundService.startOrUpdate(this)
        }

        setContent {
            AetherTheme {
                AetherDspRootScreen(
                    onRequestAddQuickTile = ::requestAddQuickSettingsTile,
                    onOpenSystemSoundSettings = ::openSystemSoundSettings,
                    onToggleLiveSpectrum = ::toggleLiveSpectrumWithPermission
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming == null) return
        val engine = (application as AetherApp).engine

        // 1. Handle YouTube Music / Spotify -> Settings -> Equalizer intent
        val sessionId = incoming.getIntExtra(
            AudioEffect.EXTRA_AUDIO_SESSION,
            AudioEffect.ERROR_BAD_VALUE
        )
        if (sessionId > 0) {
            val pkg = incoming.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)
                ?: callingPackage
                ?: "Connected Music Player"
            engine.onAppSessionOpened(sessionId, pkg)
        }

        // 2. Handle Home Screen App Shortcut commands
        when (incoming.getStringExtra("shortcut_cmd")) {
            "toggle_power" -> engine.toggleMasterPower()
            "cinema" -> engine.applySoundMode(SoundMode.CINEMA)
            "vocal_boost" -> engine.updateProfile(markCustom = true) {
                it.copy(vocalFocusMode = VocalFocusMode.VOCAL_BOOST, studioMasterMode = false)
            }
            "max_loudness" -> engine.applySoundMode(SoundMode.MAX_LOUDNESS)
        }
    }

    private fun requestAddQuickSettingsTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val statusBar = getSystemService(StatusBarManager::class.java)
            statusBar?.requestAddTileService(
                ComponentName(this, AetherTileService::class.java),
                getString(R.string.app_name),
                Icon.createWithResource(this, R.drawable.ic_tile_aether),
                mainExecutor
            ) { resultCode ->
                val msg = when (resultCode) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                        "AetherDSP Quick Settings Tile added!"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                        "AetherDSP Quick Settings Tile is already in your Quick Panel"
                    else -> "Pull down Quick Settings -> Edit to add AetherDSP tile"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(
                this,
                "Pull down your Quick Settings panel, tap Edit (pencil), and drag AetherDSP into active tiles!",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openSystemSoundSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
        }
    }

    private fun toggleLiveSpectrumWithPermission(enable: Boolean) {
        val engine = (application as AetherApp).engine
        if (!enable) {
            engine.updateSettings { it.copy(liveSpectrumEnabled = false) }
            engine.syncSpectrumState()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            engine.updateSettings { it.copy(liveSpectrumEnabled = true) }
            engine.syncSpectrumState()
        } else {
            spectrumPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun requestRuntimePermissionsIfNeeded() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }
}

private data class NavTab(
    val label: String,
    val icon: ImageVector
)

@Composable
private fun AetherDspRootScreen(
    onRequestAddQuickTile: () -> Unit,
    onOpenSystemSoundSettings: () -> Unit,
    onToggleLiveSpectrum: (Boolean) -> Unit,
    vm: MainViewModel = viewModel()
) {
    val profile by vm.activeProfile.collectAsStateWithLifecycle()
    val device by vm.activeDevice.collectAsStateWithLifecycle()
    val curve by vm.curveAnalysis.collectAsStateWithLifecycle()
    val plan by vm.compiledPlan.collectAsStateWithLifecycle()
    val runtimeStatus by vm.runtimeStatus.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val labState by vm.labState.collectAsStateWithLifecycle()
    val userPresets by vm.userPresets.collectAsStateWithLifecycle()
    val spectrumBars by vm.spectrumBars.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val tabs = remember {
        listOf(
            NavTab("Tune", Icons.Rounded.Home),
            NavTab("EQ", Icons.Rounded.Equalizer),
            NavTab("Spatial", Icons.Rounded.SurroundSound),
            NavTab("Devices", Icons.Rounded.Devices)
        )
    }

    Scaffold(
        containerColor = AetherColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = AetherColors.Surface,
                contentColor = AetherColors.TextPrimary
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val selected = selectedTab == idx
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = idx },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AetherColors.Cyan,
                            selectedTextColor = AetherColors.Cyan,
                            indicatorColor = AetherColors.Cyan.copy(alpha = 0.14f),
                            unselectedIconColor = AetherColors.TextSecondary,
                            unselectedTextColor = AetherColors.TextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AetherColors.Background)
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            TopDeviceHeader(
                device = device,
                runtimeStatus = runtimeStatus,
                masterEnabled = profile.masterEnabled,
                onTogglePower = vm::toggleMasterPower,
                onDeviceClick = { selectedTab = 3 }
            )

            Box(modifier = Modifier.weight(1f)) {
                when (selectedTab) {
                    0 -> HomeScreen(
                        profile = profile,
                        curve = curve,
                        plan = plan,
                        runtimeStatus = runtimeStatus,
                        spectrumBars = spectrumBars,
                        legacyEqMode = settings.legacyEqMode,
                        onSelectSoundMode = { mode ->
                            vm.updateProfile(markCustom = false) { it.copy(studioMasterMode = false) }
                            vm.applySoundMode(mode)
                            showMessage("${mode.displayName} mode active")
                        },
                        onSelectVocalFocus = { vMode ->
                            vm.setVocalFocusMode(vMode)
                            showMessage("Vocal Focus: ${vMode.displayName}")
                        },
                        onUpdateProfile = { transform -> vm.updateProfile(true, transform) },
                        onReattachEngine = {
                            vm.reattachEngine()
                            showMessage("Audio engine refreshed at max priority")
                        },
                        onToggleLegacyMode = { enabled ->
                            vm.updateSettings { it.copy(legacyEqMode = enabled) }
                            showMessage(
                                if (enabled) "Switched to Classic Global EQ Compatibility Mode"
                                else "Switched to Pro 31-Band Low-Latency Mode"
                            )
                        }
                    )

                    1 -> EqualizerScreen(
                        profile = profile,
                        curve = curve,
                        plan = plan,
                        spectrumBars = spectrumBars,
                        presets = vm.eqPresets,
                        headphoneModels = vm.headphoneModels,
                        userPresets = userPresets,
                        onUpdateGraphicBand = vm::updateGraphicBand,
                        onFlattenGraphic = vm::flattenGraphicEq,
                        onAddParametricBand = vm::addParametricBand,
                        onUpdateParametricBand = vm::updateParametricBand,
                        onRemoveParametricBand = vm::removeParametricBand,
                        onApplyPreset = vm::applyEqPreset,
                        onApplyHeadphoneModel = vm::applyHeadphoneModel,
                        onSaveUserPreset = vm::saveUserPreset,
                        onApplyUserPreset = vm::applyUserPreset,
                        onDeleteUserPreset = vm::deleteUserPreset,
                        onImportAutoEq = vm::importAutoEq,
                        onExportAutoEq = vm::exportAutoEq,
                        onUpdateProfile = { transform -> vm.updateProfile(true, transform) },
                        onShowMessage = showMessage
                    )

                    2 -> SpatialDynamicsScreen(
                        profile = profile,
                        onUpdateProfile = { transform -> vm.updateProfile(true, transform) }
                    )

                    3 -> LabProfilesScreen(
                        device = device,
                        runtimeStatus = runtimeStatus,
                        settings = settings,
                        labState = labState,
                        engineInfo = vm.engineInfo,
                        onSelectManualMode = vm::selectManualOutputMode,
                        onResetProfile = vm::resetCurrentProfile,
                        onUpdateSettings = vm::updateSettings,
                        onReattachEngine = {
                            vm.reattachEngine()
                            showMessage("Audio engine re-hooked")
                        },
                        onRequestAddQuickTile = onRequestAddQuickTile,
                        onOpenSystemSoundSettings = onOpenSystemSoundSettings,
                        onToggleLiveSpectrum = onToggleLiveSpectrum,
                        onToggleTestLab = vm::toggleTestLabPlayback,
                        onSelectTestSignal = vm::selectTestSignal,
                        onSetTestLabBypass = vm::setTestLabBypass,
                        onExportJson = vm::exportProfileJson,
                        onImportJson = vm::importProfileJson,
                        onShowMessage = showMessage
                    )
                }
            }
        }
    }
}
