package com.aetherdsp.audio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aetherdsp.audio.nativebridge.CurveAnalysis
import com.aetherdsp.audio.nativebridge.ParametricBand
import com.aetherdsp.audio.ui.theme.AetherColors
import java.util.Locale
import kotlin.math.log10

/**
 * Renders the exact 20 Hz - 20 kHz composite frequency response computed by the
 * 64-bit Rust biquad cascade, optionally overlaid with live 24-band FFT audio spectrum bars.
 */
@Composable
fun FrequencyCurveCard(
    curve: CurveAnalysis,
    parametricBands: List<ParametricBand>,
    masterEnabled: Boolean,
    autoPreampOffsetDb: Float,
    modifier: Modifier = Modifier,
    spectrumBars: List<Float> = emptyList(),
    height: Dp = 176.dp,
    showTelemetryHeader: Boolean = true
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0D121B))
            .border(1.dp, AetherColors.Border, RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        if (showTelemetryHeader) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (spectrumBars.any { it > 0.02f }) {
                        "LIVE SPECTRUM • RUST 64-BIT"
                    } else {
                        "LIVE RESPONSE • RUST 64-BIT"
                    },
                    color = AetherColors.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniStatBadge(
                        label = String.format(Locale.US, "Peak %+.1fdB", curve.peakBoostDb),
                        color = if (curve.peakBoostDb > 6f) AetherColors.Amber else AetherColors.Cyan
                    )
                    if (autoPreampOffsetDb < -0.1f) {
                        MiniStatBadge(
                            label = String.format(Locale.US, "Auto %+.1fdB", autoPreampOffsetDb),
                            color = AetherColors.Emerald
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val minDb = -18f
                val maxDb = 18f
                val logMin = log10(20f)
                val logMax = log10(20000f)

                fun freqToX(freq: Float): Float {
                    val f = freq.coerceIn(20f, 20000f)
                    return ((log10(f) - logMin) / (logMax - logMin)) * w
                }

                fun dbToY(db: Float): Float {
                    val clamped = db.coerceIn(minDb, maxDb)
                    return ((maxDb - clamped) / (maxDb - minDb)) * h
                }

                // 0. Optional Real-Time 24-Band FFT Spectrum Bars behind curve
                if (masterEnabled && spectrumBars.isNotEmpty()) {
                    val count = spectrumBars.size
                    val gap = 4f
                    val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(2f)
                    for (i in 0 until count) {
                        val level = spectrumBars[i].coerceIn(0f, 1f)
                        if (level > 0.01f) {
                            val barH = level * h * 0.88f
                            val x = i * (barW + gap)
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        AetherColors.Violet.copy(alpha = 0.42f),
                                        AetherColors.Cyan.copy(alpha = 0.14f)
                                    ),
                                    startY = h - barH,
                                    endY = h
                                ),
                                topLeft = Offset(x, h - barH),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        }
                    }
                }

                // Vertical frequency grid lines
                val gridFreqs = listOf(30f, 60f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
                for (f in gridFreqs) {
                    val x = freqToX(f)
                    drawLine(
                        color = Color(0xFF1D2738),
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1f
                    )
                }

                // Horizontal dB grid lines
                for (db in listOf(-12f, -6f, 0f, 6f, 12f)) {
                    val y = dbToY(db)
                    drawLine(
                        color = if (db == 0f) Color(0xFF33445E) else Color(0xFF182130),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = if (db == 0f) 1.6f else 1f
                    )
                }

                val pts = curve.points
                if (pts.size >= 2) {
                    val linePath = Path()
                    val fillPath = Path()
                    val zeroY = dbToY(0f)

                    val firstX = freqToX(pts.first().frequencyHz)
                    val firstY = dbToY(pts.first().magnitudeDb)
                    linePath.moveTo(firstX, firstY)
                    fillPath.moveTo(firstX, zeroY)
                    fillPath.lineTo(firstX, firstY)

                    for (i in 1 until pts.size) {
                        val x = freqToX(pts[i].frequencyHz)
                        val y = dbToY(pts[i].magnitudeDb)
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }

                    val lastX = freqToX(pts.last().frequencyHz)
                    fillPath.lineTo(lastX, zeroY)
                    fillPath.close()

                    val accent = if (masterEnabled) AetherColors.Cyan else AetherColors.TextMuted

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.24f),
                                accent.copy(alpha = 0.02f)
                            )
                        )
                    )

                    drawPath(
                        path = linePath,
                        color = accent.copy(alpha = 0.30f),
                        style = Stroke(
                            width = 7f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    drawPath(
                        path = linePath,
                        color = accent,
                        style = Stroke(
                            width = 2.8f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Parametric node markers
                if (masterEnabled) {
                    for (band in parametricBands) {
                        if (!band.enabled) continue
                        val x = freqToX(band.frequency.toFloat())
                        val y = dbToY(band.gainDb.toFloat())
                        drawCircle(
                            color = AetherColors.Amber.copy(alpha = 0.32f),
                            radius = 10f,
                            center = Offset(x, y)
                        )
                        drawCircle(
                            color = AetherColors.Amber,
                            radius = 4.5f,
                            center = Offset(x, y)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("20Hz", "100Hz", "500Hz", "1kHz", "4kHz", "16kHz").forEach { label ->
                Text(
                    text = label,
                    color = AetherColors.TextMuted,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun MiniStatBadge(label: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
