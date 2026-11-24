package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ai.KgNodeKind
import com.example.ai.KgVisualNode
import com.example.ai.KnowledgeGraphFilter
import com.example.ai.KnowledgeTriple
import com.example.ai.LinkedKnowledgeGraph
import com.example.ai.RoomKnowledgeGraphLinker
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NoirVioletPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Interactive KnowledgeGraph component linking Room database memory nodes & Hebbian concepts
 * with visual relationships and entities Sarah learned from web research.
 */
@Composable
fun KnowledgeGraph(
    memories: List<MemoryChunkEntity>,
    hebbianNodes: List<HebbianMemoryNodeEntity>,
    triples: List<KnowledgeTriple>,
    modifier: Modifier = Modifier
) {
    var activeFilter by remember { mutableStateOf(KnowledgeGraphFilter.ALL) }
    val graph = remember(memories, hebbianNodes, triples, activeFilter) {
        RoomKnowledgeGraphLinker.build(
            memories = memories,
            hebbianNodes = hebbianNodes,
            triples = triples,
            filter = activeFilter
        )
    }

    var selectedNodeId by remember(graph.nodes) {
        mutableStateOf(graph.nodes.firstOrNull()?.id)
    }
    val selectedNode = remember(graph.nodes, selectedNodeId) {
        graph.nodes.firstOrNull { it.id == selectedNodeId } ?: graph.nodes.firstOrNull()
    }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val nodePositions = remember(graph.nodes, canvasSize) {
        computeRadialNodeLayout(graph.nodes, canvasSize)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("knowledge_graph_component")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Header & Metrics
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
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = "Room and Web Research Knowledge Graph",
                        tint = AmberSecondary
                    )
                    Column {
                        Text(
                            text = "Room ↔ Web Knowledge Graph",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (graph.cameraObjectCount > 0) {
                                "${graph.webEntityCount} web • ${graph.cameraObjectCount} camera • ${graph.linkedRoomMemoryCount} Room • ${graph.relationshipCount} edges"
                            } else {
                                "${graph.webEntityCount} web entities • ${graph.linkedRoomMemoryCount} Room links • ${graph.relationshipCount} edges"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    label = "${graph.nodes.size} NODES",
                    color = CyanTertiary
                )
            }

            // 2. Source Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KnowledgeGraphFilter.entries.forEach { filterOption ->
                    val selected = activeFilter == filterOption
                    val chipAccent = when (filterOption) {
                        KnowledgeGraphFilter.ALL -> CyanTertiary
                        KnowledgeGraphFilter.WEB_RESEARCH -> AmberSecondary
                        KnowledgeGraphFilter.CAMERA_VISION -> NoirVioletPrimary
                        KnowledgeGraphFilter.ROOM_LINKS -> EmeraldHealthy
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) chipAccent.copy(alpha = 0.2f) else SlateSurface,
                        border = BorderStroke(1.dp, if (selected) chipAccent else GraphiteBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { activeFilter = filterOption }
                            .testTag("kg_filter_${filterOption.name}")
                    ) {
                        Text(
                            text = filterOption.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (selected) chipAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 3. Interactive Visual Node-Link Canvas
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianBg,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (graph.nodes.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .padding(16.dp)
                            .testTag("knowledge_graph_canvas")
                    ) {
                        Text(
                            text = "Run Web Research or chat with Sarah to link Room memory nodes and entities here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(184.dp)
                            .onSizeChanged { canvasSize = it }
                            .pointerInput(nodePositions) {
                                detectTapGestures { tapOffset ->
                                    val hit = nodePositions.entries.minByOrNull { (_, pos) ->
                                        hypot(pos.x - tapOffset.x, pos.y - tapOffset.y)
                                    }
                                    if (hit != null && hypot(hit.value.x - tapOffset.x, hit.value.y - tapOffset.y) <= 44.dp.toPx()) {
                                        selectedNodeId = hit.key
                                    }
                                }
                            }
                            .testTag("knowledge_graph_canvas")
                    ) {
                        // Draw edges first
                        graph.edges.forEach { edge ->
                            val start = nodePositions[edge.sourceId] ?: return@forEach
                            val end = nodePositions[edge.targetId] ?: return@forEach
                            val touchesSelected = selectedNode != null &&
                                (edge.sourceId == selectedNode.id || edge.targetId == selectedNode.id)
                            val edgeColor = when {
                                touchesSelected && edge.isCameraVision -> NoirVioletPrimary
                                touchesSelected && edge.isWebResearch -> AmberSecondary
                                touchesSelected -> CyanTertiary
                                edge.isCameraVision -> NoirVioletPrimary.copy(alpha = 0.48f)
                                edge.isWebResearch -> AmberSecondary.copy(alpha = 0.42f)
                                else -> GraphiteBorder.copy(alpha = 0.55f)
                            }
                            drawLine(
                                color = edgeColor,
                                start = start,
                                end = end,
                                strokeWidth = (if (touchesSelected) 2.5.dp else 1.4.dp).toPx(),
                                cap = StrokeCap.Round
                            )
                        }

                        // Draw nodes
                        graph.nodes.forEach { node ->
                            val center = nodePositions[node.id] ?: return@forEach
                            val color = nodeKindColor(node.kind)
                            val isSelected = node.id == selectedNode?.id
                            val baseRadius = (7f + (node.degree.coerceAtMost(5) * 1.4f)).dp.toPx()

                            if (isSelected) {
                                drawCircle(
                                    color = color.copy(alpha = 0.28f),
                                    radius = baseRadius + 7.dp.toPx(),
                                    center = center
                                )
                            } else if (node.isWebResearch) {
                                drawCircle(
                                    color = AmberSecondary.copy(alpha = 0.16f),
                                    radius = baseRadius + 3.dp.toPx(),
                                    center = center
                                )
                            }

                            drawCircle(
                                color = color,
                                radius = baseRadius,
                                center = center
                            )
                            drawCircle(
                                color = ObsidianBg,
                                radius = (baseRadius * 0.34f).coerceAtLeast(2.dp.toPx()),
                                center = center
                            )
                        }
                    }
                }
            }

            // 4. Legend Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                KgNodeKind.entries.forEach { kind ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(nodeKindColor(kind))
                        )
                        Text(
                            text = kind.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 5. Accessible Entity Chip Selector
            if (graph.nodes.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    graph.nodes.forEachIndexed { idx, node ->
                        val isSelected = node.id == selectedNode?.id
                        val color = nodeKindColor(node.kind)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) color.copy(alpha = 0.22f) else SlateSurface,
                            border = BorderStroke(1.dp, if (isSelected) color else GraphiteBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedNodeId = node.id }
                                .testTag("kg_node_chip_$idx")
                        ) {
                            Text(
                                text = node.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = if (isSelected) color else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // 6. Selected Node & Relationship Inspector
            if (selectedNode != null) {
                SelectedKgNodeInspector(
                    node = selectedNode,
                    graph = graph
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedKgNodeInspector(
    node: KgVisualNode,
    graph: LinkedKnowledgeGraph
) {
    val accent = nodeKindColor(node.kind)
    val connectedEdges = remember(node.id, graph.edges) {
        graph.edges.filter { it.sourceId == node.id || it.targetId == node.id }
    }
    val nodeLookup = remember(graph.nodes) { graph.nodes.associateBy { it.id } }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("kg_selected_node_inspector")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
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
                    Icon(
                        imageVector = when (node.kind) {
                            KgNodeKind.WEB_ENTITY -> Icons.Rounded.Language
                            KgNodeKind.CAMERA_OBJECT -> Icons.Rounded.CameraAlt
                            KgNodeKind.ROOM_MEMORY -> Icons.Rounded.Storage
                            KgNodeKind.HEBBIAN_CONCEPT -> Icons.Rounded.Memory
                            KgNodeKind.CONCEPT_ENTITY -> Icons.Rounded.Hub
                        },
                        contentDescription = node.kind.label,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = node.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    label = "${node.kind.label.uppercase(Locale.US)} • ${node.source.uppercase(Locale.US)}",
                    color = accent
                )
            }

            Text(
                text = node.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (node.metadata.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    node.metadata.entries
                        .filter { (k, v) -> v.isNotBlank() && k != "object" }
                        .take(8)
                        .forEach { (k, v) ->
                            StatusPill(
                                label = "$k: $v",
                                color = accent
                            )
                        }
                }
            }

            if (connectedEdges.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    connectedEdges.take(5).forEach { edge ->
                        val isOutgoing = edge.sourceId == node.id
                        val peer = nodeLookup[if (isOutgoing) edge.targetId else edge.sourceId]
                        val relationText = if (isOutgoing) {
                            "${node.label}  —[${edge.relation}]→  ${peer?.label ?: edge.targetId}"
                        } else {
                            "${peer?.label ?: edge.sourceId}  —[${edge.relation}]→  ${node.label}"
                        }
                        Text(
                            text = relationText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = when {
                                edge.isCameraVision -> NoirVioletPrimary
                                edge.isWebResearch -> AmberSecondary
                                else -> CyanTertiary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Text(
                    text = "Standalone node — add related web research, camera objects, or Room memories to form links.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun nodeKindColor(kind: KgNodeKind): Color = when (kind) {
    KgNodeKind.WEB_ENTITY -> AmberSecondary
    KgNodeKind.CAMERA_OBJECT -> NoirVioletPrimary
    KgNodeKind.ROOM_MEMORY -> CyanTertiary
    KgNodeKind.HEBBIAN_CONCEPT -> CoralPrimary
    KgNodeKind.CONCEPT_ENTITY -> EmeraldHealthy
}

private fun computeRadialNodeLayout(
    nodes: List<KgVisualNode>,
    canvasSize: IntSize
): Map<String, Offset> {
    if (nodes.isEmpty() || canvasSize.width <= 0 || canvasSize.height <= 0) return emptyMap()
    val cx = canvasSize.width / 2f
    val cy = canvasSize.height / 2f
    val rx = (canvasSize.width * 0.40f).coerceAtLeast(36f)
    val ry = (canvasSize.height * 0.38f).coerceAtLeast(36f)

    if (nodes.size == 1) {
        return mapOf(nodes.first().id to Offset(cx, cy))
    }

    val result = LinkedHashMap<String, Offset>(nodes.size)
    val innerCount = minOf(6, nodes.size / 2).coerceAtLeast(1)
    val innerNodes = nodes.take(innerCount)
    val outerNodes = nodes.drop(innerCount)

    innerNodes.forEachIndexed { idx, node ->
        val angle = (2.0 * PI * idx / innerNodes.size) - PI / 2.0
        val rScale = if (innerNodes.size == 1) 0f else 0.44f
        result[node.id] = Offset(
            x = cx + (rx * rScale * cos(angle)).toFloat(),
            y = cy + (ry * rScale * sin(angle)).toFloat()
        )
    }

    outerNodes.forEachIndexed { idx, node ->
        val angle = (2.0 * PI * idx / outerNodes.size) - PI / 3.0
        result[node.id] = Offset(
            x = cx + (rx * 0.94f * cos(angle)).toFloat(),
            y = cy + (ry * 0.94f * sin(angle)).toFloat()
        )
    }
    return result
}
