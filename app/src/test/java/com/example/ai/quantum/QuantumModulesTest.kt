package com.example.ai.quantum

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.PersonalityContextMode
import com.example.ai.PersonalityTraitWeights
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.SarahDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuantumModulesTest {

    @Test
    fun qubitState_rotateZero_noChangeAndUnitNormPreserved() {
        val q = QubitState.normalized(0.6, 0.8)
        val same = q.rotate(0.0)
        assertEquals(q.alpha, same.alpha, 1e-9)
        assertEquals(q.beta, same.beta, 1e-9)

        val rotated = q.rotate(0.73)
        assertEquals(1.0, rotated.alpha * rotated.alpha + rotated.beta * rotated.beta, 1e-9)
    }

    @Test
    fun qubitState_measure_convergesToAlphaSquaredOver10000Trials() {
        val q = QubitState.normalized(0.8, 0.6) // alpha^2 = 0.64
        val rng = Random(42)
        var trueCount = 0
        val trials = 10_000
        repeat(trials) {
            if (q.measure(rng)) trueCount++
        }
        val empirical = trueCount.toDouble() / trials.toDouble()
        assertEquals(q.probabilityZero, empirical, 0.02)
    }

    @Test
    fun quantumPruner_prunesSubThresholdWeightsWithNoNaNOrInfinity() {
        val pruner = QuantumPruner()
        val weights = FloatArray(120) { i ->
            when {
                i % 3 == 0 -> 0.002f // very weak -> should prune
                i % 3 == 1 -> 0.85f  // strong -> should mostly retain
                else -> -0.005f      // weak negative -> should prune
            }
        }
        val (pruned, report) = pruner.pruneWeights(
            weights = weights,
            threshold = 0.25,
            mutationRate = 0.08,
            random = Random(123)
        )

        assertTrue("Expected sub-threshold weights to be pruned", report.weightsPruned > 0)
        assertTrue("Expected strong weights to be retained", report.weightsRetained > 0)
        assertEquals(weights.size, report.weightsPruned + report.weightsRetained)
        pruned.forEach { w ->
            assertFalse("No NaN weights allowed", w.isNaN())
            assertFalse("No Infinite weights allowed", w.isInfinite())
        }
        assertTrue(report.superpositionIndexAfter in 0.0..1.0)
    }

    @Test
    fun entangleManager_collapseAdjustsPartnerBetaAndMaintainsUnitNorm() = runTest {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            SarahDatabase::class.java
        ).allowMainThreadQueries().build()

        try {
            val nodeA = HebbianMemoryNodeEntity(
                nodeId = "q_node_tech",
                conceptLabel = "Kotlin Architecture",
                domain = "Tech",
                source = "test",
                vector64Csv = "0.2,0.4",
                activationEnergy = 1.0f,
                synapticWeight = 0.9f,
                qubitAlpha = 0.8,
                qubitBeta = 0.6
            )
            val nodeB = HebbianMemoryNodeEntity(
                nodeId = "q_node_sarcasm",
                conceptLabel = "Max Black Wit",
                domain = "Sarcasm",
                source = "test",
                vector64Csv = "0.4,0.2",
                activationEnergy = 0.9f,
                synapticWeight = 0.85f,
                qubitAlpha = 0.8,
                qubitBeta = 0.6
            )
            db.neuralStateDao().upsertHebbianNode(nodeA)
            db.neuralStateDao().upsertHebbianNode(nodeB)

            val manager = EntangleManager(db)
            manager.entangle(
                nodeAId = nodeA.nodeId,
                nodeBId = nodeB.nodeId,
                coeff = 0.85,
                contextLabelA = "Tech",
                contextLabelB = "Sarcasm"
            )

            val report = manager.collapse(nodeA.nodeId, delta = 0.10, forcedMeasurement = true)
            assertEquals(1, report.partnersUpdated)

            val updatedB = db.neuralStateDao().getHebbianNode(nodeB.nodeId)!!
            assertNotEquals(nodeB.qubitBeta, updatedB.qubitBeta, 1e-4)
            assertTrue("Positive coeff + positive collapse should increase beta", updatedB.qubitBeta > nodeB.qubitBeta)
            val normSq = updatedB.qubitAlpha * updatedB.qubitAlpha + updatedB.qubitBeta * updatedB.qubitBeta
            assertEquals(1.0, normSq, 1e-6)
        } finally {
            db.close()
        }
    }

    @Test
    fun quantumSoftmax_probabilitiesSumToOneWithinEpsilon() {
        val qSoftmax = QuantumSoftmax()
        val input = FloatArray(384) { idx -> ((idx % 17) - 8) * 0.12f }
        val logits = floatArrayOf(1.2f, 0.4f, -0.3f, 0.8f, 0.1f, 0.5f, -0.2f, 1.5f)
        val result = qSoftmax.forward(
            input = input,
            baseLogits = logits,
            personalityWeights = PersonalityTraitWeights(sass = 0.88f, sarcasm = 0.90f, quickWit = 0.85f),
            random = Random(7)
        )

        assertEquals(8, result.probabilities.size)
        assertEquals(1.0, result.probabilities.sum(), 1e-6)
        assertTrue(result.probabilities.all { it in 0.0..1.0 && it.isFinite() })
        assertTrue(result.superpositionEntropy in 0.0..1.0)
    }

    @Test
    fun integration_quantumTrainingAndInference_keepsSuperpositionIndexWithinUnitInterval() {
        val loop = QuantumTrainingLoop()
        val qSoftmax = QuantumSoftmax()
        var nodes = List(6) { idx ->
            HebbianMemoryNodeEntity(
                nodeId = "n_$idx",
                conceptLabel = "Concept $idx",
                domain = if (idx % 2 == 0) "Tech" else "Sarcasm",
                source = "integration",
                vector64Csv = "0.3,0.5",
                activationEnergy = 1.0f,
                synapticWeight = 0.75f,
                cumulativeReward = (idx - 2) * 0.4f
            )
        }

        val rng = Random(99)
        var lastEntropy = 0.0
        repeat(5) {
            val (nextNodes, stepReport) = loop.step(nodes, random = rng)
            nodes = nextNodes
            assertTrue(stepReport.superpositionIndex in 0.0..1.0)

            val adjustedWeights = QuantumTraitAdjuster.adjust(
                base = PersonalityContextMode.CASUAL_SARCASM.defaultWeights,
                superpositionIndex = stepReport.superpositionIndex,
                mode = PersonalityContextMode.CASUAL_SARCASM
            )
            val qOut = qSoftmax.forward(
                input = FloatArray(384) { (it % 11) * 0.08f },
                personalityWeights = adjustedWeights,
                random = rng
            )
            lastEntropy = qOut.superpositionEntropy
            assertEquals(1.0, qOut.probabilities.sum(), 1e-6)
        }

        val snapshot = QuantumTrainingLoop.buildDiagnosticsSnapshot(
            nodes = nodes,
            entanglements = emptyList(),
            previousHistory = emptyList(),
            pruningEventsCount = 1,
            trainingStepsCount = 5L,
            lastPruneSparsity = 0.30f,
            lastQuantumEntropy = lastEntropy
        )
        assertTrue(snapshot.superpositionIndex in 0.0..1.0)
        assertEquals(6, snapshot.topBlochQubits.size)
        snapshot.topBlochQubits.forEach { pt ->
            assertEquals(1.0, pt.probabilityZero + pt.probabilityOne, 1e-6)
            assertTrue(abs(pt.alpha) <= 1.0 + 1e-6)
        }
    }

    @Test
    fun quantumPruner_persistedMatrixTransaction_updatesRoomAndWritesModelFile() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val tempDir = java.io.File(context.cacheDir, "qiea_test_${System.currentTimeMillis()}")

        try {
            val weights = FloatArray(32) { i -> if (i % 2 == 0) 0.001f else 0.9f }
            val buf = java.nio.ByteBuffer.allocate(weights.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            weights.forEach { buf.putFloat(it) }
            db.neuralStateDao().upsertWeightMatrix(
                com.example.data.local.NeuralWeightMatrixEntity(
                    matrixId = "mlp_core",
                    rows = 4,
                    cols = 8,
                    weightBlob = buf.array(),
                    frobeniusNorm = 3.6f,
                    revision = 1L
                )
            )

            val pruner = QuantumPruner(db = db, modelDir = tempDir)
            val reports = pruner.pruneAllSarahModelMatrices(
                threshold = 0.25,
                mutationRate = 0.05,
                random = Random(77)
            )
            assertEquals(1, reports.size)
            val report = reports.first()
            assertTrue(report.weightsPruned > 0)
            assertTrue(report.wroteModelFile)
            assertTrue(java.io.File(tempDir, "sarah_qiea_mlp_core.bin").exists())
            assertEquals(report, pruner.lastPruneReport.value)

            val updated = db.neuralStateDao().getWeightMatrix("mlp_core")!!
            assertEquals(2L, updated.revision)
        } finally {
            tempDir.deleteRecursively()
            db.close()
        }
    }

    @Test
    fun quantumPruner_sparseCompactionAndSarahNeuralMlpPruning_savesMemory() {
        val pruner = QuantumPruner()
        val vec = FloatArray(200) { i -> if (i % 5 == 0) 0.92f else 0.002f }

        val (sparseLow, lowReport) = pruner.pruneWeightVector(
            weights = vec,
            threshold = 0.25,
            mutationRate = 0.06,
            memoryPressure = 0.0,
            random = Random(11)
        )
        val (sparseHigh, highReport) = pruner.pruneWeightVector(
            weights = vec,
            threshold = 0.25,
            mutationRate = 0.06,
            memoryPressure = 0.85,
            random = Random(11)
        )

        assertTrue("High memory pressure should prune >= low pressure", highReport.weightsPruned >= lowReport.weightsPruned)
        assertTrue("Sparse vector should save bytes on sparse input", sparseHigh.effectiveBytesSaved > 0)
        assertTrue("Report should reflect positive memory efficiency gain", highReport.memoryEfficiencyGainPercent > 0f)
        val reconstructed = sparseLow.toDense()
        assertEquals(vec.size, reconstructed.size)
        assertTrue(reconstructed.all { it.isFinite() })

        val mlp = com.example.ai.SarahWeightStorage.createInitialMlp(inputDim = 16, hiddenDim = 8, outputDim = 4, seed = 9L)
        val mlpReport = pruner.pruneMlpWeights(mlp, threshold = 0.30, mutationRate = 0.05, memoryPressure = 0.5, random = Random(19))
        assertEquals(mlp.w1.size + mlp.w2.size, mlpReport.totalWeights)
        assertTrue(mlpReport.weightsPruned > 0)
        assertTrue(mlp.w1.all { it.isFinite() } && mlp.w2.all { it.isFinite() })
    }
}


