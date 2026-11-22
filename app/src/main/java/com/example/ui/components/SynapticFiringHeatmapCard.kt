package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.SynapticFiringEvent
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NoirVioletPrimary
import com.example.ui.theme.SlateSurface
import java.util.Locale
import kotlin.math.ln

enum class SynapticHeatBand(val label: String) {
    DORMANT("Dormant"),
    WARM("Warm"),
    ACTIVE("Active"),
    HOT("Hot"),
    PEAK_FOCUS("Peak Focus")
}

data class SynapticHeatmapCell(
    val nodeId: String,
    val topicLabel: String,
    val domain: String,
    val intensity: Float,          // 0f..1f normalized firing intensity
    val rawEnergy: Float,
    val firingCount: Long,
    val recentEventBoost: Float,
    val heatBand: SynapticHeatBand
)

data class SynapticHeatmapSnapshot(
    val cells: List<SynapticHeatmapCell> = emptyList(),
    val primaryFocusTopic: String = "No active nodes",
    val primaryFocusDomain: String = "Idle",
    val peakIntensity: Float = 0f,
    val meanIntensity: Float = 0f,
    val hotNodeCount: Int = 0,
    val domainFocusSummary: List<Pair<String, Float>> = emptyList()
)

/**
 * Pure-Kotlin analyzer that fuses Room [HebbianMemoryNodeEntity] state with live
 * [SynapticFiringEvent] stream activity to compute real-time synaptic firing intensity
 * per memory node and identify Sarah's primary focus topics.
 */
object SynapticHeatmapAnalyzer {

    fun buildSnapshot(
        hebbianNodes: List<HebbianMemoryNodeEntity>,
        recentEvents: List<SynapticFiringEvent>,
        nowMs: Long = System.currentTimeMillis(),
        maxCells: Int = 12
    ): SynapticHeatmapSnapshot {
        val recentWindowEvents = recentEvents.take(48)

        val rawCells: List<SynapticHeatmapCell> = if (hebbianNodes.isNotEmpty()) {
            val maxEnergy = hebbianNodes.maxOf { it.activationEnergy.coerceAtLeast(0.01f) }
            val maxWeight = hebbianNodes.maxOf { kotlin.math.abs(it.synapticWeight).coerceAtLeast(0.01f) }

            hebbianNodes.map { node ->
                val normEnergy = (node.activationEnergy.coerceAtLeast(0f) / maxEnergy).coerceIn(0f, 1f)
                val normWeight = (kotlin.math.abs(node.synapticWeight) / maxWeight).coerceIn(0f, 1f)
                val freqFactor = (ln(node.firingCount.coerceAtLeast(1L).toDouble() + 1.0) / 4.2).toFloat().coerceIn(0f, 1f)

                val ageSec = ((nowMs - node.lastFiredAtMs).coerceAtLeast(0L) / 1000f)
                val recencyFactor = when {
                    ageSec <= 15f -> 1.0f
                    ageSec <= 60f -> 0.82f
                    ageSec <= 300f -> 0.62f
                    ageSec <= 1800f -> 0.42f
                    else -> 0.25f
                }

                // Live boost from matching recent synaptic firing events
                val nodeLower = node.conceptLabel.lowercase(Locale.US)
                val domainLower = node.domain.lowercase(Locale.US)
                val matchingEvents = recentWindowEvents.filter { ev ->
                    val evConcept = ev.conceptLabel.lowercase(Locale.US)
                    val evExpert = ev.expertLabel.lowercase(Locale.US)
                    evConcept.contains(nodeLower) ||
                        nodeLower.contains(evConcept) ||
                        evExpert.contains(domainLower)
                }
                val eventBoost = if (matchingEvents.isNotEmpty()) {
                    val newestAgeSec = ((nowMs - matchingEvents.maxOf { it.timestampMs }).coerceAtLeast(0L) / 1000f)
                    val freshness = if (newestAgeSec <= 30f) 1.0f else if (newestAgeSec <= 120f) 0.65f else 0.35f
                    (matchingEvents.size * 0.14f * freshness).coerceIn(0f, 0.42f)
                } else {
                    0f
                }

                val intensity = (
                    normEnergy * 0.38f +
                        normWeight * 0.16f +
                        freqFactor * 0.16f +
                        recencyFactor * 0.18f +
                        eventBoost
                    ).coerceIn(0.04f, 1f)

                SynapticHeatmapCell(
                    nodeId = node.nodeId,
                    topicLabel = node.conceptLabel.ifBlank { node.domain },
                    domain = node.domain.ifBlank { "Memory" },
                    intensity = intensity,
                    rawEnergy = node.activationEnergy,
                    firingCount = node.firingCount,
                    recentEventBoost = eventBoost,
                    heatBand = classifyBand(intensity)
                )
            }
        } else if (recentWindowEvents.isNotEmpty()) {
            // Fallback: aggregate live synaptic firing events directly by concept when Room nodes haven't populated yet
            val grouped = recentWindowEvents.groupBy { it.conceptLabel.ifBlank { it.expertLabel } }
            val maxEnergy = grouped.values.maxOf { list -> list.maxOf { it.synapticEnergy }.coerceAtLeast(0.01f) }
            grouped.entries.map { (concept, evs) ->
                val peakEvEnergy = evs.maxOf { it.synapticEnergy }
                val intensity = ((peakEvEnergy / maxEnergy) * 0.65f + (evs.size * 0.12f)).coerceIn(0.10f, 1f)
                SynapticHeatmapCell(
                    nodeId = "live_${concept.hashCode()}",
                    topicLabel = concept,
                    domain = evs.first().expertLabel,
                    intensity = intensity,
                    rawEnergy = peakEvEnergy,
                    firingCount = evs.size.toLong(),
                    recentEventBoost = 0.25f,
                    heatBand = classifyBand(intensity)
                )
            }
        } else {
            emptyList()
        }

        val sorted = rawCells
            .sortedWith(compareByDescending<SynapticHeatmapCell> { it.intensity }.thenByDescending { it.firingCount })
            .take(maxCells)

        if (sorted.isEmpty()) {
            return SynapticHeatmapSnapshot()
        }

        val top = sorted.first()
        val mean = sorted.map { it.intensity }.average().toFloat()
        val hotCount = sorted.count { it.intensity >= 0.65f }
        val domainSummary = sorted
            .groupBy { it.domain }
            .mapValues { (_, list) -> list.map { it.intensity }.average().toFloat() }
            .entries
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key to it.value }

