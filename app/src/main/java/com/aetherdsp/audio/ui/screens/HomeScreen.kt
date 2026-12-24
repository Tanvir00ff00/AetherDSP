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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aetherdsp.audio.nativebridge.CompiledAndroidEnginePlan
import com.aetherdsp.audio.nativebridge.CurveAnalysis
import com.aetherdsp.audio.nativebridge.SoundMode
import com.aetherdsp.audio.nativebridge.SoundProfile
import com.aetherdsp.audio.ui.components.FrequencyCurveCard
import com.aetherdsp.audio.ui.components.SectionCard
import com.aetherdsp.audio.ui.components.SettingToggleRow
import com.aetherdsp.audio.ui.components.StudioSlider
import com.aetherdsp.audio.ui.theme.AetherColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Easy & Clean main control dashboard:
 * - Live Rust 64-bit curve preview
 * - Power Volume Maximizer (up to +18 dB safe loudness boost + Dolby-style Volume Leveler)
 * - Dolby Atmos-inspired 1-tap Sound Modes
 * - Quick Tone Trio (Deep Bass, Vocal Clarity, 3D Surround Stage)
 */
@Composable
fun HomeScreen(
    profile: SoundProfile,
    curve: CurveAnalysis,
    plan: CompiledAndroidEnginePlan,
    onSelectSoundMode: (SoundMode) -> Unit,
    onUpdateProfile: ((SoundProfile) -> SoundProfile) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Live Curve & Active Mode Summary
        item {
            FrequencyCurveCard(
                curve = curve,
                parametricBands = profile.parametricBands,
                masterEnabled = profile.masterEnabled,
                autoPreampOffsetDb = plan.autoPreampOffsetDb,
                height = 132.dp
            )
        }

        // 2. Power Volume Maximizer (Loudness Enhancer + Anti-Clip Limiter)
        item {
            val isTurbo = profile.volumeBoostDb > 10f
            val boostAccent = when {
                profile.volumeBoostDb > 14f -> AetherColors.Coral
                isTurbo -> AetherColors.Amber
                else -> AetherColors.Cyan
            }
            val perceivedPct = 100 + (profile.volumeBoostDb * 10f).roundToInt()

            SectionCard(
                title = "Power Volume Maximizer",
                subtitle = if (isTurbo) {
                    "Turbo boost active • Anti-clipping limiter engaged"
                } else {
                    "Clean distortion-free loudness boost across all apps"
                },
                trailing = {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(boostAccent.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "$perceivedPct%",
                            color = boostAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            ) {
                StudioSlider(
                    label = "Loudness Boost",
                    valueText = String.format(Locale.US, "+%.1f dB", profile.volumeBoostDb),
                    value = profile.volumeBoostDb,
                    valueRange = 0f..18f,
                    accentColor = boostAccent,
                    enabled = profile.masterEnabled,
                    onValueChange = { v ->
                        onUpdateProfile { it.copy(volumeBoostDb = v) }
                    }
                )
                Spacer(Modifier.height(4.dp))
                SettingToggleRow(
                    title = "Intelligent Volume Leveler",
                    subtitle = "Balances quiet details & loud peaks like Dolby Volume",
                    checked = profile.volumeLeveler,
                    accentColor = AetherColors.Amber,
                    onCheckedChange = { checked ->
                        onUpdateProfile { it.copy(volumeLeveler = checked) }
                    }
                )
            }
        }

        // 3. Dolby Atmos-Inspired Sound Modes
        item {
            SectionCard(
                title = "Atmos-Class Sound Modes",
                subtitle = "One-tap acoustic profiles for any content"
            ) {
                val primaryModes = listOf(
                    SoundMode.DYNAMIC,
                    SoundMode.MUSIC,
                    SoundMode.CINEMA,
                    SoundMode.GAMING,
                    SoundMode.VOCAL,
                    SoundMode.MAX_LOUDNESS,
                    SoundMode.STUDIO,
                    SoundMode.CUSTOM
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    primaryModes.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { mode ->
                                SoundModeTile(
                                    mode = mode,
                                    selected = profile.soundMode == mode,
                                    enabled = profile.masterEnabled,
                                    onClick = { onSelectSoundMode(mode) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Quick Tone Trio (Easy everyday fine-tuning)
        item {
            SectionCard(
                title = "Quick Tone Shaping",
                subtitle = "Instant macro controls layered cleanly over your EQ"
            ) {
                StudioSlider(
                    label = "Deep Bass",
                    subtitle = "Low-shelf punch & weight (95 Hz)",
                    valueText = String.format(Locale.US, "%+.1f dB", profile.deepBassDb),
                    value = profile.deepBassDb,
                    valueRange = -12f..12f,
                    accentColor = AetherColors.Cyan,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(deepBassDb = v) } }
                )
                Spacer(Modifier.height(6.dp))
                StudioSlider(
                    label = "Vocal & Dialogue Clarity",
                    subtitle = "Presence & articulation (2.8 kHz)",
                    valueText = String.format(Locale.US, "%+.1f dB", profile.vocalClarityDb),
                    value = profile.vocalClarityDb,
                    valueRange = -12f..12f,
                    accentColor = AetherColors.Emerald,
                    enabled = profile.masterEnabled,
                    onValueChange = { v -> onUpdateProfile { it.copy(vocalClarityDb = v) } }
                )
                Spacer(Modifier.height(6.dp))
                StudioSlider(
                    label = "3D Surround Stage",
                    subtitle = "Virtual surround width & spatial depth",
                    valueText = "${(profile.surroundStage * 100f).roundToInt()}%",
                    value = profile.surroundStage,
                    valueRange = 0f..1f,
                    accentColor = AetherColors.Violet,
                    enabled = profile.masterEnabled,
                    onValueChange = { v ->
                        onUpdateProfile {
                            it.copy(surroundStage = v, virtualizerStrength = v)
                        }
                    }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SoundModeTile(
    mode: SoundMode,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (mode) {
        SoundMode.MAX_LOUDNESS -> AetherColors.Amber
        SoundMode.CINEMA -> AetherColors.Violet
        SoundMode.GAMING -> AetherColors.Emerald
        else -> AetherColors.Cyan
    }

    val bgColor = if (selected) accent.copy(alpha = 0.16f) else AetherColors.SurfaceElevated
    val borderColor = if (selected) accent else AetherColors.Border

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = soundModeIcon(mode),
            contentDescription = mode.displayName,
            tint = if (selected) accent else AetherColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = mode.displayName,
                color = if (selected) AetherColors.TextPrimary else AetherColors.TextPrimary.copy(alpha = 0.9f),
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = mode.subtitle,
                color = AetherColors.TextSecondary,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun soundModeIcon(mode: SoundMode): ImageVector = when (mode) {
    SoundMode.DYNAMIC -> Icons.Rounded.AutoAwesome
    SoundMode.MUSIC -> Icons.Rounded.MusicNote
    SoundMode.CINEMA -> Icons.Rounded.Movie
    SoundMode.GAMING -> Icons.Rounded.SportsEsports
    SoundMode.VOCAL -> Icons.Rounded.RecordVoiceOver
    SoundMode.MAX_LOUDNESS -> Icons.Rounded.Bolt
    SoundMode.STUDIO -> Icons.Rounded.GraphicEq
    SoundMode.CUSTOM -> Icons.Rounded.Tune
}
