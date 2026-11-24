package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CameraObjectKnowledgeModuleTest {

    @Test
    fun analyzeAndFeedKnowledgeGraph_detectsPhysicalObjectsAndIngestsTriples() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val installer = SarahModelInstaller(ctx)
        val engine = SarahNeuralEngine(installer = installer)
        engine.ensureInitialized()

        // Create a synthetic 96x72 camera frame: bright cool daylight top, lush green foliage bottom
        val bitmap = Bitmap.createBitmap(96, 72, Bitmap.Config.ARGB_8888)
        for (y in 0 until 72) {
            for (x in 0 until 96) {
                val color = if (y < 24) {
                    Color.rgb(225, 232, 245) // Bright daylight window region
                } else {
                    Color.rgb(42, 168, 68)   // Botanical green plant/foliage region
                }
                bitmap.setPixel(x, y, color)
            }
        }

        val module = CameraObjectKnowledgeModule(
            objectDetector = HybridOnDeviceObjectDetector(enableMlKit = false)
        )
        val vision = SarahVisionAnalyzer.analyzeBitmap(bitmap)
        var persistedSummary: String? = null
        var persistedTags: List<String> = emptyList()

        val report = module.analyzeAndFeedKnowledgeGraph(
            bitmap = bitmap,
            vision = vision,
            neuralEngine = engine,
            onSurroundingsMemory = { summary, tags ->
                persistedSummary = summary
                persistedTags = tags
            }
        )

        assertTrue("Expected at least 2 detected physical objects", report.detectedObjects.size >= 2)
        assertTrue(
            "Expected plant/foliage detection",
            report.detectedObjects.any { it.category == "Nature" }
        )
        assertTrue(
            "Expected KnowledgeGraph triples ingested",
            report.ingestedTriplesCount > 0
        )
        assertTrue(
            "Expected Room surroundings memory callback",
            persistedSummary?.contains("Camera surroundings") == true && "object_detection" in persistedTags
        )

        val (triples, _) = engine.exportLearnedAssociations()
        val cameraTriples = triples.filter { it.source == "camera_vision" }
        assertTrue(
            "Expected camera_vision triples inside SarahNeuralEngine KnowledgeGraph",
            cameraTriples.isNotEmpty()
        )
        assertTrue(
            "Expected has_color descriptive metadata triple",
            cameraTriples.any { it.predicate == "has_color" && it.metadata.containsKey("color_hex") }
        )
        assertTrue(
            "Expected located_in descriptive metadata triple",
            cameraTriples.any { it.predicate == "located_in" && it.metadata.containsKey("region") }
        )
        assertTrue(
            "Expected has_description triple with full metadata",
            cameraTriples.any {
                it.predicate == "has_description" &&
                    it.metadata.containsKey("lighting") &&
                    it.metadata.containsKey("detector")
            }
        )
        bitmap.recycle()
    }

    @Test
    fun analyzeAndFeedKnowledgeGraph_withCustomOnDeviceDetectorAddsObjectMetadataAutomatically() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val engine = SarahNeuralEngine(installer = SarahModelInstaller(ctx))
        engine.ensureInitialized()

        val fakeDetector = object : OnDeviceObjectDetector {
            override suspend fun detectObjects(
                bitmap: Bitmap,
                vision: VisionAnalysisResult
            ): OnDeviceDetectionBatch {
                return OnDeviceDetectionBatch(
                    objects = listOf(
                        DetectedPhysicalObject(
                            label = "Ceramic Coffee Mug",
                            category = "Food & Drink",
                            confidence = 0.91f,
                            regionLabel = "Center",
                            boundingBoxNorm = listOf(0.32f, 0.36f, 0.62f, 0.72f),
                            dominantColorName = "Warm Coral",
                            dominantColorHex = "#FF7A59",
                            detectorModel = "ML Kit On-Device",
                            trackingId = 42,
                            metadata = mapOf(
                                "object" to "Ceramic Coffee Mug",
                                "category" to "Food & Drink",
                                "color" to "Warm Coral",
                                "color_hex" to "#FF7A59",
                                "region" to "Center",
                                "size_ratio" to "11% frame",
                                "shape" to "Balanced",
                                "lighting" to "Well-Lit",
                                "texture" to "Crisp Edges",
                                "confidence" to "91%",
                                "detector" to "ML Kit On-Device",
                                "tracking_id" to "42"
                            )
                        )
                    ),
                    modelName = "ML Kit + Sarah-Neural",
                    usedMlKit = true
                )
            }
        }

        val module = CameraObjectKnowledgeModule(objectDetector = fakeDetector)
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(220, 120, 90))
        }
        val vision = SarahVisionAnalyzer.analyzeBitmap(bmp)

        val report = module.analyzeAndFeedKnowledgeGraph(
            bitmap = bmp,
            vision = vision,
            neuralEngine = engine
        )

        assertEquals("ML Kit + Sarah-Neural", report.detectorModel)
        assertTrue(report.metadataSummary.contains("Ceramic Coffee Mug"))

        val (triples, _) = engine.exportLearnedAssociations()
        val mugTriple = triples.firstOrNull {
            it.subject == "ceramic coffee mug" && it.predicate == "is_a"
        }
        assertTrue("Expected ceramic coffee mug triple in KnowledgeGraph", mugTriple != null)
        assertEquals("Warm Coral", mugTriple!!.metadata["color"])
        assertEquals("42", mugTriple.metadata["tracking_id"])
        assertEquals("ML Kit On-Device", mugTriple.metadata["detector"])
        bmp.recycle()
    }
}
