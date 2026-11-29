package com.example.data.cloud

import android.content.Context
import com.example.R
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class SarahCloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val networkGate: NetworkGate = NetworkGate.shared
) : SarahCloudSyncGateway {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = Firebase.auth,
        networkGate = NetworkGate.shared
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun safeId(rawId: String?): String {
        val candidate = rawId?.trim().orEmpty().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return if (candidate.isNotBlank() && candidate.length <= 120) candidate else UUID.randomUUID().toString()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> observeUserCollection(
        collectionName: String,
        orderField: String = "createdAt",
        limitCount: Long = 100L,
        mapper: (List<DocumentSnapshot>) -> List<T>
    ): Flow<List<T>> = networkGate.snapshot
        .map { it.localOnlyEnabled }
        .distinctUntilChanged()
        .flatMapLatest { localOnly ->
            if (localOnly || !networkGate.checkAllowed(NetworkFeature.FIRESTORE)) {
                flowOf(emptyList())
            } else {
                val uid = auth.currentUser?.uid ?: return@flatMapLatest flowOf(emptyList())
                val path = "users/$uid/$collectionName"
                db.collection("users").document(uid).collection(collectionName)
                    .orderBy(orderField, Query.Direction.DESCENDING)
                    .limit(limitCount)
                    .snapshots()
                    .map { snapshot -> mapper(snapshot.documents) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(exceptionToLog, OperationType.LIST, path, auth)
                        }
                        throw error
                    }
            }
        }

    fun observeMemories(): Flow<List<CloudMemoryDoc>> =
        observeUserCollection("memories", limitCount = 120L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudMemoryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    fun observeSkills(): Flow<List<CloudSkillDoc>> =
        observeUserCollection("skills", orderField = "proficiency", limitCount = 80L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudSkillDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    fun observeEvolutions(): Flow<List<CloudEvolutionDoc>> =
        observeUserCollection("evolutions", limitCount = 60L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudEvolutionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    fun observeAuditLogs(): Flow<List<CloudAuditDoc>> =
        observeUserCollection("audit_logs", limitCount = 150L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudAuditDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    fun observeIncidents(): Flow<List<CloudIncidentDoc>> =
        observeUserCollection("incidents", limitCount = 80L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudIncidentDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    override suspend fun createMemory(
        memoryId: String,
        content: String,
        source: String,
        tags: List<String>,
        importance: Double,
        syncedFromLocal: Boolean
    ): String {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(memoryId)
        val docRef = db.collection("users").document(uid).collection("memories").document(id)
        val payload = mapOf(
            "userId" to uid,
            "content" to content.take(8000).ifBlank { "Memory entry" },
            "source" to source.takeIf {
                it in setOf("chat", "github", "web", "storage", "distilled", "vision", "voice")
            }.orEmpty().ifBlank { "chat" },
            "tags" to tags.map { it.take(40) }.take(10),
            "importance" to importance.coerceIn(0.0, 1.0),
            "syncedFromLocal" to syncedFromLocal,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
            return id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path, auth)
            throw e
        }
    }

    suspend fun getMemoryById(memoryId: String): CloudMemoryDoc? {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("memories").document(safeId(memoryId))
        return try {
            docRef.get().await().toObject(
                CloudMemoryDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path, auth)
            throw e
        }
    }

    suspend fun deleteMemory(memoryId: String) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("memories").document(safeId(memoryId))
        try {
            docRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path, auth)
            throw e
        }
    }

    override suspend fun upsertSkill(
        skillId: String,
        name: String,
        domain: String,
        proficiency: Double,
        usageCount: Long,
        promptTemplate: String,
        version: Long
    ) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(skillId)
        val docRef = db.collection("users").document(uid).collection("skills").document(id)
        try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                val updates = mapOf(
                    "name" to name.take(120).ifBlank { "Skill" },
                    "domain" to domain.take(60).ifBlank { "General" },
                    "proficiency" to proficiency.coerceIn(0.0, 1.0),
                    "usageCount" to usageCount.coerceAtLeast(0L),
                    "promptTemplate" to promptTemplate.take(4000).ifBlank { "Assist user" },
                    "version" to version.coerceAtLeast(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "name" to name.take(120).ifBlank { "Skill" },
                    "domain" to domain.take(60).ifBlank { "General" },
                    "proficiency" to proficiency.coerceIn(0.0, 1.0),
                    "usageCount" to usageCount.coerceAtLeast(0L),
                    "promptTemplate" to promptTemplate.take(4000).ifBlank { "Assist user" },
                    "version" to version.coerceAtLeast(1L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
            throw e
        }
    }

    override suspend fun createEvolution(
        evolutionId: String,
        title: String,
        moduleName: String,
        rationale: String,
        proposedDiff: String,
        status: String
    ): String {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(evolutionId)
        val docRef = db.collection("users").document(uid).collection("evolutions").document(id)
        val payload = mapOf(
            "userId" to uid,
            "title" to title.take(200).ifBlank { "Skill upgrade" },
            "moduleName" to moduleName.take(120).ifBlank { "SarahNeural" },
            "rationale" to rationale.take(2000).ifBlank { "Observed recurring task pattern" },
            "proposedDiff" to proposedDiff.take(4000).ifBlank { "Boost weight" },
            "status" to status.takeIf { it in setOf("pending", "applied", "rolled_back") }.orEmpty().ifBlank { "pending" },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
            return id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path, auth)
            throw e
        }
    }

    override suspend fun updateEvolutionStatus(evolutionId: String, status: String) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("evolutions").document(safeId(evolutionId))
        val validStatus = status.takeIf { it in setOf("pending", "applied", "rolled_back") } ?: "pending"
        try {
            docRef.update(
                mapOf(
                    "status" to validStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path, auth)
            throw e
        }
    }

    override suspend fun appendAuditLog(
        logId: String,
        action: String,
        pipeline: String,
        detail: String,
        status: String,
        latencyMs: Long,
        integrityHash: String
    ): String {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(logId)
        val docRef = db.collection("users").document(uid).collection("audit_logs").document(id)
        val validPipeline = pipeline.takeIf {
            it in setOf("LOCAL", "GITHUB", "WEB", "STORAGE", "VOICE", "VISION", "TERMINAL", "OPS", "SECURITY")
        } ?: "LOCAL"
        val validStatus = status.takeIf {
            it in setOf("SUCCESS", "DENIED", "ERROR", "WARNING")
        } ?: "SUCCESS"
        val paddedHash = integrityHash.take(128).padEnd(16, '0')
        val payload = mapOf(
            "userId" to uid,
            "action" to action.take(120).ifBlank { "EVENT" },
            "pipeline" to validPipeline,
            "detail" to detail.take(1000).ifBlank { "Operation recorded" },
            "status" to validStatus,
            "latencyMs" to latencyMs.coerceAtLeast(0L),
            "integrityHash" to paddedHash,
            "createdAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
            return id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path, auth)
            throw e
        }
    }

    suspend fun createIncident(
        incidentId: String = UUID.randomUUID().toString(),
        severity: String,
        component: String,
        message: String,
        recoveryAction: String
    ): String {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(incidentId)
        val docRef = db.collection("users").document(uid).collection("incidents").document(id)
        val validSeverity = severity.takeIf { it in setOf("INFO", "WARN", "CRITICAL") } ?: "INFO"
        val payload = mapOf(
            "userId" to uid,
            "severity" to validSeverity,
            "component" to component.take(100).ifBlank { "System" },
            "message" to message.take(1000).ifBlank { "Operational alert" },
            "recoveryAction" to recoveryAction.take(120).ifBlank { "VERIFY_MODEL" },
            "status" to "open",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
            return id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path, auth)
            throw e
        }
    }

    suspend fun updateIncidentStatus(incidentId: String, status: String) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("incidents").document(safeId(incidentId))
        val validStatus = status.takeIf { it in setOf("open", "acknowledged", "resolved") } ?: "acknowledged"
        try {
            docRef.update(
                mapOf(
                    "status" to validStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path, auth)
            throw e
        }
    }

    override suspend fun listMemoriesOnce(limitCount: Long): List<CloudMemoryDoc> {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val path = "users/$uid/memories"
        return try {
            val snap = db.collection("users").document(uid).collection("memories")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limitCount)
                .get()
                .await()
            snap.documents.mapNotNull {
                it.toObject(CloudMemoryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, auth)
            throw e
        }
    }

    fun observeHebbianNodes(): Flow<List<CloudHebbianNodeDoc>> =
        observeUserCollection("hebbian_nodes", orderField = "updatedAt", limitCount = 250L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudHebbianNodeDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    override suspend fun listHebbianNodesOnce(limitCount: Long): List<CloudHebbianNodeDoc> {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val path = "users/$uid/hebbian_nodes"
        return try {
            val snap = db.collection("users").document(uid).collection("hebbian_nodes")
                .limit(limitCount)
                .get()
                .await()
            snap.documents.mapNotNull {
                it.toObject(CloudHebbianNodeDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, auth)
            throw e
        }
    }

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
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(nodeId)
        val docRef = db.collection("users").document(uid).collection("hebbian_nodes").document(id)
        val commonFields = mapOf(
            "conceptLabel" to conceptLabel.take(160).ifBlank { "Concept" },
            "domain" to domain.take(60).ifBlank { "Memory" },
            "source" to source.take(60).ifBlank { "inference" },
            "vector64Csv" to vector64Csv.take(4000),
            "activationEnergy" to activationEnergy.coerceIn(0.0, 100.0),
            "synapticWeight" to synapticWeight.coerceIn(0.0, 10.0),
            "firingCount" to firingCount.coerceAtLeast(1L),
            "cumulativeReward" to cumulativeReward.coerceIn(-1000.0, 100000.0),
            "clientUpdatedAtMs" to clientUpdatedAtMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(commonFields).await()
            } else {
                val payload = commonFields + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
            throw e
        }
    }

    fun observeWeightMatrices(): Flow<List<CloudWeightMatrixDoc>> =
        observeUserCollection("weight_matrices", orderField = "updatedAt", limitCount = 20L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudWeightMatrixDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    override suspend fun getWeightMatrixById(matrixId: String): CloudWeightMatrixDoc? {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("weight_matrices").document(safeId(matrixId))
        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) null
            else snap.toObject(CloudWeightMatrixDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path, auth)
            throw e
        }
    }

    override suspend fun listWeightMatricesOnce(): List<CloudWeightMatrixDoc> {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val path = "users/$uid/weight_matrices"
        return try {
            val snap = db.collection("users").document(uid).collection("weight_matrices")
                .limit(20L)
                .get()
                .await()
            snap.documents.mapNotNull {
                it.toObject(CloudWeightMatrixDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, auth)
            throw e
        }
    }

    override suspend fun upsertWeightMatrix(doc: CloudWeightMatrixDoc) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(doc.id)
        val docRef = db.collection("users").document(uid).collection("weight_matrices").document(id)
        val mutableFields = mapOf(
            "modelVersion" to doc.modelVersion.take(80).ifBlank { "Sarah-Neural-v1" },
            "rows" to doc.rows.coerceIn(1, 4096),
            "cols" to doc.cols.coerceAtLeast(1),
            "formatVersion" to doc.formatVersion.coerceIn(1, 10),
            "weightBlobBase64" to doc.weightBlobBase64.ifBlank { "AAAA" },
            "biasOrTraceBlobBase64" to doc.biasOrTraceBlobBase64,
            "checksumCrc32" to doc.checksumCrc32.coerceAtLeast(0L),
            "frobeniusNorm" to doc.frobeniusNorm.coerceAtLeast(0.0),
            "epochsTrained" to doc.epochsTrained.coerceAtLeast(1L),
            "totalUpdates" to doc.totalUpdates.coerceAtLeast(0L),
            "lastLoss" to doc.lastLoss.coerceAtLeast(0.0),
            "accuracy" to doc.accuracy.coerceIn(0.0, 1.0),
            "revision" to doc.revision.coerceAtLeast(1L),
            "deviceId" to doc.deviceId.take(128).ifBlank { "android_local" },
            "clientUpdatedAtMs" to doc.clientUpdatedAtMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(mutableFields).await()
            } else {
                val payload = mutableFields + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
            throw e
        }
    }

    override suspend fun listSkillsOnce(limitCount: Long): List<CloudSkillDoc> {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val path = "users/$uid/skills"
        return try {
            val snap = db.collection("users").document(uid).collection("skills")
                .orderBy("proficiency", Query.Direction.DESCENDING)
                .limit(limitCount)
                .get()
                .await()
            snap.documents.mapNotNull {
                it.toObject(CloudSkillDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, auth)
            throw e
        }
    }

    override suspend fun listEvolutionsOnce(limitCount: Long): List<CloudEvolutionDoc> {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val path = "users/$uid/evolutions"
        return try {
            val snap = db.collection("users").document(uid).collection("evolutions")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limitCount)
                .get()
                .await()
            snap.documents.mapNotNull {
                it.toObject(CloudEvolutionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, auth)
            throw e
        }
    }

    fun observeNeuralAssociations(): Flow<List<CloudNeuralAssociationDoc>> =
        observeUserCollection("neural_associations", orderField = "updatedAt", limitCount = 400L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudNeuralAssociationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    override suspend fun listNeuralAssociationsOnce(limitCount: Long): List<CloudNeuralAssociationDoc> {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val path = "users/$uid/neural_associations"
        return try {
            val snap = db.collection("users").document(uid).collection("neural_associations")
                .limit(limitCount)
                .get()
                .await()
            snap.documents.mapNotNull {
                it.toObject(CloudNeuralAssociationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, auth)
            throw e
        }
    }

    override suspend fun upsertNeuralAssociation(doc: CloudNeuralAssociationDoc) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(doc.id)
        val docRef = db.collection("users").document(uid).collection("neural_associations").document(id)
        val validType = doc.assocType.takeIf { it in setOf("kg_triple", "ngram_chain") } ?: "kg_triple"
        val mutableFields = mapOf(
            "subject" to doc.subject.take(120).ifBlank { "concept" },
            "predicate" to doc.predicate.take(60).ifBlank { "relates_to" },
            "obj" to doc.obj.take(320).ifBlank { "target" },
            "weight" to doc.weight.coerceIn(0.0, 100000.0),
            "source" to doc.source.take(60).ifBlank { "seed" },
            "assocType" to validType,
            "contextTokens" to doc.contextTokens.take(1500),
            "clientUpdatedAtMs" to doc.clientUpdatedAtMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(mutableFields).await()
            } else {
                val payload = mutableFields + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
            throw e
        }
    }

    override suspend fun listActivationStatesOnce(limitCount: Long): List<CloudActivationStateDoc> {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val path = "users/$uid/activation_states"
        return try {
            val snap = db.collection("users").document(uid).collection("activation_states")
                .limit(limitCount)
                .get()
                .await()
            snap.documents.mapNotNull {
                it.toObject(CloudActivationStateDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, auth)
            throw e
        }
    }

    override suspend fun upsertActivationState(doc: CloudActivationStateDoc) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(doc.id.ifBlank { "active_session" })
        val docRef = db.collection("users").document(uid).collection("activation_states").document(id)
        val mutableFields = mapOf(
            "lastQuery" to doc.lastQuery.take(300),
            "activeExpertIndex" to doc.activeExpertIndex.coerceIn(0, 16),
            "activeExpertLabel" to doc.activeExpertLabel.take(120).ifBlank { "Empathic Companion" },
            "confidence" to doc.confidence.coerceIn(0.0, 1.0),
            "hiddenReLuCsv" to doc.hiddenReLuCsv.take(4000),
            "hebbianConceptCsv" to doc.hebbianConceptCsv.take(4000),
            "expertProbsCsv" to doc.expertProbsCsv.take(1000),
            "eligibilityTraceCsv" to doc.eligibilityTraceCsv.take(4000),
            "synapticEnergy" to doc.synapticEnergy.coerceIn(0.0, 1000.0),
            "epochsTrained" to doc.epochsTrained.coerceAtLeast(1L),
            "hebbianSteps" to doc.hebbianSteps.coerceAtLeast(0L),
            "deviceId" to doc.deviceId.take(128).ifBlank { "android_local" },
            "clientUpdatedAtMs" to doc.clientUpdatedAtMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(mutableFields).await()
            } else {
                val payload = mutableFields + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
            throw e
        }
    }

    fun observeControllerProfiles(): Flow<List<CloudControllerProfileDoc>> =
        observeUserCollection("controller_profiles", orderField = "updatedAt", limitCount = 40L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudControllerProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    override suspend fun listControllerProfilesOnce(limitCount: Long): List<CloudControllerProfileDoc> {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val path = "users/$uid/controller_profiles"
        return try {
            val snap = db.collection("users").document(uid).collection("controller_profiles")
                .limit(limitCount)
                .get()
                .await()
            snap.documents.mapNotNull {
                it.toObject(CloudControllerProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, auth)
            throw e
        }
    }

    override suspend fun upsertControllerProfile(doc: CloudControllerProfileDoc) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(doc.id)
        val docRef = db.collection("users").document(uid).collection("controller_profiles").document(id)
        val validCategory = doc.category.takeIf {
            it in setOf("SYSTEM_NAVIGATION", "GAMING_PRECISION", "PRODUCTIVITY")
        } ?: "SYSTEM_NAVIGATION"
        val validHaptic = doc.hapticPreset.takeIf {
            it in setOf("OFF", "PRECISION_MICRO", "DUALSENSE_TACTILE", "RACING_PULSE", "SILENT_ECO")
        } ?: "PRECISION_MICRO"
        val mutableFields = mapOf(
            "name" to doc.name.take(80).ifBlank { "DS4 Profile" },
            "category" to validCategory,
            "cursorSensitivity" to doc.cursorSensitivity.coerceIn(0.2, 4.0),
            "touchpadSensitivity" to doc.touchpadSensitivity.coerceIn(0.2, 4.0),
            "deadzone" to doc.deadzone.coerceIn(0.01, 0.45),
            "predictionHorizonMs" to doc.predictionHorizonMs.coerceIn(0.0, 30.0),
            "smoothingFactor" to doc.smoothingFactor.coerceIn(0.05, 0.85),
            "hapticPreset" to validHaptic,
            "pollingCapHz" to doc.pollingCapHz.coerceIn(60L, 250L),
            "mappingsJson" to doc.mappingsJson.take(4000).ifBlank { "{}" },
            "activeProfile" to doc.activeProfile,
            "deviceId" to doc.deviceId.take(128).ifBlank { "android_local" },
            "clientUpdatedAtMs" to doc.clientUpdatedAtMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(mutableFields).await()
            } else {
                val payload = mutableFields + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
            throw e
        }
    }

    override suspend fun deleteControllerProfile(profileId: String) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("controller_profiles").document(safeId(profileId))
        try {
            docRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path, auth)
            throw e
        }
    }

    fun observeCommandShortcuts(): Flow<List<CloudCommandShortcutDoc>> =
        observeUserCollection("command_shortcuts", orderField = "updatedAt", limitCount = 60L) { docs ->
            docs.mapNotNull {
                it.toObject(CloudCommandShortcutDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    override suspend fun listCommandShortcutsOnce(limitCount: Long): List<CloudCommandShortcutDoc> {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val path = "users/$uid/command_shortcuts"
        return try {
            val snap = db.collection("users").document(uid).collection("command_shortcuts")
                .limit(limitCount)
                .get()
                .await()
            snap.documents.mapNotNull {
                it.toObject(CloudCommandShortcutDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, auth)
            throw e
        }
    }

    override suspend fun upsertCommandShortcut(doc: CloudCommandShortcutDoc) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val id = safeId(doc.id)
        val docRef = db.collection("users").document(uid).collection("command_shortcuts").document(id)
        val validCategory = doc.category.takeIf {
            it in setOf("ASSISTIVE_VOICE", "GOOGLE_APPS", "SYSTEM_OPS", "PRODUCTIVITY")
        } ?: "ASSISTIVE_VOICE"
        val mutableFields = mapOf(
            "name" to doc.name.take(80).ifBlank { "Voice Shortcut" },
            "triggerPhrase" to doc.triggerPhrase.take(120).ifBlank { "run shortcut" },
            "aliasesCsv" to doc.aliasesCsv.take(300),
            "category" to validCategory,
            "description" to doc.description.take(300),
            "stepsJson" to doc.stepsJson.take(16000).ifBlank { "[]" },
            "enabled" to doc.enabled,
            "runCount" to doc.runCount.coerceAtLeast(0L),
            "lastRunAtMs" to doc.lastRunAtMs.coerceAtLeast(0L),
            "deviceId" to doc.deviceId.take(128).ifBlank { "android_local" },
            "clientUpdatedAtMs" to doc.clientUpdatedAtMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(mutableFields).await()
            } else {
                val payload = mutableFields + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
            throw e
        }
    }

    override suspend fun deleteCommandShortcut(shortcutId: String) {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("command_shortcuts").document(safeId(shortcutId))
        try {
            docRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path, auth)
            throw e
        }
    }

    /**
     * Deletes all owner-deletable documents under `users/{uid}` in Firestore batches.
     * Note: `audit_logs` are append-only in `firestore.rules` (client deletes are intentionally
     * rejected by rules; install the Firebase "Delete User Data" extension to purge server logs).
     */
    suspend fun deleteAllUserCloudData(uid: String = requireUserId()): Int {
        networkGate.requireAllowed(NetworkFeature.FIRESTORE)
        var deletedDocs = 0
        val userDoc = db.collection("users").document(uid)
        for (subcollection in USER_DELETABLE_SUBCOLLECTIONS) {
            val colRef = userDoc.collection(subcollection)
            while (true) {
                val page = colRef.limit(350L).get().await()
                if (page.isEmpty) break
                val batch = db.batch()
                page.documents.forEach { doc ->
                    batch.delete(doc.reference)
                    deletedDocs++
                }
                batch.commit().await()
                if (page.size() < 350) break
            }
        }
        return deletedDocs
    }

    companion object {
        val USER_DELETABLE_SUBCOLLECTIONS = listOf(
            "memories",
            "skills",
            "evolutions",
            "incidents",
            "hebbian_nodes",
            "weight_matrices",
            "neural_associations",
            "activation_states",
            "controller_profiles",
            "command_shortcuts"
        )
    }
}
