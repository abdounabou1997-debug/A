package com.example.ai

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Binary weight-matrix persistence layer for Sarah-Neural v1.
 * All matrices are stored locally inside app-private storage (filesDir/sarah_model/)
 * using magic-byte + version headers, CRC-32 integrity checksums, and atomic temp-file swaps.
 */
object SarahWeightStorage {

    private const val MAGIC_HEADER = 0x53415248 // "SARH"
    private const val FORMAT_VERSION_V1 = 1
    private const val FORMAT_VERSION_V2 = 2

    data class MlpWeights(
        val inputDim: Int,
        val hiddenDim: Int,
        val outputDim: Int,
        val w1: FloatArray,
        val b1: FloatArray,
        val w2: FloatArray,
        val b2: FloatArray
    )

    data class HebbianMatrices(
        val latentDim: Int,
        val expertDim: Int,
        val wLatent: FloatArray,       // latentDim * latentDim (Oja + BCM concept plasticity)
        val wExpertBridge: FloatArray, // expertDim * latentDim (3-factor reward-modulated LTP/LTD)
        val preTrace: FloatArray,      // latentDim exponential presynaptic eligibility trace
        val hebbianSteps: Long,
        val bcmThreshold: FloatArray = FloatArray(latentDim) { 0.15f }
    )

    fun createInitialEmbeddings(
        buckets: Int = 256,
        dim: Int = 384,
        seed: Long = 42077L
    ): Array<FloatArray> {
        val rng = Random(seed)
        val scale = (1.0 / sqrt(dim.toDouble())).toFloat()
        return Array(buckets) {
            FloatArray(dim) { ((rng.nextFloat() * 2f) - 1f) * scale }
        }
    }

    fun createInitialMlp(
        inputDim: Int = 384,
        hiddenDim: Int = 64,
        outputDim: Int = 8,
        seed: Long = 91337L
    ): MlpWeights {
        val rng = Random(seed)
        val w1Scale = sqrt(2.0 / inputDim).toFloat()
        val w2Scale = sqrt(2.0 / hiddenDim).toFloat()
        return MlpWeights(
            inputDim = inputDim,
            hiddenDim = hiddenDim,
            outputDim = outputDim,
            w1 = FloatArray(inputDim * hiddenDim) { ((rng.nextFloat() * 2f) - 1f) * w1Scale },
            b1 = FloatArray(hiddenDim) { 0.01f },
            w2 = FloatArray(hiddenDim * outputDim) { ((rng.nextFloat() * 2f) - 1f) * w2Scale },
            b2 = FloatArray(outputDim) { 0f }
        )
    }

    fun createInitialHebbian(
        latentDim: Int = 64,
        expertDim: Int = 8,
        seed: Long = 77319L
    ): HebbianMatrices {
        val rng = Random(seed)
        val wLatent = FloatArray(latentDim * latentDim)
        for (i in 0 until latentDim) {
            for (j in 0 until latentDim) {
                wLatent[i * latentDim + j] = if (i == j) {
                    0.55f
                } else {
                    ((rng.nextFloat() * 2f) - 1f) * 0.04f
                }
            }
        }
        val bridgeScale = (0.08f / sqrt(latentDim.toFloat()))
        val wBridge = FloatArray(expertDim * latentDim) {
            ((rng.nextFloat() * 2f) - 1f) * bridgeScale
        }
        return HebbianMatrices(
            latentDim = latentDim,
            expertDim = expertDim,
            wLatent = wLatent,
            wExpertBridge = wBridge,
            preTrace = FloatArray(latentDim) { 0f },
            hebbianSteps = 0L,
            bcmThreshold = FloatArray(latentDim) { 0.15f }
        )
    }

