package com.example.ai

import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import java.util.Locale

enum class KgNodeKind(val label: String) {
    WEB_ENTITY("Web Entity"),
    CAMERA_OBJECT("Camera Object"),
    ROOM_MEMORY("Room Memory"),
    HEBBIAN_CONCEPT("Hebbian Node"),
    CONCEPT_ENTITY("Entity")
}

enum class KnowledgeGraphFilter(val label: String) {
    ALL("All"),
    WEB_RESEARCH("Web Research"),
    CAMERA_VISION("Camera Vision"),
    ROOM_LINKS("Room Links")
}

data class KgVisualNode(
    val id: String,
    val label: String,
    val kind: KgNodeKind,
    val source: String,
    val weight: Float,
    val isWebResearch: Boolean,
    val detail: String,
    val degree: Int = 0,
    val isCameraVision: Boolean = false,
    val metadata: Map<String, String> = emptyMap()
)

data class KgVisualEdge(
    val sourceId: String,
    val targetId: String,
    val relation: String,
    val weight: Float,
    val isWebResearch: Boolean,
    val isCameraVision: Boolean = false
)

data class LinkedKnowledgeGraph(
    val nodes: List<KgVisualNode> = emptyList(),
    val edges: List<KgVisualEdge> = emptyList(),
    val webEntityCount: Int = 0,
    val cameraObjectCount: Int = 0,
    val linkedRoomMemoryCount: Int = 0,
    val relationshipCount: Int = 0
)

/**
 * Links Room database memory records ([MemoryChunkEntity], [HebbianMemoryNodeEntity])
 * with learned [KnowledgeTriple] entities—highlighting relationships and entities
 * acquired from Sarah's web research and CameraX on-device object recognition pipelines.
 */
object RoomKnowledgeGraphLinker {

    private val STOP_WORDS = setOf(
        "the", "and", "for", "with", "that", "this", "from", "into", "about",
        "have", "been", "were", "their", "which", "when", "where", "what",
        "uses", "using", "based", "local", "sarah", "https", "http", "www"
    )

    fun isWebResearchSource(source: String, tagsCsv: String = ""): Boolean {
        val s = source.lowercase(Locale.US)
        val t = tagsCsv.lowercase(Locale.US)
        return s.contains("web") ||
            s.contains("browser") ||
            s.contains("research") ||
            s.contains("http") ||
            s.contains("article") ||
            t.contains("web") ||
            t.contains("research")
    }

    fun isCameraVisionSource(source: String, tagsCsv: String = ""): Boolean {
        val s = source.lowercase(Locale.US)
        val t = tagsCsv.lowercase(Locale.US)
        return s.contains("camera") ||
            s.contains("vision") ||
            s.contains("object_detection") ||
            t.contains("camera") ||
            t.contains("object_detection")
    }

