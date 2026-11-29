package com.example.ai

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.util.Size
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class LiveVisionFrameResult(
    val vision: VisionAnalysisResult,
    val inference: InferenceResult,
    val frameNumber: Long,
    val fps: Float,
    val processingLatencyMs: Long,
    val hebbianUpdated: Boolean,
    val timestampMs: Long,
    val visualDescriptorPrompt: String,
    val detectedObjects: List<DetectedPhysicalObject> = emptyList(),
    val environmentCategory: String = "",
    val kgTriplesIngested: Int = 0,
    val detectorModel: String = "Sarah-Neural Vision",
    val metadataSummary: String = ""
)

data class LiveVisionState(
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val framesProcessed: Long = 0L,
    val hebbianConsolidations: Long = 0L,
    val totalKgTriplesIngested: Long = 0L,
    val environmentCategory: String = "",
    val activeDetectorModel: String = "ML Kit + Sarah-Neural",
    val lastKnowledgeGraphNote: String = "",
    val latestResult: LiveVisionFrameResult? = null,
    val lastError: String? = null
)

/**
 * Real-time CameraX [ImageAnalysis] -> [SarahVisionAnalyzer] -> [CameraObjectKnowledgeModule] -> [SarahNeuralEngine] pipeline.
 *
 * Bridges live camera frames from CameraX into Sarah-Neural v1 and on-device object recognition with
 * non-blocking backpressure ([ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST]), RGBA-to-Bitmap extraction,
 * orientation normalization, object identification -> descriptive KnowledgeGraph metadata ingestion,
 * semantic descriptor projection, and throttled Hebbian consolidation.
 */
