package com.example.data.sync

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.SarahModelConfig
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngineV1
import com.example.ai.SarahWeightStorage
import com.example.data.cloud.CloudActivationStateDoc
import com.example.data.cloud.CloudCommandShortcutDoc
import com.example.data.cloud.CloudControllerProfileDoc
import com.example.data.cloud.CloudEvolutionDoc
import com.example.data.cloud.CloudHebbianNodeDoc
import com.example.data.cloud.CloudMemoryDoc
import com.example.data.cloud.CloudNeuralAssociationDoc
import com.example.data.cloud.CloudSkillDoc
import com.example.data.cloud.CloudWeightMatrixDoc
import com.example.data.cloud.SarahCloudSyncGateway
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.NeuralWeightMatrixEntity
import com.example.data.local.SarahDatabase
import com.example.data.local.SkillEvolutionEntity
import com.example.data.local.SkillNodeEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataSyncManagerTest {

    private lateinit var context: Context
    private lateinit var db: SarahDatabase
    private lateinit var neuralRepo: NeuralStateRepository
    private lateinit var installer: SarahModelInstaller
    private lateinit var fakeGateway: FakeCloudSyncGateway

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        neuralRepo = NeuralStateRepository(db.neuralStateDao())
        installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        fakeGateway = FakeCloudSyncGateway()
    }

    @After
    fun tearDown() {
        db.close()
        installer.modelDir.deleteRecursively()
    }

    @Test
    fun syncAll_bidirectionalMemoriesAndHebbianNodes_mergesAndMarksSynced() = runBlocking {
        val userId = "user_sync_1"
        db.memoryDao().upsertMemory(
            MemoryChunkEntity(
                id = "mem_local",
                userId = userId,
                content = "Local offline knowledge note",
                source = "chat",
                tagsCsv = "local,neural",
                vectorCsv = "0.1,0.2",
                importance = 0.85,
                syncedToCloud = false
            )
        )
        fakeGateway.memories["mem_remote"] = CloudMemoryDoc(
            id = "mem_remote",
            userId = userId,
            content = "Cloud desktop research note",
            source = "web",
            tags = listOf("cloud", "research"),
            importance = 0.90
        )

        db.neuralStateDao().upsertHebbianNode(
            HebbianMemoryNodeEntity(
                nodeId = "hebb_local_only",
                conceptLabel = "Local Hebbian Concept",
                domain = "Coding",
                source = "inference",
                vector64Csv = "0.2,0.4",
                activationEnergy = 1.1f,
                synapticWeight = 0.72f,
                firingCount = 3L,
                cumulativeReward = 1.8f,
                syncedToCloud = false
            )
        )
        db.neuralStateDao().upsertHebbianNode(
            HebbianMemoryNodeEntity(
                nodeId = "hebb_conflict",
                conceptLabel = "Shared Concept",
                domain = "Memory",
                source = "inference",
                vector64Csv = "0.8,0.2",
                activationEnergy = 1.0f,
                synapticWeight = 0.65f,
                firingCount = 4L,
                cumulativeReward = 2.0f,
                syncedToCloud = false
            )
        )
        fakeGateway.hebbianNodes["hebb_remote_only"] = CloudHebbianNodeDoc(
            id = "hebb_remote_only",
            userId = userId,
            conceptLabel = "Remote Tablet Concept",
            domain = "Research",
            source = "web",
            vector64Csv = "0.3,0.7",
            activationEnergy = 0.9,
            synapticWeight = 0.68,
            firingCount = 2L,
            cumulativeReward = 1.4,
            clientUpdatedAtMs = 9000L
        )
        fakeGateway.hebbianNodes["hebb_conflict"] = CloudHebbianNodeDoc(
            id = "hebb_conflict",
            userId = userId,
            conceptLabel = "Shared Concept Extended",
            domain = "Memory",
            source = "inference",
            vector64Csv = "0.2,0.8",
            activationEnergy = 1.4,
            synapticWeight = 0.92,
            firingCount = 6L,
            cumulativeReward = 3.5,
            clientUpdatedAtMs = 12000L
        )

        val syncManager = DataSyncManager(
            db = db,
            cloud = fakeGateway,
            installer = installer,
            encodeVector64Csv = { "0.5,0.5" }
        )

        val summary = syncManager.syncAll(userId)

        assertEquals(1, summary.memoriesPushed)
        assertEquals(1, summary.memoriesPulled)
        assertEquals(1, summary.hebbianNodesPushed)
        assertEquals(1, summary.hebbianNodesPulled)
        assertEquals(1, summary.hebbianNodesMerged)
        assertTrue(summary.errors.isEmpty())

        val roomMemories = db.memoryDao().getMemoriesSnapshot(userId).associateBy { it.id }
        assertTrue(roomMemories.containsKey("mem_local"))
        assertTrue(roomMemories.containsKey("mem_remote"))
        assertTrue(roomMemories.getValue("mem_local").syncedToCloud)
        assertTrue(fakeGateway.memories.containsKey("mem_local"))

        val roomNodes = db.neuralStateDao().getHebbianNodesSnapshot().associateBy { it.nodeId }
        assertEquals(3, roomNodes.size)
        val mergedConflict = roomNodes.getValue("hebb_conflict")
        assertEquals(6L, mergedConflict.firingCount)
        assertEquals(0.92f, mergedConflict.synapticWeight, 1e-4f)
        assertEquals("Shared Concept Extended", mergedConflict.conceptLabel)
        assertTrue(mergedConflict.syncedToCloud)
        assertTrue(db.neuralStateDao().getUnsyncedHebbianNodes().isEmpty())

        val finalProgress = syncManager.syncProgress.value
        assertEquals(SyncStage.COMPLETED, finalProgress.stage)
        assertEquals(1f, finalProgress.progress, 1e-4f)
        assertEquals(6, finalProgress.completedSteps)
        assertTrue(finalProgress.itemsTransferred >= 5)
        assertEquals(0, finalProgress.errorCount)
    }

    @Test
    fun syncAll_federatedAvg_blendsDivergingMlpMatrices_writesDiskAndNotifiesReload() = runBlocking {
        var reloadInvocations = 0
        val inputDim = 4
        val hiddenDim = 3
        val outputDim = 2

        val localMlp = SarahWeightStorage.MlpWeights(
            inputDim = inputDim,
            hiddenDim = hiddenDim,
            outputDim = outputDim,
            w1 = FloatArray(inputDim * hiddenDim) { 0.20f },
            b1 = FloatArray(hiddenDim) { 0.10f },
            w2 = FloatArray(hiddenDim * outputDim) { 0.30f },
            b2 = FloatArray(outputDim) { 0.05f }
        )
        val remoteMlp = SarahWeightStorage.MlpWeights(
            inputDim = inputDim,
            hiddenDim = hiddenDim,
            outputDim = outputDim,
            w1 = FloatArray(inputDim * hiddenDim) { 0.80f },
            b1 = FloatArray(hiddenDim) { 0.50f },
            w2 = FloatArray(hiddenDim * outputDim) { 0.70f },
            b2 = FloatArray(outputDim) { 0.25f }
        )

        neuralRepo.saveMlpWeights(
            mlp = localMlp,
            config = SarahModelConfig(
                epochsTrained = 12L,
                totalUpdates = 100L,
                lastTrainingLoss = 0.30f,
                mlpTrainingAccuracy = 0.82f
            )
        )

        val remWBytes = NeuralStateRepository.floatsToBytes(remoteMlp.w1 + remoteMlp.w2)
        val remBBytes = NeuralStateRepository.floatsToBytes(remoteMlp.b1 + remoteMlp.b2)
        val remCrc = NeuralStateRepository.computeCrc32(remWBytes, remBBytes)
        fakeGateway.weightMatrices[NeuralStateRepository.MATRIX_MLP_CORE] = CloudWeightMatrixDoc(
            id = NeuralStateRepository.MATRIX_MLP_CORE,
            userId = "u_fed",
            modelVersion = "Sarah-Neural-v1",
            rows = inputDim,
            cols = (hiddenDim shl 16) or outputDim,
            formatVersion = 1,
            weightBlobBase64 = Base64.encodeToString(remWBytes, Base64.NO_WRAP),
            biasOrTraceBlobBase64 = Base64.encodeToString(remBBytes, Base64.NO_WRAP),
            checksumCrc32 = remCrc,
            frobeniusNorm = NeuralStateRepository.frobeniusNorm(remoteMlp.w1 + remoteMlp.w2).toDouble(),
            epochsTrained = 13L,
            totalUpdates = 100L,
            lastLoss = 0.20,
            accuracy = 0.88,
            revision = 3L,
            deviceId = "tablet_remote",
            clientUpdatedAtMs = 50000L
        )

        val syncManager = DataSyncManager(
            db = db,
            cloud = fakeGateway,
            installer = installer,
            onWeightsUpdatedFromCloud = { reloadInvocations++ }
        )

        val summary = syncManager.syncAll("u_fed", ConflictResolutionStrategy.FEDERATED_AVG)
        val decision = summary.matrixDecisions.first { it.matrixId == NeuralStateRepository.MATRIX_MLP_CORE }

        assertEquals(MatrixResolutionOutcome.MERGED_FEDAVG, decision.outcome)
        assertEquals(13L, decision.resolvedEpochs)
        assertTrue(decision.resolvedRevision >= 4L)
        assertEquals(1, reloadInvocations)
        assertTrue(installer.mlpFile.exists())

        val reloadedPair = neuralRepo.loadMlpWeights()
        assertNotNull(reloadedPair)
        val mergedW = reloadedPair!!.first.w1
        // Blended weight should lie strictly between 0.20f (local) and 0.80f (remote)
        assertTrue(mergedW[0] > 0.21f && mergedW[0] < 0.79f)
        assertTrue(reloadedPair.second.syncedToCloud)
        assertEquals(13L, reloadedPair.second.epochsTrained)
        assertEquals(
            reloadedPair.second.checksumCrc32,
            fakeGateway.weightMatrices.getValue(NeuralStateRepository.MATRIX_MLP_CORE).checksumCrc32
        )
    }

    @Test
    fun syncAll_rejectsCorruptedRemoteMatrixCrc32_andPreservesValidLocalMatrix() = runBlocking {
        val localWeights = FloatArray(12) { 0.42f }
        val wBytes = NeuralStateRepository.floatsToBytes(localWeights)
        val bBytes = NeuralStateRepository.floatsToBytes(FloatArray(5) { 0.1f })
        val localCrc = NeuralStateRepository.computeCrc32(wBytes, bBytes)

        db.neuralStateDao().upsertWeightMatrix(
            NeuralWeightMatrixEntity(
                matrixId = NeuralStateRepository.MATRIX_MLP_CORE,
                rows = 4,
                cols = (3 shl 16) or 2,
                weightBlob = wBytes,
                biasOrTraceBlob = bBytes,
                frobeniusNorm = NeuralStateRepository.frobeniusNorm(localWeights),
                epochsTrained = 10L,
                totalUpdates = 80L,
                lastLoss = 0.22f,
                accuracy = 0.86f,
                revision = 2L,
                checksumCrc32 = localCrc,
                syncedToCloud = false
            )
        )

        // Malicious/corrupted remote payload with mismatched CRC-32
        fakeGateway.weightMatrices[NeuralStateRepository.MATRIX_MLP_CORE] = CloudWeightMatrixDoc(
            id = NeuralStateRepository.MATRIX_MLP_CORE,
            userId = "u_crc",
            modelVersion = "Sarah-Neural-v1",
            rows = 4,
            cols = (3 shl 16) or 2,
            formatVersion = 1,
            weightBlobBase64 = Base64.encodeToString(NeuralStateRepository.floatsToBytes(FloatArray(12) { 9.9f }), Base64.NO_WRAP),
            biasOrTraceBlobBase64 = Base64.encodeToString(bBytes, Base64.NO_WRAP),
            checksumCrc32 = 123456789L,
            frobeniusNorm = 30.0,
            epochsTrained = 99L,
            totalUpdates = 900L,
            lastLoss = 0.01,
            accuracy = 0.99,
            revision = 4L,
            deviceId = "corrupted_node",
            clientUpdatedAtMs = 99999L
        )

        val syncManager = DataSyncManager(db = db, cloud = fakeGateway, installer = installer)
        val summary = syncManager.syncAll("u_crc", ConflictResolutionStrategy.FEDERATED_AVG)
        val decision = summary.matrixDecisions.first()

        assertEquals(MatrixResolutionOutcome.RESOLVED_LOCAL_WIN, decision.outcome)
        assertEquals(10L, decision.resolvedEpochs)
        assertEquals(
            localCrc,
            fakeGateway.weightMatrices.getValue(NeuralStateRepository.MATRIX_MLP_CORE).checksumCrc32
        )
    }

    @Test
    fun resolveWeightMatrixConflict_epochDominance_picksFarHigherEpochOverFedAvg() {
        val wLocal = NeuralStateRepository.floatsToBytes(FloatArray(8) { 0.1f })
        val bLocal = NeuralStateRepository.floatsToBytes(FloatArray(4) { 0.1f })
        val local = NeuralWeightMatrixEntity(
            matrixId = NeuralStateRepository.MATRIX_MLP_CORE,
            rows = 4,
            cols = (2 shl 16) or 2,
            weightBlob = wLocal,
            biasOrTraceBlob = bLocal,
            frobeniusNorm = 0.3f,
            epochsTrained = 5L,
            totalUpdates = 20L,
            lastLoss = 0.45f,
            accuracy = 0.70f,
            revision = 1L,
            checksumCrc32 = NeuralStateRepository.computeCrc32(wLocal, bLocal)
        )

        val wRemote = NeuralStateRepository.floatsToBytes(FloatArray(8) { 0.6f })
        val bRemote = NeuralStateRepository.floatsToBytes(FloatArray(4) { 0.2f })
        val remoteDoc = CloudWeightMatrixDoc(
            id = NeuralStateRepository.MATRIX_MLP_CORE,
            rows = 4,
            cols = (2 shl 16) or 2,
            weightBlobBase64 = Base64.encodeToString(wRemote, Base64.NO_WRAP),
            biasOrTraceBlobBase64 = Base64.encodeToString(bRemote, Base64.NO_WRAP),
            checksumCrc32 = NeuralStateRepository.computeCrc32(wRemote, bRemote),
            epochsTrained = 35L,
            totalUpdates = 400L,
            lastLoss = 0.08,
            accuracy = 0.96,
            revision = 7L
        )

        val syncManager = DataSyncManager(db = db, cloud = fakeGateway, installer = installer)
        val res = syncManager.resolveWeightMatrixConflict(
            matrixId = NeuralStateRepository.MATRIX_MLP_CORE,
            local = local,
            remote = remoteDoc,
            strategy = ConflictResolutionStrategy.FEDERATED_AVG
        )

        assertEquals(MatrixResolutionOutcome.RESOLVED_REMOTE_WIN, res.decision.outcome)
        assertEquals(35L, res.decision.resolvedEpochs)
    }

    @Test
    fun syncAll_crossDevicePersistence_backsUpAndRestoresAssociationsActivationAndSkills() = runBlocking {
        val userId = "user_cross_device"

        // --- Device A: Learn new KG triples, Markov chains, activation trace, skill, evolution ---
        val engineA = SarahNeuralEngineV1(installer = installer, neuralRepository = neuralRepo)
        engineA.ensureInitialized()
        engineA.learnFromText("Kotlin Coroutines supports structured concurrency and flows cleanly.", "web")
        engineA.learnFromText("Firestore backup preserves learned associations across every android device.", "local")
        engineA.processInput("How does Kotlin Coroutines support structured concurrency?")

        db.skillDao().upsertSkill(
            SkillNodeEntity(
                id = "skill_cross_1",
                userId = userId,
                name = "Cross-Device Transfer",
                domain = "Memory",
                proficiency = 0.88,
                usageCount = 7L,
                promptTemplate = "Restore synced neural state",
                version = 2L,
                syncedToCloud = false
            )
        )
        db.skillDao().upsertEvolution(
            SkillEvolutionEntity(
                id = "evo_cross_1",
                userId = userId,
                title = "KG Consolidation Boost",
                moduleName = "SarahNeural",
                rationale = "Observed structured concurrency queries",
                proposedDiff = "+Boost KG hop weight",
                status = "applied",
                syncedToCloud = false
            )
        )

        val syncA = DataSyncManager(
            db = db,
            cloud = fakeGateway,
            installer = installer,
            deviceId = "device_alpha",
            exportAssociations = { engineA.exportLearnedAssociations() },
            importAssociations = { t, n -> engineA.importLearnedAssociations(t, n) }
        )
        val summaryA = syncA.syncAll(userId)

        assertTrue("Errors on Device A push: ${summaryA.errors}", summaryA.errors.isEmpty())
        assertTrue(summaryA.associationsPushed > 0)
        assertTrue(summaryA.activationStateSynced)
        assertEquals(1, summaryA.skillsPushed)
        assertEquals(1, summaryA.evolutionsPushed)
        assertTrue(fakeGateway.neuralAssociations.values.any { it.assocType == "kg_triple" })
        assertTrue(fakeGateway.neuralAssociations.values.any { it.assocType == "ngram_chain" })
        assertTrue(fakeGateway.activationStates.containsKey(NeuralStateRepository.DEFAULT_STATE_KEY))

        // --- Device B: Clean Room DB + clean model dir, sharing ONLY fakeGateway cloud ---
        val dbB = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val installerB = SarahModelInstaller(context)
        val repoB = NeuralStateRepository(dbB.neuralStateDao())
        try {
            // Reset filesDir model dir so Device B starts completely fresh
            installerB.modelDir.deleteRecursively()
            val engineB = SarahNeuralEngineV1(installer = installerB, neuralRepository = repoB)
            engineB.ensureInitialized()

            // Simulate fresh install state with lower activation progress so cloud checkpoint wins
            val syncB = DataSyncManager(
                db = dbB,
                cloud = fakeGateway,
                installer = installerB,
                deviceId = "device_beta",
                onWeightsUpdatedFromCloud = { engineB.ensureInitialized() },
                exportAssociations = { engineB.exportLearnedAssociations() },
                importAssociations = { t, n -> engineB.importLearnedAssociations(t, n) }
            )
            // Clear activation state on B prior to restore so it restores cleanly from cloud
            dbB.neuralStateDao().clearActivationStates()
            val summaryB = syncB.syncAll(userId)

            assertTrue("Errors on Device B pull: ${summaryB.errors}", summaryB.errors.isEmpty())
            assertTrue(summaryB.associationsPulled > 0)
            assertTrue(summaryB.activationStateSynced)
            assertEquals(1, summaryB.skillsPulled)
            assertEquals(1, summaryB.evolutionsPulled)

            val restoredTriples = engineB.getKnowledgeTriples()
            assertTrue(
                restoredTriples.any {
                    it.subject.equals("kotlin coroutines", ignoreCase = true) &&
                        it.predicate.equals("supports", ignoreCase = true)
                }
            )
            val (_, restoredNgrams) = engineB.exportLearnedAssociations()
            assertTrue(restoredNgrams.containsKey("kotlin coroutines"))

            val restoredAct = dbB.neuralStateDao().getActivationState(NeuralStateRepository.DEFAULT_STATE_KEY)
            assertNotNull(restoredAct)
            assertTrue(restoredAct!!.lastQuery.contains("Kotlin Coroutines"))

            val restoredSkills = dbB.skillDao().getSkillsSnapshot(userId)
            assertTrue(restoredSkills.any { it.id == "skill_cross_1" && it.version == 2L })
            val restoredEvos = dbB.skillDao().getEvolutionsSnapshot(userId)
            assertTrue(restoredEvos.any { it.id == "evo_cross_1" && it.status == "applied" })
        } finally {
            dbB.close()
        }
    }

    private class FakeCloudSyncGateway : SarahCloudSyncGateway {
        val memories = linkedMapOf<String, CloudMemoryDoc>()
        val skills = linkedMapOf<String, CloudSkillDoc>()
        val evolutions = linkedMapOf<String, CloudEvolutionDoc>()
        val hebbianNodes = linkedMapOf<String, CloudHebbianNodeDoc>()
        val neuralAssociations = linkedMapOf<String, CloudNeuralAssociationDoc>()
        val activationStates = linkedMapOf<String, CloudActivationStateDoc>()
        val weightMatrices = linkedMapOf<String, CloudWeightMatrixDoc>()
        val controllerProfiles = linkedMapOf<String, CloudControllerProfileDoc>()
        val commandShortcuts = linkedMapOf<String, CloudCommandShortcutDoc>()

        override suspend fun createMemory(
            memoryId: String,
            content: String,
            source: String,
            tags: List<String>,
            importance: Double,
            syncedFromLocal: Boolean
        ): String {
            memories[memoryId] = CloudMemoryDoc(
                id = memoryId,
                userId = "fake",
                content = content,
                source = source,
                tags = tags,
                importance = importance,
                syncedFromLocal = syncedFromLocal
            )
            return memoryId
        }

        override suspend fun listMemoriesOnce(limitCount: Long): List<CloudMemoryDoc> =
            memories.values.toList()

        override suspend fun upsertSkill(
            skillId: String,
            name: String,
            domain: String,
            proficiency: Double,
            usageCount: Long,
            promptTemplate: String,
            version: Long
        ) {
            skills[skillId] = CloudSkillDoc(
                id = skillId,
                userId = "fake",
                name = name,
                domain = domain,
                proficiency = proficiency,
                usageCount = usageCount,
                promptTemplate = promptTemplate,
                version = version
            )
        }

        override suspend fun listSkillsOnce(limitCount: Long): List<CloudSkillDoc> =
            skills.values.toList()

        override suspend fun createEvolution(
            evolutionId: String,
            title: String,
            moduleName: String,
            rationale: String,
            proposedDiff: String,
            status: String
        ): String {
            evolutions[evolutionId] = CloudEvolutionDoc(
                id = evolutionId,
                userId = "fake",
                title = title,
                moduleName = moduleName,
                rationale = rationale,
                proposedDiff = proposedDiff,
                status = status
            )
            return evolutionId
        }

        override suspend fun listEvolutionsOnce(limitCount: Long): List<CloudEvolutionDoc> =
            evolutions.values.toList()

        override suspend fun updateEvolutionStatus(evolutionId: String, status: String) {
            evolutions[evolutionId]?.let { evolutions[evolutionId] = it.copy(status = status) }
        }

        override suspend fun appendAuditLog(
            logId: String,
            action: String,
            pipeline: String,
            detail: String,
            status: String,
            latencyMs: Long,
            integrityHash: String
        ): String = logId

        override suspend fun listHebbianNodesOnce(limitCount: Long): List<CloudHebbianNodeDoc> =
            hebbianNodes.values.toList()

        override suspend fun upsertHebbianNode(
            nodeId: String,
            conceptLabel: String,
            domain: String,
            source: String,
            vector64Csv: String,
            activationEnergy: Double,
            synapticWeight: Double,
            firingCount: Long,
            cumulativeReward: Double,
            clientUpdatedAtMs: Long
        ) {
            hebbianNodes[nodeId] = CloudHebbianNodeDoc(
                id = nodeId,
                userId = "fake",
                conceptLabel = conceptLabel,
                domain = domain,
                source = source,
                vector64Csv = vector64Csv,
                activationEnergy = activationEnergy,
                synapticWeight = synapticWeight,
                firingCount = firingCount,
                cumulativeReward = cumulativeReward,
                clientUpdatedAtMs = clientUpdatedAtMs
            )
        }

        override suspend fun listNeuralAssociationsOnce(limitCount: Long): List<CloudNeuralAssociationDoc> =
            neuralAssociations.values.toList()

        override suspend fun upsertNeuralAssociation(doc: CloudNeuralAssociationDoc) {
            neuralAssociations[doc.id] = doc
        }

        override suspend fun listActivationStatesOnce(limitCount: Long): List<CloudActivationStateDoc> =
            activationStates.values.toList()

        override suspend fun upsertActivationState(doc: CloudActivationStateDoc) {
            activationStates[doc.id] = doc
        }

        override suspend fun listWeightMatricesOnce(): List<CloudWeightMatrixDoc> =
            weightMatrices.values.toList()

        override suspend fun getWeightMatrixById(matrixId: String): CloudWeightMatrixDoc? =
            weightMatrices[matrixId]

        override suspend fun upsertWeightMatrix(doc: CloudWeightMatrixDoc) {
            weightMatrices[doc.id] = doc
        }

        override suspend fun listControllerProfilesOnce(limitCount: Long): List<CloudControllerProfileDoc> =
            controllerProfiles.values.toList()

        override suspend fun upsertControllerProfile(doc: CloudControllerProfileDoc) {
            controllerProfiles[doc.id] = doc
        }

        override suspend fun deleteControllerProfile(profileId: String) {
            controllerProfiles.remove(profileId)
        }

        override suspend fun listCommandShortcutsOnce(limitCount: Long): List<CloudCommandShortcutDoc> =
            commandShortcuts.values.toList()

        override suspend fun upsertCommandShortcut(doc: CloudCommandShortcutDoc) {
            commandShortcuts[doc.id] = doc
        }

        override suspend fun deleteCommandShortcut(shortcutId: String) {
            commandShortcuts.remove(shortcutId)
        }
    }
}
