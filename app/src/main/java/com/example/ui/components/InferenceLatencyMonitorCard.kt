package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.InferenceLatencySample
import com.example.ai.InferenceLatencySnapshot
import com.example.ai.LatencyHealthStatus
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Admin dashboard latency monitor for Sarah-Neural v1 inference times in milliseconds,
 * rendering an interactive windowed line chart with SLA threshold, percentile KPIs, and live probe controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InferenceLatencyMonitorCard(
    snapshot: InferenceLatencySnapshot,
    onRunProbe: () -> Unit,
    onClearHistory: () -> Unit,
    recentAlertsCount: Int = 0,
    onRunSelfHealCheck: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var selectedWindow by rememberSaveable { mutableIntStateOf(0) } // 0 = All (60), 20, 10
    val visibleSamples = when (selectedWindow) {
        10 -> snapshot.samples.takeLast(10)
        20 -> snapshot.samples.takeLast(20)
        else -> snapshot.samples
    }

    val statusColor = when (snapshot.healthStatus) {
        LatencyHealthStatus.OPTIMAL -> EmeraldHealthy
        LatencyHealthStatus.ELEVATED -> AmberWarning
        LatencyHealthStatus.HIGH -> CrimsonAlert
        LatencyHealthStatus.IDLE -> CyanTertiary
    }

    val trendLabel = when {
        snapshot.samples.size < 2 -> "BASELINE"
        snapshot.trendDeltaMs <= -0.2f -> "▼ ${"%.1f".format(Locale.US, abs(snapshot.trendDeltaMs))}ms"
        snapshot.trendDeltaMs >= 0.2f -> "▲ +${"%.1f".format(Locale.US, snapshot.trendDeltaMs)}ms"
        else -> "≈ STABLE"
    }
    val trendColor = when {
        snapshot.samples.size < 2 -> MaterialTheme.colorScheme.onSurfaceVariant
        snapshot.trendDeltaMs <= -0.2f -> EmeraldHealthy
        snapshot.trendDeltaMs >= 0.2f -> CoralPrimary
        else -> CyanTertiary
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("inference_latency_monitor_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = "Inference latency monitor",
                        tint = statusColor
                    )
                    Column {
                        Text(
                            text = "Sarah-Neural v1 Inference Latency",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${snapshot.totalInferences} forward passes • SLA ≤ ${snapshot.slaTargetMs.toInt()}ms",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    label = snapshot.healthStatus.label,
                    color = statusColor
                )
            }

            // 2. Hero Readout + Trend + Window Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (snapshot.samples.isEmpty()) "-- ms" else "${"%.1f".format(Locale.US, snapshot.latestMs)} ms",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = statusColor
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = trendColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = trendLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = trendColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WindowPill(
                        label = "10",
                        selected = selectedWindow == 10,
                        tag = "latency_window_10",
                        onClick = { selectedWindow = 10 }
                    )
                    WindowPill(
                        label = "20",
                        selected = selectedWindow == 20,
                        tag = "latency_window_20",
                        onClick = { selectedWindow = 20 }
                    )
                    WindowPill(
                        label = "ALL",
                        selected = selectedWindow == 0,
                        tag = "latency_window_ALL",
                        onClick = { selectedWindow = 0 }
                    )
                }
            }

            // 3. Line Chart Canvas Container
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SlateSurface,
                border = BorderStroke(1.dp, GraphiteBorder.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (visibleSamples.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .testTag("inference_latency_line_chart")
                        ) {
                            Text(
                                text = "Run a neural probe or chat query to plot live Sarah-Neural v1 latency (ms).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        val chartMaxMs = max(
                            snapshot.slaTargetMs * 1.25f,
                            (visibleSamples.maxOfOrNull { it.latencyMs } ?: 25f) * 1.15f
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Peak ${"%.1f".format(Locale.US, chartMaxMs)}ms",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "SLA ${snapshot.slaTargetMs.toInt()}ms",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = AmberSecondary
                            )
                        }

                        LatencyTrendLineChart(
                            samples = visibleSamples,
                            maxMs = chartMaxMs,
                            slaTargetMs = snapshot.slaTargetMs,
                            lineColor = statusColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .testTag("inference_latency_line_chart")
                        )

                        val firstSeq = visibleSamples.first().sequenceNumber
                        val lastSeq = visibleSamples.last().sequenceNumber
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Run #$firstSeq",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Latest: ${visibleSamples.last().expertLabel} (#$lastSeq)",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = CyanTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 4. Percentile & Range KPI Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LatencyStatTile(
                    label = "AVG",
                    value = "${"%.1f".format(Locale.US, snapshot.averageMs)}ms",
                    accent = CyanTertiary,
                    modifier = Modifier.weight(1f)
                )
                LatencyStatTile(
                    label = "P50",
                    value = "${"%.1f".format(Locale.US, snapshot.p50Ms)}ms",
                    accent = EmeraldHealthy,
                    modifier = Modifier.weight(1f)
                )
                LatencyStatTile(
                    label = "P95",
                    value = "${"%.1f".format(Locale.US, snapshot.p95Ms)}ms",
                    accent = AmberSecondary,
                    modifier = Modifier.weight(1f)
                )
                LatencyStatTile(
                    label = "PEAK",
                    value = "${"%.1f".format(Locale.US, snapshot.maxMs)}ms",
                    accent = CoralPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            // 5. Controls Row
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onRunProbe,
                    colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("latency_run_probe_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Run Probe")
                }

                OutlinedButton(
                    onClick = onClearHistory,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("latency_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Reset")
                }
            }

            if (onRunSelfHealCheck != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Self-Heal Watchdog: $recentAlertsCount auto-remediated alerts",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (recentAlertsCount > 0) EmeraldHealthy else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onRunSelfHealCheck,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("latency_self_heal_test_button")
                    ) {
                        Text("Test Self-Heal")
                    }
                }
            }
        }
    }
}

