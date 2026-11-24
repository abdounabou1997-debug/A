package com.example.ai

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.objects.defaults.PredefinedCategory
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class OnDeviceDetectionBatch(
    val objects: List<DetectedPhysicalObject>,
    val modelName: String,
    val usedMlKit: Boolean
)

/**
 * Contract for an on-device object recognition engine consuming live CameraX frames.
 */
interface OnDeviceObjectDetector {
    suspend fun detectObjects(
        bitmap: Bitmap,
        vision: VisionAnalysisResult
    ): OnDeviceDetectionBatch

    fun close() = Unit
}

/**
 * Hybrid on-device object recognition engine combining:
 * 1. Google ML Kit on-device Object Detection + Image Labeling ([ObjectDetector] + [ImageLabeler])
 *    to extract bounding boxes, tracking IDs, and semantic object classes locally on device.
 * 2. [SarahSpatialVisionClassifier], an 8-dimensional cosine-prototype spatial grid neural
 *    feature classifier that enriches every bounding box with color, lighting, edge texture,
 *    shape, and frame coverage descriptors—and also serves as a deterministic fallback in
 *    headless/JVM test environments or devices without ML Kit native binaries.
 */
class HybridOnDeviceObjectDetector(
    private val enableMlKit: Boolean = true
) : OnDeviceObjectDetector {

    private val mlKitLock = Any()

    @Volatile
    private var mlKitUnavailable: Boolean = false

    @Volatile
    private var objectDetector: ObjectDetector? = null

    @Volatile
    private var imageLabeler: ImageLabeler? = null

    private fun ensureMlKitClients(): Pair<ObjectDetector, ImageLabeler>? {
        if (!enableMlKit || mlKitUnavailable) return null
        val existingDet = objectDetector
        val existingLab = imageLabeler
        if (existingDet != null && existingLab != null) {
            return existingDet to existingLab
        }
        return synchronized(mlKitLock) {
            if (mlKitUnavailable) return null
            val det = objectDetector ?: runCatching {
                val options = ObjectDetectorOptions.Builder()
                    .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                    .enableMultipleObjects()
                    .enableClassification()
                    .build()
                ObjectDetection.getClient(options)
            }.getOrNull()

            val lab = imageLabeler ?: runCatching {
                val options = ImageLabelerOptions.Builder()
                    .setConfidenceThreshold(0.54f)
                    .build()
                ImageLabeling.getClient(options)
            }.getOrNull()

            if (det == null || lab == null) {
                runCatching { det?.close() }
                runCatching { lab?.close() }
                mlKitUnavailable = true
                null
            } else {
                objectDetector = det
                imageLabeler = lab
                det to lab
            }
        }
    }

    override suspend fun detectObjects(
        bitmap: Bitmap,
        vision: VisionAnalysisResult
    ): OnDeviceDetectionBatch {
        val mlKitResults = runMlKitRecognition(bitmap, vision)
        val spatialObjects = SarahSpatialVisionClassifier.detect(bitmap, vision)

        if (mlKitResults.isEmpty()) {
            return OnDeviceDetectionBatch(
                objects = spatialObjects,
                modelName = "Sarah-Neural Vision",
                usedMlKit = false
            )
        }

        val merged = mergeDetections(mlKitResults, spatialObjects)
        return OnDeviceDetectionBatch(
            objects = merged,
            modelName = "ML Kit + Sarah-Neural",
            usedMlKit = true
        )
    }

    private suspend fun runMlKitRecognition(
        bitmap: Bitmap,
        vision: VisionAnalysisResult
    ): List<DetectedPhysicalObject> {
        val clients = ensureMlKitClients() ?: return emptyList()
        val (detector, labeler) = clients

        val inputImage = runCatching { InputImage.fromBitmap(bitmap, 0) }.getOrNull()
            ?: return emptyList()

        val rawObjects = runCatching { detector.process(inputImage).awaitSafe() }
            .onFailure { err ->
                if (err is UnsatisfiedLinkError || err is NoClassDefFoundError) {
                    mlKitUnavailable = true
                }
            }
            .getOrNull()
            .orEmpty()

        val imageLabels = runCatching { labeler.process(inputImage).awaitSafe() }
            .onFailure { err ->
                if (err is UnsatisfiedLinkError || err is NoClassDefFoundError) {
                    mlKitUnavailable = true
                }
            }
            .getOrNull()
            .orEmpty()
            .sortedByDescending { it.confidence }

        if (rawObjects.isEmpty() && imageLabels.isEmpty()) {
            return emptyList()
        }

        val w = bitmap.width.coerceAtLeast(1).toFloat()
        val h = bitmap.height.coerceAtLeast(1).toFloat()
        val results = mutableListOf<DetectedPhysicalObject>()

        rawObjects.take(5).forEachIndexed { idx, detected ->
            val rect: Rect = detected.boundingBox
            val left = (rect.left / w).coerceIn(0f, 0.96f)
            val top = (rect.top / h).coerceIn(0f, 0.96f)
            val right = (rect.right / w).coerceIn(left + 0.04f, 1f)
            val bottom = (rect.bottom / h).coerceIn(top + 0.04f, 1f)
            val boxNorm = listOf(left, top, right, bottom)

            val bestLabel = detected.labels.maxByOrNull { it.confidence }
            val fallbackSceneLabel = imageLabels.getOrNull(idx) ?: imageLabels.firstOrNull()
            val labelText = bestLabel?.text?.takeIf { it.isNotBlank() }
                ?: fallbackSceneLabel?.text?.takeIf { it.isNotBlank() }
                ?: "Detected Object"
            val confidence = (bestLabel?.confidence
                ?: fallbackSceneLabel?.confidence
                ?: 0.72f).coerceIn(0.50f, 0.99f)
            val category = mapMlKitCategory(labelText)

            val telemetry = sampleRegionVisualTelemetry(bitmap, boxNorm, vision)
            val trackingId = detected.trackingId
            val meta = buildObjectMetadata(
                label = labelText,
                category = category,
                confidence = confidence,
                regionLabel = telemetry.regionLabel,
                boxNorm = boxNorm,
                telemetry = telemetry,
                detectorModel = "ML Kit On-Device",
                trackingId = trackingId
            )

            results.add(
                DetectedPhysicalObject(
                    label = labelText,
                    category = category,
                    confidence = confidence,
                    regionLabel = telemetry.regionLabel,
                    boundingBoxNorm = boxNorm,
                    dominantColorName = telemetry.colorName,
                    dominantColorHex = telemetry.colorHex,
                    detectorModel = "ML Kit On-Device",
                    trackingId = trackingId,
                    metadata = meta
                )
            )
        }

        // Also promote high-confidence whole-frame ML Kit ImageLabel tags if not already covered
        imageLabels.take(3).forEach { sceneLabel ->
            val alreadyPresent = results.any {
                it.label.equals(sceneLabel.text, ignoreCase = true)
            }
            if (!alreadyPresent && sceneLabel.confidence >= 0.62f && results.size < 6) {
                val boxNorm = listOf(0.18f, 0.18f, 0.82f, 0.82f)
                val telemetry = sampleRegionVisualTelemetry(bitmap, boxNorm, vision)
                val category = mapMlKitCategory(sceneLabel.text)
                val meta = buildObjectMetadata(
                    label = sceneLabel.text,
                    category = category,
                    confidence = sceneLabel.confidence,
                    regionLabel = telemetry.regionLabel,
                    boxNorm = boxNorm,
                    telemetry = telemetry,
                    detectorModel = "ML Kit ImageLabeler",
                    trackingId = null
                )
                results.add(
                    DetectedPhysicalObject(
                        label = sceneLabel.text,
                        category = category,
                        confidence = sceneLabel.confidence.coerceIn(0.55f, 0.98f),
                        regionLabel = telemetry.regionLabel,
                        boundingBoxNorm = boxNorm,
                        dominantColorName = telemetry.colorName,
                        dominantColorHex = telemetry.colorHex,
                        detectorModel = "ML Kit ImageLabeler",
                        trackingId = null,
                        metadata = meta
                    )
                )
            }
        }

        return results
    }

    private fun mergeDetections(
        mlKit: List<DetectedPhysicalObject>,
        spatial: List<DetectedPhysicalObject>
    ): List<DetectedPhysicalObject> {
        val out = LinkedHashMap<String, DetectedPhysicalObject>()
        mlKit.forEach { obj ->
            val key = obj.label.lowercase(Locale.US)
            val prev = out[key]
            if (prev == null || obj.confidence > prev.confidence) {
                out[key] = obj
            }
        }
        spatial.forEach { obj ->
            if (out.size >= 6) return@forEach
            val key = obj.label.lowercase(Locale.US)
            val overlapsExisting = out.values.any { existing ->
                computeIoU(existing.boundingBoxNorm, obj.boundingBoxNorm) > 0.52f
            }
            if (key !in out && !overlapsExisting) {
                out[key] = obj
            }
        }
        return out.values.sortedByDescending { it.confidence }.take(6)
    }

    private fun computeIoU(a: List<Float>, b: List<Float>): Float {
        if (a.size < 4 || b.size < 4) return 0f
        val xA = max(a[0], b[0])
        val yA = max(a[1], b[1])
        val xB = min(a[2], b[2])
        val yB = min(a[3], b[3])
        val interArea = max(0f, xB - xA) * max(0f, yB - yA)
        if (interArea <= 0f) return 0f
        val areaA = max(1e-4f, (a[2] - a[0]) * (a[3] - a[1]))
        val areaB = max(1e-4f, (b[2] - b[0]) * (b[3] - b[1]))
        return interArea / (areaA + areaB - interArea).coerceAtLeast(1e-4f)
    }

    private fun mapMlKitCategory(label: String): String {
        val l = label.lowercase(Locale.US)
        return when {
            label.equals(PredefinedCategory.PLANT, ignoreCase = true) ||
                l.contains("plant") || l.contains("flower") || l.contains("tree") || l.contains("leaf") -> "Nature"
            l.contains("monitor") || l.contains("laptop") || l.contains("computer") ||
                l.contains("phone") || l.contains("keyboard") || l.contains("screen") ||
                l.contains("television") || l.contains("mouse") -> "Electronics"
            l.contains("book") || l.contains("desk") || l.contains("paper") ||
                l.contains("notebook") || l.contains("pen") || l.contains("chair") ||
                l.contains("table") -> "Workspace"
            label.equals(PredefinedCategory.FOOD, ignoreCase = true) ||
                l.contains("cup") || l.contains("mug") || l.contains("bottle") ||
                l.contains("food") || l.contains("fruit") -> "Food & Drink"
            l.contains("lamp") || l.contains("light") -> "Lighting"
            label.equals(PredefinedCategory.PLACE, ignoreCase = true) ||
                l.contains("window") || l.contains("sky") || l.contains("room") -> "Environment"
            label.equals(PredefinedCategory.HOME_GOOD, ignoreCase = true) -> "Home Goods"
            label.equals(PredefinedCategory.FASHION_GOOD, ignoreCase = true) -> "Apparel"
            else -> "Object"
        }
    }

    override fun close() {
        synchronized(mlKitLock) {
            runCatching { objectDetector?.close() }
            runCatching { imageLabeler?.close() }
            objectDetector = null
            imageLabeler = null
        }
    }

    private suspend fun <T> Task<T>.awaitSafe(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { err ->
            if (cont.isActive) cont.resumeWith(Result.failure(err))
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}

internal data class RegionVisualTelemetry(
    val colorName: String,
    val colorHex: String,
    val meanLuminance: Float,
    val localContrast: Float,
    val edgeDensity: Float,
    val regionLabel: String,
    val shapeLabel: String,
    val coveragePercent: Int,
    val lightingLabel: String,
    val textureLabel: String
)

internal fun sampleRegionVisualTelemetry(
    bitmap: Bitmap,
    boxNorm: List<Float>,
    vision: VisionAnalysisResult
): RegionVisualTelemetry {
    val w = 72
    val h = (bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1) * w).toInt().coerceIn(48, 96)
    val scaled = if (bitmap.width == w && bitmap.height == h) bitmap else Bitmap.createScaledBitmap(bitmap, w, h, true)

    val left = (boxNorm.getOrElse(0) { 0f } * w).toInt().coerceIn(0, w - 1)
    val top = (boxNorm.getOrElse(1) { 0f } * h).toInt().coerceIn(0, h - 1)
    val right = (boxNorm.getOrElse(2) { 1f } * w).toInt().coerceIn(left + 1, w)
    val bottom = (boxNorm.getOrElse(3) { 1f } * h).toInt().coerceIn(top + 1, h)

    val pixels = IntArray(w * h)
    scaled.getPixels(pixels, 0, w, 0, 0, w, h)
    if (scaled !== bitmap) scaled.recycle()

    var rSum = 0.0
    var gSum = 0.0
    var bSum = 0.0
    var lSum = 0.0
    var count = 0
    val lumValues = FloatArray((right - left) * (bottom - top))

    var idxOut = 0
    for (y in top until bottom) {
        for (x in left until right) {
            val c = pixels[y * w + x]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            rSum += r
            gSum += g
            bSum += b
            lSum += lum
            if (idxOut < lumValues.size) lumValues[idxOut++] = lum
            count++
        }
    }

    val safeCount = count.coerceAtLeast(1)
    val avgR = (rSum / safeCount).toFloat()
    val avgG = (gSum / safeCount).toFloat()
    val avgB = (bSum / safeCount).toFloat()
    val avgL = (lSum / safeCount).toFloat()

    var varSum = 0.0
    for (i in 0 until idxOut) {
        val d = lumValues[i] - avgL
        varSum += d * d
    }
    val localContrast = sqrt(varSum / safeCount).toFloat()

    val bw = (boxNorm.getOrElse(2) { 1f } - boxNorm.getOrElse(0) { 0f }).coerceIn(0.01f, 1f)
    val bh = (boxNorm.getOrElse(3) { 1f } - boxNorm.getOrElse(1) { 0f }).coerceIn(0.01f, 1f)
    val centerX = (boxNorm.getOrElse(0) { 0.5f } + boxNorm.getOrElse(2) { 0.5f }) / 2f
    val centerY = (boxNorm.getOrElse(1) { 0.5f } + boxNorm.getOrElse(3) { 0.5f }) / 2f
    val gx = when {
        centerX < 0.34f -> 0
        centerX > 0.66f -> 2
        else -> 1
    }
    val gy = when {
        centerY < 0.34f -> 0
        centerY > 0.66f -> 2
        else -> 1
    }
    val regionNames = arrayOf(
        "Top-Left", "Top-Center", "Top-Right",
        "Mid-Left", "Center", "Mid-Right",
        "Bottom-Left", "Bottom-Center", "Bottom-Right"
    )
    val shapeLabel = when {
        bw > bh * 1.35f -> "Wide"
        bh > bw * 1.35f -> "Tall"
        else -> "Balanced"
    }
    val coveragePct = (bw * bh * 100f).toInt().coerceIn(1, 100)
    val lightingLabel = when {
        avgL >= 185f -> "Bright"
        avgL >= 80f -> "Well-Lit"
        else -> "Low-Light"
    }
    val textureLabel = when {
        vision.edgeDensity > 0.22f || localContrast > 42f -> "Crisp Edges"
        localContrast > 20f -> "Textured"
        else -> "Smooth Surface"
    }

    val colorName = classifyVisualColorName(avgR, avgG, avgB)
    val hex = String.format(
        Locale.US,
        "#%02X%02X%02X",
        avgR.toInt().coerceIn(0, 255),
        avgG.toInt().coerceIn(0, 255),
        avgB.toInt().coerceIn(0, 255)
    )

    return RegionVisualTelemetry(
        colorName = colorName,
        colorHex = hex,
        meanLuminance = avgL,
        localContrast = localContrast,
        edgeDensity = vision.edgeDensity,
        regionLabel = regionNames[gy * 3 + gx],
        shapeLabel = shapeLabel,
        coveragePercent = coveragePct,
        lightingLabel = lightingLabel,
        textureLabel = textureLabel
    )
}

internal fun buildObjectMetadata(
    label: String,
    category: String,
    confidence: Float,
    regionLabel: String,
    boxNorm: List<Float>,
    telemetry: RegionVisualTelemetry,
    detectorModel: String,
    trackingId: Int?
): Map<String, String> {
    val bboxStr = boxNorm.take(4).joinToString(",") { "%.2f".format(Locale.US, it) }
    val map = linkedMapOf(
        "object" to label,
        "category" to category,
        "color" to telemetry.colorName,
        "color_hex" to telemetry.colorHex,
        "region" to regionLabel,
        "bbox" to bboxStr,
        "size_ratio" to "${telemetry.coveragePercent}% frame",
        "shape" to telemetry.shapeLabel,
        "lighting" to telemetry.lightingLabel,
        "texture" to telemetry.textureLabel,
        "confidence" to "${(confidence * 100).toInt()}%",
        "detector" to detectorModel
    )
    if (trackingId != null) {
        map["tracking_id"] = trackingId.toString()
    }
    return map
}

internal fun classifyVisualColorName(r: Float, g: Float, b: Float): String {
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

/**
 * On-device 8-D spatial feature + cosine-prototype object classifier backed by Sarah-Neural v1's
 * Sobel edge/luminance pipeline. Evaluates a 3x3 spatial grid, merges matching adjacent regions,
 * and outputs calibrated detections with full descriptive metadata.
 */
object SarahSpatialVisionClassifier {

    private data class PrototypeClass(
        val label: String,
        val category: String,
        val features: FloatArray, // [rN, gN, bN, lumN, edgeN, contrastN, warmBias, topBias]
        val minConfidence: Float
    )

    private val prototypes = listOf(
        PrototypeClass("Plant or Foliage", "Nature", floatArrayOf(0.22f, 0.72f, 0.28f, 0.48f, 0.45f, 0.42f, 0.25f, 0.55f), 0.72f),
        PrototypeClass("Window or Daylight", "Environment", floatArrayOf(0.84f, 0.88f, 0.94f, 0.90f, 0.22f, 0.28f, 0.35f, 0.95f), 0.74f),
        PrototypeClass("Warm Lamp or Lighting", "Lighting", floatArrayOf(0.92f, 0.78f, 0.46f, 0.86f, 0.20f, 0.30f, 0.90f, 0.80f), 0.72f),
        PrototypeClass("Monitor or Screen", "Electronics", floatArrayOf(0.22f, 0.28f, 0.42f, 0.32f, 0.84f, 0.74f, 0.30f, 0.50f), 0.72f),
        PrototypeClass("Document or Book", "Workspace", floatArrayOf(0.76f, 0.76f, 0.74f, 0.75f, 0.76f, 0.58f, 0.48f, 0.42f), 0.72f),
        PrototypeClass("Wood Furniture or Desk", "Workspace", floatArrayOf(0.68f, 0.46f, 0.24f, 0.48f, 0.28f, 0.34f, 0.85f, 0.28f), 0.72f),
        PrototypeClass("Hardware Device", "Electronics", floatArrayOf(0.24f, 0.25f, 0.28f, 0.25f, 0.58f, 0.82f, 0.42f, 0.35f), 0.71f)
    )

    fun detect(
        bitmap: Bitmap,
        vision: VisionAnalysisResult
    ): List<DetectedPhysicalObject> {
        val w = 96
        val h = (bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1) * w).toInt().coerceIn(54, 120)
        val scaled = if (bitmap.width == w && bitmap.height == h) bitmap else Bitmap.createScaledBitmap(bitmap, w, h, true)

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
                val colorName = classifyVisualColorName(avgR, avgG, avgB)
                val colorHex = String.format(
                    Locale.US,
                    "#%02X%02X%02X",
                    avgR.toInt().coerceIn(0, 255),
                    avgG.toInt().coerceIn(0, 255),
                    avgB.toInt().coerceIn(0, 255)
                )

                val detected = classifyRegionWithPrototypeModel(
                    avgR = avgR,
                    avgG = avgG,
                    avgB = avgB,
                    avgL = avgL,
                    localEdge = localEdge,
                    localContrast = localContrast,
                    gy = gy,
                    regionLabel = regionLabel,
                    boxNorm = boxNorm,
                    colorName = colorName,
                    colorHex = colorHex
                )
                if (detected != null) {
                    candidates.add(detected)
                }
            }
        }

        // Group same-label detections across cells, expanding bounding box to union of matching cells
        val merged = candidates
            .groupBy { it.label }
            .values
            .map { group ->
                val best = group.maxBy { it.confidence }
                val unionBox = listOf(
                    group.minOf { it.boundingBoxNorm[0] },
                    group.minOf { it.boundingBoxNorm[1] },
                    group.maxOf { it.boundingBoxNorm[2] },
                    group.maxOf { it.boundingBoxNorm[3] }
                )
                val bw = (unionBox[2] - unionBox[0]).coerceIn(0.01f, 1f)
                val bh = (unionBox[3] - unionBox[1]).coerceIn(0.01f, 1f)
                val shape = when {
                    bw > bh * 1.35f -> "Wide"
                    bh > bw * 1.35f -> "Tall"
                    else -> "Balanced"
                }
                val coveragePct = (bw * bh * 100f).toInt().coerceIn(1, 100)
                val updatedMeta = best.metadata.toMutableMap().apply {
                    put("bbox", unionBox.joinToString(",") { "%.2f".format(Locale.US, it) })
                    put("size_ratio", "$coveragePct% frame")
                    put("shape", shape)
                }
                best.copy(
                    boundingBoxNorm = unionBox,
                    metadata = updatedMeta
                )
            }
            .sortedByDescending { it.confidence }
            .take(5)

        return merged.ifEmpty {
            val label = if (vision.meanLuminance < 65f) "Low-Light Surface" else "Ambient Surface"
            val colorName = vision.dominantColors.firstOrNull()?.name ?: "Neutral"
            val colorHex = vision.dominantColors.firstOrNull()?.hex ?: "#918379"
            val boxNorm = listOf(0.2f, 0.2f, 0.8f, 0.8f)
            listOf(
                DetectedPhysicalObject(
                    label = label,
                    category = "Environment",
                    confidence = 0.64f,
                    regionLabel = "Center",
                    boundingBoxNorm = boxNorm,
                    dominantColorName = colorName,
                    dominantColorHex = colorHex,
                    detectorModel = "Sarah-Neural Vision",
                    metadata = mapOf(
                        "object" to label,
                        "category" to "Environment",
                        "color" to colorName,
                        "color_hex" to colorHex,
                        "region" to "Center",
                        "bbox" to "0.20,0.20,0.80,0.80",
                        "size_ratio" to "36% frame",
                        "shape" to "Balanced",
                        "lighting" to if (vision.meanLuminance < 65f) "Low-Light" else "Well-Lit",
                        "texture" to if (vision.edgeDensity > 0.20f) "Crisp Edges" else "Smooth Surface",
                        "confidence" to "64%",
                        "detector" to "Sarah-Neural Vision"
                    )
                )
            )
        }
    }

    private fun classifyRegionWithPrototypeModel(
        avgR: Float,
        avgG: Float,
        avgB: Float,
        avgL: Float,
        localEdge: Float,
        localContrast: Float,
        gy: Int,
        regionLabel: String,
        boxNorm: List<Float>,
        colorName: String,
        colorHex: String
    ): DetectedPhysicalObject? {
        // Explicit chromatic & structural gates combined with 8-D cosine similarity calibration
        val heuristicMatch: Pair<String, String>? = when {
            avgG > avgR + 18f && avgG > avgB + 16f && avgG > 75f -> "Plant or Foliage" to "Nature"
            avgL > 205f && gy == 0 && avgB >= avgR - 12f -> "Window or Daylight" to "Environment"
            avgL > 195f && avgR > avgB + 15f -> "Warm Lamp or Lighting" to "Lighting"
            localEdge > 0.22f && avgL < 115f && (avgB >= avgR - 8f || localContrast > 38f) -> "Monitor or Screen" to "Electronics"
            localEdge > 0.20f && avgL >= 135f -> "Document or Book" to "Workspace"
            avgR > avgG + 14f && avgG > avgB + 10f && avgL in 60f..185f -> "Wood Furniture or Desk" to "Workspace"
            localContrast > 42f && avgL < 95f -> "Hardware Device" to "Electronics"
            else -> null
        }

        val warmBias = ((avgR - avgB + 128f) / 256f).coerceIn(0f, 1f)
        val topBias = when (gy) {
            0 -> 0.92f
            1 -> 0.50f
            else -> 0.15f
        }
        val vec = floatArrayOf(
            (avgR / 255f).coerceIn(0f, 1f),
            (avgG / 255f).coerceIn(0f, 1f),
            (avgB / 255f).coerceIn(0f, 1f),
            (avgL / 255f).coerceIn(0f, 1f),
            (localEdge / 0.45f).coerceIn(0f, 1f),
            (localContrast / 75f).coerceIn(0f, 1f),
            warmBias,
            topBias
        )

        val scored = prototypes.map { proto ->
            proto to cosineSimilarity(vec, proto.features)
        }.maxByOrNull { it.second }

        val chosenLabel: String
        val chosenCategory: String
        val confidence: Float

        if (heuristicMatch != null) {
            chosenLabel = heuristicMatch.first
            chosenCategory = heuristicMatch.second
            val protoSim = prototypes.firstOrNull { it.label == chosenLabel }
                ?.let { cosineSimilarity(vec, it.features) } ?: 0.80f
            confidence = (0.58f + protoSim * 0.36f).coerceIn(0.66f, 0.96f)
        } else if (scored != null && scored.second >= 0.91f) {
            chosenLabel = scored.first.label
            chosenCategory = scored.first.category
            confidence = (0.52f + scored.second * 0.32f).coerceIn(0.62f, 0.86f)
        } else {
            return null
        }

        val lighting = when {
            avgL >= 185f -> "Bright"
            avgL >= 80f -> "Well-Lit"
            else -> "Low-Light"
        }
        val texture = when {
            localEdge > 0.20f -> "Crisp Edges"
            localContrast > 24f -> "Textured"
            else -> "Smooth Surface"
        }
        val bboxStr = boxNorm.joinToString(",") { "%.2f".format(Locale.US, it) }

        return DetectedPhysicalObject(
            label = chosenLabel,
            category = chosenCategory,
            confidence = confidence,
            regionLabel = regionLabel,
            boundingBoxNorm = boxNorm,
            dominantColorName = colorName,
            dominantColorHex = colorHex,
            detectorModel = "Sarah-Neural Vision",
            metadata = mapOf(
                "object" to chosenLabel,
                "category" to chosenCategory,
                "color" to colorName,
                "color_hex" to colorHex,
                "region" to regionLabel,
                "bbox" to bboxStr,
                "size_ratio" to "11% frame",
                "shape" to "Balanced",
                "lighting" to lighting,
                "texture" to texture,
                "confidence" to "${(confidence * 100).toInt()}%",
                "detector" to "Sarah-Neural Vision"
            )
        )
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na) * sqrt(nb)
        return if (denom > 1e-6f) (dot / denom).coerceIn(0f, 1f) else 0f
    }
}
