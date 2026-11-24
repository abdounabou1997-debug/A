package com.example.data.sync

import android.os.Build
import android.util.Base64
import com.example.ai.KnowledgeTriple
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahWeightStorage
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import com.example.data.cloud.CloudHebbianNodeDoc
import com.example.data.cloud.CloudWeightMatrixDoc
import com.example.data.cloud.SarahCloudSyncGateway
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.NeuralWeightMatrixEntity
import com.example.data.local.SarahDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import kotlin.math.abs

enum class ConflictResolutionStrategy {
    /** Performance- and update-weighted FedAvg merge on compatible concurrent matrices; higher-epoch wins on large gaps. */
    FEDERATED_AVG,
    HIGHER_EPOCH_WINS,
    LAST_WRITE_WINS,
    LOCAL_WINS,
    REMOTE_WINS
}

enum class MatrixResolutionOutcome {
    IN_SYNC,
    PUSHED_LOCAL,
    PULLED_REMOTE,
    MERGED_FEDAVG,
    RESOLVED_LOCAL_WIN,
    RESOLVED_REMOTE_WIN,
    SKIPPED_INVALID
}

data class MatrixSyncDecision(
    val matrixId: String,
    val outcome: MatrixResolutionOutcome,
    val localEpochs: Long,
    val remoteEpochs: Long,
    val resolvedEpochs: Long,
    val localLoss: Float,
    val remoteLoss: Float,
    val resolvedLoss: Float,
    val resolvedRevision: Long,
    val detail: String
)

data class SyncSummary(
    val timestampMs: Long = System.currentTimeMillis(),
    val strategy: ConflictResolutionStrategy = ConflictResolutionStrategy.FEDERATED_AVG,
    val memoriesPushed: Int = 0,
    val memoriesPulled: Int = 0,
    val hebbianNodesPushed: Int = 0,
    val hebbianNodesPulled: Int = 0,
    val hebbianNodesMerged: Int = 0,
    val skillsPushed: Int = 0,
    val skillsPulled: Int = 0,
    val evolutionsPushed: Int = 0,
    val evolutionsPulled: Int = 0,
    val auditsPushed: Int = 0,
    val associationsPushed: Int = 0,
    val associationsPulled: Int = 0,
    val activationStateSynced: Boolean = false,
    val matrixDecisions: List<MatrixSyncDecision> = emptyList(),
    val errors: List<String> = emptyList()
) {
    val totalSyncedCount: Int
        get() = memoriesPushed + memoriesPulled +
            hebbianNodesPushed + hebbianNodesPulled + hebbianNodesMerged +
            associationsPushed + associationsPulled +
            (if (activationStateSynced) 1 else 0) +
            skillsPushed + skillsPulled + evolutionsPushed + evolutionsPulled + auditsPushed +
            matrixDecisions.count {
                it.outcome != MatrixResolutionOutcome.IN_SYNC &&
                    it.outcome != MatrixResolutionOutcome.SKIPPED_INVALID
            }
}

enum class SyncStage(val stepIndex: Int, val label: String) {
    IDLE(0, "Standby"),
    MEMORIES(1, "Memories"),
    HEBBIAN(2, "Hebbian Nodes"),
    ASSOCIATIONS(3, "KG & N-grams"),
    ACTIVATION(4, "Activation Trace"),
    OPS_SKILLS(5, "Skills & Audit"),
    WEIGHT_MATRICES(6, "Weight Matrices"),
    COMPLETED(6, "In Sync"),
    ERROR(6, "Sync Warning")
}

data class SyncProgressState(
    val stage: SyncStage = SyncStage.IDLE,
    val progress: Float = 0f,
    val completedSteps: Int = 0,
    val totalSteps: Int = 6,
    val itemsTransferred: Int = 0,
    val statusDetail: String = "Room SQLite & Cloud Firestore ready",
    val lastCompletedAtMs: Long = 0L,
    val errorCount: Int = 0
)

/**
 * Coordinates bidirectional Room <-> Firestore synchronization across Sarah's episodic memory chunks,
 * associative Hebbian memory nodes, learned skills, evolutions, audit logs, and learned Sarah-Neural
 * weight matrices with CRC-32 integrity checks and Federated Averaging (FedAvg) conflict resolution.
 */
