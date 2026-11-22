package com.example.data.local

import com.example.ai.SarahModelConfig
import com.example.ai.SarahWeightStorage
import kotlinx.coroutines.flow.Flow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.CRC32
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Room Repository abstracting persistence for Sarah-Neural v1's learned weight matrices,
 * persistent activation states, and Hebbian memory nodes across app restarts.
 */
class NeuralStateRepository(
    private val dao: NeuralStateDao
) {

    fun observeWeightMatrices(): Flow<List<NeuralWeightMatrixEntity>> =
        dao.observeWeightMatrices()

    fun observeActivationState(stateKey: String = DEFAULT_STATE_KEY): Flow<NeuralActivationStateEntity?> =
        dao.observeActivationState(stateKey)

    fun observeHebbianNodes(): Flow<List<HebbianMemoryNodeEntity>> =
        dao.observeHebbianNodes()

    suspend fun getWeightMatricesSnapshot(): List<NeuralWeightMatrixEntity> =
        dao.getAllWeightMatrices()

    suspend fun getHebbianNodesSnapshot(): List<HebbianMemoryNodeEntity> =
        dao.getHebbianNodesSnapshot()

    suspend fun getAllHebbianNodesSnapshot(): List<HebbianMemoryNodeEntity> =
        dao.getAllHebbianNodesSnapshot()

    suspend fun deleteHebbianNodes(nodeIds: List<String>) {
        if (nodeIds.isEmpty()) return
        // Chunk in batches of 500 to stay well below SQLite bind-parameter limits
        nodeIds.chunked(500).forEach { batch ->
            dao.deleteHebbianNodesByIds(batch)
        }
    }

    suspend fun saveEmbeddings(embeddings: Array<FloatArray>, config: SarahModelConfig) {
        val buckets = embeddings.size
        val dim = embeddings.firstOrNull()?.size ?: 384
        val flat = FloatArray(buckets * dim)
        for (b in 0 until buckets) {
            System.arraycopy(embeddings[b], 0, flat, b * dim, dim)
        }
        val wBlob = floatsToBytes(flat)
        val prevRev = dao.getWeightMatrix(MATRIX_EMBEDDINGS)?.revision ?: 0L
        dao.upsertWeightMatrix(
            NeuralWeightMatrixEntity(
                matrixId = MATRIX_EMBEDDINGS,
                modelVersion = config.modelName,
                rows = buckets,
                cols = dim,
                formatVersion = 1,
                weightBlob = wBlob,
                biasOrTraceBlob = ByteArray(0),
                frobeniusNorm = frobeniusNorm(flat),
                epochsTrained = config.epochsTrained,
                totalUpdates = config.totalUpdates,
                lastLoss = config.lastTrainingLoss,
                accuracy = config.mlpTrainingAccuracy,
                revision = prevRev + 1L,
                checksumCrc32 = computeCrc32(wBlob, ByteArray(0)),
                syncedToCloud = false,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun loadEmbeddings(): Array<FloatArray>? {
        val entity = dao.getWeightMatrix(MATRIX_EMBEDDINGS) ?: return null
        val rows = entity.rows
        val cols = entity.cols
        if (rows <= 0 || cols <= 0) return null
        val flat = bytesToFloats(entity.weightBlob)
        if (flat.size != rows * cols) return null
        return Array(rows) { r ->
            FloatArray(cols).also { rowArr ->
                System.arraycopy(flat, r * cols, rowArr, 0, cols)
            }
        }
    }

    suspend fun saveMlpWeights(mlp: SarahWeightStorage.MlpWeights, config: SarahModelConfig) {
        val wCombined = FloatArray(mlp.w1.size + mlp.w2.size)
        System.arraycopy(mlp.w1, 0, wCombined, 0, mlp.w1.size)
        System.arraycopy(mlp.w2, 0, wCombined, mlp.w1.size, mlp.w2.size)

        val bCombined = FloatArray(mlp.b1.size + mlp.b2.size)
        System.arraycopy(mlp.b1, 0, bCombined, 0, mlp.b1.size)
        System.arraycopy(mlp.b2, 0, bCombined, mlp.b1.size, mlp.b2.size)

        val wBlob = floatsToBytes(wCombined)
        val bBlob = floatsToBytes(bCombined)
        val prevRev = dao.getWeightMatrix(MATRIX_MLP_CORE)?.revision ?: 0L

        dao.upsertWeightMatrix(
            NeuralWeightMatrixEntity(
                matrixId = MATRIX_MLP_CORE,
                modelVersion = config.modelName,
                rows = mlp.inputDim,
                cols = (mlp.hiddenDim shl 16) or (mlp.outputDim and 0xFFFF),
                formatVersion = 1,
                weightBlob = wBlob,
                biasOrTraceBlob = bBlob,
                frobeniusNorm = frobeniusNorm(wCombined),
                epochsTrained = config.epochsTrained,
                totalUpdates = config.totalUpdates,
                lastLoss = config.lastTrainingLoss,
                accuracy = config.mlpTrainingAccuracy,
                revision = prevRev + 1L,
                checksumCrc32 = computeCrc32(wBlob, bBlob),
                syncedToCloud = false,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun loadMlpWeights(): Pair<SarahWeightStorage.MlpWeights, NeuralWeightMatrixEntity>? {
        val entity = dao.getWeightMatrix(MATRIX_MLP_CORE) ?: return null
        val inputDim = entity.rows
        val hiddenDim = (entity.cols ushr 16) and 0xFFFF
        val outputDim = entity.cols and 0xFFFF
        if (inputDim <= 0 || hiddenDim <= 0 || outputDim <= 0) return null

        val wCombined = bytesToFloats(entity.weightBlob)
        val bCombined = bytesToFloats(entity.biasOrTraceBlob)
        val w1Len = inputDim * hiddenDim
        val w2Len = hiddenDim * outputDim
        if (wCombined.size != w1Len + w2Len || bCombined.size != hiddenDim + outputDim) return null

        val w1 = wCombined.copyOfRange(0, w1Len)
        val w2 = wCombined.copyOfRange(w1Len, w1Len + w2Len)
        val b1 = bCombined.copyOfRange(0, hiddenDim)
        val b2 = bCombined.copyOfRange(hiddenDim, hiddenDim + outputDim)

        return SarahWeightStorage.MlpWeights(
            inputDim = inputDim,
            hiddenDim = hiddenDim,
            outputDim = outputDim,
            w1 = w1,
            b1 = b1,
            w2 = w2,
            b2 = b2
        ) to entity
    }

    suspend fun saveHebbianMatrices(hebbian: SarahWeightStorage.HebbianMatrices, config: SarahModelConfig) {
        val wCombined = FloatArray(hebbian.wLatent.size + hebbian.wExpertBridge.size)
        System.arraycopy(hebbian.wLatent, 0, wCombined, 0, hebbian.wLatent.size)
        System.arraycopy(hebbian.wExpertBridge, 0, wCombined, hebbian.wLatent.size, hebbian.wExpertBridge.size)

        val bcm = if (hebbian.bcmThreshold.size == hebbian.latentDim) {
            hebbian.bcmThreshold
        } else {
            FloatArray(hebbian.latentDim) { 0.15f }
        }
        val traceAndBcm = FloatArray(hebbian.preTrace.size + bcm.size)
        System.arraycopy(hebbian.preTrace, 0, traceAndBcm, 0, hebbian.preTrace.size)
        System.arraycopy(bcm, 0, traceAndBcm, hebbian.preTrace.size, bcm.size)

        val wBlob = floatsToBytes(wCombined)
        val tBlob = floatsToBytes(traceAndBcm)
        val prevRev = dao.getWeightMatrix(MATRIX_HEBBIAN)?.revision ?: 0L

        dao.upsertWeightMatrix(
            NeuralWeightMatrixEntity(
                matrixId = MATRIX_HEBBIAN,
                modelVersion = config.modelName,
                rows = hebbian.latentDim,
                cols = hebbian.expertDim,
                formatVersion = 2,
                weightBlob = wBlob,
                biasOrTraceBlob = tBlob,
                frobeniusNorm = frobeniusNorm(wCombined),
                epochsTrained = config.epochsTrained,
                totalUpdates = hebbian.hebbianSteps,
                lastLoss = config.lastTrainingLoss,
                accuracy = config.mlpTrainingAccuracy,
                revision = prevRev + 1L,
                checksumCrc32 = computeCrc32(wBlob, tBlob),
                syncedToCloud = false,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun loadHebbianMatrices(): SarahWeightStorage.HebbianMatrices? {
        val entity = dao.getWeightMatrix(MATRIX_HEBBIAN) ?: return null
        val latentDim = entity.rows
        val expertDim = entity.cols
        if (latentDim <= 0 || expertDim <= 0) return null

        val wCombined = bytesToFloats(entity.weightBlob)
        val traceFloats = bytesToFloats(entity.biasOrTraceBlob)
        val latLen = latentDim * latentDim
        val bridgeLen = expertDim * latentDim
        if (wCombined.size != latLen + bridgeLen || traceFloats.size < latentDim) return null

        val preTrace = traceFloats.copyOfRange(0, latentDim)
        val bcmThreshold = if (traceFloats.size >= latentDim * 2) {
            traceFloats.copyOfRange(latentDim, latentDim * 2)
        } else {
            FloatArray(latentDim) { 0.15f }
        }

        return SarahWeightStorage.HebbianMatrices(
            latentDim = latentDim,
            expertDim = expertDim,
            wLatent = wCombined.copyOfRange(0, latLen),
            wExpertBridge = wCombined.copyOfRange(latLen, latLen + bridgeLen),
            preTrace = preTrace,
            hebbianSteps = entity.totalUpdates,
            bcmThreshold = bcmThreshold
        )
    }

    suspend fun saveActivationState(state: NeuralActivationStateEntity) {
        dao.upsertActivationState(state)
    }

    suspend fun loadActivationState(stateKey: String = DEFAULT_STATE_KEY): NeuralActivationStateEntity? {
        return dao.getActivationState(stateKey)
    }

    suspend fun recordHebbianNode(
        conceptLabel: String,
        domain: String,
        source: String,
        vector64: FloatArray,
        activationEnergy: Float,
        rewardDelta: Float = 0.25f
    ): HebbianMemoryNodeEntity {
        val cleanLabel = conceptLabel.trim().take(72).ifBlank { "general_concept" }
        val normalizedKey = cleanLabel.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(48)
            .ifBlank { "node_${abs(cleanLabel.hashCode())}" }
        val nodeId = "hebb_${domain.lowercase(Locale.US)}_$normalizedKey"

        val existing = dao.getHebbianNode(nodeId)
        val now = System.currentTimeMillis()
        val csv = formatCsv(vector64)

        val updated = if (existing == null) {
            HebbianMemoryNodeEntity(
                nodeId = nodeId,
                conceptLabel = cleanLabel,
                domain = domain,
                source = source,
                vector64Csv = csv,
                activationEnergy = activationEnergy.coerceIn(0f, 5f),
                synapticWeight = (0.45f + rewardDelta * 0.2f).coerceIn(0.05f, 2.0f),
                firingCount = 1L,
                cumulativeReward = rewardDelta,
                syncedToCloud = false,
                createdAtMs = now,
                lastFiredAtMs = now
            )
        } else {
            val blendedVec = blendCsvVectors(existing.vector64Csv, vector64, alpha = 0.25f)
            HebbianMemoryNodeEntity(
                nodeId = existing.nodeId,
                conceptLabel = existing.conceptLabel,
                domain = domain,
                source = source,
                vector64Csv = formatCsv(blendedVec),
                activationEnergy = (0.7f * existing.activationEnergy + 0.3f * activationEnergy).coerceIn(0f, 5f),
                synapticWeight = (existing.synapticWeight + rewardDelta * 0.12f).coerceIn(0.05f, 2.5f),
                firingCount = existing.firingCount + 1L,
                cumulativeReward = existing.cumulativeReward + rewardDelta,
                syncedToCloud = false,
                createdAtMs = existing.createdAtMs,
                lastFiredAtMs = now
            )
        }
        dao.upsertHebbianNode(updated)
        return updated
    }

    suspend fun resetAllNeuralState() {
        dao.clearWeightMatrices()
        dao.clearActivationStates()
        dao.clearHebbianNodes()
    }

    private fun blendCsvVectors(existingCsv: String, incoming: FloatArray, alpha: Float): FloatArray {
        val parsed = existingCsv.split(",").mapNotNull { it.toFloatOrNull() }
        if (parsed.size != incoming.size) return incoming
        return FloatArray(incoming.size) { i ->
            (1f - alpha) * parsed[i] + alpha * incoming[i]
        }
    }

    companion object {
        const val DEFAULT_STATE_KEY = "active_session"
        const val MATRIX_EMBEDDINGS = "semantic_embeddings"
        const val MATRIX_MLP_CORE = "mlp_core"
        const val MATRIX_HEBBIAN = "hebbian_plasticity"

        fun floatsToBytes(values: FloatArray): ByteArray {
            val buffer = ByteBuffer.allocate(values.size * 4).order(ByteOrder.BIG_ENDIAN)
            for (v in values) buffer.putFloat(v)
            return buffer.array()
        }

        fun bytesToFloats(bytes: ByteArray): FloatArray {
            if (bytes.size % 4 != 0) return FloatArray(0)
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            return FloatArray(bytes.size / 4) { buffer.getFloat() }
        }

        fun formatCsv(vec: FloatArray): String {
            return vec.joinToString(",") { "%.4f".format(Locale.US, it) }
        }

        fun parseCsv(csv: String, expectedSize: Int): FloatArray? {
            if (csv.isBlank()) return null
            val list = csv.split(",").mapNotNull { it.toFloatOrNull() }
            return if (list.size == expectedSize) list.toFloatArray() else null
        }

        fun frobeniusNorm(values: FloatArray): Float {
            var sumSq = 0.0
            for (v in values) sumSq += (v * v)
            return sqrt(sumSq).toFloat()
        }

        fun computeCrc32(weightBlob: ByteArray, biasOrTraceBlob: ByteArray): Long {
            val crc = CRC32()
            crc.update(weightBlob)
            crc.update(biasOrTraceBlob)
            return crc.value
        }
    }
}
