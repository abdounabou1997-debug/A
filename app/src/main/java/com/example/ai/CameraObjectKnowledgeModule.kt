package com.example.ai

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class DetectedPhysicalObject(
    val label: String,
    val category: String,
    val confidence: Float,
    val regionLabel: String,
    val boundingBoxNorm: List<Float>, // [left, top, right, bottom] in 0f..1f
    val dominantColorName: String,
    val dominantColorHex: String = "#918379",
    val detectorModel: String = "Sarah-Neural Vision",
    val trackingId: Int? = null,
    val metadata: Map<String, String> = emptyMap()
)

data class CameraSurroundingsReport(
    val environmentCategory: String,
    val detectedObjects: List<DetectedPhysicalObject>,
    val generatedTriples: List<KnowledgeTriple>,
    val ingestedTriplesCount: Int,
    val timestampMs: Long = System.currentTimeMillis(),
    val detectorModel: String = "Sarah-Neural Vision",
    val metadataSummary: String = ""
)

/**
 * On-device Camera Object Recognition -> KnowledgeGraph Module for Sarah AI.
 *
 * Processes live CameraX frames via [OnDeviceObjectDetector] (Google ML Kit Object Detection
 * + Image Labeling combined with Sarah's on-device spatial feature classifier) to identify
 * physical objects, extract rich descriptive visual metadata (dominant color, hex swatch,
 * spatial region, normalized bounding box, relative frame size, shape, lighting, edge texture,
 * confidence, and detector provenance), and automatically persist them into [SarahNeuralEngine]'s
 * local KnowledgeGraph and Room memory store.
 */