    fun build(
        memories: List<MemoryChunkEntity>,
        hebbianNodes: List<HebbianMemoryNodeEntity>,
        triples: List<KnowledgeTriple>,
        filter: KnowledgeGraphFilter = KnowledgeGraphFilter.ALL,
        maxNodes: Int = 26
    ): LinkedKnowledgeGraph {
        val nodeMap = LinkedHashMap<String, KgVisualNode>()
        val edgeList = mutableListOf<KgVisualEdge>()
        val edgeKeys = HashSet<String>()

        fun addNode(node: KgVisualNode) {
            val existing = nodeMap[node.id]
            if (existing == null) {
                nodeMap[node.id] = node
            } else {
                val mergedMeta = LinkedHashMap<String, String>(existing.metadata).apply {
                    putAll(node.metadata)
                }
                val mergedKind = when {
                    existing.kind == KgNodeKind.WEB_ENTITY || node.kind == KgNodeKind.WEB_ENTITY -> KgNodeKind.WEB_ENTITY
                    existing.kind == KgNodeKind.CAMERA_OBJECT || node.kind == KgNodeKind.CAMERA_OBJECT -> KgNodeKind.CAMERA_OBJECT
                    else -> existing.kind
                }
                val betterDetail = if (node.metadata.size > existing.metadata.size || node.detail.length > existing.detail.length) {
                    node.detail
                } else {
                    existing.detail
                }
                nodeMap[node.id] = existing.copy(
                    weight = maxOf(existing.weight, node.weight),
                    isWebResearch = existing.isWebResearch || node.isWebResearch,
                    isCameraVision = existing.isCameraVision || node.isCameraVision,
                    kind = mergedKind,
                    detail = betterDetail,
                    metadata = mergedMeta
                )
            }
        }

        fun addEdge(
            sourceId: String,
            targetId: String,
            relation: String,
            weight: Float,
            isWeb: Boolean,
            isCamera: Boolean = false
        ) {
            if (sourceId == targetId) return
            val key = "$sourceId->$targetId:$relation"
            if (edgeKeys.add(key)) {
                edgeList.add(
                    KgVisualEdge(
                        sourceId = sourceId,
                        targetId = targetId,
                        relation = relation.replace('_', ' '),
                        weight = weight.coerceIn(0.1f, 5f),
                        isWebResearch = isWeb,
                        isCameraVision = isCamera
                    )
                )
            }
        }

        // 1. Add KnowledgeTriple subject/object entities and relationships
        triples.forEach { triple ->
            val subjClean = triple.subject.trim()
            val objClean = triple.obj.trim()
            if (subjClean.isBlank() || objClean.isBlank()) return@forEach

            val isWeb = isWebResearchSource(triple.source)
            val isCam = isCameraVisionSource(triple.source)
            val entityKind = when {
                isWeb -> KgNodeKind.WEB_ENTITY
                isCam -> KgNodeKind.CAMERA_OBJECT
                else -> KgNodeKind.CONCEPT_ENTITY
            }
            val subjId = "ent_${normalizeId(subjClean)}"
            val objId = "ent_${normalizeId(objClean)}"

            val metaSummary = if (triple.metadata.isNotEmpty()) {
                val highlights = listOfNotNull(
                    triple.metadata["color"]?.let { "Color: $it" },
                    triple.metadata["region"]?.let { "Region: $it" },
                    triple.metadata["size_ratio"]?.let { "Size: $it" },
                    triple.metadata["lighting"]?.let { "Light: $it" },
                    triple.metadata["confidence"]?.let { "Conf: $it" },
                    triple.metadata["detector"]?.let { "Model: $it" }
                )
                if (highlights.isNotEmpty()) " • ${highlights.joinToString(" | ")}" else ""
            } else {
                ""
            }

            addNode(
                KgVisualNode(
                    id = subjId,
                    label = subjClean.take(28),
                    kind = entityKind,
                    source = triple.source,
                    weight = triple.weight,
                    isWebResearch = isWeb,
                    isCameraVision = isCam,
                    detail = "${triple.subject} ${triple.predicate.replace('_', ' ')} ${triple.obj}$metaSummary",
                    metadata = triple.metadata
                )
            )
            addNode(
                KgVisualNode(
                    id = objId,
                    label = objClean.take(28),
                    kind = entityKind,
                    source = triple.source,
                    weight = triple.weight * 0.92f,
                    isWebResearch = isWeb,
                    isCameraVision = isCam,
                    detail = "Linked via '${triple.predicate.replace('_', ' ')}' from ${triple.subject}$metaSummary",
                    metadata = emptyMap()
                )
            )
            addEdge(subjId, objId, triple.predicate, triple.weight, isWeb, isCam)
        }

        // 2. Add Room MemoryChunkEntity nodes & link them to matching entities / extracted entities
        val entityTokenIndex = nodeMap.values.associateWith { extractTokens(it.label) }
        memories.take(24).forEach { mem ->
            val isWeb = isWebResearchSource(mem.source, mem.tagsCsv)
            val isCam = isCameraVisionSource(mem.source, mem.tagsCsv)
            val memId = "mem_${mem.id}"
            val shortLabel = mem.content.trim()
                .replace(Regex("\\s+"), " ")
                .take(26)
                .ifBlank { mem.source }
            addNode(
                KgVisualNode(
                    id = memId,
                    label = shortLabel,
                    kind = KgNodeKind.ROOM_MEMORY,
                    source = mem.source,
                    weight = if (isWeb || isCam) 1.4f else 1.0f,
                    isWebResearch = isWeb,
                    isCameraVision = isCam,
                    detail = mem.content.trim().take(220)
                )
            )

            val memTokens = extractTokens("${mem.content} ${mem.tagsCsv}")
            var linkedAny = false
            entityTokenIndex.forEach { (entityNode, entTokens) ->
                if (entTokens.isNotEmpty() && memTokens.intersect(entTokens).isNotEmpty()) {
                    addEdge(
                        sourceId = memId,
                        targetId = entityNode.id,
                        relation = when {
                            isWeb -> "web_learned"
                            isCam -> "camera_observed"
                            else -> "mentions"
                        },
                        weight = if (isWeb || isCam) 1.25f else 0.85f,
                        isWeb = isWeb || entityNode.isWebResearch,
                        isCamera = isCam || entityNode.isCameraVision
                    )
                    if (isWeb && entityNode.kind == KgNodeKind.CONCEPT_ENTITY) {
                        addNode(entityNode.copy(kind = KgNodeKind.WEB_ENTITY, isWebResearch = true))
                    } else if (isCam && entityNode.kind == KgNodeKind.CONCEPT_ENTITY) {
                        addNode(entityNode.copy(kind = KgNodeKind.CAMERA_OBJECT, isCameraVision = true))
                    }
                    linkedAny = true
                }
            }

            // If this is a web-research Room memory without an explicit triple yet, promote its tags as Web Entities
            if (isWeb && !linkedAny) {
                val tagEntities = mem.tagsCsv.split(",")
                    .map { it.trim() }
                    .filter { it.length >= 3 && !STOP_WORDS.contains(it.lowercase(Locale.US)) }
                    .take(2)
                tagEntities.forEach { tag ->
                    val tagId = "ent_${normalizeId(tag)}"
                    addNode(
                        KgVisualNode(
                            id = tagId,
                            label = tag.take(26),
                            kind = KgNodeKind.WEB_ENTITY,
                            source = mem.source,
                            weight = 1.15f,
                            isWebResearch = true,
                            detail = "Web research entity extracted from Room memory (${mem.source})"
                        )
                    )
                    addEdge(memId, tagId, "web_entity", 1.1f, isWeb = true)
                }
            }
        }

        // 3. Link Room HebbianMemoryNodeEntity concepts to matching Room memories & entities
        val existingNodesSnapshot = nodeMap.values.toList()
        hebbianNodes
            .sortedByDescending { it.synapticWeight }
            .take(12)
            .forEach { hebb ->
                val hebbId = "hebb_${hebb.nodeId}"
                val isWeb = isWebResearchSource(hebb.source, hebb.domain)
                val isCam = isCameraVisionSource(hebb.source, hebb.domain)
                val hebbTokens = extractTokens("${hebb.conceptLabel} ${hebb.domain}")
                addNode(
                    KgVisualNode(
                        id = hebbId,
                        label = hebb.conceptLabel.take(26),
                        kind = KgNodeKind.HEBBIAN_CONCEPT,
                        source = hebb.source,
                        weight = hebb.synapticWeight.coerceAtLeast(0.2f),
                        isWebResearch = isWeb,
                        isCameraVision = isCam,
                        detail = "Domain: ${hebb.domain} • Weight: ${"%.2f".format(Locale.US, hebb.synapticWeight)} • Firings: ${hebb.firingCount}"
                    )
                )
                existingNodesSnapshot.forEach { other ->
                    val otherTokens = extractTokens("${other.label} ${other.detail}")
                    if (hebbTokens.isNotEmpty() && hebbTokens.intersect(otherTokens).isNotEmpty()) {
                        addEdge(
                            sourceId = hebbId,
                            targetId = other.id,
                            relation = "synaptic_link",
                            weight = hebb.synapticWeight.coerceAtLeast(0.35f),
                            isWeb = isWeb || other.isWebResearch,
                            isCamera = isCam || other.isCameraVision
                        )
                    }
                }
            }

        // Apply filter
        val filteredEdges = when (filter) {
            KnowledgeGraphFilter.ALL -> edgeList
            KnowledgeGraphFilter.WEB_RESEARCH -> edgeList.filter { it.isWebResearch }
            KnowledgeGraphFilter.CAMERA_VISION -> edgeList.filter { it.isCameraVision }
            KnowledgeGraphFilter.ROOM_LINKS -> edgeList.filter { e ->
                e.sourceId.startsWith("mem_") || e.targetId.startsWith("mem_") ||
                    e.sourceId.startsWith("hebb_") || e.targetId.startsWith("hebb_")
            }
        }

        val degreeMap = HashMap<String, Int>()
        filteredEdges.forEach { e ->
            degreeMap[e.sourceId] = (degreeMap[e.sourceId] ?: 0) + 1
            degreeMap[e.targetId] = (degreeMap[e.targetId] ?: 0) + 1
        }

        val candidateNodes = when (filter) {
            KnowledgeGraphFilter.ALL -> nodeMap.values.toList()
            KnowledgeGraphFilter.WEB_RESEARCH -> nodeMap.values.filter {
                it.isWebResearch || (degreeMap[it.id] ?: 0) > 0
            }
            KnowledgeGraphFilter.CAMERA_VISION -> nodeMap.values.filter {
                it.isCameraVision || (degreeMap[it.id] ?: 0) > 0
            }
            KnowledgeGraphFilter.ROOM_LINKS -> nodeMap.values.filter {
                it.kind == KgNodeKind.ROOM_MEMORY ||
                    it.kind == KgNodeKind.HEBBIAN_CONCEPT ||
                    (degreeMap[it.id] ?: 0) > 0
            }
        }

        val rankedNodes = candidateNodes
            .map { it.copy(degree = degreeMap[it.id] ?: 0) }
            .sortedWith(
                compareByDescending<KgVisualNode> { it.isWebResearch || it.isCameraVision }
                    .thenByDescending { it.degree }
                    .thenByDescending { it.weight }
            )
            .take(maxNodes)

        val keptIds = rankedNodes.map { it.id }.toSet()
        val finalEdges = filteredEdges.filter { it.sourceId in keptIds && it.targetId in keptIds }

        val webEntityCount = rankedNodes.count { it.kind == KgNodeKind.WEB_ENTITY }
        val cameraObjectCount = rankedNodes.count { it.kind == KgNodeKind.CAMERA_OBJECT }
        val linkedRoomCount = rankedNodes.count {
            (it.kind == KgNodeKind.ROOM_MEMORY || it.kind == KgNodeKind.HEBBIAN_CONCEPT) && it.degree > 0
        }

        return LinkedKnowledgeGraph(
            nodes = rankedNodes,
            edges = finalEdges,
            webEntityCount = webEntityCount,
            cameraObjectCount = cameraObjectCount,
            linkedRoomMemoryCount = linkedRoomCount,
            relationshipCount = finalEdges.size
        )
    }

    private fun normalizeId(raw: String): String =
        raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(36)

    private fun extractTokens(text: String): Set<String> =
        text.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()
}
