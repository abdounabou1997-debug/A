package com.example.ai

import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemoryGrowthTrendAnalyzerTest {

    @Test
    fun analyze_computesMonotonicMemoryGrowthAndWordAcquisitionTrends() {
        val baseTime = 1_700_000_000_000L
        val memories = listOf(
            MemoryChunkEntity(
                id = "m1",
                userId = "u1",
                content = "Kotlin Coroutines enable structured concurrency and reactive streams.",
                source = "web_research",
                tagsCsv = "kotlin,web",
                importance = 0.85,
                vectorCsv = "",
                createdAtMs = baseTime
            ),
            MemoryChunkEntity(
                id = "m2",
                userId = "u1",
                content = "Jetpack Compose renders declarative Material interfaces efficiently.",
                source = "github",
                tagsCsv = "compose,github",
                importance = 0.90,
                vectorCsv = "",
                createdAtMs = baseTime + 60_000L
            ),
            MemoryChunkEntity(
                id = "m3",
                userId = "u1",
                content = "Camera vision detects physical surroundings for Sarah's KnowledgeGraph.",
                source = "camera_vision",
                tagsCsv = "camera,vision",
                importance = 0.82,
                vectorCsv = "",
                createdAtMs = baseTime + 120_000L
            )
        )
        val triples = listOf(
            KnowledgeTriple("Kotlin", "supports", "Coroutines", 0.9f, "web_research"),
            KnowledgeTriple("Compose", "builds", "MaterialUI", 0.88f, "github")
        )
        val hebbian = listOf(
            HebbianMemoryNodeEntity(
                nodeId = "h1",
                conceptLabel = "Structured Concurrency",
                domain = "Coding",
                source = "web_research",
                vector64Csv = "0.1,0.2",
                activationEnergy = 0.85f,
                synapticWeight = 0.72f
            )
        )
        val lexicon = LexiconLearningSnapshot(
            totalExpressions = 4,
            totalIdioms = 2,
            totalVocabularyWords = 12,
            recentlyLearned = listOf(
                LearnedEnglishExpression(
                    phrase = "deadpan resilient ephemeral",
                    isIdiom = false,
                    subject = ConversationSubject.EVERYDAY_LIFE,
                    seriousness = ConversationSeriousness.CASUAL_BANTER,
                    need = UserNeed.HUMOR,
                    emotion = PredictedEmotionalState.entries.first(),
                    deliveryCue = "dry deadpan"
                )
            )
        )

        val snapshot = MemoryGrowthTrendAnalyzer.analyze(
            memories = memories,
            triples = triples,
            hebbianNodes = hebbian,
            lexiconSnapshot = lexicon
        )

        assertEquals(3, snapshot.totalMemories)
        assertEquals(2, snapshot.totalTriples)
        assertTrue(snapshot.totalUniqueWords > 25)
        assertEquals(3, snapshot.timeline.size)

        // Cumulative metrics must be monotonically non-decreasing across chronological epochs
        for (i in 1 until snapshot.timeline.size) {
            assertTrue(snapshot.timeline[i].cumulativeMemories >= snapshot.timeline[i - 1].cumulativeMemories)
            assertTrue(snapshot.timeline[i].cumulativeUniqueWords >= snapshot.timeline[i - 1].cumulativeUniqueWords)
            assertTrue(snapshot.timeline[i].cumulativeTriples >= snapshot.timeline[i - 1].cumulativeTriples)
        }

        // Verify domain breakdown captures multiple sources
        val domains = snapshot.domainBreakdown.map { it.domain }.toSet()
        assertTrue(domains.contains("Web Research"))
        assertTrue(domains.contains("GitHub & Code"))
        assertTrue(domains.contains("Camera Vision"))

        // Verify D3.js JSON payload structure
        val json = JSONObject(snapshot.toD3JsonPayload(focusSeries = "WORDS"))
        assertEquals("WORDS", json.getString("focusSeries"))
        assertEquals(3, json.getJSONArray("timeline").length())
        assertTrue(json.getJSONArray("domains").length() >= 3)
        assertEquals(snapshot.totalUniqueWords, json.getInt("totalUniqueWords"))
    }
}
