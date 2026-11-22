package com.example.ai.quantum

import com.example.ai.KnowledgeTriple
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.random.Random

class QubitManagerTest {

    @Test
    fun complexQubitState_phaseRotationPreservesProbabilitiesAndShiftsBlochPhi() {
        val base = QubitState.fromBlochAngles(theta = PI / 2.0, phi = 0.0)
        assertEquals(0.5, base.probabilityZero, 1e-6)
        assertEquals(0.5, base.probabilityOne, 1e-6)

        val phaseShifted = base.rotateZ(PI / 2.0)
        assertEquals(0.5, phaseShifted.probabilityZero, 1e-6)
        assertEquals(0.5, phaseShifted.probabilityOne, 1e-6)
        assertEquals(1.0, phaseShifted.probabilityZero + phaseShifted.probabilityOne, 1e-9)
        assertEquals(PI / 2.0, phaseShifted.blochPhi, 1e-6)

        // Orthogonal phase states still have well-defined Hermitian interference in [0, 1]
        val interference = base.interferenceWith(phaseShifted)
        assertEquals(0.5, interference, 1e-6)
    }

    @Test
    fun qubitManager_initializesRotatesMeasuresAndRanksKnowledgeGraphNodes() = runTest {
        val manager = QubitManager()
        val triples = listOf(
            KnowledgeTriple("Sarah", "uses", "QubitState", weight = 1.6f, source = "quantum"),
            KnowledgeTriple("KnowledgeGraph", "encodes", "MemoryNodes", weight = 1.2f, source = "memory"),
            KnowledgeTriple("MaxBlack", "drives", "Sarcasm", weight = 0.8f, source = "persona")
        )

        val encoded = manager.encodeKnowledgeGraph(triples)
        assertEquals(3, encoded.size)
        assertEquals(3, manager.snapshot.value.totalEncodedNodes)
        assertTrue(manager.getSuperpositionIndex() in 0.0..1.0)

        // Initialize custom node, apply Hadamard + Bloch rotation, verify unit norm
        val custom = manager.initializeNode(
            nodeId = "kg_custom_1",
            conceptLabel = "Quantum Memory",
            initialWeight = 0.9f,
            phaseRad = PI / 4.0
        )
        assertEquals(1.0, custom.state.probabilityZero + custom.state.probabilityOne, 1e-9)

        val superposed = manager.applyHadamard("kg_custom_1")
        assertNotNull(superposed)
        val rotated = manager.rotateNode("kg_custom_1", theta = 0.35, phasePhi = PI / 3.0)
        assertNotNull(rotated)
        assertEquals(1.0, rotated!!.state.probabilityZero + rotated.state.probabilityOne, 1e-9)

        // Measure with collapse -> collapses strictly to |0⟩ or |1⟩ basis
        val measurement = manager.measureNode("kg_custom_1", collapseState = true, random = Random(11))
        assertNotNull(measurement)
        if (measurement!!.measuredZero) {
            assertEquals(1.0, measurement.stateAfter.probabilityZero, 1e-9)
            assertEquals(0.0, measurement.stateAfter.probabilityOne, 1e-9)
        } else {
            assertEquals(0.0, measurement.stateAfter.probabilityZero, 1e-9)
            assertEquals(1.0, measurement.stateAfter.probabilityOne, 1e-9)
        }

        // Quantum interference ranking returns exact top match first
        val queryState = encoded.first().state
        val ranked = manager.rankByQuantumInterference(queryState, topK = 3)
        assertEquals(3, ranked.size)
        assertEquals(encoded.first().nodeId, ranked.first().first.nodeId)
        assertEquals(1.0, ranked.first().second, 1e-6)
    }

    @Test
    fun qubitState_normalizeAndManagerLifecycle_behavesCorrectly() = runTest {
        val unnormalized = QubitState(3.0, 4.0)
        val unit = unnormalized.normalize()
        assertEquals(0.6, unit.alpha, 1e-9)
        assertEquals(0.8, unit.beta, 1e-9)
        assertEquals(1.0, unit.probabilityZero + unit.probabilityOne, 1e-9)

        val manager = QubitManager()
        manager.initializeNode("n_active", "Active Concept", initialWeight = 0.9f)
        manager.initializeNodeFromBloch("n_weak", "Decohered Concept", theta = PI - 0.05, phi = 0.0)

        val pruned = manager.pruneDecoheredNodes(minProbabilityZero = 0.05)
        assertEquals(1, pruned)
        assertEquals(1, manager.snapshot.value.totalEncodedNodes)

        val reset = manager.resetNode("n_active")
        assertNotNull(reset)
        assertEquals(0.5, reset!!.state.probabilityZero, 1e-6)

        assertTrue(manager.removeNode("n_active"))
        assertEquals(0, manager.snapshot.value.totalEncodedNodes)
    }
}

