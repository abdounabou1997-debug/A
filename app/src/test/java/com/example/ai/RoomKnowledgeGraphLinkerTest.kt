package com.example.ai

import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomKnowledgeGraphLinkerTest {

    @Test
    fun build_linksRoomMemoriesHebbianNodesAndWebResearchEntities() {
        val memories = listOf(
            MemoryChunkEntity(
                id = "m_web_1",
                userId = "u1",
                content = "Kotlin Multiplatform shares coroutine networking across Android and iOS",
                source = "web_research",
                tagsCsv = "kotlin,multiplatform,web",
                vectorCsv = "0.1,0.2",
                syncedToCloud = true
            ),
            MemoryChunkEntity(
                id = "m_chat_1",
                userId = "u1",
                content = "Local chat note about espresso roasting",
                source = "chat",
                tagsCsv = "coffee",
                vectorCsv = "0.3,0.4",
                syncedToCloud = false
            )
        )
        val hebbianNodes = listOf(
            HebbianMemoryNodeEntity(
                nodeId = "h_kotlin",
                conceptLabel = "Kotlin Multiplatform",
                domain = "Coding",
                source = "inference",
                vector64Csv = "0.1,0.2",
                activationEnergy = 1.4f,
                synapticWeight = 0.92f,
                firingCount = 5L,
                cumulativeReward = 2.0f
            )
        )
        val triples = listOf(
            KnowledgeTriple(
                subject = "Kotlin Multiplatform",
                predicate = "supports",
                obj = "Jetpack Compose",
                weight = 1.8f,
                source = "web_research"
            )
        )

        val fullGraph = RoomKnowledgeGraphLinker.build(
            memories = memories,
            hebbianNodes = hebbianNodes,
            triples = triples,
            filter = KnowledgeGraphFilter.ALL
        )

        assertTrue(fullGraph.webEntityCount >= 2)
        assertTrue(fullGraph.linkedRoomMemoryCount >= 2) // Room memory + Hebbian node linked
        assertTrue(fullGraph.edges.any { it.relation == "web learned" && it.isWebResearch })
        assertTrue(fullGraph.edges.any { it.relation == "synaptic link" })
        assertTrue(fullGraph.edges.any { it.relation == "supports" && it.isWebResearch })

        val webOnly = RoomKnowledgeGraphLinker.build(
            memories = memories,
            hebbianNodes = hebbianNodes,
            triples = triples,
            filter = KnowledgeGraphFilter.WEB_RESEARCH
        )
        assertTrue(webOnly.nodes.any { it.kind == KgNodeKind.WEB_ENTITY })
        assertTrue(webOnly.edges.all { it.isWebResearch })
        assertTrue(webOnly.nodes.none { it.id == "mem_m_chat_1" })

        val roomOnly = RoomKnowledgeGraphLinker.build(
            memories = memories,
            hebbianNodes = hebbianNodes,
            triples = triples,
            filter = KnowledgeGraphFilter.ROOM_LINKS
        )
        assertTrue(roomOnly.edges.all {
            it.sourceId.startsWith("mem_") || it.targetId.startsWith("mem_") ||
                it.sourceId.startsWith("hebb_") || it.targetId.startsWith("hebb_")
        })
        assertEquals(roomOnly.edges.size, roomOnly.relationshipCount)
    }

    @Test
    fun build_linksCameraVisionObjectsAndSurfacesDescriptiveMetadata() {
        val memories = listOf(
            MemoryChunkEntity(
                id = "m_cam_1",
                userId = "u1",
                content = "Camera surroundings (Tech Desk Workspace): Desk Lamp [Lighting • Warm Amber]",
                source = "camera_vision",
                tagsCsv = "camera,vision,object_detection",
                vectorCsv = "0.2,0.5",
                syncedToCloud = false
            )
        )
        val triples = listOf(
            KnowledgeTriple(
                subject = "desk lamp",
                predicate = "is_a",
                obj = "Lighting in Tech Desk Workspace",
                weight = 0.92f,
                source = "camera_vision",
                metadata = mapOf(
                    "color" to "Warm Amber",
                    "region" to "Top-Right",
                    "confidence" to "92%",
                    "detector" to "ML Kit On-Device"
                )
            )
        )

        val camGraph = RoomKnowledgeGraphLinker.build(
            memories = memories,
            hebbianNodes = emptyList(),
            triples = triples,
            filter = KnowledgeGraphFilter.CAMERA_VISION
        )

        assertTrue(camGraph.cameraObjectCount >= 1)
        val lampNode = camGraph.nodes.firstOrNull { it.label == "desk lamp" }
        assertTrue(lampNode != null)
        assertEquals(KgNodeKind.CAMERA_OBJECT, lampNode!!.kind)
        assertEquals("Warm Amber", lampNode.metadata["color"])
        assertTrue(camGraph.edges.any { it.isCameraVision && it.relation == "camera observed" })
    }
}