class CameraObjectKnowledgeModule(
    private val objectDetector: OnDeviceObjectDetector = HybridOnDeviceObjectDetector(),
    private val reobserveCooldownMs: Long = 15_000L
) {

    private val _latestReport = MutableStateFlow<CameraSurroundingsReport?>(null)
    val latestReport: StateFlow<CameraSurroundingsReport?> = _latestReport.asStateFlow()

    private val seenFactTimestamps = linkedMapOf<String, Long>()
    private val seenObjectConfidences = linkedMapOf<String, Float>()

    /**
     * Runs on-device object recognition on [bitmap] synchronously/suspendingly and returns the
     * classified environment together with identified physical objects and descriptive metadata.
     */
    suspend fun detectObjects(
        bitmap: Bitmap,
        vision: VisionAnalysisResult
    ): OnDeviceDetectionBatch {
        return objectDetector.detectObjects(bitmap, vision)
    }

    /**
     * Identifies objects in [bitmap] with the on-device model, builds descriptive KnowledgeGraph
     * triples with structured metadata, feeds both [neuralEngine.recordKnowledgeTriples] and
     * [neuralEngine.learnFromText], and invokes [onSurroundingsMemory] for Room KnowledgeGraph linking.
     */
    suspend fun analyzeAndFeedKnowledgeGraph(
        bitmap: Bitmap,
        vision: VisionAnalysisResult,
        neuralEngine: SarahNeuralEngine,
        onSurroundingsMemory: (suspend (summaryText: String, tags: List<String>) -> Unit)? = null
    ): CameraSurroundingsReport {
        val batch = detectObjects(bitmap, vision)
        val detectedObjects = batch.objects
        val environmentCategory = classifyEnvironment(detectedObjects, vision)
        val nowMs = System.currentTimeMillis()

        val allTriples = mutableListOf<KnowledgeTriple>()
        val relationalSentences = mutableListOf<String>()
        val enrichedObjects = mutableListOf<DetectedPhysicalObject>()

        val envMeta = mapOf(
            "environment" to environmentCategory,
            "scene" to vision.sceneClassification,
            "luminance" to "${vision.meanLuminance.toInt()}/255",
            "contrast" to "${vision.rmsContrast.toInt()}",
            "edge_density" to "${(vision.edgeDensity * 100).toInt()}%",
            "palette" to vision.dominantColors.take(3).joinToString(", ") { "${it.name} ${it.hex}" },
            "detector" to batch.modelName
        )

        relationalSentences.add("Surroundings is $environmentCategory.")
        allTriples.add(
            KnowledgeTriple(
                subject = "surroundings",
                predicate = "is",
                obj = environmentCategory,
                weight = 0.88f,
                source = "camera_vision",
                metadata = envMeta,
                updatedAtMs = nowMs
            )
        )

        detectedObjects.forEach { rawObj ->
            val cleanLabel = rawObj.label.replace("/", " ").replace(Regex("\\s+"), " ").trim()
            val fullMeta = LinkedHashMap<String, String>(rawObj.metadata).apply {
                putIfAbsent("object", cleanLabel)
                putIfAbsent("category", rawObj.category)
                putIfAbsent("color", rawObj.dominantColorName)
                putIfAbsent("color_hex", rawObj.dominantColorHex)
                putIfAbsent("region", rawObj.regionLabel)
                putIfAbsent("confidence", "${(rawObj.confidence * 100).toInt()}%")
                putIfAbsent("detector", rawObj.detectorModel)
                put("environment", environmentCategory)
            }
            val obj = rawObj.copy(label = cleanLabel, metadata = fullMeta)
            enrichedObjects.add(obj)

            val subj = cleanLabel.lowercase(Locale.US)
            val confWeight = obj.confidence.coerceIn(0.55f, 0.98f)
            val sizeRatio = fullMeta["size_ratio"] ?: "frame region"
            val shape = fullMeta["shape"] ?: "Balanced"
            val lighting = fullMeta["lighting"] ?: "Well-Lit"
            val texture = fullMeta["texture"] ?: "Textured"
            val pct = (obj.confidence * 100).toInt()

            val descriptiveNarrative = "$shape ${obj.dominantColorName} $cleanLabel " +
                "($sizeRatio, $texture) in ${obj.regionLabel} under $lighting lighting ($pct% conf)"

            // 1. Primary object classification + complete visual metadata map
            allTriples.add(
                KnowledgeTriple(
                    subject = subj,
                    predicate = "is_a",
                    obj = "${obj.category} in $environmentCategory",
                    weight = confWeight,
                    source = "camera_vision",
                    metadata = fullMeta,
                    updatedAtMs = nowMs
                )
            )
            // 2. Chromatic attribute triple
            allTriples.add(
                KnowledgeTriple(
                    subject = subj,
                    predicate = "has_color",
                    obj = "${obj.dominantColorName} (${obj.dominantColorHex})",
                    weight = (confWeight * 0.94f).coerceIn(0.55f, 0.95f),
                    source = "camera_vision",
                    metadata = mapOf(
                        "color" to obj.dominantColorName,
                        "color_hex" to obj.dominantColorHex,
                        "lighting" to lighting,
                        "detector" to obj.detectorModel
                    ),
                    updatedAtMs = nowMs
                )
            )
            // 3. Spatial location triple
            allTriples.add(
                KnowledgeTriple(
                    subject = subj,
                    predicate = "located_in",
                    obj = "${obj.regionLabel} ($environmentCategory)",
                    weight = (confWeight * 0.92f).coerceIn(0.55f, 0.94f),
                    source = "camera_vision",
                    metadata = mapOf(
                        "region" to obj.regionLabel,
                        "bbox" to (fullMeta["bbox"] ?: ""),
                        "size_ratio" to sizeRatio,
                        "environment" to environmentCategory
                    ),
                    updatedAtMs = nowMs
                )
            )
            // 4. Human-readable descriptive metadata triple
            allTriples.add(
                KnowledgeTriple(
                    subject = subj,
                    predicate = "has_description",
                    obj = descriptiveNarrative,
                    weight = confWeight,
                    source = "camera_vision",
                    metadata = fullMeta,
                    updatedAtMs = nowMs
                )
            )

            relationalSentences.add("$cleanLabel is ${obj.category} in $environmentCategory (${obj.regionLabel}, ${obj.dominantColorName}).")
        }

        // Time- & confidence-aware deduplication: emit triples if new, significantly higher confidence, or cooldown elapsed
        val triplesToIngest = mutableListOf<KnowledgeTriple>()
        val sentencesToLearn = mutableListOf<String>()

        synchronized(seenFactTimestamps) {
            allTriples.forEach { triple ->
                val key = "${triple.subject}|${triple.predicate}|${triple.obj}"
                val lastSeenMs = seenFactTimestamps[key] ?: 0L
                val prevConf = seenObjectConfidences[key] ?: 0f
                if (lastSeenMs == 0L ||
                    (nowMs - lastSeenMs) >= reobserveCooldownMs ||
                    triple.weight > prevConf + 0.08f
                ) {
                    seenFactTimestamps[key] = nowMs
                    seenObjectConfidences[key] = triple.weight
                    triplesToIngest.add(triple)
                }
            }
            relationalSentences.forEach { sentence ->
                val lastMs = seenFactTimestamps["sent:$sentence"] ?: 0L
                if (lastMs == 0L || (nowMs - lastMs) >= reobserveCooldownMs) {
                    seenFactTimestamps["sent:$sentence"] = nowMs
                    sentencesToLearn.add(sentence)
                }
            }
        }

        val summaryLine = buildDescriptiveSummary(environmentCategory, enrichedObjects, batch.modelName)

        var ingestedCount = 0
        if (triplesToIngest.isNotEmpty()) {
            val directCount = neuralEngine.recordKnowledgeTriples(
                triples = triplesToIngest,
                contextSummary = summaryLine,
                source = "camera_vision"
            )
            val textCount = if (sentencesToLearn.isNotEmpty()) {
                neuralEngine.learnFromText(sentencesToLearn.joinToString(" "), source = "camera_vision")
            } else {
                0
            }
            ingestedCount = maxOf(directCount, textCount, triplesToIngest.size)

            val objectTags = enrichedObjects
                .take(4)
                .map { it.label.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_") }
            onSurroundingsMemory?.invoke(
                summaryLine,
                (listOf("camera", "vision", "object_detection", environmentCategory.lowercase(Locale.US)) + objectTags).distinct()
            )
        }

        val report = CameraSurroundingsReport(
            environmentCategory = environmentCategory,
            detectedObjects = enrichedObjects,
            generatedTriples = allTriples,
            ingestedTriplesCount = ingestedCount,
            timestampMs = nowMs,
            detectorModel = batch.modelName,
            metadataSummary = summaryLine
        )
        _latestReport.value = report
        return report
    }

    fun close() {
        objectDetector.close()
    }

    private fun buildDescriptiveSummary(
        environmentCategory: String,
        objects: List<DetectedPhysicalObject>,
        modelName: String
    ): String {
        val objectPart = objects.joinToString("; ") { obj ->
            val size = obj.metadata["size_ratio"] ?: ""
            val detail = listOfNotNull(
                obj.dominantColorName,
                obj.regionLabel,
                size.takeIf { it.isNotBlank() }
            ).joinToString(", ")
            "${obj.label} [${obj.category} • $detail • ${(obj.confidence * 100).toInt()}%]"
        }
        return "Camera surroundings ($environmentCategory via $modelName): $objectPart"
    }

    private fun classifyEnvironment(
        objects: List<DetectedPhysicalObject>,
        vision: VisionAnalysisResult
    ): String {
        val categories = objects.map { it.category }.toSet()
        return when {
            "Electronics" in categories && "Workspace" in categories -> "Tech Desk Workspace"
            "Nature" in categories && "Environment" in categories -> "Outdoor or Botanical Space"
            "Nature" in categories -> "Botanical Indoor Space"
            "Electronics" in categories -> "Digital Workstation"
            "Workspace" in categories -> "Study or Reading Area"
            "Food & Drink" in categories -> "Kitchen or Dining Area"
            vision.meanLuminance < 55f -> "Low-Light Ambient Room"
            else -> "Indoor Living Space"
        }
    }
}
