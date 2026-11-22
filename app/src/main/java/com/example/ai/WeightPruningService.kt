package com.example.ai

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.security.SarahCryptoManager
import com.example.core.security.SarahPreferences
import com.example.data.local.AuditLogEntity
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.LearningNoticeEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ln1p
import kotlin.math.sqrt

/**
 * Automated periodic WorkManager + Room pruning service that identifies and removes near-zero
 * activation nodes (`hebbian_memory_nodes`) and compacts sub-epsilon neural matrix/activation
 * bloat to optimize inference latency and SQLite storage footprint.
 */
class WeightPruningService(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val userId = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?: inputData.getString(KEY_USER_ID)?.takeIf { it.isNotBlank() }
            ?: "local_operator"

        val prefs = SarahPreferences(applicationContext)
        val settings = prefs.settingsFlow.first()
        val forceManual = inputData.getBoolean(KEY_FORCE_MANUAL, false)
        if (!forceManual && !settings.allowBackgroundEvolution) {
            return Result.success()
        }

        val db = SarahDatabase.getInstance(applicationContext)
        val installer = SarahModelInstaller(applicationContext)
        val neuralRepo = NeuralStateRepository(db.neuralStateDao())

        return runCatching {
            executePruningPass(
                context = applicationContext,
                userId = userId,
                db = db,
                installer = installer,
                neuralRepository = neuralRepo,
                prefs = prefs
            )
            Result.success()
        }.getOrElse { err ->
            _statusFlow.value = _statusFlow.value.copy(
                phase = PruningPhase.FAILED,
                statusMessage = "Weight pruning failed: ${err.localizedMessage ?: "Unknown error"}",
                lastRunAtMs = System.currentTimeMillis()
            )
            Result.retry()
        }
    }

    enum class PruningPhase {
        IDLE,
        PRUNING,
        COMPLETED,
        FAILED
    }

    data class PruningConfig(
        val activationThreshold: Float = 0.08f,
        val minSynapticWeight: Float = 0.12f,
        val vectorNormThreshold: Float = 0.04f,
        val weightZeroEpsilon: Float = 1e-4f,
        val maxRetainedNodes: Int = 220
    )

    data class PruningStatus(
        val phase: PruningPhase = PruningPhase.IDLE,
        val lastRunAtMs: Long = 0L,
        val nodesInspected: Int = 0,
        val nodesPruned: Int = 0,
        val nodesRemaining: Int = 0,
        val cumulativeNodesPruned: Int = 0,
        val weightsZeroed: Int = 0,
        val reclaimedBytes: Long = 0L,
        val sparsityRatio: Float = 0f,
        val durationMs: Long = 0L,
        val statusMessage: String = "Standby — periodic Room & weight pruning scheduled"
    )

    data class PruningReport(
        val nodesInspected: Int,
        val nodesPruned: Int,
        val nodesRemaining: Int,
        val prunedNodeIds: List<String>,
        val weightsZeroed: Int,
        val totalWeightsAnalyzed: Int,
        val sparsityRatio: Float,
        val reclaimedBytes: Long,
        val durationMs: Long,
        val summaryMessage: String
    )

    companion object {
        private const val PERIODIC_WORK_NAME = "sarah_periodic_weight_pruning"
        const val KEY_USER_ID = "key_user_id"
        const val KEY_FORCE_MANUAL = "key_force_manual"

        private val _statusFlow = MutableStateFlow(PruningStatus())
        val statusFlow: StateFlow<PruningStatus> = _statusFlow.asStateFlow()

        fun schedulePeriodic(context: Context, repeatIntervalHours: Long = 12L) {
            val request = PeriodicWorkRequestBuilder<WeightPruningService>(
                repeatIntervalHours.coerceAtLeast(1L),
                TimeUnit.HOURS
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun runImmediate(context: Context) {
            val request = OneTimeWorkRequestBuilder<WeightPruningService>().build()
            WorkManager.getInstance(context.applicationContext).enqueue(request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(PERIODIC_WORK_NAME)
        }

        suspend fun executePruningPass(
            context: Context,
            userId: String,
            db: SarahDatabase = SarahDatabase.getInstance(context),
            installer: SarahModelInstaller = SarahModelInstaller(context),
            neuralRepository: NeuralStateRepository = NeuralStateRepository(db.neuralStateDao()),
            prefs: SarahPreferences = SarahPreferences(context),
            neuralEngine: SarahNeuralEngine? = null,
            config: PruningConfig = PruningConfig()
        ): PruningReport {
            val startMs = System.currentTimeMillis()
            _statusFlow.value = _statusFlow.value.copy(
                phase = PruningPhase.PRUNING,
                statusMessage = "Scanning Room activation nodes & neural matrices for near-zero bloat..."
            )

            // Ensure binary model artifacts exist before reading/pruning matrices
            if (!installer.mlpFile.exists() || !installer.hebbianFile.exists()) {
                installer.installOrRepair()
            }

            // 1. Identify near-zero activation nodes in Room (`hebbian_memory_nodes`)
            val allNodes = neuralRepository.getAllHebbianNodesSnapshot()
            val nearZeroNodes = mutableListOf<HebbianMemoryNodeEntity>()
            val healthyNodes = mutableListOf<HebbianMemoryNodeEntity>()

            for (node in allNodes) {
                if (isNearZeroActivationNode(node, config)) {
                    nearZeroNodes.add(node)
                } else {
                    healthyNodes.add(node)
                }
            }

            // Trim low-utility tail if healthy nodes exceed retention capacity
            if (healthyNodes.size > config.maxRetainedNodes) {
                val sortedHealthy = healthyNodes.sortedByDescending { node ->
                    abs(node.activationEnergy) * abs(node.synapticWeight) *
                        (1f + ln1p(node.firingCount.toDouble()).toFloat())
                }
                val overflow = sortedHealthy.drop(config.maxRetainedNodes)
                nearZeroNodes.addAll(overflow)
            }

            val prunedIds = nearZeroNodes.map { it.nodeId }.distinct()
            var reclaimedBytes = nearZeroNodes.sumOf { estimateNodeStorageBytes(it) }

            if (prunedIds.isNotEmpty()) {
                neuralRepository.deleteHebbianNodes(prunedIds)
            }

            // 2. Compact near-zero sub-epsilon activations inside Room NeuralActivationStateEntity
            val activationState = neuralRepository.loadActivationState()
            if (activationState != null) {
                val compactedRelu = compactActivationCsv(activationState.hiddenReLuCsv, config.weightZeroEpsilon)
                val compactedHebb = compactActivationCsv(activationState.hebbianConceptCsv, config.weightZeroEpsilon)
                val compactedTrace = compactActivationCsv(activationState.eligibilityTraceCsv, config.weightZeroEpsilon)
                val bytesSavedInAct = (
                    (activationState.hiddenReLuCsv.length - compactedRelu.length) +
                        (activationState.hebbianConceptCsv.length - compactedHebb.length) +
                        (activationState.eligibilityTraceCsv.length - compactedTrace.length)
                    ).coerceAtLeast(0).toLong()
                if (bytesSavedInAct > 0L) {
                    reclaimedBytes += bytesSavedInAct
                    neuralRepository.saveActivationState(
                        activationState.copy(
                            hiddenReLuCsv = compactedRelu,
                            hebbianConceptCsv = compactedHebb,
                            eligibilityTraceCsv = compactedTrace,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            }

            // 3. Dynamically prune MLP & Hebbian weight vectors using QuantumPruner (QIEA rotation gates + probabilistic mutation)
            val modelConfig = installer.readConfig()
            val mlpWeights = installer.readMlpWeights()
            val hebbianMatrices = installer.readHebbianMatrices()
            val quantumPruner = com.example.ai.quantum.QuantumPruner(
                db = db,
                modelDir = java.io.File(context.filesDir, "sarah_model")
            )

            val mlpReport = quantumPruner.pruneMlpWeights(
                mlp = mlpWeights,
                threshold = com.example.ai.quantum.QuantumPruner.DEFAULT_THRESHOLD
            )
            val hebbReport = quantumPruner.pruneHebbianMatrices(
                hebbian = hebbianMatrices,
                threshold = com.example.ai.quantum.QuantumPruner.DEFAULT_THRESHOLD
            )

            val weightsZeroed = mlpReport.weightsPruned + hebbReport.weightsPruned
            val totalWeightsAnalyzed = mlpReport.totalWeights + hebbReport.totalWeights
            val totalZeroWeightsAfter = countZeros(mlpWeights.w1) + countZeros(mlpWeights.w2) +
                countZeros(hebbianMatrices.wLatent) + countZeros(hebbianMatrices.wExpertBridge)
            val sparsityRatio = if (totalWeightsAnalyzed > 0) {
                totalZeroWeightsAfter.toFloat() / totalWeightsAnalyzed.toFloat()
            } else {
                0f
            }

            if (mlpReport.weightsPruned > 0) {
                installer.writeMlpWeights(mlpWeights)
                neuralRepository.saveMlpWeights(mlpWeights, modelConfig)
            }
            if (hebbReport.weightsPruned > 0) {
                installer.writeHebbianMatrices(hebbianMatrices)
                neuralRepository.saveHebbianMatrices(hebbianMatrices, modelConfig)
            }

            if (neuralEngine != null && (weightsZeroed > 0 || prunedIds.isNotEmpty())) {
                runCatching { neuralEngine.ensureInitialized(forceWarmup = false) }
            }

            val nodesRemaining = (allNodes.size - prunedIds.size).coerceAtLeast(0)
            val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val summary = "WeightPruningService pruned ${prunedIds.size}/${allNodes.size} near-zero activation nodes " +
                "(reclaimed ${reclaimedBytes} B in Room, $nodesRemaining retained, $weightsZeroed sub-epsilon weights zeroed, " +
                "sparsity=${"%.2f".format(Locale.US, sparsityRatio * 100f)}%) in ${durationMs}ms."

            // Record immutable audit trail & notice when storage was compacted
            val settings = prefs.settingsFlow.first()
            val now = System.currentTimeMillis()
            val hash = SarahCryptoManager.computeChainedAuditHash(
                prevHash = settings.lastAuditHash,
                action = "WEIGHT_PRUNING_PASS",
                pipeline = "LOCAL",
                detail = summary,
                timestampMs = now
            )
            prefs.updateLastAuditHash(hash)
            db.opsDao().insertAuditLog(
                AuditLogEntity(
                    userId = userId,
                    action = "WEIGHT_PRUNING_PASS",
                    pipeline = "LOCAL",
                    detail = summary,
                    status = "SUCCESS",
                    latencyMs = durationMs,
                    integrityHash = hash,
                    syncedToCloud = false,
                    createdAtMs = now
                )
            )
            if (prunedIds.isNotEmpty() || weightsZeroed > 0) {
                db.opsDao().insertNotice(
                    LearningNoticeEntity(
                        userId = userId,
                        title = "Weight Pruning Optimization Complete",
                        summary = summary,
                        metricDelta = "-${prunedIds.size} nodes • -${reclaimedBytes} B"
                    )
                )
            }

            val cumulativePruned = prefs.recordPruningStats(prunedIds.size, reclaimedBytes)

            _statusFlow.value = PruningStatus(
                phase = PruningPhase.COMPLETED,
                lastRunAtMs = now,
                nodesInspected = allNodes.size,
                nodesPruned = prunedIds.size,
                nodesRemaining = nodesRemaining,
                cumulativeNodesPruned = cumulativePruned,
                weightsZeroed = weightsZeroed,
                reclaimedBytes = reclaimedBytes,
                sparsityRatio = sparsityRatio,
                durationMs = durationMs,
                statusMessage = summary
            )

            BatteryUsageService.activeOrNull()?.recordNeuralWorkload(
                category = NeuralWorkloadCategory.BACKGROUND,
                durationMs = durationMs,
                operationsCount = allNodes.size.coerceAtLeast(1),
                intensity = 0.85f
            )

            NeuralLogStream.shared.emit(
                type = SynapticEventType.PRUNING,
                expertLabel = "WeightPruningService",
                conceptLabel = "Pruned ${prunedIds.size}/${allNodes.size} near-zero nodes",
                activeNeurons = nodesRemaining,
                totalNeurons = allNodes.size.coerceAtLeast(1),
                confidence = (1f - sparsityRatio).coerceIn(0f, 1f),
                synapticEnergy = sparsityRatio,
                deltaMetric = reclaimedBytes.toFloat(),
                latencyMs = durationMs,
                detail = "Retained $nodesRemaining • Reclaimed ${reclaimedBytes} B • Zeroed $weightsZeroed weights (${"%.1f".format(Locale.US, sparsityRatio * 100f)}% sparse)"
            )

            return PruningReport(
                nodesInspected = allNodes.size,
                nodesPruned = prunedIds.size,
                nodesRemaining = nodesRemaining,
                prunedNodeIds = prunedIds,
                weightsZeroed = weightsZeroed,
                totalWeightsAnalyzed = totalWeightsAnalyzed,
                sparsityRatio = sparsityRatio,
                reclaimedBytes = reclaimedBytes,
                durationMs = durationMs,
                summaryMessage = summary
            )
        }

        fun isNearZeroCandidate(
            node: HebbianMemoryNodeEntity,
            config: PruningConfig = PruningConfig()
        ): Boolean = isNearZeroActivationNode(node, config)

        internal fun isNearZeroActivationNode(
            node: HebbianMemoryNodeEntity,
            config: PruningConfig = PruningConfig()
        ): Boolean {
            if (!node.activationEnergy.isFinite() || !node.synapticWeight.isFinite()) return true
            if (abs(node.activationEnergy) < config.activationThreshold) return true
            if (abs(node.synapticWeight) < config.minSynapticWeight) return true
            val vectorNorm = computeCsvNorm(node.vector64Csv)
            return vectorNorm < config.vectorNormThreshold
        }

        internal fun computeCsvNorm(csv: String): Float {
            if (csv.isBlank()) return 0f
            var sumSq = 0.0
            var count = 0
            for (token in csv.split(",")) {
                val v = token.trim().toFloatOrNull() ?: continue
                if (v.isFinite()) {
                    sumSq += v * v
                    count++
                }
            }
            return if (count == 0) 0f else sqrt(sumSq).toFloat()
        }

        private fun estimateNodeStorageBytes(node: HebbianMemoryNodeEntity): Long {
            val payloadBytes = node.nodeId.toByteArray(Charsets.UTF_8).size +
                node.conceptLabel.toByteArray(Charsets.UTF_8).size +
                node.domain.toByteArray(Charsets.UTF_8).size +
                node.source.toByteArray(Charsets.UTF_8).size +
                node.vector64Csv.toByteArray(Charsets.UTF_8).size
            // Account for fixed SQLite columns & B-tree row header overhead (~64 bytes)
            return payloadBytes + 64L
        }

        private fun compactActivationCsv(csv: String, epsilon: Float): String {
            if (csv.isBlank()) return csv
            return csv.split(",").joinToString(",") { token ->
                val v = token.trim().toFloatOrNull()
                if (v == null || !v.isFinite() || abs(v) < epsilon) "0" else token.trim()
            }
        }

        private fun pruneFloatArray(values: FloatArray, epsilon: Float): Int {
            var zeroed = 0
            for (i in values.indices) {
                val v = values[i]
                if (!v.isFinite() || (v != 0f && abs(v) < epsilon)) {
                    values[i] = 0f
                    zeroed++
                }
            }
            return zeroed
        }

        private fun countZeros(values: FloatArray): Int {
            var count = 0
            for (v in values) {
                if (v == 0f) count++
            }
            return count
        }
    }
}
