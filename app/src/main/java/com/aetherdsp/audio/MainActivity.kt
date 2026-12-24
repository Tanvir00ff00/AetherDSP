package com.aetherdsp.audio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestRuntimePermissionsIfNeeded()

        val engine = (application as AetherApp).engine
        handleIncomingAudioSessionIntent(intent)
        if (engine.settings.value.keepForegroundServiceAlive) {
            AetherForegroundService.startOrUpdate(this)
        }

        setContent {
            AetherTheme {
                AetherDspRootScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingAudioSessionIntent(intent)
    }

    /**
     * When launched from YouTube Music / Spotify -> Settings -> Equalizer, Android passes
     * EXTRA_AUDIO_SESSION and EXTRA_PACKAGE_NAME. Hook it immediately!
     */
    private fun handleIncomingAudioSessionIntent(incoming: Intent?) {
        if (incoming == null) return
        val sessionId = incoming.getIntExtra(
            AudioEffect.EXTRA_AUDIO_SESSION,
            AudioEffect.ERROR_BAD_VALUE
        )
        if (sessionId > 0) {
            val pkg = incoming.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)
                ?: callingPackage
                ?: "Connected Music Player"
            (application as AetherApp).engine.onAppSessionOpened(sessionId, pkg)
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
private fun AetherDspRootScreen(vm: MainViewModel = viewModel()) {
    val profile by vm.activeProfile.collectAsStateWithLifecycle()
    val device by vm.activeDevice.collectAsStateWithLifecycle()
    val curve by vm.curveAnalysis.collectAsStateWithLifecycle()
    val plan by vm.compiledPlan.collectAsStateWithLifecycle()
    val runtimeStatus by vm.runtimeStatus.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val labState by vm.labState.collectAsStateWithLifecycle()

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
                        legacyEqMode = settings.legacyEqMode,
                        onSelectSoundMode = { mode ->
                            vm.applySoundMode(mode)
                            showMessage("${mode.displayName} mode active")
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
                                else "Switched to Pro 31-Band DynamicsProcessing Mode"
                            )
                        }
                    )

                    1 -> EqualizerScreen(
                        profile = profile,
                        curve = curve,
                        plan = plan,
                        presets = vm.eqPresets,
                        onUpdateGraphicBand = vm::updateGraphicBand,
                        onFlattenGraphic = vm::flattenGraphicEq,
                        onAddParametricBand = vm::addParametricBand,
                        onUpdateParametricBand = vm::updateParametricBand,
                        onRemoveParametricBand = vm::removeParametricBand,
                        onApplyPreset = vm::applyEqPreset,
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
