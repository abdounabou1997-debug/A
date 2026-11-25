package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.KnowledgeTriple
import com.example.ai.v2.NetworkGateSnapshot
import com.example.data.local.MemoryChunkEntity
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.SarahAtmosphere
import java.util.Locale

enum class MemoryStreamFilterMode(val label: String) {
    CLOUD_SYNCED("Cloud Synced"),
    ALL_SEGMENTS("All Segments")
}

data class KnowledgeGraphKeyValueSummary(
    val key: String,
    val value: String,
    val weight: Float,
    val source: String,
    val isSynced: Boolean
)

data class KnowledgeGraphSegment(
    val segmentId: String,
    val segmentKey: String,
    val isCloudSynced: Boolean,
    val syncBadge: String,
    val averageWeight: Float,
    val updatedAtMs: Long,
    val entries: List<KnowledgeGraphKeyValueSummary>
)

data class CloudMemoryStreamSnapshot(
    val segments: List<KnowledgeGraphSegment>,
    val cloudSyncedSegmentCount: Int,
    val totalKeyValuePairs: Int,
    val syncedMemoryCount: Int
)

private fun isTripleCloudSynced(
    triple: KnowledgeTriple,
    syncedMemoryTokens: Set<String>,
    syncedMemoryContents: List<String>
): Boolean {
    val srcLower = triple.source.lowercase(Locale.US)
    if (
        srcLower.contains("cloud") ||
        srcLower.contains("sync") ||
        srcLower.contains("firestore") ||
        srcLower.contains("remote")
    ) {
        return true
    }
    if (triple.metadata["syncedToCloud"]?.equals("true", ignoreCase = true) == true) {
        return true
    }
    val subjLower = triple.subject.trim().lowercase(Locale.US)
    val objLower = triple.obj.trim().lowercase(Locale.US)
    if (subjLower.isNotBlank() && (subjLower in syncedMemoryTokens || syncedMemoryContents.any { it.contains(subjLower) })) {
        return true
    }
    if (objLower.length >= 3 && syncedMemoryContents.any { it.contains(objLower) }) {
        return true
    }
    return false
}

/**
 * Aggregates live [KnowledgeTriple] edges and cloud-synced [MemoryChunkEntity] records into
 * structured knowledge-graph segments containing key-value summaries for [MemoryStreamVisualizer].
 */
