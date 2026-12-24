package com.aetherdsp.audio.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aetherdsp.audio.nativebridge.ReverbSpace
import com.aetherdsp.audio.nativebridge.SoundProfile
import com.aetherdsp.audio.ui.components.SectionCard
import com.aetherdsp.audio.ui.components.SettingToggleRow
import com.aetherdsp.audio.ui.components.StudioSlider
import com.aetherdsp.audio.ui.theme.AetherColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pro Spatial Audio, De-Harshness Smoother, Analog Harmonics, Channel Balance,
 * 4-Band Multi-Band Compressor, and Soft-Knee Safety Limiter screen.
 */
@Composable
fun SpatialDynamicsScreen(
    profile: SoundProfile,
    onUpdateProfile: ((SoundProfile) -> SoundProfile) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 3D Spatial & Surround Engine
        item {
            SectionCard(
                title = "3D Spatial & Surround Engine",
                subtitle = "Dolby-inspired soundstage widening, headphone crossfeed & acoustic room"
            ) {
                StudioSlider(
                    label = "3D Surround Virtualizer",
                    valueText = "${(profile.virtualizerStrength * 100f).roundToInt()}%",
                    value = profile.virtualizerStrength,
                    valueRange = 0f..1f,
                    accentColor = AetherColors.Violet,
                    enabled = profile.masterEnabled,
                    onValueChange = { v ->
                        onUpdateProfile { it.copy(virtualizerStrength = v, surroundStage = v) }
                    }
                )
                StudioSlider(
                    label = "Stereo Width (Mid-Side)",
                    subtitle = "Narrow mono (0%) to ultra-wide panoramic stage (200%)",
                    valueText = "${(profile.stereoWidth * 100f).roundToInt()}%",
                    value = profile.stereoWidth,
                    valueRange = 0f..2f,
                    accentColor = AetherColors.Cyan,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(stereoWidth = v) } }
                )
                StudioSlider(
                    label = "Headphone Crossfeed",
                    subtitle = "Natural speaker-like imaging to reduce headphone fatigue",
                    valueText = "${(profile.crossfeedStrength * 100f).roundToInt()}%",
                    value = profile.crossfeedStrength,
                    valueRange = 0f..1f,
                    accentColor = AetherColors.Emerald,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(crossfeedStrength = v) } }
                )

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Acoustic Reverb Space",
                    color = AetherColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReverbSpace.entries.forEach { space ->
                        val selected = profile.reverbSpace == space
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateProfile { it.copy(reverbSpace = space) } },
                            label = { Text(space.displayName, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AetherColors.Violet.copy(alpha = 0.24f),
                                selectedLabelColor = AetherColors.TextPrimary
                            )
                        )
                    }
                }
            }
        }

        // 2. Bass Power, De-Harshness, Warmth & Balance
        item {
            SectionCard(
                title = "Bass Engine, De-Harshness & Warmth",
                subtitle = "Psychoacoustic bass, sibilance tamer, tube warmth & L/R channel balance"
            ) {
                StudioSlider(
                    label = "Hardware Bass Boost",
                    valueText = "${(profile.bassBoostStrength * 100f).roundToInt()}%",
                    value = profile.bassBoostStrength,
                    valueRange = 0f..1f,
                    accentColor = AetherColors.Cyan,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(bassBoostStrength = v) } }
                )
                StudioSlider(
                    label = "Sub-Bass Harmonic Exciter",
                    subtitle = "Synthesizes rich low harmonics so small speakers sound deeper",
                    valueText = "${(profile.subBassExciter * 100f).roundToInt()}%",
                    value = profile.subBassExciter,
                    valueRange = 0f..1f,
                    accentColor = AetherColors.Amber,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(subBassExciter = v) } }
                )
                StudioSlider(
                    label = "De-Esser / Harshness Smoother",
                    subtitle = "Tames piercing 5.5–8.5 kHz 'S'/'T' sharpness on bright earbuds",
                    valueText = "${(profile.deHarshness * 100f).roundToInt()}%",
                    value = profile.deHarshness,
                    valueRange = 0f..1f,
                    accentColor = AetherColors.Emerald,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(deHarshness = v) } }
                )
                StudioSlider(
                    label = "Analog Tube Warmth",
                    subtitle = "Warm low-mid bloom & silky upper harmonic softening",
                    valueText = "${(profile.tubeWarmth * 100f).roundToInt()}%",
                    value = profile.tubeWarmth,
                    valueRange = 0f..1f,
                    accentColor = AetherColors.Amber,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(tubeWarmth = v) } }
                )

                val balanceText = when {
                    profile.channelBalance < -0.03f ->
                        "L ${(-profile.channelBalance * 100f).roundToInt()}%"
                    profile.channelBalance > 0.03f ->
                        "R ${(profile.channelBalance * 100f).roundToInt()}%"
                    else -> "Center"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (kotlin.math.abs(profile.channelBalance) > 0.02f) {
                        TextButton(onClick = { onUpdateProfile { it.copy(channelBalance = 0f) } }) {
                            Text("Center L/R", color = AetherColors.Cyan, fontSize = 11.5.sp)
                        }
                    }
                }
                StudioSlider(
                    label = "Left / Right Channel Balance",
                    valueText = balanceText,
                    value = profile.channelBalance,
                    valueRange = -1f..1f,
                    accentColor = AetherColors.Emerald,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(channelBalance = v) } }
                )

                Spacer(Modifier.height(4.dp))
                SettingToggleRow(
                    title = "Phone Speaker Rattle Protection",
                    subtitle = "High-passes ultra-low <72 Hz rumble when using built-in speaker",
                    checked = profile.speakerProtection,
                    accentColor = AetherColors.Emerald,
                    onCheckedChange = { checked ->
                        onUpdateProfile { it.copy(speakerProtection = checked) }
                    }
                )
            }
        }

        // 3. 4-Band Multi-Band Compressor (MBC)
        item {
            SectionCard(
                title = "4-Band Multi-Band Compressor",
                subtitle = "Studio punch & dynamic density across frequency ranges",
                trailing = {
                    Switch(
                        checked = profile.mbcEnabled,
                        onCheckedChange = { checked ->
                            onUpdateProfile { it.copy(mbcEnabled = checked) }
                        }
                    )
                }
            ) {
                profile.mbcBands.forEachIndexed { idx, band ->
                    if (idx > 0) {
                        HorizontalDivider(
                            color = AetherColors.Border.copy(alpha = 0.6f),
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${band.label} (≤ ${band.cutoffHz.roundToInt()} Hz)",
                            color = AetherColors.Cyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Switch(
                            checked = band.enabled,
                            onCheckedChange = { checked ->
                                onUpdateProfile { p ->
                                    val next = p.mbcBands.toMutableList()
                                    next[idx] = band.copy(enabled = checked)
                                    p.copy(mbcBands = next)
                                }
                            }
                        )
                    }
                    StudioSlider(
                        label = "Threshold",
                        valueText = String.format(Locale.US, "%.1f dB", band.thresholdDb),
                        value = band.thresholdDb,
                        valueRange = -40f..0f,
                        enabled = profile.masterEnabled && profile.mbcEnabled && band.enabled,
                        onValueChange = { th ->
                            onUpdateProfile { p ->
                                val next = p.mbcBands.toMutableList()
                                next[idx] = band.copy(thresholdDb = th)
                                p.copy(mbcBands = next)
                            }
                        }
                    )
                    StudioSlider(
                        label = "Ratio",
                        valueText = String.format(Locale.US, "%.1f : 1", band.ratio),
                        value = band.ratio,
                        valueRange = 1f..10f,
                        accentColor = AetherColors.Violet,
                        enabled = profile.masterEnabled && profile.mbcEnabled && band.enabled,
                        onValueChange = { r ->
                            onUpdateProfile { p ->
                                val next = p.mbcBands.toMutableList()
                                next[idx] = band.copy(ratio = r)
                                p.copy(mbcBands = next)
                            }
                        }
                    )
                    StudioSlider(
                        label = "Makeup Gain",
                        valueText = String.format(Locale.US, "%+.1f dB", band.postGainDb),
                        value = band.postGainDb,
                        valueRange = -6f..12f,
                        accentColor = AetherColors.Amber,
                        enabled = profile.masterEnabled && profile.mbcEnabled && band.enabled,
                        onValueChange = { g ->
                            onUpdateProfile { p ->
                                val next = p.mbcBands.toMutableList()
                                next[idx] = band.copy(postGainDb = g)
                                p.copy(mbcBands = next)
                            }
                        }
                    )
                }
            }
        }

        // 4. Master Safety Limiter
        item {
            SectionCard(
                title = "Master Soft-Knee Limiter",
                subtitle = "Prevents digital clipping & distortion at maximum loudness",
                trailing = {
                    Switch(
                        checked = profile.limiter.enabled,
                        onCheckedChange = { checked ->
                            onUpdateProfile { it.copy(limiter = it.limiter.copy(enabled = checked)) }
                        }
                    )
                }
            ) {
                StudioSlider(
                    label = "Ceiling Threshold",
                    valueText = String.format(Locale.US, "%.1f dBFS", profile.limiter.thresholdDb),
                    value = profile.limiter.thresholdDb,
                    valueRange = -12f..-0.1f,
                    accentColor = AetherColors.Emerald,
                    enabled = profile.masterEnabled && profile.limiter.enabled,
                    onValueChange = { th ->
                        onUpdateProfile { it.copy(limiter = it.limiter.copy(thresholdDb = th)) }
                    }
                )
                StudioSlider(
                    label = "Limiter Ratio",
                    valueText = String.format(Locale.US, "%.0f : 1", profile.limiter.ratio),
                    value = profile.limiter.ratio,
                    valueRange = 2f..20f,
                    accentColor = AetherColors.Cyan,
                    enabled = profile.masterEnabled && profile.limiter.enabled,
                    onValueChange = { r ->
                        onUpdateProfile { it.copy(limiter = it.limiter.copy(ratio = r)) }
                    }
                )
                StudioSlider(
                    label = "Release Time",
                    valueText = "${profile.limiter.releaseMs.roundToInt()} ms",
                    value = profile.limiter.releaseMs,
                    valueRange = 15f..300f,
                    accentColor = AetherColors.Amber,
                    enabled = profile.masterEnabled && profile.limiter.enabled,
                    onValueChange = { rel ->
                        onUpdateProfile { it.copy(limiter = it.limiter.copy(releaseMs = rel)) }
                    }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