class DataSyncManager(
    private val db: SarahDatabase,
    private val cloud: SarahCloudSyncGateway,
    private val installer: SarahModelInstaller? = null,
    private val defaultStrategy: ConflictResolutionStrategy = ConflictResolutionStrategy.FEDERATED_AVG,
    private val deviceId: String = "${Build.MANUFACTURER}_${Build.MODEL}"
        .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        .take(64)
        .ifBlank { "android_local" },
    private val encodeVector64Csv: (suspend (String) -> String)? = null,
    private val onWeightsUpdatedFromCloud: (suspend () -> Unit)? = null,
    private val exportAssociations: (suspend () -> Pair<List<KnowledgeTriple>, Map<String, Map<String, Int>>>)? = null,
    private val importAssociations: (suspend (List<KnowledgeTriple>, Map<String, Map<String, Int>>) -> Int)? = null
) {
    private val syncMutex = Mutex()
    private val neuralDao = db.neuralStateDao()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _lastSyncReport = MutableStateFlow<SyncSummary?>(null)
    val lastSyncReport: StateFlow<SyncSummary?> = _lastSyncReport.asStateFlow()

    private val _syncProgress = MutableStateFlow(SyncProgressState())
    val syncProgress: StateFlow<SyncProgressState> = _syncProgress.asStateFlow()

    suspend fun countPendingLocalItems(userId: String): Int {
        return db.memoryDao().getUnsyncedMemories(userId).size +
            db.skillDao().getUnsyncedSkills(userId).size +
            db.skillDao().getUnsyncedEvolutions(userId).size +
            db.opsDao().getUnsyncedAuditLogs(userId).size +
            neuralDao.getUnsyncedHebbianNodes().size +
            neuralDao.getUnsyncedWeightMatrices().size
    }

    suspend fun syncAll(
        userId: String,
        strategy: ConflictResolutionStrategy = defaultStrategy
    ): SyncSummary = syncMutex.withLock {
        if (!NetworkGate.shared.checkAllowed(NetworkFeature.FIRESTORE)) {
            val blockedSummary = SyncSummary(
                strategy = strategy,
                errors = listOf("Cloud sync blocked: Local-Only Privacy Mode is active (0 bytes sent).")
            )
            _lastSyncReport.value = blockedSummary
            _syncProgress.value = SyncProgressState(
                stage = SyncStage.IDLE,
                progress = 0f,
                statusDetail = "Local-Only Privacy Mode active (0 bytes transmitted)"
            )
            return@withLock blockedSummary
        }
        _isSyncing.value = true
        val errors = mutableListOf<String>()
        var memPushed = 0
        var memPulled = 0
        var hebbPushed = 0
        var hebbPulled = 0
        var hebbMerged = 0
        var skillsPushed = 0
        var skillsPulled = 0
        var evolutionsPushed = 0
        var evolutionsPulled = 0
        var auditsPushed = 0
        var assocPushed = 0
        var assocPulled = 0
        var activationSynced = false
        val matrixDecisions = mutableListOf<MatrixSyncDecision>()

        try {
            // 1. Bidirectional Room Memory Chunks <-> Firestore /users/{uid}/memories
            _syncProgress.value = SyncProgressState(
                stage = SyncStage.MEMORIES,
                progress = 0.08f,
                completedSteps = 0,
                totalSteps = 6,
                itemsTransferred = 0,
                statusDetail = "Syncing Room episodic memories with Firestore..."
            )
            val (mp, ml) = syncMemories(userId, errors)
            memPushed = mp
            memPulled = ml
            var runningTransferred = memPushed + memPulled

            // 2. Bidirectional Room Hebbian Memory Nodes <-> Firestore /users/{uid}/hebbian_nodes
            _syncProgress.value = SyncProgressState(
                stage = SyncStage.HEBBIAN,
                progress = 1f / 6f,
                completedSteps = 1,
                totalSteps = 6,
                itemsTransferred = runningTransferred,
                statusDetail = "Reconciling Hebbian plasticity nodes..."
            )
            val (hp, hl, hm) = syncHebbianNodes(errors)
            hebbPushed = hp
            hebbPulled = hl
            hebbMerged = hm
            runningTransferred += hebbPushed + hebbPulled + hebbMerged

            // 3. Bidirectional KG Triples & Markov N-gram Chains <-> /users/{uid}/neural_associations
            _syncProgress.value = SyncProgressState(
                stage = SyncStage.ASSOCIATIONS,
                progress = 2f / 6f,
                completedSteps = 2,
                totalSteps = 6,
                itemsTransferred = runningTransferred,
                statusDetail = "Syncing Knowledge Graph triples & Markov N-grams..."
            )
            val (ap, al) = NeuralAssociationSyncSupport.syncNeuralAssociations(
                cloud = cloud,
                exportAssociations = exportAssociations,
                importAssociations = importAssociations,
                errors = errors
            )
            assocPushed = ap
            assocPulled = al
            runningTransferred += assocPushed + assocPulled

            // 4. Bidirectional Activation State & Eligibility Trace <-> /users/{uid}/activation_states
            _syncProgress.value = SyncProgressState(
                stage = SyncStage.ACTIVATION,
                progress = 3f / 6f,
                completedSteps = 3,
                totalSteps = 6,
                itemsTransferred = runningTransferred,
                statusDetail = "Mirroring activation state & eligibility trace..."
            )
            val (actSynced, actPulled) = NeuralAssociationSyncSupport.syncActivationState(
                neuralDao = neuralDao,
                cloud = cloud,
                deviceId = deviceId,
                errors = errors
            )
            activationSynced = actSynced
            if (activationSynced) runningTransferred += 1

            // 5. Bidirectional Skills, Evolutions, and Chained Audit Logs
            _syncProgress.value = SyncProgressState(
                stage = SyncStage.OPS_SKILLS,
                progress = 4f / 6f,
                completedSteps = 4,
                totalSteps = 6,
                itemsTransferred = runningTransferred,
                statusDetail = "Syncing skills, evolutions, and SHA-256 audit trail..."
            )
            val (sp, sl) = NeuralAssociationSyncSupport.syncSkills(db, cloud, userId, errors)
            skillsPushed = sp
            skillsPulled = sl

            val (ep, el) = NeuralAssociationSyncSupport.syncEvolutions(db, cloud, userId, errors)
            evolutionsPushed = ep
            evolutionsPulled = el

            auditsPushed = pushUnsyncedAudits(userId, errors)
            runningTransferred += skillsPushed + skillsPulled + evolutionsPushed + evolutionsPulled + auditsPushed

            // 6. Synchronize Sarah-Neural weight matrices with CRC-32 validation & conflict resolution
            _syncProgress.value = SyncProgressState(
                stage = SyncStage.WEIGHT_MATRICES,
                progress = 5f / 6f,
                completedSteps = 5,
                totalSteps = 6,
                itemsTransferred = runningTransferred,
                statusDetail = "Reconciling neural weight matrices (${strategy.name})..."
            )
            val (decisions, weightsChanged) = syncWeightMatrices(strategy, errors)
            matrixDecisions.addAll(decisions)
            if (weightsChanged || actPulled) {
                runCatching { onWeightsUpdatedFromCloud?.invoke() }
            }
        } finally {
            _isSyncing.value = false
        }

        val completedAt = System.currentTimeMillis()
        val summary = SyncSummary(
            timestampMs = completedAt,
            strategy = strategy,
            memoriesPushed = memPushed,
            memoriesPulled = memPulled,
            hebbianNodesPushed = hebbPushed,
            hebbianNodesPulled = hebbPulled,
            hebbianNodesMerged = hebbMerged,
            skillsPushed = skillsPushed,
            skillsPulled = skillsPulled,
            evolutionsPushed = evolutionsPushed,
            evolutionsPulled = evolutionsPulled,
            auditsPushed = auditsPushed,
            associationsPushed = assocPushed,
            associationsPulled = assocPulled,
            activationStateSynced = activationSynced,
            matrixDecisions = matrixDecisions,
            errors = errors
        )
        _lastSyncReport.value = summary
        if (summary.totalSyncedCount > 0) {
            NetworkGate.shared.recordBytesSent(
                NetworkFeature.FIRESTORE,
                (summary.totalSyncedCount * 640L).coerceAtLeast(256L)
            )
        }
        _syncProgress.value = SyncProgressState(
            stage = if (errors.isEmpty()) SyncStage.COMPLETED else SyncStage.ERROR,
            progress = 1f,
            completedSteps = 6,
            totalSteps = 6,
            itemsTransferred = summary.totalSyncedCount,
            statusDetail = if (errors.isEmpty()) {
                "Room SQLite & Cloud Firestore synchronized (${summary.totalSyncedCount} items)"
            } else {
                "Completed with ${errors.size} warning(s): ${errors.first().take(72)}"
            },
            lastCompletedAtMs = completedAt,
            errorCount = errors.size
        )
        return@withLock summary
    }

    private suspend fun syncMemories(
        userId: String,
        errors: MutableList<String>
    ): Pair<Int, Int> {
        var pushed = 0
        var pulled = 0
        val unsynced = db.memoryDao().getUnsyncedMemories(userId)
        unsynced.forEach { m ->
            runCatching {
                cloud.createMemory(
                    memoryId = m.id,
                    content = m.content,
                    source = m.source,
                    tags = m.tagsCsv.split(",").filter { it.isNotBlank() },
                    importance = m.importance,
                    syncedFromLocal = true
                )
                db.memoryDao().markMemorySynced(m.id)
                pushed++
            }.onFailure { err ->
                errors.add("memory_push[${m.id}]: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
        }

        val remoteDocs = runCatching { cloud.listMemoriesOnce() }
            .onFailure { err ->
                errors.add("memory_pull: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
            .getOrDefault(emptyList())

        val localMap = db.memoryDao().getMemoriesSnapshot(userId).associateBy { it.id }
        remoteDocs.forEach { remote ->
            val local = localMap[remote.id]
            val remoteTs = remote.updatedAt?.toDate()?.time ?: remote.createdAt?.toDate()?.time ?: System.currentTimeMillis()
            if (local == null) {
                val vecCsv = runCatching { encodeVector64Csv?.invoke(remote.content).orEmpty() }.getOrDefault("")
                db.memoryDao().upsertMemory(
                    MemoryChunkEntity(
                        id = remote.id,
                        userId = userId,
                        content = remote.content,
                        source = remote.source,
                        tagsCsv = remote.tags.joinToString(","),
                        vectorCsv = vecCsv,
                        importance = remote.importance,
                        syncedToCloud = true,
                        createdAtMs = remoteTs
                    )
                )
                pulled++
            } else if (remote.importance > local.importance + 0.05) {
                db.memoryDao().upsertMemory(
                    local.copy(
                        importance = remote.importance,
                        tagsCsv = remote.tags.joinToString(",").ifBlank { local.tagsCsv },
                        syncedToCloud = true
                    )
                )
                pulled++
            }
        }
        return pushed to pulled
    }

    private suspend fun syncHebbianNodes(errors: MutableList<String>): Triple<Int, Int, Int> {
        var pushed = 0
        var pulled = 0
        var merged = 0

        val localNodes = neuralDao.getHebbianNodesSnapshot()
        val localMap = localNodes.associateBy { it.nodeId }
        val remoteNodes = runCatching { cloud.listHebbianNodesOnce() }
            .onFailure { err ->
                errors.add("hebbian_pull: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
            .getOrDefault(emptyList())
        val remoteMap = remoteNodes.associateBy { it.id }

        val allNodeIds = (localMap.keys + remoteMap.keys).distinct()
        for (nodeId in allNodeIds) {
            val local = localMap[nodeId]
            val remote = remoteMap[nodeId]
            when {
                local != null && remote == null -> {
                    runCatching {
                        pushHebbianNode(local)
                        neuralDao.markHebbianNodeSynced(local.nodeId)
                        pushed++
                    }.onFailure { err ->
                        errors.add("hebbian_push[$nodeId]: ${err.localizedMessage ?: err.javaClass.simpleName}")
                    }
                }
                local == null && remote != null -> {
                    val entity = HebbianMemoryNodeEntity(
                        nodeId = remote.id,
                        conceptLabel = remote.conceptLabel,
                        domain = remote.domain,
                        source = remote.source,
                        vector64Csv = remote.vector64Csv,
                        activationEnergy = remote.activationEnergy.toFloat(),
                        synapticWeight = remote.synapticWeight.toFloat(),
                        firingCount = remote.firingCount,
                        cumulativeReward = remote.cumulativeReward.toFloat(),
                        syncedToCloud = true,
                        createdAtMs = remote.createdAt?.toDate()?.time ?: remote.clientUpdatedAtMs,
                        lastFiredAtMs = remote.clientUpdatedAtMs
                    )
                    neuralDao.upsertHebbianNode(entity)
                    pulled++
                }
                local != null && remote != null -> {
                    val remoteWeight = remote.synapticWeight.toFloat()
                    val remoteReward = remote.cumulativeReward.toFloat()
                    val weightDiff = abs(local.synapticWeight - remoteWeight)
                    val firingDiff = abs(local.firingCount - remote.firingCount)
                    val hasConflict = !local.syncedToCloud || firingDiff > 0L || weightDiff > 0.01f

                    if (hasConflict) {
                        val mergedEntity = mergeHebbianNode(local, remote)
                        val changedCloud = mergedEntity.firingCount != remote.firingCount ||
                            abs(mergedEntity.synapticWeight - remoteWeight) > 0.005f ||
                            abs(mergedEntity.cumulativeReward - remoteReward) > 0.01f
                        if (changedCloud) {
                            runCatching {
                                pushHebbianNode(mergedEntity)
                                neuralDao.upsertHebbianNode(mergedEntity.copy(syncedToCloud = true))
                                merged++
                            }.onFailure { err ->
                                errors.add("hebbian_merge[$nodeId]: ${err.localizedMessage ?: err.javaClass.simpleName}")
                            }
                        } else {
                            neuralDao.upsertHebbianNode(mergedEntity.copy(syncedToCloud = true))
                            merged++
                        }
                    }
                }
            }
        }
        return Triple(pushed, pulled, merged)
    }

    private suspend fun pushHebbianNode(node: HebbianMemoryNodeEntity) {
        cloud.upsertHebbianNode(
            nodeId = node.nodeId,
            conceptLabel = node.conceptLabel,
            domain = node.domain,
            source = node.source,
            vector64Csv = node.vector64Csv,
            activationEnergy = node.activationEnergy.toDouble(),
            synapticWeight = node.synapticWeight.toDouble(),
            firingCount = node.firingCount,
            cumulativeReward = node.cumulativeReward.toDouble(),
            clientUpdatedAtMs = node.lastFiredAtMs
        )
    }

    internal fun mergeHebbianNode(
        local: HebbianMemoryNodeEntity,
        remote: CloudHebbianNodeDoc
    ): HebbianMemoryNodeEntity {
        val totalFirings = (local.firingCount + remote.firingCount).coerceAtLeast(2L)
        val remoteRatio = remote.firingCount.toFloat() / totalFirings.toFloat()
        val blendedCsv = blendVectorCsvs(local.vector64Csv, remote.vector64Csv, remoteWeight = remoteRatio)
        return HebbianMemoryNodeEntity(
            nodeId = local.nodeId,
            conceptLabel = if (local.conceptLabel.length >= remote.conceptLabel.length) local.conceptLabel else remote.conceptLabel,
            domain = local.domain,
            source = local.source,
            vector64Csv = blendedCsv,
            activationEnergy = ((local.activationEnergy + remote.activationEnergy.toFloat()) * 0.5f).coerceIn(0f, 5f),
            synapticWeight = maxOf(local.synapticWeight, remote.synapticWeight.toFloat()).coerceIn(0.05f, 2.5f),
            firingCount = maxOf(local.firingCount, remote.firingCount),
            cumulativeReward = maxOf(local.cumulativeReward, remote.cumulativeReward.toFloat()),
            syncedToCloud = true,
            createdAtMs = minOf(local.createdAtMs, remote.clientUpdatedAtMs.takeIf { it > 0L } ?: local.createdAtMs),
            lastFiredAtMs = maxOf(local.lastFiredAtMs, remote.clientUpdatedAtMs)
        )
    }

    private suspend fun pushUnsyncedAudits(userId: String, errors: MutableList<String>): Int {
        var count = 0
        db.opsDao().getUnsyncedAuditLogs(userId).forEach { a ->
            runCatching {
                cloud.appendAuditLog(a.id, a.action, a.pipeline, a.detail, a.status, a.latencyMs, a.integrityHash)
                db.opsDao().markAuditSynced(a.id)
                count++
            }.onFailure { err ->
                errors.add("audit_push[${a.id}]: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
        }
        return count
    }

    private suspend fun syncWeightMatrices(
        strategy: ConflictResolutionStrategy,
        errors: MutableList<String>
    ): Pair<List<MatrixSyncDecision>, Boolean> {
        val decisions = mutableListOf<MatrixSyncDecision>()
        val localMap = neuralDao.getAllWeightMatrices().associateBy { it.matrixId }
        val remoteDocs = runCatching { cloud.listWeightMatricesOnce() }
            .onFailure { err ->
                errors.add("matrix_pull: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
            .getOrDefault(emptyList())
        val remoteMap = remoteDocs.associateBy { it.id }

        val allIds = (localMap.keys + remoteMap.keys).distinct()
        var weightsChangedLocally = false

        for (matrixId in allIds) {
            val local = localMap[matrixId]
            val remote = remoteMap[matrixId]
            val resolved = resolveWeightMatrixConflict(
                matrixId = matrixId,
                local = local,
                remote = remote,
                strategy = strategy
            )
            decisions.add(resolved.decision)

            when (resolved.decision.outcome) {
                MatrixResolutionOutcome.IN_SYNC,
                MatrixResolutionOutcome.SKIPPED_INVALID -> Unit

                MatrixResolutionOutcome.PUSHED_LOCAL,
                MatrixResolutionOutcome.RESOLVED_LOCAL_WIN -> {
                    val entityToPush = resolved.winningEntity ?: continue
                    runCatching {
                        cloud.upsertWeightMatrix(entityToCloudDoc(entityToPush))
                        neuralDao.upsertWeightMatrix(entityToPush.copy(syncedToCloud = true))
                    }.onFailure { err ->
                        errors.add("matrix_push[$matrixId]: ${err.localizedMessage ?: err.javaClass.simpleName}")
                    }
                }

                MatrixResolutionOutcome.PULLED_REMOTE,
                MatrixResolutionOutcome.RESOLVED_REMOTE_WIN -> {
                    val pulledEntity = resolved.winningEntity ?: continue
                    neuralDao.upsertWeightMatrix(pulledEntity.copy(syncedToCloud = true))
                    writeEntityToInstallerDisk(pulledEntity)
                    weightsChangedLocally = true
                }

                MatrixResolutionOutcome.MERGED_FEDAVG -> {
                    val mergedEntity = resolved.winningEntity ?: continue
                    neuralDao.upsertWeightMatrix(mergedEntity.copy(syncedToCloud = true))
                    writeEntityToInstallerDisk(mergedEntity)
                    weightsChangedLocally = true
                    runCatching {
                        cloud.upsertWeightMatrix(entityToCloudDoc(mergedEntity))
                    }.onFailure { err ->
                        errors.add("matrix_merge_push[$matrixId]: ${err.localizedMessage ?: err.javaClass.simpleName}")
                    }
                }
            }
        }

        return decisions to weightsChangedLocally
    }

    internal data class ResolvedMatrixResult(
        val decision: MatrixSyncDecision,
        val winningEntity: NeuralWeightMatrixEntity?
    )

    internal fun resolveWeightMatrixConflict(
        matrixId: String,
        local: NeuralWeightMatrixEntity?,
        remote: CloudWeightMatrixDoc?,
        strategy: ConflictResolutionStrategy
    ): ResolvedMatrixResult {
        if (local == null && remote == null) {
            return ResolvedMatrixResult(
                MatrixSyncDecision(matrixId, MatrixResolutionOutcome.SKIPPED_INVALID, 0L, 0L, 0L, 0f, 0f, 0f, 0L, "No matrices present"),
                null
            )
        }

        val remoteDecoded = remote?.let { decodeAndVerifyRemoteMatrix(it) }
        val localCrc = local?.let { effectiveChecksum(it) } ?: 0L
        val localValid = local != null && hasOnlyFiniteFloats(local.weightBlob) && hasOnlyFiniteFloats(local.biasOrTraceBlob)

        if (local != null && remote == null) {
            if (!localValid) {
                return ResolvedMatrixResult(
                    MatrixSyncDecision(matrixId, MatrixResolutionOutcome.SKIPPED_INVALID, local.epochsTrained, 0L, local.epochsTrained, local.lastLoss, 0f, local.lastLoss, local.revision, "Local matrix contains non-finite values"),
                    null
                )
            }
            val cleanLocal = local.copy(checksumCrc32 = localCrc)
            return ResolvedMatrixResult(
                MatrixSyncDecision(matrixId, MatrixResolutionOutcome.PUSHED_LOCAL, local.epochsTrained, 0L, local.epochsTrained, local.lastLoss, 0f, local.lastLoss, local.revision, "Uploaded local matrix to Firestore"),
                cleanLocal
            )
        }

        if (local == null && remote != null) {
            if (remoteDecoded == null) {
                return ResolvedMatrixResult(
                    MatrixSyncDecision(matrixId, MatrixResolutionOutcome.SKIPPED_INVALID, 0L, remote.epochsTrained, 0L, 0f, remote.lastLoss.toFloat(), 0f, remote.revision, "Rejected remote matrix due to CRC-32 / float corruption"),
                    null
                )
            }
            return ResolvedMatrixResult(
                MatrixSyncDecision(matrixId, MatrixResolutionOutcome.PULLED_REMOTE, 0L, remote.epochsTrained, remoteDecoded.epochsTrained, 0f, remote.lastLoss.toFloat(), remoteDecoded.lastLoss, remoteDecoded.revision, "Pulled verified remote matrix into Room"),
                remoteDecoded
            )
        }

        // Both local and remote exist
        val loc = local!!
        val remDoc = remote!!
        if (!localValid && remoteDecoded != null) {
            return ResolvedMatrixResult(
                MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_REMOTE_WIN, loc.epochsTrained, remDoc.epochsTrained, remoteDecoded.epochsTrained, loc.lastLoss, remDoc.lastLoss.toFloat(), remoteDecoded.lastLoss, remoteDecoded.revision, "Replaced invalid local matrix with verified remote checkpoint"),
                remoteDecoded
            )
        }
        if (localValid && remoteDecoded == null) {
            val cleanLocal = loc.copy(checksumCrc32 = localCrc, revision = maxOf(loc.revision, remDoc.revision) + 1L)
            return ResolvedMatrixResult(
                MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_LOCAL_WIN, loc.epochsTrained, remDoc.epochsTrained, loc.epochsTrained, loc.lastLoss, remDoc.lastLoss.toFloat(), loc.lastLoss, cleanLocal.revision, "Rejected corrupted remote matrix; preserved local checkpoint"),
                cleanLocal
            )
        }
        if (!localValid || remoteDecoded == null) {
            return ResolvedMatrixResult(
                MatrixSyncDecision(matrixId, MatrixResolutionOutcome.SKIPPED_INVALID, loc.epochsTrained, remDoc.epochsTrained, 0L, loc.lastLoss, remDoc.lastLoss.toFloat(), 0f, 0L, "Both local and remote matrices failed integrity check"),
                null
            )
        }

        // Check exact match
        if (localCrc == remoteDecoded.checksumCrc32 &&
            loc.epochsTrained == remoteDecoded.epochsTrained &&
            loc.totalUpdates == remoteDecoded.totalUpdates &&
            loc.revision == remoteDecoded.revision
        ) {
            return ResolvedMatrixResult(
                MatrixSyncDecision(matrixId, MatrixResolutionOutcome.IN_SYNC, loc.epochsTrained, remDoc.epochsTrained, loc.epochsTrained, loc.lastLoss, remDoc.lastLoss.toFloat(), loc.lastLoss, loc.revision, "Checksum and causal revision match"),
                null
            )
        }

        val compatibleShape = loc.rows == remoteDecoded.rows &&
            loc.cols == remoteDecoded.cols &&
            loc.weightBlob.size == remoteDecoded.weightBlob.size &&
            loc.biasOrTraceBlob.size == remoteDecoded.biasOrTraceBlob.size

        return when (strategy) {
            ConflictResolutionStrategy.LOCAL_WINS -> {
                val winner = loc.copy(
                    checksumCrc32 = localCrc,
                    revision = maxOf(loc.revision, remoteDecoded.revision) + 1L
                )
                ResolvedMatrixResult(
                    MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_LOCAL_WIN, loc.epochsTrained, remoteDecoded.epochsTrained, winner.epochsTrained, loc.lastLoss, remoteDecoded.lastLoss, winner.lastLoss, winner.revision, "Local wins conflict policy"),
                    winner
                )
            }

            ConflictResolutionStrategy.REMOTE_WINS -> {
                ResolvedMatrixResult(
                    MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_REMOTE_WIN, loc.epochsTrained, remoteDecoded.epochsTrained, remoteDecoded.epochsTrained, loc.lastLoss, remoteDecoded.lastLoss, remoteDecoded.lastLoss, remoteDecoded.revision, "Remote wins conflict policy"),
                    remoteDecoded
                )
            }

            ConflictResolutionStrategy.LAST_WRITE_WINS -> {
                if (loc.updatedAtMs >= remoteDecoded.updatedAtMs) {
                    val winner = loc.copy(
                        checksumCrc32 = localCrc,
                        revision = maxOf(loc.revision, remoteDecoded.revision) + 1L
                    )
                    ResolvedMatrixResult(
                        MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_LOCAL_WIN, loc.epochsTrained, remoteDecoded.epochsTrained, winner.epochsTrained, loc.lastLoss, remoteDecoded.lastLoss, winner.lastLoss, winner.revision, "Last-write-wins selected newer local timestamp"),
                        winner
                    )
                } else {
                    ResolvedMatrixResult(
                        MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_REMOTE_WIN, loc.epochsTrained, remoteDecoded.epochsTrained, remoteDecoded.epochsTrained, loc.lastLoss, remoteDecoded.lastLoss, remoteDecoded.lastLoss, remoteDecoded.revision, "Last-write-wins selected newer remote timestamp"),
                        remoteDecoded
                    )
                }
            }

            ConflictResolutionStrategy.HIGHER_EPOCH_WINS -> {
                if (isLocalStronger(loc, remoteDecoded)) {
                    val winner = loc.copy(
                        checksumCrc32 = localCrc,
                        revision = maxOf(loc.revision, remoteDecoded.revision) + 1L
                    )
                    ResolvedMatrixResult(
                        MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_LOCAL_WIN, loc.epochsTrained, remoteDecoded.epochsTrained, winner.epochsTrained, loc.lastLoss, remoteDecoded.lastLoss, winner.lastLoss, winner.revision, "Local outperformed remote (${loc.epochsTrained} vs ${remoteDecoded.epochsTrained} epochs)"),
                        winner
                    )
                } else {
                    ResolvedMatrixResult(
                        MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_REMOTE_WIN, loc.epochsTrained, remoteDecoded.epochsTrained, remoteDecoded.epochsTrained, loc.lastLoss, remoteDecoded.lastLoss, remoteDecoded.lastLoss, remoteDecoded.revision, "Remote outperformed local (${remoteDecoded.epochsTrained} vs ${loc.epochsTrained} epochs)"),
                        remoteDecoded
                    )
                }
            }

            ConflictResolutionStrategy.FEDERATED_AVG -> {
                val epochGap = abs(loc.epochsTrained - remoteDecoded.epochsTrained)
                if (!compatibleShape || epochGap >= LARGE_EPOCH_GAP_THRESHOLD) {
                    if (isLocalStronger(loc, remoteDecoded)) {
                        val winner = loc.copy(
                            checksumCrc32 = localCrc,
                            revision = maxOf(loc.revision, remoteDecoded.revision) + 1L
                        )
                        ResolvedMatrixResult(
                            MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_LOCAL_WIN, loc.epochsTrained, remoteDecoded.epochsTrained, winner.epochsTrained, loc.lastLoss, remoteDecoded.lastLoss, winner.lastLoss, winner.revision, "Epoch dominance picked local (${loc.epochsTrained} vs ${remoteDecoded.epochsTrained})"),
                            winner
                        )
                    } else {
                        ResolvedMatrixResult(
                            MatrixSyncDecision(matrixId, MatrixResolutionOutcome.RESOLVED_REMOTE_WIN, loc.epochsTrained, remoteDecoded.epochsTrained, remoteDecoded.epochsTrained, loc.lastLoss, remoteDecoded.lastLoss, remoteDecoded.lastLoss, remoteDecoded.revision, "Epoch dominance picked remote (${remoteDecoded.epochsTrained} vs ${loc.epochsTrained})"),
                            remoteDecoded
                        )
                    }
                } else {
                    val mergedEntity = performFedAvgMerge(loc, remoteDecoded)
                    ResolvedMatrixResult(
                        MatrixSyncDecision(
                            matrixId = matrixId,
                            outcome = MatrixResolutionOutcome.MERGED_FEDAVG,
                            localEpochs = loc.epochsTrained,
                            remoteEpochs = remoteDecoded.epochsTrained,
                            resolvedEpochs = mergedEntity.epochsTrained,
                            localLoss = loc.lastLoss,
                            remoteLoss = remoteDecoded.lastLoss,
                            resolvedLoss = mergedEntity.lastLoss,
                            resolvedRevision = mergedEntity.revision,
                            detail = "FedAvg merged weights (epochs=${mergedEntity.epochsTrained}, rev=${mergedEntity.revision}, loss=${"%.4f".format(Locale.US, mergedEntity.lastLoss)})"
                        ),
                        mergedEntity
                    )
                }
            }
        }
    }

    private fun isLocalStronger(
        local: NeuralWeightMatrixEntity,
        remote: NeuralWeightMatrixEntity
    ): Boolean {
        if (local.epochsTrained != remote.epochsTrained) {
            return local.epochsTrained > remote.epochsTrained
        }
        if (abs(local.lastLoss - remote.lastLoss) > 0.005f) {
            return local.lastLoss < remote.lastLoss
        }
        if (abs(local.accuracy - remote.accuracy) > 0.005f) {
            return local.accuracy > remote.accuracy
        }
        if (local.totalUpdates != remote.totalUpdates) {
            return local.totalUpdates >= remote.totalUpdates
        }
        return local.updatedAtMs >= remote.updatedAtMs
    }

    internal fun performFedAvgMerge(
        local: NeuralWeightMatrixEntity,
        remote: NeuralWeightMatrixEntity
    ): NeuralWeightMatrixEntity {
        val localW = NeuralStateRepository.bytesToFloats(local.weightBlob)
        val remoteW = NeuralStateRepository.bytesToFloats(remote.weightBlob)
        val localB = NeuralStateRepository.bytesToFloats(local.biasOrTraceBlob)
        val remoteB = NeuralStateRepository.bytesToFloats(remote.biasOrTraceBlob)

        val lUpd = local.totalUpdates.coerceAtLeast(1L).toFloat()
        val rUpd = remote.totalUpdates.coerceAtLeast(1L).toFloat()
        val updRatio = lUpd / (lUpd + rUpd)

        val lQual = 1f / (local.lastLoss.coerceAtLeast(0f) + 0.1f)
        val rQual = 1f / (remote.lastLoss.coerceAtLeast(0f) + 0.1f)
        val qualRatio = lQual / (lQual + rQual)

        // Blend weight biased toward more experienced and lower-loss weights
        val alpha = (0.55f * updRatio + 0.45f * qualRatio).coerceIn(0.25f, 0.75f)
        val beta = 1f - alpha

        val mergedW = FloatArray(localW.size) { i -> alpha * localW[i] + beta * remoteW[i] }
        val mergedB = FloatArray(localB.size) { i -> alpha * localB[i] + beta * remoteB[i] }

        val mergedWBlob = NeuralStateRepository.floatsToBytes(mergedW)
        val mergedBBlob = NeuralStateRepository.floatsToBytes(mergedB)
        val crc = NeuralStateRepository.computeCrc32(mergedWBlob, mergedBBlob)

        val mergedLoss = (alpha * local.lastLoss + beta * remote.lastLoss).coerceAtLeast(0f)
        val avgAcc = alpha * local.accuracy + beta * remote.accuracy
        val mergedAcc = (0.5f * maxOf(local.accuracy, remote.accuracy) + 0.5f * avgAcc).coerceIn(0f, 1f)

        return NeuralWeightMatrixEntity(
            matrixId = local.matrixId,
            modelVersion = local.modelVersion,
            rows = local.rows,
            cols = local.cols,
            formatVersion = maxOf(local.formatVersion, remote.formatVersion),
            weightBlob = mergedWBlob,
            biasOrTraceBlob = mergedBBlob,
            frobeniusNorm = NeuralStateRepository.frobeniusNorm(mergedW),
            epochsTrained = maxOf(local.epochsTrained, remote.epochsTrained),
            totalUpdates = maxOf(local.totalUpdates, remote.totalUpdates) + (minOf(local.totalUpdates, remote.totalUpdates) / 2L),
            lastLoss = mergedLoss,
            accuracy = mergedAcc,
            revision = maxOf(local.revision, remote.revision) + 1L,
            checksumCrc32 = crc,
            syncedToCloud = true,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    private fun entityToCloudDoc(entity: NeuralWeightMatrixEntity): CloudWeightMatrixDoc {
        val crc = effectiveChecksum(entity)
        return CloudWeightMatrixDoc(
            id = entity.matrixId,
            modelVersion = entity.modelVersion,
            rows = entity.rows,
            cols = entity.cols,
            formatVersion = entity.formatVersion,
            weightBlobBase64 = Base64.encodeToString(entity.weightBlob, Base64.NO_WRAP),
            biasOrTraceBlobBase64 = if (entity.biasOrTraceBlob.isEmpty()) "" else Base64.encodeToString(entity.biasOrTraceBlob, Base64.NO_WRAP),
            checksumCrc32 = crc,
            frobeniusNorm = entity.frobeniusNorm.toDouble(),
            epochsTrained = entity.epochsTrained,
            totalUpdates = entity.totalUpdates,
            lastLoss = entity.lastLoss.toDouble(),
            accuracy = entity.accuracy.toDouble(),
            revision = entity.revision.coerceAtLeast(1L),
            deviceId = deviceId,
            clientUpdatedAtMs = entity.updatedAtMs.coerceAtLeast(0L)
        )
    }

    private fun decodeAndVerifyRemoteMatrix(doc: CloudWeightMatrixDoc): NeuralWeightMatrixEntity? {
        return runCatching {
            val wBytes = Base64.decode(doc.weightBlobBase64, Base64.DEFAULT)
            val bBytes = if (doc.biasOrTraceBlobBase64.isBlank()) ByteArray(0)
            else Base64.decode(doc.biasOrTraceBlobBase64, Base64.DEFAULT)
            val computedCrc = NeuralStateRepository.computeCrc32(wBytes, bBytes)
            if (doc.checksumCrc32 != 0L && computedCrc != doc.checksumCrc32) {
                return@runCatching null
            }
            if (!hasOnlyFiniteFloats(wBytes) || !hasOnlyFiniteFloats(bBytes)) {
                return@runCatching null
            }
            val remoteTs = doc.clientUpdatedAtMs.takeIf { it > 0L }
                ?: doc.updatedAt?.toDate()?.time
                ?: System.currentTimeMillis()
            NeuralWeightMatrixEntity(
                matrixId = doc.id,
                modelVersion = doc.modelVersion,
                rows = doc.rows,
                cols = doc.cols,
                formatVersion = doc.formatVersion,
                weightBlob = wBytes,
                biasOrTraceBlob = bBytes,
                frobeniusNorm = doc.frobeniusNorm.toFloat(),
                epochsTrained = doc.epochsTrained,
                totalUpdates = doc.totalUpdates,
                lastLoss = doc.lastLoss.toFloat(),
                accuracy = doc.accuracy.toFloat(),
                revision = doc.revision.coerceAtLeast(1L),
                checksumCrc32 = computedCrc,
                syncedToCloud = true,
                updatedAtMs = remoteTs
            )
        }.getOrNull()
    }

    private fun writeEntityToInstallerDisk(entity: NeuralWeightMatrixEntity) {
        val targetInstaller = installer ?: return
        when (entity.matrixId) {
            NeuralStateRepository.MATRIX_EMBEDDINGS -> {
                val flat = NeuralStateRepository.bytesToFloats(entity.weightBlob)
                if (entity.rows > 0 && entity.cols > 0 && flat.size == entity.rows * entity.cols) {
                    val table = Array(entity.rows) { r ->
                        FloatArray(entity.cols).also { rowArr ->
                            System.arraycopy(flat, r * entity.cols, rowArr, 0, entity.cols)
                        }
                    }
                    SarahWeightStorage.writeEmbeddings(targetInstaller.embeddingsFile, table)
                }
            }

            NeuralStateRepository.MATRIX_MLP_CORE -> {
                val inputDim = entity.rows
                val hiddenDim = (entity.cols ushr 16) and 0xFFFF
                val outputDim = entity.cols and 0xFFFF
                val wCombined = NeuralStateRepository.bytesToFloats(entity.weightBlob)
                val bCombined = NeuralStateRepository.bytesToFloats(entity.biasOrTraceBlob)
                val w1Len = inputDim * hiddenDim
                val w2Len = hiddenDim * outputDim
                if (inputDim > 0 && hiddenDim > 0 && outputDim > 0 &&
                    wCombined.size == w1Len + w2Len &&
                    bCombined.size == hiddenDim + outputDim
                ) {
                    val mlp = SarahWeightStorage.MlpWeights(
                        inputDim = inputDim,
                        hiddenDim = hiddenDim,
                        outputDim = outputDim,
                        w1 = wCombined.copyOfRange(0, w1Len),
                        b1 = bCombined.copyOfRange(0, hiddenDim),
                        w2 = wCombined.copyOfRange(w1Len, w1Len + w2Len),
                        b2 = bCombined.copyOfRange(hiddenDim, hiddenDim + outputDim)
                    )
                    SarahWeightStorage.writeMlpWeights(targetInstaller.mlpFile, mlp)
                }
            }

            NeuralStateRepository.MATRIX_HEBBIAN -> {
                val latentDim = entity.rows
                val expertDim = entity.cols
                val wCombined = NeuralStateRepository.bytesToFloats(entity.weightBlob)
                val traceFloats = NeuralStateRepository.bytesToFloats(entity.biasOrTraceBlob)
                val latLen = latentDim * latentDim
                val bridgeLen = expertDim * latentDim
                if (latentDim > 0 && expertDim > 0 &&
                    wCombined.size == latLen + bridgeLen &&
                    traceFloats.size >= latentDim
                ) {
                    val preTrace = traceFloats.copyOfRange(0, latentDim)
                    val bcmThreshold = if (traceFloats.size >= latentDim * 2) {
                        traceFloats.copyOfRange(latentDim, latentDim * 2)
                    } else {
                        FloatArray(latentDim) { 0.15f }
                    }
                    val hebbian = SarahWeightStorage.HebbianMatrices(
                        latentDim = latentDim,
                        expertDim = expertDim,
                        wLatent = wCombined.copyOfRange(0, latLen),
                        wExpertBridge = wCombined.copyOfRange(latLen, latLen + bridgeLen),
                        preTrace = preTrace,
                        hebbianSteps = entity.totalUpdates,
                        bcmThreshold = bcmThreshold
                    )
                    SarahWeightStorage.writeHebbianMatrices(targetInstaller.hebbianFile, hebbian)
                }
            }
        }
    }

    private fun effectiveChecksum(entity: NeuralWeightMatrixEntity): Long {
        return if (entity.checksumCrc32 != 0L) entity.checksumCrc32
        else NeuralStateRepository.computeCrc32(entity.weightBlob, entity.biasOrTraceBlob)
    }

    private fun hasOnlyFiniteFloats(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return true
        if (bytes.size % 4 != 0) return false
        val floats = NeuralStateRepository.bytesToFloats(bytes)
        for (v in floats) {
            if (v.isNaN() || v.isInfinite()) return false
        }
        return true
    }

    private fun blendVectorCsvs(localCsv: String, remoteCsv: String, remoteWeight: Float): String {
        val localVals = localCsv.split(",").mapNotNull { it.toFloatOrNull() }
        val remoteVals = remoteCsv.split(",").mapNotNull { it.toFloatOrNull() }
        if (localVals.isEmpty()) return remoteCsv
        if (remoteVals.isEmpty() || localVals.size != remoteVals.size) {
            return if (remoteWeight >= 0.5f) remoteCsv else localCsv
        }
        val rw = remoteWeight.coerceIn(0.1f, 0.9f)
        val lw = 1f - rw
        val blended = FloatArray(localVals.size) { i -> lw * localVals[i] + rw * remoteVals[i] }
        return NeuralStateRepository.formatCsv(blended)
    }

    companion object {
        const val LARGE_EPOCH_GAP_THRESHOLD = 5L
    }
}