fun buildCloudKnowledgeGraphSegments(
    knowledgeTriples: List<KnowledgeTriple>,
    memories: List<MemoryChunkEntity>,
    query: String = "",
    filterMode: MemoryStreamFilterMode = MemoryStreamFilterMode.CLOUD_SYNCED
): CloudMemoryStreamSnapshot {
    val syncedMemories = memories.filter { it.syncedToCloud }
    val syncedTokens = syncedMemories
        .flatMap { mem ->
            mem.tagsCsv.split(',').map { it.trim().lowercase(Locale.US) }
        }
        .filter { it.isNotBlank() }
        .toSet()
    val syncedContents = syncedMemories.map { it.content.lowercase(Locale.US) }

    val groupedTriples = linkedMapOf<String, MutableList<KnowledgeTriple>>()
    knowledgeTriples.forEach { triple ->
        val cleanSubject = triple.subject.trim()
        if (cleanSubject.isBlank() || triple.predicate.isBlank() || triple.obj.isBlank()) return@forEach
        val normKey = cleanSubject.lowercase(Locale.US)
        groupedTriples.getOrPut(normKey) { mutableListOf() }.add(triple)
    }

    val rawSegments = mutableListOf<KnowledgeGraphSegment>()

    groupedTriples.entries.forEachIndexed { idx, (_, group) ->
        val canonicalSubject = group.first().subject.trim()
        val kvSummaries = mutableListOf<KnowledgeGraphKeyValueSummary>()
        var anyTripleSynced = false
        var weightSum = 0f
        var latestUpdated = 0L

        group.forEach { triple ->
            val synced = isTripleCloudSynced(triple, syncedTokens, syncedContents)
            if (synced) anyTripleSynced = true
            weightSum += triple.weight
            if (triple.updatedAtMs > latestUpdated) latestUpdated = triple.updatedAtMs

            kvSummaries += KnowledgeGraphKeyValueSummary(
                key = triple.predicate.trim().replace('_', ' ').uppercase(Locale.US),
                value = triple.obj.trim(),
                weight = triple.weight,
                source = triple.source.ifBlank { "seed" },
                isSynced = synced
            )

            triple.metadata.forEach { (metaK, metaV) ->
                if (!metaK.equals("syncedToCloud", ignoreCase = true) && metaK.isNotBlank() && metaV.isNotBlank()) {
                    kvSummaries += KnowledgeGraphKeyValueSummary(
                        key = metaK.trim().replace('_', ' ').uppercase(Locale.US),
                        value = metaV.trim(),
                        weight = triple.weight,
                        source = "meta",
                        isSynced = synced
                    )
                }
            }
        }

        // Attach matching synced memory summary if present for this segment key
        val matchingSyncedMem = syncedMemories.firstOrNull { mem ->
            val subjLower = canonicalSubject.lowercase(Locale.US)
            mem.tagsCsv.contains(subjLower, ignoreCase = true) ||
                mem.content.contains(subjLower, ignoreCase = true)
        }
        if (matchingSyncedMem != null) {
            anyTripleSynced = true
            kvSummaries += KnowledgeGraphKeyValueSummary(
                key = "SYNC MEMORY",
                value = matchingSyncedMem.content.trim().take(96),
                weight = matchingSyncedMem.importance.toFloat().coerceIn(0.1f, 1f),
                source = matchingSyncedMem.source,
                isSynced = true
            )
            if (matchingSyncedMem.createdAtMs > latestUpdated) {
                latestUpdated = matchingSyncedMem.createdAtMs
            }
        }

        val distinctEntries = kvSummaries.distinctBy { "${it.key}::${it.value.lowercase(Locale.US)}" }
        val avgWeight = (weightSum / group.size.coerceAtLeast(1)).coerceIn(0f, 5f)
        val badge = when {
            anyTripleSynced && group.any { !isTripleCloudSynced(it, syncedTokens, syncedContents) } -> "HYBRID SYNC"
            anyTripleSynced -> "CLOUD SYNCED"
            else -> "LOCAL CACHE"
        }

        val safeSlug = canonicalSubject.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "seg_$idx" }

        rawSegments += KnowledgeGraphSegment(
            segmentId = safeSlug,
            segmentKey = canonicalSubject,
            isCloudSynced = anyTripleSynced,
            syncBadge = badge,
            averageWeight = avgWeight,
            updatedAtMs = latestUpdated,
            entries = distinctEntries
        )
    }

    // If cloud-synced memories exist with tags that didn't match an explicit triple yet, expose them as cloud segments
    if (rawSegments.none { it.isCloudSynced } && syncedMemories.isNotEmpty()) {
        syncedMemories.take(6).forEachIndexed { idx, mem ->
            val tagKey = mem.tagsCsv.split(',')
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?: mem.source.uppercase(Locale.US)
            val safeSlug = "${tagKey.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")}_$idx"
            rawSegments += KnowledgeGraphSegment(
                segmentId = safeSlug,
                segmentKey = tagKey,
                isCloudSynced = true,
                syncBadge = "CLOUD SYNCED",
                averageWeight = mem.importance.toFloat().coerceIn(0.1f, 1f),
                updatedAtMs = mem.createdAtMs,
                entries = listOf(
                    KnowledgeGraphKeyValueSummary(
                        key = "SOURCE",
                        value = mem.source.uppercase(Locale.US),
                        weight = 1f,
                        source = mem.source,
                        isSynced = true
                    ),
                    KnowledgeGraphKeyValueSummary(
                        key = "SUMMARY",
                        value = mem.content.trim().take(120),
                        weight = mem.importance.toFloat().coerceIn(0.1f, 1f),
                        source = "firestore",
                        isSynced = true
                    )
                )
            )
        }
    }

    val cleanQuery = query.trim()
    val filtered = rawSegments
        .asSequence()
        .filter { seg ->
            filterMode == MemoryStreamFilterMode.ALL_SEGMENTS || seg.isCloudSynced
        }
        .filter { seg ->
            cleanQuery.isBlank() ||
                seg.segmentKey.contains(cleanQuery, ignoreCase = true) ||
                seg.syncBadge.contains(cleanQuery, ignoreCase = true) ||
                seg.entries.any {
                    it.key.contains(cleanQuery, ignoreCase = true) ||
                        it.value.contains(cleanQuery, ignoreCase = true)
                }
        }
        .sortedWith(
            compareByDescending<KnowledgeGraphSegment> { it.isCloudSynced }
                .thenByDescending { it.averageWeight }
                .thenByDescending { it.updatedAtMs }
        )
        .toList()

    return CloudMemoryStreamSnapshot(
        segments = filtered,
        cloudSyncedSegmentCount = rawSegments.count { it.isCloudSynced },
        totalKeyValuePairs = filtered.sumOf { it.entries.size },
        syncedMemoryCount = syncedMemories.size
    )
}

/**
 * Scrollable visualizer for active cloud-synced Knowledge Graph segments rendered as structured
 * key-value summary cards inside [SarahStageHost].
 */
