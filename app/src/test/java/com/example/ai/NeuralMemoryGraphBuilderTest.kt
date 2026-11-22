package com.example.ai

import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralWeightMatrixEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NeuralMemoryGraphBuilderTest {

    private fun sampleInputs(): Triple<List<MemoryChunkEntity>, List<KnowledgeTriple>, List<HebbianMemoryNodeEntity>> {
        val memories = listOf(
            MemoryChunkEntity(
                id = "mem1",
                userId = "u1",
                content = "Kotlin coroutines use structured concurrency",
                source = "chat",
                tagsCsv = "kotlin",
                vectorCsv = "0.1,0.2",
                importance = 0.85,
                syncedToCloud = true
            ),
            MemoryChunkEntity(
                id = "mem2",
                userId = "u1",
                content = "Low priority temporary note",
                source = "note",
                tagsCsv = "temp",
                vectorCsv = "0.1",
                importance = 0.15,
                syncedToCloud = false
            )
        )
        val triples = listOf(
            KnowledgeTriple("sarah", "uses", "hebbian plasticity", weight = 1.2f, source = "local"),
            KnowledgeTriple("coroutinedispatcher", "manages", "threads", weight = 0.3f, source = "github")
        )
        val hebbian = listOf(
            HebbianMemoryNodeEntity(
                nodeId = "h1",
                conceptLabel = "Synaptic Router",
                domain = "Coding",
                source = "inference",
                vector64Csv = "0.2,0.4",
                activationEnergy = 1.4f,
                synapticWeight = 0.92f,
                firingCount = 10L,
                cumulativeReward = 3.2f
            ),
            HebbianMemoryNodeEntity(
                nodeId = "h2",
                conceptLabel = "Weak trace",
                domain = "General",
                source = "chat",
                vector64Csv = "0.05",
                activationEnergy = 0.1f,
                synapticWeight = 0.10f,
                firingCount = 0L,
                cumulativeReward = 0.0f
            )
        )
        return Triple(memories, triples, hebbian)
    }

    @Test
    fun build_aggregatesAllFiveMemoryLayersAndComputesHistogram() {
        val (memories, triples, hebbian) = sampleInputs()
        val matrices = listOf(
            NeuralWeightMatrixEntity(
                matrixId = "mlp_core",
                rows = 384,
                cols = (64 shl 16) or 8,
                weightBlob = ByteArray(1024),
                frobeniusNorm = 16f,
                epochsTrained = 12L,
                totalUpdates = 80L,
                lastLoss = 0.18f
            )
        )
        val activation = NeuralActivationStateEntity(
            lastQuery = "kotlin flow",
            activeExpertIndex = 0,
            activeExpertLabel = "Coding & GitHub",
            confidence = 0.91f,
            eligibilityTraceCsv = "0.1,0.2",
            synapticEnergy = 2.0f,
            epochsTrained = 12L,
            hebbianSteps = 10L
        )
        val ngrams = mapOf(
            "neural engine" to mapOf("routes" to 5, "learns" to 2)
        )

        val model = NeuralMemoryGraphBuilder.build(
            memories = memories,
            triples = triples,
            hebbianNodes = hebbian,
            weightMatrices = matrices,
            activationState = activation,
            ngramTransitions = ngrams
        )

        // 2 KG + 2 Hebbian + 2 Episodic + 1 Matrix + 2 Markov = 9
        assertEquals(9, model.totalAssociations)
        assertEquals(5, model.layers.size)
        assertEquals(5, model.histogram.size)
        assertEquals("Coding & GitHub", model.activeExpertLabel)
        assertTrue(model.meanStrength in 0.1f..0.95f)
        assertEquals(100f, model.layers.sumOf { it.sharePercent.toDouble() }.toFloat(), 0.2f)

        // Histogram bins cover KG (2) + Hebbian (2) + Episodic (2) + Markov (2) = 8 items
        assertEquals(8, model.histogram.sumOf { it.totalCount })

        val kgSummary = model.layers.first { it.layer == MemoryLayerType.KNOWLEDGE_GRAPH }
        assertEquals(2, kgSummary.associationCount)
        val hebbSummary = model.layers.first { it.layer == MemoryLayerType.HEBBIAN }
        assertEquals(2, hebbSummary.associationCount)
        assertEquals(1.5f, hebbSummary.energyScore, 0.01f)
    }

    @Test
    fun toD3JsonPayload_respectsLayerFilterAndStrengthThreshold() {
        val (memories, triples, hebbian) = sampleInputs()
        val model = NeuralMemoryGraphBuilder.build(
            memories = memories,
            triples = triples,
            hebbianNodes = hebbian,
            weightMatrices = emptyList(),
            activationState = null,
            ngramTransitions = mapOf("hebbian plasticity" to mapOf("converges" to 4))
        )

        val allJson = JSONObject(model.toD3JsonPayload("ALL", 0f))
        assertEquals(7, allJson.getInt("totalAssociations"))
        assertTrue(allJson.getJSONArray("nodes").length() > 5)
        assertTrue(allJson.getJSONArray("links").length() > 4)
        assertEquals(5, allJson.getJSONArray("histogram").length())

        // Filter specifically to HEBBIAN with minStrength = 0.50 -> only hub_HEBBIAN + h1 remain
        val filteredJson = JSONObject(model.toD3JsonPayload(MemoryLayerType.HEBBIAN.id, 0.50f))
        val filteredNodes = filteredJson.getJSONArray("nodes")
        val ids = (0 until filteredNodes.length()).map { filteredNodes.getJSONObject(it).getString("id") }
        assertTrue(ids.contains("hub_HEBBIAN"))
        assertTrue(ids.contains("hebb_h1"))
        assertFalse(ids.contains("hebb_h2"))
        assertFalse(ids.contains("hub_KNOWLEDGE_GRAPH"))
    }
}
