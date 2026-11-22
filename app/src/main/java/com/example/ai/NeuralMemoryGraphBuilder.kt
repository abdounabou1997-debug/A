package com.example.ai

import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralWeightMatrixEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.ln1p
import kotlin.math.sqrt

enum class MemoryLayerType(
    val id: String,
    val label: String,
    val colorHex: String
) {
    KNOWLEDGE_GRAPH("KNOWLEDGE_GRAPH", "Knowledge Graph", "#FF7A59"),
    HEBBIAN("HEBBIAN", "Hebbian Plasticity", "#5AD29D"),
    EPISODIC("EPISODIC", "Episodic Store", "#FFBE73"),
    MATRICES("MATRICES", "Weight Matrices", "#6DD3B5"),
    MARKOV("MARKOV", "Markov N-grams", "#FF9E7D")
}

data class MemoryLayerSummary(
    val layer: MemoryLayerType,
    val associationCount: Int,
    val avgStrength: Float,
    val maxStrength: Float,
    val energyScore: Float,
    val sharePercent: Float
)

data class StrengthHistogramBucket(
    val label: String,
    val minInclusive: Float,
    val maxExclusive: Float,
    val totalCount: Int,
    val kgCount: Int,
    val hebbianCount: Int,
    val episodicCount: Int,
    val markovCount: Int
)

data class MemoryGraphNode(
    val id: String,
    val label: String,
    val layer: MemoryLayerType,
    val strength: Float,
    val energy: Float,
    val detail: String,
    val isHub: Boolean = false
)

data class MemoryGraphLink(
    val sourceId: String,
    val targetId: String,
    val relation: String,
    val strength: Float,
    val layer: MemoryLayerType
)

data class NeuralMemoryDashboardModel(
    val layers: List<MemoryLayerSummary>,
    val histogram: List<StrengthHistogramBucket>,
    val nodes: List<MemoryGraphNode>,
    val links: List<MemoryGraphLink>,
    val totalAssociations: Int,
    val meanStrength: Float,
    val strongestLayer: MemoryLayerType?,
    val activeExpertLabel: String,
    val activeConfidence: Float
) {
    fun toD3JsonPayload(
        selectedLayerId: String = "ALL",
        minStrength: Float = 0f
    ): String {
        val cleanMin = minStrength.coerceIn(0f, 1f)
        val normalizedFilter = selectedLayerId.uppercase(Locale.US)

        val filteredNodes = nodes.filter { node ->
            val layerMatch = normalizedFilter == "ALL" || node.layer.id == normalizedFilter
            node.isHub || (layerMatch && node.strength >= cleanMin)
        }.let { candidate ->
            // Keep hubs only if filter is ALL or matches that hub's layer
            candidate.filter { n ->
                normalizedFilter == "ALL" || n.layer.id == normalizedFilter
            }
        }
        val validNodeIds = filteredNodes.map { it.id }.toSet()

        val filteredLinks = links.filter { link ->
            val layerMatch = normalizedFilter == "ALL" || link.layer.id == normalizedFilter
            layerMatch &&
                link.strength >= cleanMin &&
                link.sourceId in validNodeIds &&
                link.targetId in validNodeIds
        }

        val root = JSONObject().apply {
            put("totalAssociations", totalAssociations)
            put("meanStrength", meanStrength.toDouble())
            put("activeExpert", activeExpertLabel)
            put("activeConfidence", activeConfidence.toDouble())
            put("selectedLayer", normalizedFilter)
            put("minStrength", cleanMin.toDouble())

            put("layers", JSONArray().apply {
                layers.forEach { layer ->
                    put(JSONObject().apply {
                        put("id", layer.layer.id)
                        put("label", layer.layer.label)
                        put("color", layer.layer.colorHex)
                        put("count", layer.associationCount)
                        put("avgStrength", layer.avgStrength.toDouble())
                        put("maxStrength", layer.maxStrength.toDouble())
                        put("energyScore", layer.energyScore.toDouble())
                        put("sharePercent", layer.sharePercent.toDouble())
                    })
                }
            })

            put("histogram", JSONArray().apply {
                histogram.forEach { bucket ->
                    put(JSONObject().apply {
                        put("label", bucket.label)
                        put("count", bucket.totalCount)
                        put("kg", bucket.kgCount)
                        put("hebbian", bucket.hebbianCount)
                        put("episodic", bucket.episodicCount)
                        put("markov", bucket.markovCount)
                    })
                }
            })

            put("nodes", JSONArray().apply {
                filteredNodes.forEach { node ->
                    put(JSONObject().apply {
                        put("id", node.id)
                        put("label", node.label)
                        put("layer", node.layer.id)
                        put("layerLabel", node.layer.label)
                        put("color", node.layer.colorHex)
                        put("strength", node.strength.toDouble())
                        put("energy", node.energy.toDouble())
                        put("detail", node.detail)
                        put("isHub", node.isHub)
                    })
                }
            })

            put("links", JSONArray().apply {
                filteredLinks.forEach { link ->
                    put(JSONObject().apply {
                        put("source", link.sourceId)
                        put("target", link.targetId)
                        put("relation", link.relation)
                        put("strength", link.strength.toDouble())
                        put("layer", link.layer.id)
                        put("color", link.layer.colorHex)
                    })
                }
            })
        }
        return root.toString()
    }
}