@Composable
fun MemoryStreamVisualizer(
    knowledgeTriples: List<KnowledgeTriple>,
    memories: List<MemoryChunkEntity>,
    networkGate: NetworkGateSnapshot,
    atmosphere: SarahAtmosphere,
    isExpanded: Boolean,
    queryText: String = "",
    isCloudSyncing: Boolean = false,
    cloudSyncSummary: String = "",
    onInspectSegment: (KnowledgeGraphSegment) -> Unit = {},
    onTriggerConsolidate: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var filterMode by remember { mutableStateOf(MemoryStreamFilterMode.CLOUD_SYNCED) }

    val snapshot = remember(knowledgeTriples, memories, queryText, filterMode) {
        buildCloudKnowledgeGraphSegments(
            knowledgeTriples = knowledgeTriples,
            memories = memories,
            query = queryText,
            filterMode = filterMode
        )
    }

    val pulseTransition = rememberInfiniteTransition(label = "memory_stream_pulse")
    val livePulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isCloudSyncing) 550 else 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "memory_stream_dot_alpha"
    )

    val headerAccent by animateColorAsState(
        targetValue = when {
            networkGate.localOnlyEnabled -> AmberSecondary
            isCloudSyncing -> CyanTertiary
            snapshot.cloudSyncedSegmentCount > 0 -> EmeraldHealthy
            else -> atmosphere.accentPrimary
        },
        label = "memory_stream_accent"
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("stage_memory_stream_visualizer")
    ) {
        // Memory Stream Header + Filter Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .alpha(livePulseAlpha)
                        .background(headerAccent)
                )
                Icon(
                    imageVector = when {
                        networkGate.localOnlyEnabled -> Icons.Rounded.CloudOff
                        isCloudSyncing -> Icons.Rounded.Sync
                        else -> Icons.Rounded.CloudDone
                    },
                    contentDescription = null,
                    tint = headerAccent,
                    modifier = Modifier.size(15.dp)
                )
                Column {
                    Text(
                        text = if (isCloudSyncing) "Memory Stream • Syncing…" else "Memory Stream",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (cloudSyncSummary.isNotBlank() && isCloudSyncing) {
                            cloudSyncSummary
                        } else {
                            "${snapshot.cloudSyncedSegmentCount} cloud segments • ${snapshot.totalKeyValuePairs} KV summaries"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                        color = headerAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = {
                    filterMode = if (filterMode == MemoryStreamFilterMode.CLOUD_SYNCED) {
                        MemoryStreamFilterMode.ALL_SEGMENTS
                    } else {
                        MemoryStreamFilterMode.CLOUD_SYNCED
                    }
                },
                shape = RoundedCornerShape(999.dp),
                color = headerAccent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, headerAccent.copy(alpha = 0.5f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("stage_memory_stream_filter_chip")
            ) {
                Text(
                    text = filterMode.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = headerAccent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // Scrollable Key-Value Summary Segments List
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = if (isExpanded) 250.dp else 130.dp)
                .verticalScroll(rememberScrollState())
                .testTag("stage_memory_stream_list")
        ) {
            if (snapshot.segments.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = atmosphere.surfaceElevated.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stage_memory_stream_empty")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = null,
                            tint = CyanTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (filterMode == MemoryStreamFilterMode.CLOUD_SYNCED && knowledgeTriples.isNotEmpty()) {
                                "No cloud-synced segments match yet. Switch to All Segments or sync."
                            } else {
                                "No Knowledge Graph segments recorded yet. Consolidate or chat with Sarah."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (filterMode == MemoryStreamFilterMode.CLOUD_SYNCED && knowledgeTriples.isNotEmpty()) {
                            TextButton(
                                onClick = { filterMode = MemoryStreamFilterMode.ALL_SEGMENTS },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Show All")
                            }
                        } else {
                            TextButton(
                                onClick = onTriggerConsolidate,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Consolidate")
                            }
                        }
                    }
                }
            } else {
                snapshot.segments.forEach { segment ->
                    val segAccent = if (segment.isCloudSynced) EmeraldHealthy else CyanTertiary
                    Surface(
                        onClick = { onInspectSegment(segment) },
                        shape = RoundedCornerShape(12.dp),
                        color = atmosphere.surfaceElevated.copy(alpha = 0.92f),
                        border = BorderStroke(
                            width = 1.dp,
                            brush = Brush.horizontalGradient(
                                listOf(
                                    segAccent.copy(alpha = 0.55f),
                                    atmosphere.border.copy(alpha = 0.75f)
                                )
                            )
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("memory_stream_segment_${segment.segmentId}")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = segment.segmentKey,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    StatusPill(
                                        label = segment.syncBadge,
                                        color = segAccent
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "w=${String.format(Locale.US, "%.2f", segment.averageWeight)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = CyanTertiary
                                )
                            }

                            HorizontalDivider(color = atmosphere.border.copy(alpha = 0.35f))

                            // Key-Value Summaries inside this Knowledge Graph Segment
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                segment.entries.forEach { kv ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = (if (kv.isSynced) EmeraldHealthy else CyanTertiary).copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = kv.key,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = if (kv.isSynced) EmeraldHealthy else CyanTertiary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = kv.value,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
