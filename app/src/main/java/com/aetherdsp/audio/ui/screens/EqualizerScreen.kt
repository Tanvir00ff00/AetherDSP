package com.aetherdsp.audio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aetherdsp.audio.nativebridge.AutoEqImportResult
import com.aetherdsp.audio.nativebridge.CompiledAndroidEnginePlan
import com.aetherdsp.audio.nativebridge.CurveAnalysis
import com.aetherdsp.audio.nativebridge.EqPresetSummary
import com.aetherdsp.audio.nativebridge.FilterType
import com.aetherdsp.audio.nativebridge.GRAPHIC_EQ_LABELS
import com.aetherdsp.audio.nativebridge.HeadphoneAutoEqSummary
import com.aetherdsp.audio.nativebridge.ParametricBand
import com.aetherdsp.audio.nativebridge.SavedUserPreset
import com.aetherdsp.audio.nativebridge.SoundProfile
import com.aetherdsp.audio.ui.components.FrequencyCurveCard
import com.aetherdsp.audio.ui.components.SectionCard
import com.aetherdsp.audio.ui.components.SettingToggleRow
import com.aetherdsp.audio.ui.components.StudioSlider
import com.aetherdsp.audio.ui.theme.AetherColors
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

@Composable
fun EqualizerScreen(
    profile: SoundProfile,
    curve: CurveAnalysis,
    plan: CompiledAndroidEnginePlan,
    spectrumBars: List<Float>,
    presets: List<EqPresetSummary>,
    headphoneModels: List<HeadphoneAutoEqSummary>,
    userPresets: List<SavedUserPreset>,
    onUpdateGraphicBand: (Int, Float) -> Unit,
    onFlattenGraphic: () -> Unit,
    onAddParametricBand: (ParametricBand) -> Unit,
    onUpdateParametricBand: (ParametricBand) -> Unit,
    onRemoveParametricBand: (Int) -> Unit,
    onApplyPreset: (String) -> Unit,
    onApplyHeadphoneModel: (String) -> Unit,
    onSaveUserPreset: (String) -> Unit,
    onApplyUserPreset: (SavedUserPreset) -> Unit,
    onDeleteUserPreset: (String) -> Unit,
    onImportAutoEq: (String) -> AutoEqImportResult,
    onExportAutoEq: () -> String,
    onUpdateProfile: ((SoundProfile) -> SoundProfile) -> Unit,
    onShowMessage: (String) -> Unit
) {
    var eqModeTab by remember { mutableIntStateOf(0) }
    var showAutoEqDialog by remember { mutableStateOf(false) }
    var showHeadphoneDialog by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Live High-Resolution Rust Curve + Spectrum
        item {
            FrequencyCurveCard(
                curve = curve,
                parametricBands = profile.parametricBands,
                masterEnabled = profile.masterEnabled,
                autoPreampOffsetDb = plan.autoPreampOffsetDb,
                spectrumBars = spectrumBars,
                height = 176.dp
            )
        }

        // 2. Built-in Headphone AutoEQ DB + Custom Presets + AutoEQ .txt
        item {
            SectionCard(
                title = "Presets, Headphones & AutoEQ",
                subtitle = profile.headphoneModelId?.let { id ->
                    val match = headphoneModels.find { it.id == id }
                    if (match != null) "Active Headphone AutoEQ: ${match.brand} ${match.model}" else null
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showHeadphoneDialog = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Models (${headphoneModels.size})", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { showSavePresetDialog = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save Tune", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { showAutoEqDialog = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(0.9f)
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AutoEQ", fontSize = 11.sp)
                    }
                }

                // Custom saved user presets (if any)
                if (userPresets.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "MY SAVED TUNES",
                        color = AetherColors.Emerald,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        userPresets.forEach { saved ->
                            FilterChip(
                                selected = true,
                                onClick = {
                                    onApplyUserPreset(saved)
                                    onShowMessage("Loaded '${saved.name}'")
                                },
                                label = { Text(saved.name, fontSize = 12.sp) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Delete preset",
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clickable {
                                                onDeleteUserPreset(saved.id)
                                                onShowMessage("Deleted '${saved.name}'")
                                            }
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AetherColors.Emerald.copy(alpha = 0.18f),
                                    selectedLabelColor = AetherColors.TextPrimary
                                )
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                onApplyPreset(preset.id)
                                onShowMessage("Applied ${preset.name}")
                            },
                            label = { Text(preset.name, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = AetherColors.SurfaceElevated,
                                labelColor = AetherColors.TextPrimary
                            )
                        )
                    }
                }
            }
        }

        // 3. Mode Switch: 10-Band Graphic vs Pro Parametric
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AetherColors.Surface)
                    .border(1.dp, AetherColors.Border, RoundedCornerShape(14.dp))
                    .padding(4.dp)
            ) {
                SegmentedPill(
                    label = "10-Band Graphic",
                    selected = eqModeTab == 0,
                    onClick = { eqModeTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                SegmentedPill(
                    label = "Pro Parametric (${profile.parametricBands.size})",
                    selected = eqModeTab == 1,
                    onClick = { eqModeTab = 1 },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 4. Preamp & Headroom Protection
        item {
            SectionCard(title = "Preamp & Clipping Headroom") {
                StudioSlider(
                    label = "Master Preamp",
                    valueText = String.format(Locale.US, "%+.1f dB", profile.preampDb),
                    value = profile.preampDb,
                    valueRange = -15f..15f,
                    accentColor = AetherColors.Cyan,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(preampDb = v) } }
                )
                SettingToggleRow(
                    title = "Auto-Preamp Anti-Clipping",
                    subtitle = String.format(
                        Locale.US,
                        "Auto-attenuates peak boost (%+.1f dB applied by Rust)",
                        plan.autoPreampOffsetDb
                    ),
                    checked = profile.autoPreamp,
                    accentColor = AetherColors.Emerald,
                    onCheckedChange = { checked ->
                        onUpdateProfile { it.copy(autoPreamp = checked) }
                    }
                )
            }
        }

        if (eqModeTab == 0) {
            item {
                SectionCard(
                    title = "10-Band Precision Graphic EQ",
                    subtitle = "Compiled in Rust to 31-band Android DynamicsProcessing (incremental live updates)",
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    onFlattenGraphic()
                                    onShowMessage("Graphic EQ flattened")
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = "Flatten EQ",
                                    tint = AetherColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = profile.graphicEqEnabled,
                                onCheckedChange = { checked ->
                                    onUpdateProfile { it.copy(graphicEqEnabled = checked) }
                                }
                            )
                        }
                    }
                ) {
                    val gains = if (profile.graphicGainsDb.size == 10) {
                        profile.graphicGainsDb
                    } else {
                        List(10) { i -> profile.graphicGainsDb.getOrElse(i) { 0f } }
                    }
                    GRAPHIC_EQ_LABELS.forEachIndexed { idx, hzLabel ->
                        StudioSlider(
                            label = "$hzLabel Hz",
                            valueText = String.format(Locale.US, "%+.1f dB", gains[idx]),
                            value = gains[idx],
                            valueRange = -15f..15f,
                            accentColor = if (gains[idx] >= 0f) AetherColors.Cyan else AetherColors.Amber,
                            enabled = profile.masterEnabled && profile.graphicEqEnabled,
                            onValueChange = { g -> onUpdateGraphicBand(idx, g) }
                        )
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Parametric Biquad Filters",
                        color = AetherColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Button(
                        onClick = {
                            onAddParametricBand(
                                ParametricBand(
                                    id = 0,
                                    enabled = true,
                                    filterType = FilterType.PEAKING,
                                    frequency = 1000.0,
                                    gainDb = 2.0,
                                    q = 1.2
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AetherColors.Cyan),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = "Add Band",
                            tint = Color(0xFF041421),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Add Band", color = Color(0xFF041421), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (profile.parametricBands.isEmpty()) {
                item {
                    SectionCard {
                        Text(
                            text = "No parametric bands yet. Tap 'Add Band', pick a headphone from 'Models', or import an AutoEQ (.txt) profile.",
                            color = AetherColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                items(profile.parametricBands, key = { it.id }) { band ->
                    ParametricBandCard(
                        band = band,
                        enabled = profile.masterEnabled && profile.parametricEqEnabled,
                        onUpdate = onUpdateParametricBand,
                        onRemove = { onRemoveParametricBand(band.id) }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showHeadphoneDialog) {
        HeadphonePickerDialog(
            models = headphoneModels,
            activeModelId = profile.headphoneModelId,
            onDismiss = { showHeadphoneDialog = false },
            onSelect = { model ->
                onApplyHeadphoneModel(model.id)
                onShowMessage("Applied AutoEQ for ${model.brand} ${model.model}")
                eqModeTab = 1
                showHeadphoneDialog = false
            }
        )
    }

    if (showSavePresetDialog) {
        SavePresetDialog(
            onDismiss = { showSavePresetDialog = false },
            onSave = { name ->
                onSaveUserPreset(name)
                onShowMessage("Saved custom preset '$name'")
                showSavePresetDialog = false
            }
        )
    }

    if (showAutoEqDialog) {
        AutoEqDialog(
            initialExport = onExportAutoEq(),
            onDismiss = { showAutoEqDialog = false },
            onImport = { text ->
                val result = onImportAutoEq(text)
                onShowMessage(result.message)
                if (result.success) {
                    eqModeTab = 1
                    showAutoEqDialog = false
                }
            }
        )
    }
}

@Composable
private fun HeadphonePickerDialog(
    models: List<HeadphoneAutoEqSummary>,
    activeModelId: String?,
    onDismiss: () -> Unit,
    onSelect: (HeadphoneAutoEqSummary) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(models, query) {
        val q = query.trim()
        if (q.isEmpty()) models
        else models.filter {
            it.brand.contains(q, ignoreCase = true) ||
                it.model.contains(q, ignoreCase = true) ||
                it.formFactor.contains(q, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AetherColors.Surface,
        title = {
            Text(
                "Headphone AutoEQ Database",
                color = AetherColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.height(340.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search Sony, AirPods, Galaxy, KZ, JBL...", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.id }) { item ->
                        val selected = item.id == activeModelId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                .clickable { onSelect(item) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${item.brand} ${item.model}",
                                    color = AetherColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${item.formFactor} • ${item.target}",
                                    color = AetherColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            if (selected) {
                                Text("ACTIVE", color = AetherColors.Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = AetherColors.Cyan)
            }
        }
    )
}

@Composable
private fun SavePresetDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var presetName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AetherColors.Surface,
        title = {
            Text("Save Custom Preset", color = AetherColors.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column {
                Text(
                    "Saves your complete sound setup (EQ, Vocal/Instrumental balance, Bass, Spatial & Dynamics).",
                    color = AetherColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    placeholder = { Text("e.g. Late Night Bass, Acoustic Vocal", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(presetName.ifBlank { "My Custom Tune" }) },
                colors = ButtonDefaults.buttonColors(containerColor = AetherColors.Cyan)
            ) {
                Text("Save", color = Color(0xFF041421), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = AetherColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun ParametricBandCard(
    band: ParametricBand,
    enabled: Boolean,
    onUpdate: (ParametricBand) -> Unit,
    onRemove: () -> Unit
) {
    val logMin = log10(20.0)
    val logMax = log10(20000.0)
    val freqNorm = ((log10(band.frequency.coerceIn(20.0, 20000.0)) - logMin) / (logMax - logMin)).toFloat()

    SectionCard(
        title = "Band #${band.id} • ${band.filterType.shortLabel}",
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = band.enabled,
                    onCheckedChange = { onUpdate(band.copy(enabled = it)) }
                )
                IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove band",
                        tint = AetherColors.Coral,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterType.entries.forEach { ft ->
                FilterChip(
                    selected = band.filterType == ft,
                    onClick = { onUpdate(band.copy(filterType = ft)) },
                    label = { Text(ft.shortLabel, fontSize = 11.sp) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        val freqLabel = if (band.frequency >= 1000.0) {
            String.format(Locale.US, "%.2f kHz", band.frequency / 1000.0)
        } else {
            String.format(Locale.US, "%.0f Hz", band.frequency)
        }

        StudioSlider(
            label = "Frequency",
            valueText = freqLabel,
            value = freqNorm,
            valueRange = 0f..1f,
            accentColor = AetherColors.Cyan,
            enabled = enabled && band.enabled,
            onValueChange = { t ->
                val hz = 10.0.pow(logMin + t * (logMax - logMin))
                onUpdate(band.copy(frequency = hz))
            }
        )

        val usesGain = band.filterType in listOf(
            FilterType.PEAKING,
            FilterType.LOW_SHELF,
            FilterType.HIGH_SHELF
        )
        if (usesGain) {
            StudioSlider(
                label = "Gain",
                valueText = String.format(Locale.US, "%+.1f dB", band.gainDb),
                value = band.gainDb.toFloat(),
                valueRange = -18f..18f,
                accentColor = AetherColors.Amber,
                enabled = enabled && band.enabled,
                onValueChange = { g -> onUpdate(band.copy(gainDb = g.toDouble())) }
            )
        }

        StudioSlider(
            label = "Q Factor (Width)",
            valueText = String.format(Locale.US, "Q %.2f", band.q),
            value = band.q.toFloat(),
            valueRange = 0.2f..12f,
            accentColor = AetherColors.Violet,
            enabled = enabled && band.enabled,
            onValueChange = { qv -> onUpdate(band.copy(q = qv.toDouble())) }
        )
    }
}

@Composable
private fun SegmentedPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AetherColors.Cyan else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFF041421) else AetherColors.TextSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun AutoEqDialog(
    initialExport: String,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var inputText by remember {
        mutableStateOf(
            initialExport.ifBlank {
                "Preamp: -4.0 dB\nFilter 1: ON LSC Fc 105 Hz Gain 4.0 dB Q 0.71\nFilter 2: ON PK Fc 250 Hz Gain -2.0 dB Q 1.1\nFilter 3: ON PK Fc 3200 Hz Gain 2.5 dB Q 1.2"
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AetherColors.Surface,
        title = {
            Text(
                "Import / Edit AutoEQ (.txt)",
                color = AetherColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                Text(
                    "Paste any AutoEQ or Equalizer APO ParametricEQ / GraphicEQ text below. Parsed directly in Rust.",
                    color = AetherColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(inputText) },
                colors = ButtonDefaults.buttonColors(containerColor = AetherColors.Cyan)
            ) {
                Text("Parse & Apply", color = Color(0xFF041421), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = AetherColors.TextSecondary)
            }
        }
    )
}
