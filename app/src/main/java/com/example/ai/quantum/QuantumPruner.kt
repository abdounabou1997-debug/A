package com.example.ai.quantum

import androidx.room.withTransaction
import com.example.ai.SarahWeightStorage
import com.example.data.local.SarahDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Memory-efficient compressed sparse representation (CSR-style) of a pruned weight vector.
 * Stores only non-zero weights and their indices, reducing footprint when sparsity > 50%.
 */
data class SparseWeightVector(
    val originalLength: Int,
    val indices: IntArray,
    val values: FloatArray
) {
    val nonZeroCount: Int get() = values.size

    val denseByteFootprint: Int get() = originalLength * Float.SIZE_BYTES

    val sparseByteFootprint: Int
        get() = (indices.size * Int.SIZE_BYTES) + (values.size * Float.SIZE_BYTES)

    val effectiveBytesSaved: Int
        get() = (denseByteFootprint - sparseByteFootprint).coerceAtLeast(0)

    val compressionRatio: Float
        get() = if (denseByteFootprint > 0) {
            sparseByteFootprint.toFloat() / denseByteFootprint.toFloat()
        } else {
            1f
        }

    fun toDense(): FloatArray {
        val dense = FloatArray(originalLength)
        for (i in indices.indices) {
            val idx = indices[i]
            if (idx in 0 until originalLength) {
                dense[idx] = values[i]
            }
        }
        return dense
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SparseWeightVector) return false
        return originalLength == other.originalLength &&
            indices.contentEquals(other.indices) &&
            values.contentEquals(other.values)
    }

    override fun hashCode(): Int {
        var result = originalLength
        result = 31 * result + indices.contentHashCode()
        result = 31 * result + values.contentHashCode()
        return result
    }
}

data class QuantumPruneReport(
    val matrixId: String,
    val totalWeights: Int,
    val weightsPruned: Int,
    val weightsRetained: Int,
    val mutatedCount: Int,
    val superpositionIndexBefore: Double,
    val superpositionIndexAfter: Double,
    val frobeniusNormAfter: Float,
    val wroteModelFile: Boolean = false,
    val denseBytes: Long = totalWeights.toLong() * Float.SIZE_BYTES,
    val sparseBytes: Long = weightsRetained.toLong() * (Float.SIZE_BYTES + Int.SIZE_BYTES),
    val estimatedBytesSaved: Long = (totalWeights.toLong() * Float.SIZE_BYTES -
        weightsRetained.toLong() * (Float.SIZE_BYTES + Int.SIZE_BYTES)).coerceAtLeast(0L)
) {
    val sparsityRatio: Float
        get() = if (totalWeights > 0) weightsPruned.toFloat() / totalWeights.toFloat() else 0f

    val memoryEfficiencyGainPercent: Float
        get() = if (denseBytes > 0L) {
            (estimatedBytesSaved.toFloat() / denseBytes.toFloat()) * 100f
        } else {
            0f
        }
}

/**
 * Quantum-Inspired Evolutionary Algorithm (QIEA) Weight Pruner for Sarah-Neural.
 *
 * Encodes weight vector elements as a population of [QubitState]s, evolves them through
 * Quantum Rotation Gates `θ = π * (1 - p_random)` and low-probability phase mutations,
 * dynamically prunes sub-threshold weights (`α² <= effectiveThreshold`) to improve
 * memory efficiency, and commits results atomically to Room and `filesDir/sarah_model/`.
 */