    fun writeEmbeddings(file: File, embeddings: Array<FloatArray>) {
        val buckets = embeddings.size
        val dim = embeddings.firstOrNull()?.size ?: 384
        writeAtomicWithCrc(file) { out ->
            out.writeInt(MAGIC_HEADER)
            out.writeInt(FORMAT_VERSION_V2)
            out.writeInt(buckets)
            out.writeInt(dim)
            for (b in 0 until buckets) {
                val row = embeddings[b]
                for (d in 0 until dim) {
                    out.writeFloat(sanitizeFloat(row[d]))
                }
            }
        }
    }

    fun readEmbeddings(file: File): Array<FloatArray> {
        return runCatching {
            val payload = verifyAndStripCrcIfPresent(file)
            DataInputStream(payload.inputStream()).use { input ->
                val firstInt = input.readInt()
                val buckets: Int
                val dim: Int
                if (firstInt == MAGIC_HEADER) {
                    input.readInt() // format version
                    buckets = input.readInt()
                    dim = input.readInt()
                } else {
                    buckets = firstInt
                    dim = input.readInt()
                }
                if (buckets !in 1..4096 || dim !in 1..4096) error("Invalid embedding shape")
                Array(buckets) {
                    FloatArray(dim) { sanitizeFloat(input.readFloat()) }
                }
            }
        }.getOrElse {
            createInitialEmbeddings()
        }
    }

    fun writeMlpWeights(file: File, weights: MlpWeights) {
        writeAtomicWithCrc(file) { out ->
            out.writeInt(MAGIC_HEADER)
            out.writeInt(FORMAT_VERSION_V2)
            out.writeInt(weights.inputDim)
            out.writeInt(weights.hiddenDim)
            out.writeInt(weights.outputDim)
            weights.w1.forEach { out.writeFloat(sanitizeFloat(it)) }
            weights.b1.forEach { out.writeFloat(sanitizeFloat(it)) }
            weights.w2.forEach { out.writeFloat(sanitizeFloat(it)) }
            weights.b2.forEach { out.writeFloat(sanitizeFloat(it)) }
        }
    }

    fun readMlpWeights(file: File): MlpWeights {
        return runCatching {
            val payload = verifyAndStripCrcIfPresent(file)
            DataInputStream(payload.inputStream()).use { input ->
                val firstInt = input.readInt()
                val inputDim: Int
                val hiddenDim: Int
                val outputDim: Int
                if (firstInt == MAGIC_HEADER) {
                    input.readInt() // format version
                    inputDim = input.readInt()
                    hiddenDim = input.readInt()
                    outputDim = input.readInt()
                } else {
                    inputDim = firstInt
                    hiddenDim = input.readInt()
                    outputDim = input.readInt()
                }
                if (inputDim !in 1..4096 || hiddenDim !in 1..1024 || outputDim !in 1..128) {
                    error("Invalid MLP dimensions")
                }
                val w1 = FloatArray(inputDim * hiddenDim) { sanitizeFloat(input.readFloat()) }
                val b1 = FloatArray(hiddenDim) { sanitizeFloat(input.readFloat()) }
                val w2 = FloatArray(hiddenDim * outputDim) { sanitizeFloat(input.readFloat()) }
                val b2 = FloatArray(outputDim) { sanitizeFloat(input.readFloat()) }
                MlpWeights(inputDim, hiddenDim, outputDim, w1, b1, w2, b2)
            }
        }.getOrElse {
            createInitialMlp()
        }
    }

    fun writeHebbianMatrices(file: File, matrices: HebbianMatrices) {
        writeAtomicWithCrc(file) { out ->
            out.writeInt(MAGIC_HEADER)
            out.writeInt(FORMAT_VERSION_V2)
            out.writeInt(matrices.latentDim)
            out.writeInt(matrices.expertDim)
            out.writeLong(matrices.hebbianSteps)
            matrices.wLatent.forEach { out.writeFloat(sanitizeFloat(it)) }
            matrices.wExpertBridge.forEach { out.writeFloat(sanitizeFloat(it)) }
            matrices.preTrace.forEach { out.writeFloat(sanitizeFloat(it)) }
            matrices.bcmThreshold.forEach { out.writeFloat(sanitizeFloat(it, fallback = 0.15f)) }
        }
    }