/**
 * Aggregates associations and synaptic strengths across all Sarah-Neural v1 memory layers
 * (Knowledge Graph, Hebbian Plasticity nodes, Episodic semantic chunks, Weight Matrices, and
 * Markov N-gram transitions) for interactive D3.js visualization.
 */
object NeuralMemoryGraphBuilder {

    fun build(
        memories: List<MemoryChunkEntity>,
        triples: List<KnowledgeTriple>,
        hebbianNodes: List<HebbianMemoryNodeEntity>,
        weightMatrices: List<NeuralWeightMatrixEntity>,
        activationState: NeuralActivationStateEntity?,
        ngramTransitions: Map<String, Map<String, Int>> = emptyMap(),
        maxGraphAssociationsPerLayer: Int = 18
    ): NeuralMemoryDashboardModel {
        val nodesMap = LinkedHashMap<String, MemoryGraphNode>()
        val links = mutableListOf<MemoryGraphLink>()

        fun addOrBoostNode(node: MemoryGraphNode) {
            val existing = nodesMap[node.id]
            if (existing == null) {
                nodesMap[node.id] = node
            } else {
                nodesMap[node.id] = existing.copy(
                    strength = maxOf(existing.strength, node.strength),
                    energy = maxOf(existing.energy, node.energy)
                )
            }
        }

        // Hub anchor nodes per layer
        MemoryLayerType.entries.forEach { layer ->
            addOrBoostNode(
                MemoryGraphNode(
                    id = "hub_${layer.id}",
                    label = layer.label,
                    layer = layer,
                    strength = 1.0f,
                    energy = 1.0f,
                    detail = "${layer.label} layer anchor",
                    isHub = true
                )
            )
        }

        // 1. Knowledge Graph associations (normalized weight: weight / 1.5f capped to [0.05..1.0])
        val kgStrengths = mutableListOf<Float>()
        val topTriples = triples
            .sortedByDescending { it.weight }
            .take(maxGraphAssociationsPerLayer)
        triples.forEach { t ->
            val norm = (t.weight / 1.5f).coerceIn(0.05f, 1.0f)
            kgStrengths.add(norm)
        }
        topTriples.forEachIndexed { idx, t ->
            val norm = (t.weight / 1.5f).coerceIn(0.05f, 1.0f)
            val subjId = "kg_${normalizeKey(t.subject)}"
            val objId = "kg_${normalizeKey(t.obj)}"
            addOrBoostNode(
                MemoryGraphNode(
                    id = subjId,
                    label = t.subject.take(26),
                    layer = MemoryLayerType.KNOWLEDGE_GRAPH,
                    strength = norm,
                    energy = t.weight.coerceAtLeast(0.1f),
                    detail = "KG Subject • ${t.predicate} ${t.obj} (w=${format2(t.weight)}, src=${t.source})"
                )
            )
            addOrBoostNode(
                MemoryGraphNode(
                    id = objId,
                    label = t.obj.take(26),
                    layer = MemoryLayerType.KNOWLEDGE_GRAPH,
                    strength = (norm * 0.92f).coerceIn(0.05f, 1.0f),
                    energy = t.weight.coerceAtLeast(0.1f),
                    detail = "KG Object • ${t.subject} ${t.predicate} ${t.obj} (w=${format2(t.weight)})"
                )
            )
            if (subjId != objId) {
                links.add(
                    MemoryGraphLink(
                        sourceId = subjId,
                        targetId = objId,
                        relation = t.predicate,
                        strength = norm,
                        layer = MemoryLayerType.KNOWLEDGE_GRAPH
                    )
                )
            }
            if (idx < 8) {
                links.add(
                    MemoryGraphLink(
                        sourceId = "hub_${MemoryLayerType.KNOWLEDGE_GRAPH.id}",
                        targetId = subjId,
                        relation = "stores",
                        strength = (norm * 0.8f).coerceIn(0.1f, 1f),
                        layer = MemoryLayerType.KNOWLEDGE_GRAPH
                    )
                )
            }
        }

        // 2. Hebbian Plasticity nodes
        val hebbStrengths = mutableListOf<Float>()
        hebbianNodes.forEach { node ->
            val norm = ((node.synapticWeight * 0.72f) +
                ((ln1p(node.firingCount.toDouble()).toFloat() / 4f) * 0.28f))
                .coerceIn(0.04f, 1.0f)
            hebbStrengths.add(norm)
        }
        hebbianNodes
            .sortedByDescending { it.synapticWeight + it.activationEnergy * 0.2f }
            .take(maxGraphAssociationsPerLayer)
            .forEach { node ->
                val norm = ((node.synapticWeight * 0.72f) +
                    ((ln1p(node.firingCount.toDouble()).toFloat() / 4f) * 0.28f))
                    .coerceIn(0.04f, 1.0f)
                val id = "hebb_${node.nodeId}"
                addOrBoostNode(
                    MemoryGraphNode(
                        id = id,
                        label = node.conceptLabel.take(26),
                        layer = MemoryLayerType.HEBBIAN,
                        strength = norm,
                        energy = node.activationEnergy.coerceAtLeast(0.05f),
                        detail = "Hebbian (${node.domain}) • weight=${format2(node.synapticWeight)}, " +
                            "firings=${node.firingCount}, energy=${format2(node.activationEnergy)}, reward=${format2(node.cumulativeReward)}"
                    )
                )
                links.add(
                    MemoryGraphLink(
                        sourceId = "hub_${MemoryLayerType.HEBBIAN.id}",
                        targetId = id,
                        relation = node.domain.lowercase(Locale.US),
                        strength = norm,
                        layer = MemoryLayerType.HEBBIAN
                    )
                )
            }

        // 3. Semantic Episodic Memories
        val memStrengths = mutableListOf<Float>()
        memories.forEach { mem ->
            memStrengths.add(mem.importance.toFloat().coerceIn(0.05f, 1.0f))
        }
        memories
            .sortedByDescending { it.importance }
            .take(maxGraphAssociationsPerLayer)
            .forEach { mem ->
                val norm = mem.importance.toFloat().coerceIn(0.05f, 1.0f)
                val id = "mem_${mem.id}"
                val shortLabel = mem.content.trim().take(24).let {
                    if (mem.content.length > 24) "$it…" else it
                }
                addOrBoostNode(
                    MemoryGraphNode(
                        id = id,
                        label = shortLabel,
                        layer = MemoryLayerType.EPISODIC,
                        strength = norm,
                        energy = norm,
                        detail = "Episodic (${mem.source}) • importance=${format2(norm)}, " +
                            "synced=${mem.syncedToCloud} • ${mem.content.take(90)}"
                    )
                )
                links.add(
                    MemoryGraphLink(
                        sourceId = "hub_${MemoryLayerType.EPISODIC.id}",
                        targetId = id,
                        relation = mem.source,
                        strength = norm,
                        layer = MemoryLayerType.EPISODIC
                    )
                )
            }

        // 4. Neural Weight Matrices (Room checkpoints)
        val matStrengths = mutableListOf<Float>()
        weightMatrices.forEach { m ->
            val norm = (sqrt(m.frobeniusNorm.coerceAtLeast(0.01f)) / 8f).coerceIn(0.15f, 1.0f)
            matStrengths.add(norm)
            val id = "mat_${m.matrixId}"
            addOrBoostNode(
                MemoryGraphNode(
                    id = id,
                    label = m.matrixId,
                    layer = MemoryLayerType.MATRICES,
                    strength = norm,
                    energy = m.frobeniusNorm,
                    detail = "Matrix ${m.matrixId} • ||W||F=${format2(m.frobeniusNorm)}, " +
                        "epochs=${m.epochsTrained}, updates=${m.totalUpdates}, loss=${format2(m.lastLoss)}"
                )
            )
            links.add(
                MemoryGraphLink(
                    sourceId = "hub_${MemoryLayerType.MATRICES.id}",
                    targetId = id,
                    relation = "ep ${m.epochsTrained}",
                    strength = norm,
                    layer = MemoryLayerType.MATRICES
                )
            )
        }

        // 5. Markov N-gram lexical transitions
        val markovEdges = mutableListOf<Triple<String, String, Int>>()
        ngramTransitions.forEach { (bigram, nextMap) ->
            nextMap.forEach { (nextWord, count) ->
                if (count > 0 && bigram.isNotBlank() && nextWord.isNotBlank()) {
                    markovEdges.add(Triple(bigram, nextWord, count))
                }
            }
        }
        val maxNgramCount = (markovEdges.maxOfOrNull { it.third } ?: 1).coerceAtLeast(1)
        val markovStrengths = markovEdges.map { (_, _, count) ->
            (count.toFloat() / maxNgramCount.toFloat()).coerceIn(0.08f, 1.0f)
        }
        markovEdges
            .sortedByDescending { it.third }
            .take(maxGraphAssociationsPerLayer)
            .forEach { (bigram, nextWord, count) ->
                val norm = (count.toFloat() / maxNgramCount.toFloat()).coerceIn(0.08f, 1.0f)
                val fromId = "mkv_${normalizeKey(bigram)}"
                val toId = "mkv_${normalizeKey(nextWord)}"
                addOrBoostNode(
                    MemoryGraphNode(
                        id = fromId,
                        label = bigram.take(22),
                        layer = MemoryLayerType.MARKOV,
                        strength = norm,
                        energy = count.toFloat(),
                        detail = "Markov Seed '$bigram' -> '$nextWord' (freq=$count)"
                    )
                )
                addOrBoostNode(
                    MemoryGraphNode(
                        id = toId,
                        label = nextWord.take(22),
                        layer = MemoryLayerType.MARKOV,
                        strength = (norm * 0.9f).coerceIn(0.08f, 1.0f),
                        energy = count.toFloat(),
                        detail = "Markov Token '$nextWord' (from '$bigram', freq=$count)"
                    )
                )
                if (fromId != toId) {
                    links.add(
                        MemoryGraphLink(
                            sourceId = fromId,
                            targetId = toId,
                            relation = "x$count",
                            strength = norm,
                            layer = MemoryLayerType.MARKOV
                        )
                    )
                }
                links.add(
                    MemoryGraphLink(
                        sourceId = "hub_${MemoryLayerType.MARKOV.id}",
                        targetId = fromId,
                        relation = "ngram",
                        strength = norm,
                        layer = MemoryLayerType.MARKOV
                    )
                )
            }

        // Cross-layer bridges so force layout connects related concepts nicely
        links.add(
            MemoryGraphLink(
                sourceId = "hub_${MemoryLayerType.MATRICES.id}",
                targetId = "hub_${MemoryLayerType.HEBBIAN.id}",
                relation = "plasticity",
                strength = 0.85f,
                layer = MemoryLayerType.MATRICES
            )
        )
        links.add(
            MemoryGraphLink(
                sourceId = "hub_${MemoryLayerType.KNOWLEDGE_GRAPH.id}",
                targetId = "hub_${MemoryLayerType.EPISODIC.id}",
                relation = "semantic recall",
                strength = 0.78f,
                layer = MemoryLayerType.KNOWLEDGE_GRAPH
            )
        )
        links.add(
            MemoryGraphLink(
                sourceId = "hub_${MemoryLayerType.HEBBIAN.id}",
                targetId = "hub_${MemoryLayerType.MARKOV.id}",
                relation = "sequence",
                strength = 0.70f,
                layer = MemoryLayerType.HEBBIAN
            )
        )

        val rawCounts = mapOf(
            MemoryLayerType.KNOWLEDGE_GRAPH to triples.size,
            MemoryLayerType.HEBBIAN to hebbianNodes.size,
            MemoryLayerType.EPISODIC to memories.size,
            MemoryLayerType.MATRICES to weightMatrices.size,
            MemoryLayerType.MARKOV to markovEdges.size
        )
        val totalAssociations = rawCounts.values.sum()

        fun buildLayerSummary(layer: MemoryLayerType, strengths: List<Float>, energyOverride: Float? = null): MemoryLayerSummary {
            val count = rawCounts[layer] ?: 0
            val avg = if (strengths.isEmpty()) 0f else strengths.average().toFloat()
            val max = strengths.maxOrNull() ?: 0f
            val share = if (totalAssociations > 0) (count * 100f) / totalAssociations else 0f
            return MemoryLayerSummary(
                layer = layer,
                associationCount = count,
                avgStrength = avg,
                maxStrength = max,
                energyScore = energyOverride ?: strengths.sum(),
                sharePercent = share
            )
        }

        val layers = listOf(
            buildLayerSummary(MemoryLayerType.KNOWLEDGE_GRAPH, kgStrengths),
            buildLayerSummary(
                MemoryLayerType.HEBBIAN,
                hebbStrengths,
                energyOverride = hebbianNodes.sumOf { it.activationEnergy.toDouble() }.toFloat()
            ),
            buildLayerSummary(MemoryLayerType.EPISODIC, memStrengths),
            buildLayerSummary(
                MemoryLayerType.MATRICES,
                matStrengths,
                energyOverride = weightMatrices.sumOf { it.frobeniusNorm.toDouble() }.toFloat()
            ),
            buildLayerSummary(MemoryLayerType.MARKOV, markovStrengths)
        )

        val buckets = listOf(
            "0.0-0.2" to (0.0f to 0.2f),
            "0.2-0.4" to (0.2f to 0.4f),
            "0.4-0.6" to (0.4f to 0.6f),
            "0.6-0.8" to (0.6f to 0.8f),
            "0.8-1.0" to (0.8f to 1.01f)
        ).map { (label, range) ->
            val (lo, hi) = range
            val kg = kgStrengths.count { it >= lo && it < hi }
            val hebb = hebbStrengths.count { it >= lo && it < hi }
            val mem = memStrengths.count { it >= lo && it < hi }
            val mkv = markovStrengths.count { it >= lo && it < hi }
            StrengthHistogramBucket(
                label = label,
                minInclusive = lo,
                maxExclusive = hi,
                totalCount = kg + hebb + mem + mkv,
                kgCount = kg,
                hebbianCount = hebb,
                episodicCount = mem,
                markovCount = mkv
            )
        }

        val allStrengths = kgStrengths + hebbStrengths + memStrengths + matStrengths + markovStrengths
        val meanStrength = if (allStrengths.isEmpty()) 0f else allStrengths.average().toFloat()
        val strongestLayer = layers.filter { it.associationCount > 0 }
            .maxByOrNull { it.avgStrength * 0.6f + (it.associationCount.coerceAtMost(50) / 50f) * 0.4f }
            ?.layer

        return NeuralMemoryDashboardModel(
            layers = layers,
            histogram = buckets,
            nodes = nodesMap.values.toList(),
            links = links,
            totalAssociations = totalAssociations,
            meanStrength = meanStrength,
            strongestLayer = strongestLayer,
            activeExpertLabel = activationState?.activeExpertLabel ?: "Balanced Router",
            activeConfidence = activationState?.confidence ?: 0f
        )
    }

    private fun normalizeKey(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "node" }
    }

    private fun format2(value: Float): String = "%.2f".format(Locale.US, value)
}