@Composable
private fun LatencyTrendLineChart(
    samples: List<InferenceLatencySample>,
    maxMs: Float,
    slaTargetMs: Float,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val topPad = 8.dp.toPx()
        val bottomPad = 8.dp.toPx()
        val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)
        val safeMax = maxMs.coerceAtLeast(1f)

        // Subtle horizontal reference gridlines (25%, 50%, 75%, 100%)
        val gridDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
        for (i in 0..3) {
            val y = topPad + usableH * (i / 3f)
            drawLine(
                color = GraphiteBorder.copy(alpha = 0.45f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = gridDash
            )
        }

        // SLA threshold reference line
        val slaRatio = (slaTargetMs / safeMax).coerceIn(0f, 1f)
        val slaY = topPad + usableH * (1f - slaRatio)
        drawLine(
            color = AmberSecondary.copy(alpha = 0.7f),
            start = Offset(0f, slaY),
            end = Offset(w, slaY),
            strokeWidth = 1.25.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
        )

        if (samples.isEmpty()) return@Canvas

        val stepX = if (samples.size > 1) w / (samples.size - 1).toFloat() else 0f
        val points = samples.mapIndexed { idx, sample ->
            val x = if (samples.size > 1) idx * stepX else w / 2f
            val normY = (sample.latencyMs / safeMax).coerceIn(0f, 1f)
            val y = topPad + usableH * (1f - normY)
            Offset(x, y)
        }

        if (points.size >= 2) {
            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    val prev = points[i - 1]
                    val curr = points[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }

            val areaPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, h - bottomPad)
                lineTo(points.first().x, h - bottomPad)
                close()
            }

            drawPath(
                path = areaPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = 0.30f),
                        lineColor.copy(alpha = 0.02f)
                    ),
                    startY = topPad,
                    endY = h - bottomPad
                )
            )

            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        // Draw sample point markers (smaller for older samples, glowing beacon for latest)
        points.forEachIndexed { idx, pt ->
            val isLatest = idx == points.lastIndex
            if (isLatest) {
                drawCircle(
                    color = lineColor.copy(alpha = 0.28f),
                    radius = 7.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = lineColor,
                    radius = 3.8.dp.toPx(),
                    center = pt
                )
            } else if (points.size <= 25) {
                drawCircle(
                    color = lineColor.copy(alpha = 0.85f),
                    radius = 2.2.dp.toPx(),
                    center = pt
                )
            }
        }
    }
}

@Composable
private fun LatencyStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBg.copy(alpha = 0.72f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = accent,
            maxLines = 1
        )
    }
}

@Composable
private fun WindowPill(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) CyanTertiary.copy(alpha = 0.22f) else SlateSurface,
        border = BorderStroke(1.dp, if (selected) CyanTertiary else GraphiteBorder),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            ),
            color = if (selected) CyanTertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