        return SynapticHeatmapSnapshot(
            cells = sorted,
            primaryFocusTopic = top.topicLabel,
            primaryFocusDomain = top.domain,
            peakIntensity = top.intensity,
            meanIntensity = mean,
            hotNodeCount = hotCount,
            domainFocusSummary = domainSummary
        )
    }

    private fun classifyBand(intensity: Float): SynapticHeatBand = when {
        intensity >= 0.85f -> SynapticHeatBand.PEAK_FOCUS
        intensity >= 0.65f -> SynapticHeatBand.HOT
        intensity >= 0.45f -> SynapticHeatBand.ACTIVE
        intensity >= 0.25f -> SynapticHeatBand.WARM
        else -> SynapticHeatBand.DORMANT
    }
}

/**
 * Admin Dashboard Real-Time Synaptic Firing Intensity Heatmap component.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SynapticFiringHeatmapCard(
    hebbianNodes: List<HebbianMemoryNodeEntity>,
    recentEvents: List<SynapticFiringEvent>,
    onFirePulse: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val snapshot = remember(hebbianNodes, recentEvents) {
        SynapticHeatmapAnalyzer.buildSnapshot(
            hebbianNodes = hebbianNodes,
            recentEvents = recentEvents
        )
    }
    var selectedNodeId by remember(snapshot.cells) {
        mutableStateOf(snapshot.cells.firstOrNull()?.nodeId)
    }
    val selectedCell = snapshot.cells.firstOrNull { it.nodeId == selectedNodeId } ?: snapshot.cells.firstOrNull()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, GraphiteBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("synaptic_heatmap_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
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
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = "Synaptic firing heatmap",
                        tint = CoralPrimary
                    )
                    Column {
                        Text(
                            text = "Synaptic Firing Heatmap",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Real-time memory node firing intensity",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    label = if (snapshot.cells.isEmpty()) "IDLE" else "PEAK ${(snapshot.peakIntensity * 100).toInt()}%",
                    color = if (snapshot.peakIntensity >= 0.75f) CrimsonAlert else CoralPrimary
                )
            }

            // Primary Focus & Domain Summary Pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    label = "FOCUS: ${snapshot.primaryFocusTopic.take(22)}",
                    color = CoralPrimary
                )
                StatusPill(
                    label = "${snapshot.hotNodeCount} HOT NODES",
                    color = AmberSecondary
                )
                StatusPill(
                    label = "MEAN ${(snapshot.meanIntensity * 100).toInt()}%",
                    color = CyanTertiary
                )
            }

            if (snapshot.cells.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, GraphiteBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.GridView, contentDescription = null, tint = CyanTertiary)
                        Text(
                            text = "No Hebbian memory nodes have fired yet. Chat with Sarah or tap Fire Pulse to light up synaptic pathways.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // 3-column Interactive Heatmap Grid (compact, readable on phone & tablet)
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("synaptic_heatmap_grid")
                ) {
                    snapshot.cells.chunked(3).forEachIndexed { rowIndex, rowCells ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowCells.forEachIndexed { colIndex, cell ->
                                val flatIndex = rowIndex * 3 + colIndex
                                val isSelected = cell.nodeId == selectedCell?.nodeId
                                val tileColor = heatColorForIntensity(cell.intensity)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 52.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(tileColor.copy(alpha = 0.28f + cell.intensity * 0.52f))
                                        .clickable { selectedNodeId = cell.nodeId }
                                        .semantics {
                                            contentDescription = "${cell.topicLabel}, ${(cell.intensity * 100).toInt()} percent firing intensity"
                                        }
                                        .testTag("heatmap_cell_$flatIndex")
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = cell.topicLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${(cell.intensity * 100).toInt()}%",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = Color.White
                                            )
                                            Text(
                                                text = "×${cell.firingCount}",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                color = Color.White.copy(alpha = 0.85f)
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(3 - rowCells.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Selected Memory Node Focus Inspector
                selectedCell?.let { cell ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SlateSurface,
                        border = BorderStroke(1.dp, heatColorForIntensity(cell.intensity).copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("heatmap_selected_inspector")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${cell.topicLabel} (${cell.domain})",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(
                                    label = cell.heatBand.label.uppercase(Locale.US),
                                    color = heatColorForIntensity(cell.intensity)
                                )
                            }
                            Text(
                                text = "Intensity ${(cell.intensity * 100).toInt()}% • Energy=${"%.2f".format(Locale.US, cell.rawEnergy)} • Firings=${cell.firingCount} • LiveBoost=+${(cell.recentEventBoost * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = CyanTertiary
                            )
                        }
                    }
                }
            }

            // Thermal Scale Legend + Live Pulse Trigger
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Cool",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanTertiary
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        SlateSurface,
                                        CyanTertiary,
                                        EmeraldHealthy,
                                        AmberSecondary,
                                        CoralPrimary,
                                        CrimsonAlert
                                    )
                                )
                            )
                    )
                    Text(
                        text = "Peak",
                        style = MaterialTheme.typography.labelSmall,
                        color = CrimsonAlert
                    )
                }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(
                    onClick = onFirePulse,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("heatmap_pulse_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Pulse")
                }
            }
        }
    }
}

private fun heatColorForIntensity(intensity: Float): Color {
    val t = intensity.coerceIn(0f, 1f)
    return when {
        t < 0.30f -> lerp(CyanTertiary, EmeraldHealthy, t / 0.30f)
        t < 0.60f -> lerp(EmeraldHealthy, AmberSecondary, (t - 0.30f) / 0.30f)
        t < 0.85f -> lerp(AmberSecondary, CoralPrimary, (t - 0.60f) / 0.25f)
        else -> lerp(CoralPrimary, NoirVioletPrimary, (t - 0.85f) / 0.15f)
    }
}
