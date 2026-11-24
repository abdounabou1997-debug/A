package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CameraVisionPipelineTest {

    @Test
    fun processFrameBitmap_feedsVisionTelemetryIntoSarahNeuralEngineAndUpdatesState() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine: SarahNeuralEngine = SarahNeuralEngineV1(SarahModelInstaller(context))
        engine.ensureInitialized(forceWarmup = true)
        val hebbBefore = engine.getHebbianTelemetry().stepsTotal

        val pipeline = CameraVisionPipeline(
            neuralEngine = engine,
            analysisIntervalMs = 0L,
            hebbianConsolidationIntervalMs = 0L
        )

        val bmp = Bitmap.createBitmap(160, 100, Bitmap.Config.ARGB_8888)
        for (y in 0 until 100) {
            for (x in 0 until 160) {
                val color = if ((x / 12 + y / 12) % 2 == 0) Color.rgb(255, 110, 88) else Color.rgb(18, 28, 42)
                bmp.setPixel(x, y, color)
            }
        }

        val resultUnrotated = pipeline.processFrameBitmap(bitmap = bmp, rotationDegrees = 0, forceHebbian = true)
        assertTrue(pipeline.state.value.isActive)
        assertEquals(1L, pipeline.state.value.framesProcessed)
        assertEquals(1L, pipeline.state.value.hebbianConsolidations)
        assertEquals(resultUnrotated, pipeline.state.value.latestResult)
        assertEquals(160, resultUnrotated.vision.width)
        assertEquals(100, resultUnrotated.vision.height)
        assertTrue(resultUnrotated.vision.edgeDensity > 0.05f)
        assertTrue(resultUnrotated.vision.dominantColors.isNotEmpty())
        assertTrue(resultUnrotated.visualDescriptorPrompt.contains("camera vision"))
        assertTrue(resultUnrotated.inference.confidence > 0f)
        assertTrue(resultUnrotated.hebbianUpdated)

        // Rotated 90 degrees turns 160x100 landscape into 100x160 portrait
        val resultRotated = pipeline.processFrameBitmap(bitmap = bmp, rotationDegrees = 90, forceHebbian = true)
        assertEquals(100, resultRotated.vision.width)
        assertEquals(160, resultRotated.vision.height)
        assertEquals(2L, pipeline.state.value.framesProcessed)

        val hebbAfter = engine.getHebbianTelemetry().stepsTotal
        assertTrue("Expected Hebbian steps to increase", hebbAfter > hebbBefore)

        pipeline.shutdown()
        bmp.recycle()
    }

    @Test
    fun processImageProxy_decodesRgbaPlaneClosesProxyAndRunsNeuralInference() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine: SarahNeuralEngine = SarahNeuralEngineV1(SarahModelInstaller(context))
        engine.ensureInitialized(forceWarmup = true)

        val pipeline = CameraVisionPipeline(
            neuralEngine = engine,
            analysisIntervalMs = 0L,
            hebbianConsolidationIntervalMs = 5000L
        )

        val width = 64
        val height = 48
        val buffer = ByteBuffer.allocateDirect(width * height * 4)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val bright = ((x / 8) + (y / 8)) % 2 == 0
                buffer.put((if (bright) 240 else 20).toByte())   // R
                buffer.put((if (bright) 140 else 30).toByte())   // G
                buffer.put((if (bright) 60 else 200).toByte())   // B
                buffer.put(255.toByte())                         // A
            }
        }
        buffer.rewind()

        val closedFlag = AtomicBoolean(false)
        val fakeProxy = createFakeRgbaImageProxy(
            width = width,
            height = height,
            rotationDegrees = 0,
            rgbaBuffer = buffer,
            onClosed = { closedFlag.set(true) }
        )

        val result = pipeline.processImageProxy(fakeProxy, bypassThrottle = true)
        assertTrue("Expected ImageProxy.close() to be called in finally", closedFlag.get())
        assertNotNull(result)
        assertEquals(width, result!!.vision.width)
        assertEquals(height, result.vision.height)
        assertTrue(result.vision.edgeDensity > 0.02f)
        assertEquals(1L, pipeline.state.value.framesProcessed)

        pipeline.shutdown()
    }

    @Test
    fun createImageAnalysis_configuresRgbaKeepOnlyLatestUseCase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine: SarahNeuralEngine = SarahNeuralEngineV1(SarahModelInstaller(context))
        val pipeline = CameraVisionPipeline(engine)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val analysis = pipeline.createImageAnalysis(scope)
        assertEquals(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888, analysis.outputImageFormat)
        assertEquals(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST, analysis.backpressureStrategy)
        assertTrue(pipeline.state.value.isActive)

        pipeline.resetSession()
        assertEquals(false, pipeline.state.value.isActive)
        assertEquals(false, pipeline.state.value.isPaused)
        pipeline.shutdown()
        scope.cancel()
    }

    @Test
    fun togglePausedAndReinforceCurrentScene_updateLiveVisionStateAndHebbianSteps() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine: SarahNeuralEngine = SarahNeuralEngineV1(SarahModelInstaller(context))
        engine.ensureInitialized(forceWarmup = true)

        val pipeline = CameraVisionPipeline(
            neuralEngine = engine,
            analysisIntervalMs = 0L,
            hebbianConsolidationIntervalMs = 60_000L
        )
        val bmp = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(220, 120, 90))
        pipeline.processFrameBitmap(bitmap = bmp, forceHebbian = false)

        val hebbBefore = pipeline.state.value.hebbianConsolidations
        val engineHebBefore = engine.getHebbianTelemetry().stepsTotal

        val paused = pipeline.togglePaused()
        assertTrue(paused)
        assertTrue(pipeline.state.value.isPaused)

        val reinforced = pipeline.reinforceCurrentScene()
        assertNotNull(reinforced)
        assertTrue(reinforced!!.hebbianUpdated)
        assertEquals(hebbBefore + 1L, pipeline.state.value.hebbianConsolidations)
        assertTrue(engine.getHebbianTelemetry().stepsTotal > engineHebBefore)

        pipeline.setPaused(false)
        assertEquals(false, pipeline.state.value.isPaused)
        pipeline.shutdown()
        bmp.recycle()
    }

    @Test
    fun processImageProxy_identifiesObjectsWithOnDeviceModelAndEmitsKnowledgeGraphMetadata() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine: SarahNeuralEngine = SarahNeuralEngineV1(SarahModelInstaller(context))
        engine.ensureInitialized(forceWarmup = true)

        val stubDetector = object : OnDeviceObjectDetector {
            override suspend fun detectObjects(
                bitmap: Bitmap,
                vision: VisionAnalysisResult
            ): OnDeviceDetectionBatch {
                return OnDeviceDetectionBatch(
                    objects = listOf(
                        DetectedPhysicalObject(
                            label = "Mechanical Keyboard",
                            category = "Electronics",
                            confidence = 0.94f,
                            regionLabel = "Bottom-Center",
                            boundingBoxNorm = listOf(0.20f, 0.55f, 0.80f, 0.88f),
                            dominantColorName = "Charcoal",
                            dominantColorHex = "#2A2D34",
                            detectorModel = "ML Kit On-Device",
                            metadata = mapOf(
                                "object" to "Mechanical Keyboard",
                                "category" to "Electronics",
                                "color" to "Charcoal",
                                "color_hex" to "#2A2D34",
                                "region" to "Bottom-Center",
                                "size_ratio" to "20% frame",
                                "shape" to "Wide",
                                "lighting" to "Well-Lit",
                                "confidence" to "94%",
                                "detector" to "ML Kit On-Device"
                            )
                        )
                    ),
                    modelName = "ML Kit + Sarah-Neural",
                    usedMlKit = true
                )
            }
        }

        var kgCallbackReport: CameraSurroundingsReport? = null
        val pipeline = CameraVisionPipeline(
            neuralEngine = engine,
            analysisIntervalMs = 0L,
            hebbianConsolidationIntervalMs = 0L,
            objectKnowledgeModule = CameraObjectKnowledgeModule(objectDetector = stubDetector),
            onKnowledgeGraphUpdated = { report -> kgCallbackReport = report }
        )

        val width = 64
        val height = 48
        val buffer = ByteBuffer.allocateDirect(width * height * 4)
        repeat(width * height) {
            buffer.put(42.toByte())
            buffer.put(45.toByte())
            buffer.put(52.toByte())
            buffer.put(255.toByte())
        }
        buffer.rewind()

        val fakeProxy = createFakeRgbaImageProxy(
            width = width,
            height = height,
            rotationDegrees = 0,
            rgbaBuffer = buffer,
            onClosed = {}
        )

        val result = pipeline.processImageProxy(fakeProxy, bypassThrottle = true)
        assertNotNull(result)
        assertEquals("ML Kit + Sarah-Neural", result!!.detectorModel)
        assertTrue(result.kgTriplesIngested > 0)
        assertTrue(pipeline.state.value.totalKgTriplesIngested > 0L)
        assertTrue(pipeline.state.value.lastKnowledgeGraphNote.contains("Mechanical Keyboard"))
        assertNotNull(kgCallbackReport)

        val (triples, _) = engine.exportLearnedAssociations()
        assertTrue(
            "Expected Mechanical Keyboard descriptive metadata in KnowledgeGraph",
            triples.any {
                it.subject == "mechanical keyboard" &&
                    it.metadata["shape"] == "Wide" &&
                    it.metadata["detector"] == "ML Kit On-Device"
            }
        )
        pipeline.shutdown()
    }

    private fun createFakeRgbaImageProxy(
        width: Int,
        height: Int,
        rotationDegrees: Int,
        rgbaBuffer: ByteBuffer,
        onClosed: () -> Unit
    ): ImageProxy {
        val planeProxy = Proxy.newProxyInstance(
            ImageProxy.PlaneProxy::class.java.classLoader,
            arrayOf(ImageProxy.PlaneProxy::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getRowStride" -> width * 4
                "getPixelStride" -> 4
                "getBuffer" -> rgbaBuffer
                else -> null
            }
        } as ImageProxy.PlaneProxy

        val imageInfo = Proxy.newProxyInstance(
            ImageInfo::class.java.classLoader,
            arrayOf(ImageInfo::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getRotationDegrees" -> rotationDegrees
                "getTimestamp" -> System.nanoTime()
                else -> null
            }
        } as ImageInfo

        val crop = Rect(0, 0, width, height)
        return Proxy.newProxyInstance(
            ImageProxy::class.java.classLoader,
            arrayOf(ImageProxy::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getFormat" -> PixelFormat.RGBA_8888
                "getWidth" -> width
                "getHeight" -> height
                "getPlanes" -> arrayOf(planeProxy)
                "getImageInfo" -> imageInfo
                "getCropRect" -> crop
                "close" -> {
                    onClosed()
                    Unit
                }
                else -> null
            }
        } as ImageProxy
    }
}