    fun readHebbianMatrices(file: File): HebbianMatrices {
        return runCatching {
            val payload = verifyAndStripCrcIfPresent(file)
            DataInputStream(payload.inputStream()).use { input ->
                val magic = input.readInt()
                if (magic != MAGIC_HEADER) error("Invalid Hebbian matrix header")
                val version = input.readInt()
                val latentDim = input.readInt()
                val expertDim = input.readInt()
                if (latentDim !in 1..1024 || expertDim !in 1..128) error("Invalid Hebbian dimensions")
                val steps = input.readLong()
                val wLatent = FloatArray(latentDim * latentDim) { sanitizeFloat(input.readFloat()) }
                val wBridge = FloatArray(expertDim * latentDim) { sanitizeFloat(input.readFloat()) }
                val preTrace = FloatArray(latentDim) { sanitizeFloat(input.readFloat()) }
                val bcmThreshold = if (version >= FORMAT_VERSION_V2) {
                    FloatArray(latentDim) { sanitizeFloat(input.readFloat(), fallback = 0.15f) }
                } else {
                    FloatArray(latentDim) { 0.15f }
                }
                HebbianMatrices(
                    latentDim = latentDim,
                    expertDim = expertDim,
                    wLatent = wLatent,
                    wExpertBridge = wBridge,
                    preTrace = preTrace,
                    hebbianSteps = steps,
                    bcmThreshold = bcmThreshold
                )
            }
        }.getOrElse {
            createInitialHebbian()
        }
    }

    fun verifyFileIntegrity(file: File): Boolean {
        if (!file.exists() || file.length() < 16L) return false
        return runCatching {
            verifyAndStripCrcIfPresent(file)
            true
        }.getOrDefault(false)
    }

    private fun verifyAndStripCrcIfPresent(file: File): ByteArray {
        val raw = BufferedInputStream(file.inputStream()).use { it.readBytes() }
        if (raw.size < 8) error("Corrupt weight file: too small")
        val header = DataInputStream(raw.inputStream())
        val magic = header.readInt()
        val version = header.readInt()
        if (magic == MAGIC_HEADER && version >= FORMAT_VERSION_V2) {
            if (raw.size < 16) error("Truncated v2 weight file")
            val payloadLen = raw.size - 8
            val crcStream = DataInputStream(raw.copyOfRange(payloadLen, raw.size).inputStream())
            val storedCrc = crcStream.readLong()
            val crc32 = CRC32().apply { update(raw, 0, payloadLen) }
            if (crc32.value != storedCrc) {
                error("CRC-32 mismatch in ${file.name}")
            }
            return raw.copyOfRange(0, payloadLen)
        }
        // FORMAT_VERSION_V1 or legacy file without trailing CRC-32
        return raw
    }

    private fun sanitizeFloat(value: Float, fallback: Float = 0f): Float {
        return if (value.isNaN() || value.isInfinite()) fallback else value
    }

    private inline fun writeAtomicWithCrc(targetFile: File, block: (DataOutputStream) -> Unit) {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            block(out)
            out.flush()
        }
        val payload = baos.toByteArray()
        val crc = CRC32().apply { update(payload) }.value

        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        DataOutputStream(BufferedOutputStream(FileOutputStream(tmpFile))).use { out ->
            out.write(payload)
            out.writeLong(crc)
            out.flush()
        }
        if (targetFile.exists() && !targetFile.delete()) {
            tmpFile.copyTo(targetFile, overwrite = true)
            tmpFile.delete()
        } else if (!tmpFile.renameTo(targetFile)) {
            tmpFile.copyTo(targetFile, overwrite = true)
            tmpFile.delete()
        }
    }
}
