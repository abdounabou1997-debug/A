package com.example.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KnowledgeGraphAutoExporterTest {

    private lateinit var exporter: KnowledgeGraphAutoExporter

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        exporter = KnowledgeGraphAutoExporter(context)
        exporter.latestBackupFile.delete()
    }

    @Test
    fun syncExportNow_writesValidJsonBackupFileToLocalStorage() = runBlocking {
        val memories = listOf(
            MemoryChunkEntity(
                id = "mem_1",
                userId = "u1",
                content = "Kotlin Coroutines power Sarah's asynchronous KnowledgeGraph pipelines.",
                source = "web_research",
                tagsCsv = "kotlin,coroutines,web",
                importance = 0.9,
                vectorCsv = ""
            )
        )
        val hebbian = listOf(
            HebbianMemoryNodeEntity(
                nodeId = "heb_1",
                conceptLabel = "Kotlin Coroutines",
                domain = "Coding",
                source = "web_research",
                vector64Csv = "0.2,0.4",
                activationEnergy = 0.88f,
                synapticWeight = 0.76f
            )
        )
        val triples = listOf(
            KnowledgeTriple(
                subject = "Kotlin Coroutines",
                predicate = "powers",
                obj = "Sarah KnowledgeGraph",
                weight = 0.92f,
                source = "web_research"
            )
        )

        val state = exporter.syncExportNow(memories, hebbian, triples, forceWrite = true).getOrThrow()

        assertTrue(exporter.latestBackupFile.exists())
        assertTrue(state.lastExportBytes > 100L)
        assertEquals(1, state.syncedExportCount)
        assertEquals(1, state.tripleCount)
        assertTrue(state.nodeCount >= 1)
        assertTrue(state.lastChecksumSha256.length == 64)

        val rawJson = exporter.readLatestBackupJson()
        assertNotNull(rawJson)
        val parsed = JSONObject(rawJson!!)
        assertEquals(KnowledgeGraphAutoExporter.SCHEMA_VERSION, parsed.getString("schemaVersion"))
        assertEquals("Sarah-Neural-v1", parsed.getString("engine"))
        assertEquals(1, parsed.getJSONArray("triples").length())
        assertTrue(parsed.getJSONArray("nodes").length() >= 1)
        assertEquals(state.lastChecksumSha256, parsed.getString("checksumSha256"))
    }

    @Test
    fun syncExportNow_deduplicatesUnchangedGraphAndResyncsOnMutation() = runBlocking {
        val triplesInitial = listOf(
            KnowledgeTriple("Jetpack Compose", "renders", "KnowledgeGraph", 0.9f, "local")
        )
        val first = exporter.syncExportNow(emptyList(), emptyList(), triplesInitial, forceWrite = false).getOrThrow()
        assertEquals(1, first.syncedExportCount)

        // Identical graph state with forceWrite=false should skip redundant write
        val second = exporter.syncExportNow(emptyList(), emptyList(), triplesInitial, forceWrite = false).getOrThrow()
        assertEquals(1, second.syncedExportCount)
        assertEquals(first.lastChecksumSha256, second.lastChecksumSha256)

        // Mutated graph state should automatically synchronize a new JSON backup
        val triplesUpdated = triplesInitial + KnowledgeTriple("Sarah", "exports", "JSON Backup", 0.95f, "storage")
        val third = exporter.syncExportNow(emptyList(), emptyList(), triplesUpdated, forceWrite = false).getOrThrow()
        assertEquals(2, third.syncedExportCount)
        assertEquals(2, third.tripleCount)
        assertNotEquals(first.lastChecksumSha256, third.lastChecksumSha256)
    }
}
