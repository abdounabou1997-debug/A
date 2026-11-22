package com.example.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.core.security.SarahPreferences
import com.example.data.cloud.SarahCloudRepository
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeightPruningServiceTest {

    private lateinit var context: Context
    private lateinit var db: SarahDatabase
    private lateinit var prefs: SarahPreferences
    private lateinit var installer: SarahModelInstaller
    private lateinit var neuralRepository: NeuralStateRepository
    private val userId = "u_weight_pruning_test"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("com.aistudio.sarahai.kqzxvm")
                    .setProjectId("demo-no-project")
                    .setApiKey("fake-api-key")
                    .build()
            )
        }
        db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = SarahPreferences(context)
        installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        installer.installOrRepair()
        neuralRepository = NeuralStateRepository(db.neuralStateDao())
    }

    @After
    fun tearDown() {
        db.close()
        installer.modelDir.deleteRecursively()
    }

    @Test
    fun executePruningPass_removesNearZeroNodesCompactsActivationsZerosDeadWeightsAndLogsAudit() = runBlocking {
        // Healthy active nodes (should be retained)
        val healthy1 = HebbianMemoryNodeEntity(
            nodeId = "hebb_healthy_1",
            conceptLabel = "Kotlin Coroutines",
            domain = "Coding",
            source = "chat",
            vector64Csv = "0.45,0.62,0.51,0.38",
            activationEnergy = 1.42f,
            synapticWeight = 0.88f,
            firingCount = 9L,
            cumulativeReward = 2.4f
        )
        val healthy2 = HebbianMemoryNodeEntity(
            nodeId = "hebb_healthy_2",
            conceptLabel = "Hebbian Plasticity",
            domain = "Memory",
            source = "web",
            vector64Csv = "0.52,0.41,0.33,0.44",
            activationEnergy = 1.15f,
            synapticWeight = 0.72f,
            firingCount = 4L,
            cumulativeReward = 1.1f
        )

        // Near-zero activation nodes across each detection criterion
        val deadEnergy = HebbianMemoryNodeEntity(
            nodeId = "hebb_dead_energy",
            conceptLabel = "Decayed Noise Signal",
            domain = "General",
            source = "chat",
            vector64Csv = "0.30,0.30,0.30,0.30",
            activationEnergy = 0.005f,
            synapticWeight = 0.65f,
            firingCount = 1L
        )
        val deadSynapse = HebbianMemoryNodeEntity(
            nodeId = "hebb_dead_synapse",
            conceptLabel = "Weakened Link",
            domain = "General",
            source = "vision",
            vector64Csv = "0.35,0.35,0.35,0.35",
            activationEnergy = 0.90f,
            synapticWeight = 0.03f,
            firingCount = 1L
        )
        val deadVector = HebbianMemoryNodeEntity(
            nodeId = "hebb_dead_vector",
            conceptLabel = "Zero Embedding Node",
            domain = "General",
            source = "voice",
            vector64Csv = "0.000,0.001,0.000,0.000",
            activationEnergy = 0.75f,
            synapticWeight = 0.70f,
            firingCount = 1L
        )

        val dao = db.neuralStateDao()
        listOf(healthy1, healthy2, deadEnergy, deadSynapse, deadVector).forEach { dao.upsertHebbianNode(it) }

        // Seed activation state with sub-epsilon entries that should compact down to "0"
        neuralRepository.saveActivationState(
            NeuralActivationStateEntity(
                lastQuery = "pruning diagnostics",
                hiddenReLuCsv = "0.8421,0.000012,-0.000031,0.5123",
                hebbianConceptCsv = "0.000005,0.3310,0.000040",
                eligibilityTraceCsv = "0.1200,0.000008",
                synapticEnergy = 1.25f
            )
        )

        // Inject deterministic sub-epsilon dead weights into MLP weights on disk
        val mlp = installer.readMlpWeights()
        mlp.w1[0] = 2.5e-5f
        mlp.w1[1] = -3.1e-5f
        mlp.w2[0] = 1.2e-5f
        installer.writeMlpWeights(mlp)

        val report = WeightPruningService.executePruningPass(
            context = context,
            userId = userId,
            db = db,
            installer = installer,
            neuralRepository = neuralRepository,
            prefs = prefs
        )

        assertEquals(5, report.nodesInspected)
        assertEquals(3, report.nodesPruned)
        assertEquals(2, report.nodesRemaining)
        assertTrue(report.prunedNodeIds.containsAll(listOf("hebb_dead_energy", "hebb_dead_synapse", "hebb_dead_vector")))
        assertFalse(report.prunedNodeIds.contains("hebb_healthy_1"))
        assertFalse(report.prunedNodeIds.contains("hebb_healthy_2"))
        assertTrue(report.reclaimedBytes > 0L)
        assertTrue(report.weightsZeroed >= 3)

        val remainingIds = neuralRepository.getAllHebbianNodesSnapshot().map { it.nodeId }.toSet()
        assertEquals(setOf("hebb_healthy_1", "hebb_healthy_2"), remainingIds)

        val compactedAct = neuralRepository.loadActivationState()!!
        assertEquals("0.8421,0,0,0.5123", compactedAct.hiddenReLuCsv)
        assertEquals("0,0.3310,0", compactedAct.hebbianConceptCsv)
        assertEquals("0.1200,0", compactedAct.eligibilityTraceCsv)

        val updatedMlp = installer.readMlpWeights()
        assertEquals(0f, updatedMlp.w1[0], 0f)
        assertEquals(0f, updatedMlp.w1[1], 0f)
        assertEquals(0f, updatedMlp.w2[0], 0f)

        val status = WeightPruningService.statusFlow.value
        assertEquals(WeightPruningService.PruningPhase.COMPLETED, status.phase)
        assertEquals(3, status.nodesPruned)
        assertEquals(2, status.nodesRemaining)
        assertTrue(status.cumulativeNodesPruned >= 3)
        assertTrue(prefs.settingsFlow.first().cumulativePrunedNodes >= 3)

        val audits = db.opsDao().observeAuditLogs(userId).first()
        assertTrue(audits.any { it.action == "WEIGHT_PRUNING_PASS" && it.status == "SUCCESS" })

        val notices = db.opsDao().observeLearningNotices(userId).first()
        assertTrue(notices.any { it.title == "Weight Pruning Optimization Complete" })
    }

    @Test
    fun executePruningPass_enforcesMaxRetainedNodesCapByUtilityScore() = runBlocking {
        val dao = db.neuralStateDao()
        for (i in 1..6) {
            dao.upsertHebbianNode(
                HebbianMemoryNodeEntity(
                    nodeId = "hebb_cap_$i",
                    conceptLabel = "Concept $i",
                    domain = "Coding",
                    source = "test",
                    vector64Csv = "0.5,0.5,0.5,0.5",
                    activationEnergy = i * 0.25f,
                    synapticWeight = 0.5f + i * 0.1f,
                    firingCount = i.toLong()
                )
            )
        }

        val report = WeightPruningService.executePruningPass(
            context = context,
            userId = userId,
            db = db,
            installer = installer,
            neuralRepository = neuralRepository,
            prefs = prefs,
            config = WeightPruningService.PruningConfig(maxRetainedNodes = 3)
        )

        assertEquals(6, report.nodesInspected)
        assertEquals(3, report.nodesPruned)
        assertEquals(3, report.nodesRemaining)
        val retainedIds = neuralRepository.getAllHebbianNodesSnapshot().map { it.nodeId }.toSet()
        assertEquals(setOf("hebb_cap_4", "hebb_cap_5", "hebb_cap_6"), retainedIds)
    }

    @Test
    fun terminalCommandAndPeriodicWorkManager_scheduleAndExecutePruning() = runBlocking {
        runCatching {
            WorkManager.initialize(
                context,
                Configuration.Builder().build()
            )
        }
        WeightPruningService.schedulePeriodic(context, repeatIntervalHours = 12L)
        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork("sarah_periodic_weight_pruning")
            .get()
        assertTrue(infos.isNotEmpty())
        assertTrue(
            infos.any {
                it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
            }
        )

        db.neuralStateDao().upsertHebbianNode(
            HebbianMemoryNodeEntity(
                nodeId = "hebb_cli_near_zero",
                conceptLabel = "Ephemeral Fragment",
                domain = "General",
                source = "terminal",
                vector64Csv = "0,0,0,0",
                activationEnergy = 0.01f,
                synapticWeight = 0.05f
            )
        )

        val orchestrator = SarahCognitiveOrchestrator(
            context = context,
            db = db,
            cloud = SarahCloudRepository(context),
            prefs = prefs,
            installer = installer
        )
        orchestrator.bootstrapForUser(userId)

        val (out, code) = orchestrator.executeTerminalCommand(userId, "prune")
        assertEquals(0, code)
        assertTrue(out.contains("WeightPruningService Pass Complete"))
        assertTrue(out.contains("Nodes Inspected"))
        assertTrue(out.contains("Pruned=1"))
        assertTrue(out.contains("Weights Zeroed"))

        val (modelOut, modelCode) = orchestrator.executeTerminalCommand(userId, "model prune")
        assertEquals(0, modelCode)
        assertTrue(modelOut.contains("WeightPruningService Pass Complete"))

        val (healthOut, healthCode) = orchestrator.executeTerminalCommand(userId, "health check")
        assertEquals(0, healthCode)
        assertTrue(healthOut.contains("WeightPruningService: phase=COMPLETED"))
    }
}
