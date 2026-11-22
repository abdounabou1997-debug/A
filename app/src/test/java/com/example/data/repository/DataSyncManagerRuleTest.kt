package com.example.data.repository

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.KnowledgeTriple
import com.example.ai.SarahModelConfig
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngineV1
import com.example.ai.SarahWeightStorage
import com.example.base.FirestoreEmulatorTestBase
import com.example.data.cloud.CloudActivationStateDoc
import com.example.data.cloud.CloudNeuralAssociationDoc
import com.example.data.cloud.CloudWeightMatrixDoc
import com.example.data.cloud.SarahCloudRepository
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.example.data.local.SkillNodeEntity
import com.example.data.sync.ConflictResolutionStrategy
import com.example.data.sync.DataSyncManager
import com.example.data.sync.MatrixResolutionOutcome
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.UUID

class DataSyncManagerRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun syncAll_withLiveFirestoreEmulator_reconcilesHebbianNodesAndFedAvgMatrices() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }

        try {
            val uid = signInTestUser(ALICE_EMAIL)
            val cloudRepo = SarahCloudRepository(firestore, auth)
            val neuralRepo = NeuralStateRepository(db.neuralStateDao())

            val memId = "mem_sync_${UUID.randomUUID()}"
            db.memoryDao().upsertMemory(
                MemoryChunkEntity(
                    id = memId,
                    userId = uid,
                    content = "Local Room episodic record ready for sync",
                    source = "chat",
                    tagsCsv = "sync,room",
                    vectorCsv = "0.1,0.2",
                    importance = 0.85,
                    syncedToCloud = false
                )
            )

            val localNodeId = "hebb_local_${UUID.randomUUID()}"
            val remoteNodeId = "hebb_remote_${UUID.randomUUID()}"
            db.neuralStateDao().upsertHebbianNode(
                HebbianMemoryNodeEntity(
                    nodeId = localNodeId,
                    conceptLabel = "Local Plasticity Node",
                    domain = "Coding",
                    source = "inference",
                    vector64Csv = "0.25,0.75",
                    activationEnergy = 1.2f,
                    synapticWeight = 0.80f,
                    firingCount = 3L,
                    cumulativeReward = 2.1f,
                    syncedToCloud = false
                )
            )
            withTimeout(DEFAULT_TIMEOUT_MS) {
                cloudRepo.upsertHebbianNode(
                    nodeId = remoteNodeId,
                    conceptLabel = "Cloud Hebbian Concept",
                    domain = "Memory",
                    source = "web",
                    vector64Csv = "0.60,0.40",
                    activationEnergy = 1.4,
                    synapticWeight = 0.88,
                    firingCount = 5L,
                    cumulativeReward = 3.2,
                    clientUpdatedAtMs = System.currentTimeMillis()
                )
            }

            val inputDim = 4
            val hiddenDim = 3
            val outputDim = 2
            val localMlp = SarahWeightStorage.MlpWeights(
                inputDim = inputDim,
                hiddenDim = hiddenDim,
                outputDim = outputDim,
                w1 = FloatArray(inputDim * hiddenDim) { 0.25f },
                b1 = FloatArray(hiddenDim) { 0.1f },
                w2 = FloatArray(hiddenDim * outputDim) { 0.35f },
                b2 = FloatArray(outputDim) { 0.1f }
            )
            neuralRepo.saveMlpWeights(
                mlp = localMlp,
                config = SarahModelConfig(
                    epochsTrained = 10L,
                    totalUpdates = 90L,
                    lastTrainingLoss = 0.28f,
                    mlpTrainingAccuracy = 0.84f
                )
            )

            val remoteW = FloatArray(inputDim * hiddenDim) { 0.75f } + FloatArray(hiddenDim * outputDim) { 0.65f }
            val remoteB = FloatArray(hiddenDim) { 0.3f } + FloatArray(outputDim) { 0.3f }
            val remWBytes = NeuralStateRepository.floatsToBytes(remoteW)
            val remBBytes = NeuralStateRepository.floatsToBytes(remoteB)
            val remCrc = NeuralStateRepository.computeCrc32(remWBytes, remBBytes)
            withTimeout(DEFAULT_TIMEOUT_MS) {
                cloudRepo.upsertWeightMatrix(
                    CloudWeightMatrixDoc(
                        id = NeuralStateRepository.MATRIX_MLP_CORE,
                        userId = uid,
                        modelVersion = "Sarah-Neural-v1",
                        rows = inputDim,
                        cols = (hiddenDim shl 16) or outputDim,
                        formatVersion = 1,
                        weightBlobBase64 = Base64.encodeToString(remWBytes, Base64.NO_WRAP),
                        biasOrTraceBlobBase64 = Base64.encodeToString(remBBytes, Base64.NO_WRAP),
                        checksumCrc32 = remCrc,
                        frobeniusNorm = NeuralStateRepository.frobeniusNorm(remoteW).toDouble(),
                        epochsTrained = 11L,
                        totalUpdates = 100L,
                        lastLoss = 0.21,
                        accuracy = 0.89,
                        revision = 2L,
                        deviceId = "emulator_remote",
                        clientUpdatedAtMs = System.currentTimeMillis()
                    )
                )
            }

            val manager = DataSyncManager(
                db = db,
                cloud = cloudRepo,
                installer = installer,
                encodeVector64Csv = { "0.1,0.2" }
            )

            val summary = withTimeout(SYNC_TIMEOUT_MS) {
                manager.syncAll(uid, ConflictResolutionStrategy.FEDERATED_AVG)
            }
            assertTrue("Unexpected sync errors: ${summary.errors}", summary.errors.isEmpty())
            assertTrue(summary.memoriesPushed >= 1)
            assertTrue(summary.hebbianNodesPushed >= 1)
            assertTrue(summary.hebbianNodesPulled >= 1)

            val mlpDecision = summary.matrixDecisions.first { it.matrixId == NeuralStateRepository.MATRIX_MLP_CORE }
            assertEquals(MatrixResolutionOutcome.MERGED_FEDAVG, mlpDecision.outcome)
            assertEquals(11L, mlpDecision.resolvedEpochs)

            val cloudMlpAfter = withTimeout(DEFAULT_TIMEOUT_MS) {
                cloudRepo.getWeightMatrixById(NeuralStateRepository.MATRIX_MLP_CORE)
            }
            assertNotNull(cloudMlpAfter)
            assertEquals(mlpDecision.resolvedRevision, cloudMlpAfter!!.revision)

            val roomNodes = db.neuralStateDao().getHebbianNodesSnapshot().associateBy { it.nodeId }
            assertTrue(roomNodes.containsKey(remoteNodeId))
            assertTrue(roomNodes.getValue(localNodeId).syncedToCloud)
        } finally {
            db.close()
            installer.modelDir.deleteRecursively()
        }
    }

    @Test
    fun hebbianNodesAndWeightMatrices_crossUserAndUnauthenticatedAccess_rejectedByRules() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val cloudRepo = SarahCloudRepository(firestore, auth)
        val nodeId = "hebb_priv_${UUID.randomUUID()}"

        withTimeout(DEFAULT_TIMEOUT_MS) {
            cloudRepo.upsertHebbianNode(
                nodeId = nodeId,
                conceptLabel = "Alice Secret Synapse",
                domain = "Memory",
                source = "inference",
                vector64Csv = "0.4,0.6",
                activationEnergy = 1.0,
                synapticWeight = 0.8,
                firingCount = 2L,
                cumulativeReward = 1.5,
                clientUpdatedAtMs = System.currentTimeMillis()
            )
        }

        // Cross-user read attempt must be denied
        signInTestUser(BOB_EMAIL)
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                firestore.collection("users").document(aliceUid)
                    .collection("hebbian_nodes").document(nodeId)
                    .get().await()
            }
            fail("Expected PERMISSION_DENIED for cross-user hebbian_nodes read")
        } catch (e: Exception) {
            val fsEx = e as? FirebaseFirestoreException ?: e.unwrapFirestoreException()
            assertNotNull(fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
        }

        // Unauthenticated read attempt must be denied
        auth.signOut()
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                firestore.collection("users").document(aliceUid)
                    .collection("weight_matrices").get().await()
            }
            fail("Expected PERMISSION_DENIED for unauthenticated weight_matrices query")
        } catch (e: Exception) {
            val fsEx = e as? FirebaseFirestoreException ?: e.unwrapFirestoreException()
            assertNotNull(fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
        }
    }

    @Test
    fun neuralAssociationsAndActivationStates_liveEmulatorRoundTripAndSecurityRules() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        val assocId = "kg_emulator_${UUID.randomUUID().toString().replace("-", "").take(12)}"

        try {
            val aliceUid = signInTestUser(ALICE_EMAIL)
            val cloudRepo = SarahCloudRepository(firestore, auth)
            val neuralRepo = NeuralStateRepository(db.neuralStateDao())
            val engine = SarahNeuralEngineV1(installer, neuralRepository = neuralRepo)
            engine.ensureInitialized()
            engine.learnFromText("Sarah Neural Engine supports distributed associative recall across devices.", "local")

            db.skillDao().upsertSkill(
                SkillNodeEntity(
                    id = "skill_emu_restore",
                    userId = aliceUid,
                    name = "Emulator Sync Skill",
                    domain = "Memory",
                    proficiency = 0.91,
                    usageCount = 4L,
                    promptTemplate = "Sync all learned pathways",
                    version = 2L,
                    syncedToCloud = false
                )
            )

            // Seed explicit KG association and verify pull/push
            withTimeout(DEFAULT_TIMEOUT_MS) {
                cloudRepo.upsertNeuralAssociation(
                    CloudNeuralAssociationDoc(
                        id = assocId,
                        userId = aliceUid,
                        subject = "cloud_sync_test",
                        predicate = "persists",
                        obj = "learned neural associations across devices",
                        weight = 0.95,
                        source = "emulator_test",
                        assocType = "kg_triple",
                        contextTokens = "",
                        clientUpdatedAtMs = System.currentTimeMillis()
                    )
                )
            }

            val manager = DataSyncManager(
                db = db,
                cloud = cloudRepo,
                installer = installer,
                exportAssociations = { engine.exportLearnedAssociations() },
                importAssociations = { t, n -> engine.importLearnedAssociations(t, n) }
            )
            val summary = withTimeout(SYNC_TIMEOUT_MS) {
                manager.syncAll(aliceUid, ConflictResolutionStrategy.FEDERATED_AVG)
            }
            assertTrue("Unexpected sync errors: ${summary.errors}", summary.errors.isEmpty())
            assertTrue(summary.associationsPulled >= 1)
            assertTrue(summary.activationStateSynced)
            assertTrue(summary.skillsPushed >= 1)

            val importedTriples = engine.getKnowledgeTriples()
            assertTrue(importedTriples.any { it.subject == "cloud_sync_test" && it.predicate == "persists" })

            val cloudActs = withTimeout(DEFAULT_TIMEOUT_MS) { cloudRepo.listActivationStatesOnce() }
            assertTrue(cloudActs.isNotEmpty())

            // Cross-user isolation on neural_associations & activation_states
            signInTestUser(BOB_EMAIL)
            try {
                withTimeout(DEFAULT_TIMEOUT_MS) {
                    firestore.collection("users").document(aliceUid)
                        .collection("neural_associations").document(assocId)
                        .get().await()
                }
                fail("Expected PERMISSION_DENIED for cross-user neural_associations read")
            } catch (e: Exception) {
                val fsEx = e as? FirebaseFirestoreException ?: e.unwrapFirestoreException()
                assertNotNull(fsEx)
                assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
            }

            // Unauthenticated query on activation_states must be denied
            auth.signOut()
            try {
                withTimeout(DEFAULT_TIMEOUT_MS) {
                    firestore.collection("users").document(aliceUid)
                        .collection("activation_states").get().await()
                }
                fail("Expected PERMISSION_DENIED for unauthenticated activation_states query")
            } catch (e: Exception) {
                val fsEx = e as? FirebaseFirestoreException ?: e.unwrapFirestoreException()
                assertNotNull(fsEx)
                assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
            }
        } finally {
            db.close()
            installer.modelDir.deleteRecursively()
        }
    }

    private companion object {
        const val ALICE_EMAIL = "sarah_sync_alice@test.com"
        const val BOB_EMAIL = "sarah_sync_bob@test.com"
        const val DEFAULT_TIMEOUT_MS = 8000L
        const val SYNC_TIMEOUT_MS = 45000L
    }
}
