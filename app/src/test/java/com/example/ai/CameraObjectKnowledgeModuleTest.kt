package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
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

        val module = CameraObjectKnowledgeModule()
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
        assertTrue(
            "Expected camera_vision triples inside SarahNeuralEngine KnowledgeGraph",
            triples.any { it.source == "camera_vision" }
        )
        bitmap.recycle()
    }
}