class CameraVisionPipeline(
    private val neuralEngine: SarahNeuralEngine,
    private val analysisIntervalMs: Long = 350L,
    private val hebbianConsolidationIntervalMs: Long = 1600L,
    private val objectKnowledgeModule: CameraObjectKnowledgeModule = CameraObjectKnowledgeModule(),
    private val onSurroundingsMemory: (suspend (summaryText: String, tags: List<String>) -> Unit)? = null,
    private val onKnowledgeGraphUpdated: (suspend (CameraSurroundingsReport) -> Unit)? = null,
    private val headTrackingIntervalMs: Long = 50L
) {
    private val _state = MutableStateFlow(LiveVisionState())
    val state: StateFlow<LiveVisionState> = _state.asStateFlow()

    private val processingGate = AtomicBoolean(false)
    private val pausedFlag = AtomicBoolean(false)
    private val enginePrepared = AtomicBoolean(false)
    private val frameCounter = AtomicLong(0L)
    private val hebbianCounter = AtomicLong(0L)
    private val kgTriplesCounter = AtomicLong(0L)
    private val lastAnalysisMs = AtomicLong(0L)
    private val lastHeadFrameMs = AtomicLong(0L)
    private val lastHebbianMs = AtomicLong(0L)
    private val prevFrameTimestampMs = AtomicLong(0L)
    @Volatile
    private var lastSceneClassification: String? = null
    @Volatile
    private var headPoseObserver: (suspend (Bitmap) -> Unit)? = null
    @Volatile
    private var headPoseStreamActive: Boolean = false

    fun setHeadPoseObserver(
        active: Boolean,
        observer: (suspend (Bitmap) -> Unit)?
    ) {
        headPoseStreamActive = active
        headPoseObserver = observer
    }

    private val executorLock = Any()
    @Volatile
    private var analyzerExecutor: ExecutorService? = null

    private fun getOrCreateExecutor(): ExecutorService = synchronized(executorLock) {
        val current = analyzerExecutor
        if (current != null && !current.isShutdown) {
            return current
        }
        return Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "SarahCameraVisionAnalyzer").apply { isDaemon = true }
        }.also { analyzerExecutor = it }
    }

    fun markSessionStarted() {
        _state.update {
            it.copy(
                isActive = true,
                isPaused = pausedFlag.get(),
                lastError = null
            )
        }
    }

    fun setPaused(paused: Boolean) {
        pausedFlag.set(paused)
        _state.update { it.copy(isPaused = paused) }
    }

    fun togglePaused(): Boolean {
        val next = !pausedFlag.get()
        setPaused(next)
        return next
    }

    fun resetSession() {
        processingGate.set(false)
        pausedFlag.set(false)
        prevFrameTimestampMs.set(0L)
        lastSceneClassification = null
        _state.update {
            it.copy(
                isActive = false,
                isPaused = false,
                lastError = null
            )
        }
    }

    fun shutdown() {
        resetSession()
        objectKnowledgeModule.close()
        synchronized(executorLock) {
            analyzerExecutor?.shutdown()
            analyzerExecutor = null
        }
    }

    /**
     * Builds a CameraX [ImageAnalysis] use case bound to [createImageAnalysis] so live frames
     * stream continuously into [SarahNeuralEngine] and/or the high-frequency Head-Tracking pose
     * estimator without stalling preview rendering.
     */
    fun createImageAnalysis(
        scope: CoroutineScope,
        runFullVision: Boolean = true
    ): ImageAnalysis {
        markSessionStarted()
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(640, 480),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val imageAnalysis = ImageAnalysis.Builder()
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(resolutionSelector)
            .build()

        imageAnalysis.setAnalyzer(getOrCreateExecutor()) { imageProxy ->
            if (pausedFlag.get() && !headPoseStreamActive) {
                imageProxy.close()
                return@setAnalyzer
            }
            val now = System.currentTimeMillis()
            val runHeadNow = headPoseStreamActive &&
                headPoseObserver != null &&
                (now - lastHeadFrameMs.get()) >= headTrackingIntervalMs
            val runVisionNow = runFullVision &&
                !pausedFlag.get() &&
                (now - lastAnalysisMs.get()) >= analysisIntervalMs

            if ((!runHeadNow && !runVisionNow) || !processingGate.compareAndSet(false, true)) {
                imageProxy.close()
                return@setAnalyzer
            }
            if (runHeadNow) lastHeadFrameMs.set(now)
            if (runVisionNow) lastAnalysisMs.set(now)

            val rotation = imageProxy.imageInfo.rotationDegrees
            val bitmap = try {
                extractBitmapFromImageProxy(imageProxy)
            } catch (t: Throwable) {
                _state.update { it.copy(lastError = t.localizedMessage ?: "Camera frame decode error") }
                null
            } finally {
                imageProxy.close()
            }

            if (bitmap == null) {
                processingGate.set(false)
                return@setAnalyzer
            }

            scope.launch(Dispatchers.Default) {
                try {
                    if (runHeadNow) {
                        val observer = headPoseObserver
                        if (observer != null) {
                            val upright = rotateBitmapIfNeeded(bitmap, rotation)
                            try {
                                observer.invoke(upright)
                            } finally {
                                if (upright !== bitmap && !upright.isRecycled) {
                                    upright.recycle()
                                }
                            }
                        }
                    }
                    if (runVisionNow) {
                        processFrameBitmap(
                            bitmap = bitmap,
                            rotationDegrees = rotation,
                            forceHebbian = false
                        )
                    }
                } catch (t: Throwable) {
                    _state.update { it.copy(lastError = t.localizedMessage ?: "Live neural vision error") }
                } finally {
                    if (!bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                    processingGate.set(false)
                }
            }
        }
        return imageAnalysis
    }

    private fun rotateBitmapIfNeeded(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        if (normalizedRot == 0) return bitmap
        val matrix = Matrix().apply { postRotate(normalizedRot.toFloat()) }
        return Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            normalizedRot % 90 != 0
        )
    }

    /**
     * Extracts and evaluates a single CameraX [ImageProxy] directly (closing it cleanly in all paths).
     */
    suspend fun processImageProxy(
        imageProxy: ImageProxy,
        bypassThrottle: Boolean = false
    ): LiveVisionFrameResult? {
        val now = System.currentTimeMillis()
        if (!bypassThrottle && (now - lastAnalysisMs.get()) < analysisIntervalMs) {
            imageProxy.close()
            return null
        }
        lastAnalysisMs.set(now)
        val rotation = imageProxy.imageInfo.rotationDegrees
        val bitmap = try {
            extractBitmapFromImageProxy(imageProxy)
        } finally {
            imageProxy.close()
        } ?: return null

        return try {
            processFrameBitmap(
                bitmap = bitmap,
                rotationDegrees = rotation,
                forceHebbian = false
            )
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    /**
     * Feeds a [Bitmap] frame through [SarahVisionAnalyzer] and [SarahNeuralEngine.processInput],
     * triggering throttled [SarahNeuralEngine.triggerHebbianLearning] consolidation on visual shifts.
     */
    suspend fun processFrameBitmap(
        bitmap: Bitmap,
        rotationDegrees: Int = 0,
        forceHebbian: Boolean = false
    ): LiveVisionFrameResult = withContext(Dispatchers.Default) {
        val startMs = System.currentTimeMillis()
        if (enginePrepared.compareAndSet(false, true)) {
            neuralEngine.ensureInitialized()
        }

        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        val workingBitmap = if (normalizedRot != 0) {
            val matrix = Matrix().apply { postRotate(normalizedRot.toFloat()) }
            Bitmap.createBitmap(
                bitmap,
                0,
                0,
                bitmap.width,
                bitmap.height,
                matrix,
                normalizedRot % 90 != 0
            )
        } else {
            bitmap
        }

        val visionStartMs = System.currentTimeMillis()
        val vision: VisionAnalysisResult
        val surroundingsReport: CameraSurroundingsReport
        try {
            vision = SarahVisionAnalyzer.analyzeBitmap(workingBitmap)
            surroundingsReport = objectKnowledgeModule.analyzeAndFeedKnowledgeGraph(
                bitmap = workingBitmap,
                vision = vision,
                neuralEngine = neuralEngine,
                onSurroundingsMemory = onSurroundingsMemory
            )
        } finally {
            if (workingBitmap !== bitmap && !workingBitmap.isRecycled) {
                workingBitmap.recycle()
            }
        }
        val visionMs = (System.currentTimeMillis() - visionStartMs).coerceAtLeast(1L)
        BatteryUsageService.activeOrNull()?.recordNeuralWorkload(
            category = NeuralWorkloadCategory.VISION,
            durationMs = visionMs,
            operationsCount = 1 + surroundingsReport.detectedObjects.size,
            intensity = 1.0f
        )

        val descriptorPrompt = buildVisualDescriptorPrompt(vision) +
            " surroundings ${surroundingsReport.environmentCategory.lowercase(Locale.US)} " +
            surroundingsReport.detectedObjects.joinToString(" ") { it.label.lowercase(Locale.US) }
        val inference = neuralEngine.processInput(descriptorPrompt)

        val now = System.currentTimeMillis()
        val sceneChanged = lastSceneClassification != null && lastSceneClassification != vision.sceneClassification
        lastSceneClassification = vision.sceneClassification

        val shouldRunHebbian = forceHebbian ||
            lastHebbianMs.get() == 0L ||
            sceneChanged ||
            surroundingsReport.ingestedTriplesCount > 0 ||
            (now - lastHebbianMs.get()) >= hebbianConsolidationIntervalMs

        if (shouldRunHebbian) {
            lastHebbianMs.set(now)
            neuralEngine.triggerHebbianLearning(
                text = descriptorPrompt,
                expert = CognitiveExpert.VISION_AUDIO,
                reward = 0.72f
            )
            hebbianCounter.incrementAndGet()
        }

        if (surroundingsReport.ingestedTriplesCount > 0) {
            kgTriplesCounter.addAndGet(surroundingsReport.ingestedTriplesCount.toLong())
            onKnowledgeGraphUpdated?.invoke(surroundingsReport)
        }

        val prevTs = prevFrameTimestampMs.getAndSet(now)
        val instantFps = if (prevTs > 0L) {
            val delta = (now - prevTs).coerceAtLeast(1L)
            (1000f / delta.toFloat()).coerceIn(0.2f, 60f)
        } else {
            (1000f / analysisIntervalMs.coerceAtLeast(16L).toFloat()).coerceIn(1f, 30f)
        }

        val count = frameCounter.incrementAndGet()
        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val result = LiveVisionFrameResult(
            vision = vision,
            inference = inference,
            frameNumber = count,
            fps = instantFps,
            processingLatencyMs = latency,
            hebbianUpdated = shouldRunHebbian,
            timestampMs = now,
            visualDescriptorPrompt = descriptorPrompt,
            detectedObjects = surroundingsReport.detectedObjects,
            environmentCategory = surroundingsReport.environmentCategory,
            kgTriplesIngested = surroundingsReport.ingestedTriplesCount,
            detectorModel = surroundingsReport.detectorModel,
            metadataSummary = surroundingsReport.metadataSummary
        )

        _state.update {
            it.copy(
                isActive = true,
                framesProcessed = count,
                hebbianConsolidations = hebbianCounter.get(),
                totalKgTriplesIngested = kgTriplesCounter.get(),
                environmentCategory = surroundingsReport.environmentCategory,
                activeDetectorModel = surroundingsReport.detectorModel,
                lastKnowledgeGraphNote = if (surroundingsReport.ingestedTriplesCount > 0) {
                    surroundingsReport.metadataSummary
                } else {
                    it.lastKnowledgeGraphNote
                },
                latestResult = result,
                lastError = null
            )
        }
        return@withContext result
    }

    /**
     * Immediately reinforces the currently analyzed visual scene in [SarahNeuralEngine]
     * via Hebbian learning without waiting for the automatic consolidation throttle window.
     */
    suspend fun reinforceCurrentScene(): LiveVisionFrameResult? = withContext(Dispatchers.Default) {
        val current = _state.value.latestResult ?: return@withContext null
        if (enginePrepared.compareAndSet(false, true)) {
            neuralEngine.ensureInitialized()
        }
        val now = System.currentTimeMillis()
        lastHebbianMs.set(now)
        neuralEngine.triggerHebbianLearning(
            text = current.visualDescriptorPrompt,
            expert = CognitiveExpert.VISION_AUDIO,
            reward = 0.85f
        )
        val totalHebbian = hebbianCounter.incrementAndGet()
        val updated = current.copy(hebbianUpdated = true, timestampMs = now)
        _state.update {
            it.copy(
                hebbianConsolidations = totalHebbian,
                latestResult = updated,
                lastError = null
            )
        }
        return@withContext updated
    }

    internal fun buildVisualDescriptorPrompt(vision: VisionAnalysisResult): String {
        val topPalette = vision.dominantColors.take(3).joinToString(" ") {
            it.name.lowercase(Locale.US)
        }
        return "camera vision photo image look see color visual scene ${vision.sceneClassification.lowercase(Locale.US)} " +
            "palette $topPalette edges ${(vision.edgeDensity * 100).toInt()}pct " +
            "luminance ${vision.meanLuminance.toInt()} contrast ${vision.rmsContrast.toInt()} " +
            "frame ${vision.width}x${vision.height}"
    }

    private fun extractBitmapFromImageProxy(imageProxy: ImageProxy): Bitmap? {
        if (imageProxy.format == PixelFormat.RGBA_8888 && imageProxy.planes.isNotEmpty()) {
            val plane = imageProxy.planes[0]
            val buffer = plane.buffer
            buffer.rewind()
            val width = imageProxy.width
            val height = imageProxy.height
            if (width <= 0 || height <= 0) return null
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride.coerceAtLeast(4)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            if (pixelStride == 4 && rowStride == width * 4 && buffer.remaining() >= width * height * 4) {
                bitmap.copyPixelsFromBuffer(buffer)
                return bitmap
            }
            if (buffer.remaining() >= height * width * pixelStride) {
                val tightBuffer = ByteBuffer.allocateDirect(width * height * 4)
                val rowBytes = ByteArray(rowStride.coerceAtLeast(width * pixelStride))
                for (y in 0 until height) {
                    val toRead = minOf(buffer.remaining(), rowStride)
                    if (toRead <= 0) break
                    buffer.get(rowBytes, 0, toRead)
                    for (x in 0 until width) {
                        val srcIdx = x * pixelStride
                        if (srcIdx + 3 < toRead) {
                            tightBuffer.put(rowBytes[srcIdx])
                            tightBuffer.put(rowBytes[srcIdx + 1])
                            tightBuffer.put(rowBytes[srcIdx + 2])
                            tightBuffer.put(rowBytes[srcIdx + 3])
                        }
                    }
                }
                tightBuffer.rewind()
                bitmap.copyPixelsFromBuffer(tightBuffer)
                return bitmap
            }
        }
        return runCatching { imageProxy.toBitmap() }.getOrNull()
    }
}
