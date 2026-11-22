package com.example.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

data class DetectedPhysicalObject(
    val label: String,
    val category: String,
    val confidence: Float,
    val regionLabel: String,
    val boundingBoxNorm: List<Float>, // [left, top, right, bottom] in 0f..1f
    val dominantColorName: String
)

data class CameraSurroundingsReport(
    val environmentCategory: String,
    val detectedObjects: List<DetectedPhysicalObject>,
    val generatedTriples: List<KnowledgeTriple>,
    val ingestedTriplesCount: Int,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * On-device Camera Object Analysis -> KnowledgeGraph Module for Sarah-Neural v1.
 *
 * Performs deterministic 3x3 spatial region analysis on live camera bitmaps (extracting
 * per-region luminance, chromatic dominance, contrast, and Sobel edge density) to identify
 * physical objects and categorize Sarah's surroundings, then feeds structured relational
 * triples directly into [SarahNeuralEngine]'s KnowledgeGraph and Room memory.
 */
class CameraObjectKnowledgeModule {

    private val _latestReport = MutableStateFlow<CameraSurroundingsReport?>(null)
    val latestReport: StateFlow<CameraSurroundingsReport?> = _latestReport.asStateFlow()

    private val seenFacts = linkedSetOf<String>()

    /**
     * Analyzes a camera frame [bitmap] and its global [vision] telemetry to detect physical
     * objects across a 3x3 spatial grid and classify the surrounding environment.
     */
    fun detectObjects(
        bitmap: Bitmap,
        vision: VisionAnalysisResult
    ): Pair<String, List<DetectedPhysicalObject>> {
        val w = 96
        val h = (bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1) * w).toInt().coerceIn(54, 120)
        val scaled = if (bitmap.width == w && bitmap.height == h) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        }

        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== bitmap) scaled.recycle()

        val lum = FloatArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            lum[i] = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
        }

        val regionNames = arrayOf(
            "Top-Left", "Top-Center", "Top-Right",
            "Mid-Left", "Center", "Mid-Right",
            "Bottom-Left", "Bottom-Center", "Bottom-Right"
        )

        val candidates = mutableListOf<DetectedPhysicalObject>()
        val cellW = (w / 3).coerceAtLeast(4)
        val cellH = (h / 3).coerceAtLeast(4)

        for (gy in 0 until 3) {
            for (gx in 0 until 3) {
                val x0 = gx * cellW
                val y0 = gy * cellH
                val x1 = if (gx == 2) w else (gx + 1) * cellW
                val y1 = if (gy == 2) h else (gy + 1) * cellH

                var rSum = 0.0
                var gSum = 0.0
                var bSum = 0.0
                var lSum = 0.0
                var count = 0
                var edgeHits = 0
                var edgeTotal = 0

                for (y in y0 until y1) {
                    for (x in x0 until x1) {
                        val idx = y * w + x
                        val c = pixels[idx]
                        rSum += Color.red(c)
                        gSum += Color.green(c)
                        bSum += Color.blue(c)
                        lSum += lum[idx]
                        count++

                        if (x in 1 until (w - 1) && y in 1 until (h - 1)) {
                            val gxSobel = -lum[(y - 1) * w + (x - 1)] + lum[(y - 1) * w + (x + 1)] -
                                2f * lum[y * w + (x - 1)] + 2f * lum[y * w + (x + 1)] -
                                lum[(y + 1) * w + (x - 1)] + lum[(y + 1) * w + (x + 1)]
                            val gySobel = -lum[(y - 1) * w + (x - 1)] - 2f * lum[(y - 1) * w + x] -
                                lum[(y - 1) * w + (x + 1)] + lum[(y + 1) * w + (x - 1)] +
                                2f * lum[(y + 1) * w + x] + lum[(y + 1) * w + (x + 1)]
                            if (abs(gxSobel) + abs(gySobel) > 135f) edgeHits++
                            edgeTotal++
                        }
                    }
                }
                if (count == 0) continue

                val avgR = (rSum / count).toFloat()
                val avgG = (gSum / count).toFloat()
                val avgB = (bSum / count).toFloat()
                val avgL = (lSum / count).toFloat()
                val localEdge = edgeHits.toFloat() / edgeTotal.coerceAtLeast(1)

                var varSum = 0.0
                for (y in y0 until y1) {
                    for (x in x0 until x1) {
                        val d = lum[y * w + x] - avgL
                        varSum += d * d
                    }
                }
                val localContrast = sqrt(varSum / count).toFloat()

                val regionLabel = regionNames[gy * 3 + gx]
                val boxNorm = listOf(
                    x0.toFloat() / w,
                    y0.toFloat() / h,
                    x1.toFloat() / w,
                    y1.toFloat() / h
                )
                val colorName = classifyRegionColor(avgR, avgG, avgB)

                val detected = classifyRegionObject(
                    avgR = avgR,
                    avgG = avgG,
                    avgB = avgB,
                    avgL = avgL,
                    localEdge = localEdge,
                    localContrast = localContrast,
                    gy = gy,
                    regionLabel = regionLabel,
                    boxNorm = boxNorm,
                    colorName = colorName
                )
                if (detected != null) {
                    candidates.add(detected)
                }
            }
        }

        // Deduplicate by object label, keeping the highest-confidence spatial detection
        val uniqueObjects = candidates
            .groupBy { it.label }
            .values
            .map { group -> group.maxBy { it.confidence } }
            .sortedByDescending { it.confidence }
            .take(5)
            .ifEmpty {
                listOf(
                    DetectedPhysicalObject(
                        label = if (vision.meanLuminance < 65f) "Low-Light Surface" else "Ambient Surface",
                        category = "Environment",
                        confidence = 0.62f,
                        regionLabel = "Center",
                        boundingBoxNorm = listOf(0.2f, 0.2f, 0.8f, 0.8f),
                        dominantColorName = vision.dominantColors.firstOrNull()?.name ?: "Neutral"
                    )
                )
            }

        val environmentCategory = classifyEnvironment(uniqueObjects, vision)
        return environmentCategory to uniqueObjects
    }

    /**
     * Detects objects in [bitmap], builds relational KnowledgeGraph triples, feeds them into
     * [neuralEngine.learnFromText], and notifies [onSurroundingsMemory] for Room KnowledgeGraph linking.
     */
    suspend fun analyzeAndFeedKnowledgeGraph(
        bitmap: Bitmap,
        vision: VisionAnalysisResult,
        neuralEngine: SarahNeuralEngine,
        onSurroundingsMemory: (suspend (summaryText: String, tags: List<String>) -> Unit)? = null
    ): CameraSurroundingsReport {
        val (environmentCategory, detectedObjects) = detectObjects(bitmap, vision)

        val triples = mutableListOf<KnowledgeTriple>()
        val relationalSentences = mutableListOf<String>()

        // Environment classification sentence (matches SarahNeuralEngineV1 relationRegex)
        relationalSentences.add("Surroundings is $environmentCategory.")
        triples.add(
            KnowledgeTriple(
                subject = "surroundings",
                predicate = "is",
                obj = environmentCategory,
                weight = 0.86f,
                source = "camera_vision"
            )
        )

        detectedObjects.forEach { obj ->
            val cleanLabel = obj.label.replace("/", " ").replace(Regex("\\s+"), " ").trim()
            val sentence = "$cleanLabel is ${obj.category} in $environmentCategory (${obj.regionLabel})."
            relationalSentences.add(sentence)
            triples.add(
                KnowledgeTriple(
                    subject = cleanLabel.lowercase(Locale.US),
                    predicate = "is",
                    obj = "${obj.category} in $environmentCategory (${obj.regionLabel})",
                    weight = obj.confidence.coerceIn(0.55f, 0.96f),
                    source = "camera_vision"
                )
            )
        }

        val newSentences = synchronized(seenFacts) {
            relationalSentences.filter { seenFacts.add(it) }
        }

        val ingestedCount = if (newSentences.isNotEmpty()) {
            val payload = newSentences.joinToString(" ")
            val learned = neuralEngine.learnFromText(payload, source = "camera_vision")
            onSurroundingsMemory?.invoke(
                "Camera surroundings ($environmentCategory): ${detectedObjects.joinToString { "${it.label} [${it.category}]" }}",
                listOf("camera", "vision", "object_detection", environmentCategory.lowercase(Locale.US))
            )
            learned.coerceAtLeast(newSentences.size)
        } else {
            0
        }

        val report = CameraSurroundingsReport(
            environmentCategory = environmentCategory,
            detectedObjects = detectedObjects,
            generatedTriples = triples,
            ingestedTriplesCount = ingestedCount,
            timestampMs = System.currentTimeMillis()
        )
        _latestReport.value = report
        return report
    }

    private fun classifyRegionObject(
        avgR: Float,
        avgG: Float,
        avgB: Float,
        avgL: Float,
        localEdge: Float,
        localContrast: Float,
        gy: Int,
        regionLabel: String,
        boxNorm: List<Float>,
        colorName: String
    ): DetectedPhysicalObject? {
        return when {
            avgG > avgR + 18f && avgG > avgB + 16f && avgG > 75f -> DetectedPhysicalObject(
                label = "Plant or Foliage",
                category = "Nature",
                confidence = (0.70f + ((avgG - avgR) / 220f)).coerceIn(0.65f, 0.95f),
                regionLabel = regionLabel,
                boundingBoxNorm = boxNorm,
                dominantColorName = colorName
            )
            avgL > 205f && gy == 0 && avgB >= avgR - 12f -> DetectedPhysicalObject(
                label = "Window or Daylight",
                category = "Environment",
                confidence = (0.72f + (avgL - 200f) / 200f).coerceIn(0.70f, 0.94f),
                regionLabel = regionLabel,
                boundingBoxNorm = boxNorm,
                dominantColorName = colorName
            )
            avgL > 195f && avgR > avgB + 15f -> DetectedPhysicalObject(
                label = "Warm Lamp or Lighting",
                category = "Lighting",
                confidence = (0.70f + (avgL - 190f) / 220f).coerceIn(0.68f, 0.92f),
                regionLabel = regionLabel,
                boundingBoxNorm = boxNorm,
                dominantColorName = colorName
            )
            localEdge > 0.22f && avgL < 115f && (avgB >= avgR - 8f || localContrast > 38f) -> DetectedPhysicalObject(
                label = "Monitor or Screen",
                category = "Electronics",
                confidence = (0.72f + localEdge * 0.55f).coerceIn(0.70f, 0.95f),
                regionLabel = regionLabel,
                boundingBoxNorm = boxNorm,
                dominantColorName = colorName
            )
            localEdge > 0.20f && avgL >= 135f -> DetectedPhysicalObject(
                label = "Document or Book",
                category = "Workspace",
                confidence = (0.68f + localEdge * 0.50f).coerceIn(0.66f, 0.93f),
                regionLabel = regionLabel,
                boundingBoxNorm = boxNorm,
                dominantColorName = colorName
            )
            avgR > avgG + 14f && avgG > avgB + 10f && avgL in 60f..185f -> DetectedPhysicalObject(
                label = "Wood Furniture or Desk",
                category = "Workspace",
                confidence = (0.65f + (avgR - avgB) / 260f).coerceIn(0.64f, 0.90f),
                regionLabel = regionLabel,
                boundingBoxNorm = boxNorm,
                dominantColorName = colorName
            )
            localContrast > 42f && avgL < 95f -> DetectedPhysicalObject(
                label = "Hardware Device",
                category = "Electronics",
                confidence = (0.64f + localContrast / 220f).coerceIn(0.62f, 0.89f),
                regionLabel = regionLabel,
                boundingBoxNorm = boxNorm,
                dominantColorName = colorName
            )
            else -> null
        }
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
            vision.meanLuminance < 55f -> "Low-Light Ambient Room"
            else -> "Indoor Living Space"
        }
    }

    private fun classifyRegionColor(r: Float, g: Float, b: Float): String {
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        if (maxC < 45f) return "Dark Slate"
        if (minC > 205f) return "Bright White"
        if (maxC - minC < 22f) return if (maxC > 130f) "Silver Gray" else "Charcoal"
        return when {
            g >= r && g >= b -> "Emerald Green"
            r >= g && r >= b && g > 110f -> "Warm Wood"
            r >= g && r >= b -> "Warm Coral"
            else -> "Cool Blue"
        }
    }
}