class QuantumPruner(
    private val db: SarahDatabase? = null,
    private val modelDir: File? = null
) {
    private val _lastPruneReport = MutableStateFlow<QuantumPruneReport?>(null)
    val lastPruneReport: StateFlow<QuantumPruneReport?> = _lastPruneReport.asStateFlow()

    /**
     * Pure in-memory QIEA pruning pass on a FloatArray weight vector.
     * Supports dynamic threshold adaptation via [memoryPressure] (`0.0..1.0`) so higher RAM pressure
     * prunes more aggressively. Guaranteed free of NaN or Infinity values.
     */
    fun pruneWeights(
        weights: FloatArray,
        threshold: Double = DEFAULT_THRESHOLD,
        mutationRate: Double = DEFAULT_MUTATION_RATE,
        random: Random = Random.Default,
        memoryPressure: Double = 0.0
    ): Pair<FloatArray, QuantumPruneReport> {
        if (weights.isEmpty()) {
            return weights to QuantumPruneReport(
                matrixId = "inline",
                totalWeights = 0,
                weightsPruned = 0,
                weightsRetained = 0,
                mutatedCount = 0,
                superpositionIndexBefore = 0.0,
                superpositionIndexAfter = 0.0,
                frobeniusNormAfter = 0f
            )
        }

        val effectiveThreshold = (threshold + memoryPressure.coerceIn(0.0, 1.0) * 0.25)
            .coerceIn(0.05, 0.85)
        val initialQubits = weights.map { QubitState.fromWeight(it) }
        val siBefore = QubitState.computeSuperpositionIndex(initialQubits)

        val pruned = FloatArray(weights.size)
        val evolvedQubits = ArrayList<QubitState>(weights.size)
        var prunedCount = 0
        var mutatedCount = 0
        var normSq = 0.0

        for (i in weights.indices) {
            val original = if (weights[i].isFinite()) weights[i] else 0f
            // Quantum Rotation Gate: θ = π * (1 - p_random), damped by weight magnitude
            val pRandom = random.nextDouble()
            val magnitude = abs(original.toDouble()).coerceIn(0.0, 1.0)
            val theta = (PI * (1.0 - pRandom)) * (0.18 * (1.0 - magnitude))
            var q = initialQubits[i].rotate(theta)

            // Low-probability quantum phase mutation to escape local minima
            if (random.nextDouble() < mutationRate) {
                q = mutate(q, random)
                mutatedCount++
            }
            evolvedQubits.add(q)

            if (q.probabilityZero > effectiveThreshold && abs(original) > MIN_ABS_WEIGHT) {
                val scaled = (original.toDouble() * (0.85 + 0.15 * q.probabilityZero)).toFloat()
                val safeVal = if (scaled.isFinite()) scaled else 0f
                pruned[i] = safeVal
                normSq += safeVal.toDouble() * safeVal.toDouble()
            } else {
                pruned[i] = 0f
                prunedCount++
            }
        }

        val siAfter = QubitState.computeSuperpositionIndex(evolvedQubits)
        val frob = sqrt(normSq).toFloat().let { if (it.isFinite()) it else 0f }
        val retainedCount = weights.size - prunedCount
        val denseBytes = weights.size.toLong() * Float.SIZE_BYTES
        val sparseBytes = retainedCount.toLong() * (Float.SIZE_BYTES + Int.SIZE_BYTES)

        val report = QuantumPruneReport(
            matrixId = "inline",
            totalWeights = weights.size,
            weightsPruned = prunedCount,
            weightsRetained = retainedCount,
            mutatedCount = mutatedCount,
            superpositionIndexBefore = siBefore,
            superpositionIndexAfter = siAfter,
            frobeniusNormAfter = frob,
            denseBytes = denseBytes,
            sparseBytes = sparseBytes,
            estimatedBytesSaved = (denseBytes - sparseBytes).coerceAtLeast(0L)
        )
        _lastPruneReport.value = report
        return pruned to report
    }

    /**
     * Prunes a weight vector via QIEA and compacts the surviving weights into a
     * memory-efficient [SparseWeightVector].
     */
    fun pruneWeightVector(
        weights: FloatArray,
        threshold: Double = DEFAULT_THRESHOLD,
        mutationRate: Double = DEFAULT_MUTATION_RATE,
        memoryPressure: Double = 0.0,
        random: Random = Random.Default
    ): Pair<SparseWeightVector, QuantumPruneReport> {
        val (prunedDense, report) = pruneWeights(
            weights = weights,
            threshold = threshold,
            mutationRate = mutationRate,
            random = random,
            memoryPressure = memoryPressure
        )
        val nonZeroIndices = IntArray(report.weightsRetained)
        val nonZeroValues = FloatArray(report.weightsRetained)
        var cursor = 0
        for (i in prunedDense.indices) {
            val v = prunedDense[i]
            if (v != 0f && cursor < nonZeroValues.size) {
                nonZeroIndices[cursor] = i
                nonZeroValues[cursor] = v
                cursor++
            }
        }
        val sparse = SparseWeightVector(
            originalLength = weights.size,
            indices = nonZeroIndices.copyOf(cursor),
            values = nonZeroValues.copyOf(cursor)
        )
        return sparse to report
    }

    /**
     * Dynamically prunes Sarah-Neural's in-memory MLP weight vectors (`w1`, `w2`) in-place
     * using QIEA rotation gates and probabilistic mutation.
     */
    fun pruneMlpWeights(
        mlp: SarahWeightStorage.MlpWeights,
        threshold: Double = DEFAULT_THRESHOLD,
        mutationRate: Double = DEFAULT_MUTATION_RATE,
        memoryPressure: Double = 0.0,
        random: Random = Random.Default
    ): QuantumPruneReport {
        val (prunedW1, r1) = pruneWeights(mlp.w1, threshold, mutationRate, random, memoryPressure)
        val (prunedW2, r2) = pruneWeights(mlp.w2, threshold, mutationRate, random, memoryPressure)
        prunedW1.copyInto(mlp.w1)
        prunedW2.copyInto(mlp.w2)

        val total = r1.totalWeights + r2.totalWeights
        val pruned = r1.weightsPruned + r2.weightsPruned
        val retained = r1.weightsRetained + r2.weightsRetained
        val denseBytes = total.toLong() * Float.SIZE_BYTES
        val sparseBytes = retained.toLong() * (Float.SIZE_BYTES + Int.SIZE_BYTES)
        val combined = QuantumPruneReport(
            matrixId = "mlp_core",
            totalWeights = total,
            weightsPruned = pruned,
            weightsRetained = retained,
            mutatedCount = r1.mutatedCount + r2.mutatedCount,
            superpositionIndexBefore = (r1.superpositionIndexBefore + r2.superpositionIndexBefore) / 2.0,
            superpositionIndexAfter = (r1.superpositionIndexAfter + r2.superpositionIndexAfter) / 2.0,
            frobeniusNormAfter = sqrt(
                r1.frobeniusNormAfter * r1.frobeniusNormAfter +
                    r2.frobeniusNormAfter * r2.frobeniusNormAfter
            ),
            denseBytes = denseBytes,
            sparseBytes = sparseBytes,
            estimatedBytesSaved = (denseBytes - sparseBytes).coerceAtLeast(0L)
        )
        _lastPruneReport.value = combined
        return combined
    }

    /**
     * Dynamically prunes Sarah-Neural's Hebbian plasticity matrices (`wLatent`, `wExpertBridge`) in-place.
     */
    fun pruneHebbianMatrices(
        hebbian: SarahWeightStorage.HebbianMatrices,
        threshold: Double = DEFAULT_THRESHOLD,
        mutationRate: Double = DEFAULT_MUTATION_RATE,
        memoryPressure: Double = 0.0,
        random: Random = Random.Default
    ): QuantumPruneReport {
        val (prunedLatent, r1) = pruneWeights(hebbian.wLatent, threshold, mutationRate, random, memoryPressure)
        val (prunedBridge, r2) = pruneWeights(hebbian.wExpertBridge, threshold, mutationRate, random, memoryPressure)
        prunedLatent.copyInto(hebbian.wLatent)
        prunedBridge.copyInto(hebbian.wExpertBridge)

        val total = r1.totalWeights + r2.totalWeights
        val pruned = r1.weightsPruned + r2.weightsPruned
        val retained = r1.weightsRetained + r2.weightsRetained
        val denseBytes = total.toLong() * Float.SIZE_BYTES
        val sparseBytes = retained.toLong() * (Float.SIZE_BYTES + Int.SIZE_BYTES)
        val combined = QuantumPruneReport(
            matrixId = "hebbian_plasticity",
            totalWeights = total,
            weightsPruned = pruned,
            weightsRetained = retained,
            mutatedCount = r1.mutatedCount + r2.mutatedCount,
            superpositionIndexBefore = (r1.superpositionIndexBefore + r2.superpositionIndexBefore) / 2.0,
            superpositionIndexAfter = (r1.superpositionIndexAfter + r2.superpositionIndexAfter) / 2.0,
            frobeniusNormAfter = sqrt(
                r1.frobeniusNormAfter * r1.frobeniusNormAfter +
                    r2.frobeniusNormAfter * r2.frobeniusNormAfter
            ),
            denseBytes = denseBytes,
            sparseBytes = sparseBytes,
            estimatedBytesSaved = (denseBytes - sparseBytes).coerceAtLeast(0L)
        )
        _lastPruneReport.value = combined
        return combined
    }

    /**
     * Applies a random quantum phase shift mutation to a single [QubitState].
     */
    fun mutate(qubit: QubitState, random: Random = Random.Default): QubitState {
        val phaseShift = (random.nextDouble() * 2.0 - 1.0) * (PI / 6.0)
        return qubit.rotate(phaseShift)
    }

    /**
     * Atomically prunes a persisted Room [NeuralWeightMatrixEntity] inside a Room transaction
     * and writes the pruned float buffer back to `filesDir/sarah_model/sarah_qiea_<matrixId>.bin`.
     */
    suspend fun prunePersistedMatrix(
        matrixId: String = "mlp_core",
        threshold: Double = DEFAULT_THRESHOLD,
        mutationRate: Double = DEFAULT_MUTATION_RATE,
        random: Random = Random.Default,
        memoryPressure: Double = 0.0
    ): QuantumPruneReport? {
        val database = db ?: return null
        var finalReport: QuantumPruneReport? = null

        database.withTransaction {
            val entity = database.neuralStateDao().getWeightMatrix(matrixId) ?: return@withTransaction
            val floatCount = entity.weightBlob.size / 4
            if (floatCount <= 0) return@withTransaction

            val buf = ByteBuffer.wrap(entity.weightBlob).order(ByteOrder.LITTLE_ENDIAN)
            val weights = FloatArray(floatCount) { buf.float }
            val (prunedWeights, rawReport) = pruneWeights(
                weights = weights,
                threshold = threshold,
                mutationRate = mutationRate,
                random = random,
                memoryPressure = memoryPressure
            )

            val outBuf = ByteBuffer.allocate(prunedWeights.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            prunedWeights.forEach { outBuf.putFloat(it) }
            val outBytes = outBuf.array()

            val updatedEntity = entity.copy(
                weightBlob = outBytes,
                frobeniusNorm = rawReport.frobeniusNormAfter,
                revision = entity.revision + 1L,
                syncedToCloud = false,
                updatedAtMs = System.currentTimeMillis()
            )
            database.neuralStateDao().upsertWeightMatrix(updatedEntity)

            var wroteFile = false
            modelDir?.let { dir ->
                runCatching {
                    if (!dir.exists()) dir.mkdirs()
                    File(dir, "sarah_qiea_${matrixId}.bin").writeBytes(outBytes)
                    wroteFile = true
                }
            }

            finalReport = rawReport.copy(
                matrixId = matrixId,
                wroteModelFile = wroteFile
            )
        }

        finalReport?.let { _lastPruneReport.value = it }
        return finalReport
    }

    /**
     * Dynamically prunes all persisted Sarah-Neural weight matrices and optionally evicts
     * decohered qubits from [qubitManager].
     */
    suspend fun pruneAllSarahModelMatrices(
        threshold: Double = DEFAULT_THRESHOLD,
        mutationRate: Double = DEFAULT_MUTATION_RATE,
        qubitManager: QubitManager? = null,
        random: Random = Random.Default,
        memoryPressure: Double = 0.0
    ): List<QuantumPruneReport> {
        val reports = mutableListOf<QuantumPruneReport>()
        for (matrixId in listOf("mlp_core", "hebbian_plasticity", "semantic_embeddings")) {
            prunePersistedMatrix(
                matrixId = matrixId,
                threshold = threshold,
                mutationRate = mutationRate,
                random = random,
                memoryPressure = memoryPressure
            )?.let { reports.add(it) }
        }
        qubitManager?.pruneDecoheredNodes(minProbabilityZero = threshold * 0.25)
        return reports
    }

    companion object {
        const val DEFAULT_THRESHOLD: Double = 0.22
        const val DEFAULT_MUTATION_RATE: Double = 0.04
        const val MIN_ABS_WEIGHT: Float = 1e-4f
    }
}
