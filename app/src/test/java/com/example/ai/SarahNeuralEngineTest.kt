package com.example.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MemoryChunkEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SarahNeuralEngineTest {

    @Test
    fun installAndTrain_localModelArtifactsMlpLoopAndHebbian_workEndToEnd() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val installer = SarahModelInstaller(context)
        val engine = SarahNeuralEngine(installer)

        val metrics = engine.ensureInitialized(forceWarmup = true)
        assertTrue(metrics.isHealthy)
        assertTrue(metrics.totalBytes > 100_000L)
        assertTrue(installer.configFile.exists())
        assertTrue(installer.embeddingsFile.exists())
        assertTrue(installer.mlpFile.exists())
        assertTrue(installer.hebbianFile.exists())
        assertTrue(installer.kgFile.exists())
        assertTrue(installer.ngramFile.exists())
        assertTrue(metrics.hebbianUpdates > 0L)
        assertTrue(metrics.synapticFrobeniusNorm > 0f)
        assertTrue(metrics.mlpTrainingAccuracy >= 0.75f)

        val mathInference = engine.analyzeQuery("compute sqrt(144) + 8 * 2")
        assertEquals(CognitiveExpert.MATH_LOGIC, mathInference.expert)
        assertEquals("28", mathInference.mathResult)

        val learned = engine.learnFromText(
            "Sarah-Neural supports offline room memory and real-time vector recall. Kotlin coroutines simplify structured async flows.",
            "test"
        )
        assertTrue(learned >= 1)

        val hebbBefore = engine.getHebbianTelemetry()
        val hebbAfter = engine.runHebbianCycle(
            "inspect kotlin github pull request and compile gradle",
            expert = CognitiveExpert.CODING_GITHUB,
            reward = 1.0f
        )
        assertTrue(hebbAfter.stepsTotal > hebbBefore.stepsTotal)
        assertTrue(hebbAfter.latentFrobeniusNorm.isFinite() && hebbAfter.latentFrobeniusNorm < 50f)

        val lossBefore = engine.getMetrics().lastTrainingLoss
        val updatedLoss = engine.reinforceInteraction(
            "inspect github repository kotlin files",
            CognitiveExpert.CODING_GITHUB,
            positive = true
        )
        assertTrue(updatedLoss.isFinite())
        assertNotNull(lossBefore)

        val replay = engine.runReplayEpoch(
            listOf(
                MemoryChunkEntity(
                    userId = "u1",
                    content = "GitHub repository Kotlin architecture inspection",
                    source = "github",
                    tagsCsv = "github,kotlin",
                    vectorCsv = mathInference.embedding64Csv
                )
            )
        )
        assertTrue(replay.samplesTrained >= 3)
        assertTrue(replay.epochsTotal > 1L)
        assertTrue(replay.hebbianUpdatesTotal >= hebbAfter.stepsTotal)

        // Verify persistence across a brand new engine instance reading from local disk storage
        val reloadedEngine = SarahNeuralEngine(SarahModelInstaller(context))
        val reloadedMetrics = reloadedEngine.getMetrics()
        assertEquals(replay.epochsTotal, reloadedMetrics.epochsTrained)
        assertEquals(replay.hebbianUpdatesTotal, reloadedMetrics.hebbianUpdates)
    }

    @Test
    fun mlpTrainingLoop_convergesAndReducesCrossEntropyLoss() {
        val trainer = SarahMlpTrainer()
        val embeddings = SarahWeightStorage.createInitialEmbeddings()
        val mlp = SarahWeightStorage.createInitialMlp()

        fun encodeSimple(idx: Int): FloatArray {
            val vec = FloatArray(384)
            val row = embeddings[idx % embeddings.size]
            System.arraycopy(row, 0, vec, 0, 384)
            return vec
        }

        val dataset = (0 until 8).map { expertIdx -> encodeSimple(expertIdx * 17) to expertIdx }
        val report = trainer.trainEpochs(mlp, dataset, epochs = 24, baseLearningRate = 0.09f)
        assertTrue("Expected lossAfter (${report.lossAfter}) < lossBefore (${report.lossBefore})", report.lossAfter < report.lossBefore)
        assertTrue("Expected high training accuracy, got ${report.accuracyAfter}", report.accuracyAfter >= 0.875f)
        assertEquals(24, report.epochLosses.size)
        assertTrue(report.epochLosses.last() < report.epochLosses.first())
    }

    @Test
    fun hebbianLearner_ojaNormalizationAndRewardBridge_stayBoundedAndStrengthenTarget() {
        val learner = SarahHebbianLearner()
        var matrices = SarahWeightStorage.createInitialHebbian()
        val sampleVec = FloatArray(64) { if (it % 4 == 0) 0.5f else 0.05f }

        val logitsBefore = learner.computeAssociativeLogits(matrices, sampleVec)
        repeat(10) {
            matrices = learner.applyRewardModulatedUpdate(
                hebbian = matrices,
                x64 = sampleVec,
                expertIndex = CognitiveExpert.CODING_GITHUB.index,
                reward = 1.0f
            )
        }
        val logitsAfter = learner.computeAssociativeLogits(matrices, sampleVec)
        val telemetry = learner.inspectTelemetry(matrices)

        assertTrue(
            "Expected target expert associative excitation to increase",
            logitsAfter[CognitiveExpert.CODING_GITHUB.index] > logitsBefore[CognitiveExpert.CODING_GITHUB.index]
        )
        assertTrue(telemetry.latentFrobeniusNorm.isFinite() && telemetry.latentFrobeniusNorm < 25f)
        assertTrue(telemetry.meanBcmThreshold > 0.02f && telemetry.meanBcmThreshold < 0.85f)
        assertEquals(20L, telemetry.stepsTotal)
    }

    @Test
    fun weightStorageCrc32_verifiesValidFilesAndRecoversFromCorruption() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val installer = SarahModelInstaller(context)
        val engine = SarahNeuralEngine(installer)
        engine.ensureInitialized(forceWarmup = true)

        assertTrue(SarahWeightStorage.verifyFileIntegrity(installer.embeddingsFile))
        assertTrue(SarahWeightStorage.verifyFileIntegrity(installer.mlpFile))
        assertTrue(SarahWeightStorage.verifyFileIntegrity(installer.hebbianFile))

        val snapshot = engine.getArchitectureSnapshot()
        assertTrue(snapshot.storageCrcVerified)
        assertTrue(snapshot.totalParams > 120_000L)
        assertTrue(snapshot.recentLossCurve.isNotEmpty())

        // Corrupt MLP binary file on disk and verify CRC rejection + graceful fallback
        val origBytes = installer.mlpFile.readBytes()
        origBytes[origBytes.size / 2] = (origBytes[origBytes.size / 2].toInt() xor 0xFF).toByte()
        installer.mlpFile.writeBytes(origBytes)

        assertEquals(false, SarahWeightStorage.verifyFileIntegrity(installer.mlpFile))
        val recoveredMlp = SarahWeightStorage.readMlpWeights(installer.mlpFile)
        assertEquals(384, recoveredMlp.inputDim)
        assertEquals(64, recoveredMlp.hiddenDim)
        assertEquals(8, recoveredMlp.outputDim)

        // Restore clean state so subsequent tests see clean artifacts
        engine.resetWeightsToBaseline()
        assertTrue(SarahWeightStorage.verifyFileIntegrity(installer.mlpFile))
    }

    @Test
    fun sarahNeuralEngineInterface_processInputUpdateWeightsAndTriggerHebbianLearning_workPolymorphically() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val installer = SarahModelInstaller(context)
        val engine: SarahNeuralEngine = SarahNeuralEngineV1(installer)
        assertTrue(engine is BaseSarahNeuralEngine)

        engine.ensureInitialized(forceWarmup = true)

        val inference = engine.processInput("what is 12 * 12 + 6")
        assertEquals(CognitiveExpert.MATH_LOGIC, inference.expert)
        assertEquals("150", inference.mathResult)

        val loss = engine.updateWeights(
            input = "open github pull request kotlin service",
            targetExpert = CognitiveExpert.CODING_GITHUB,
            positive = true
        )
        assertTrue(loss.isFinite() && loss >= 0f)

        val hebbBefore = engine.getHebbianTelemetry()
        val hebbAfter = engine.triggerHebbianLearning(
            text = "hebbian synaptic plasticity consolidates local memory",
            expert = CognitiveExpert.MEMORY_RECALL,
            reward = 0.9f
        )
        assertTrue(hebbAfter.stepsTotal > hebbBefore.stepsTotal)
    }
}


