package com.example.ai

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class NeuralSnapshotSummary(
    val snapshotId: String,
    val label: String,
    val fileName: String,
    val absolutePath: String,
    val createdAtMs: Long,
    val sizeBytes: Long,
    val matrixCount: Int,
    val hebbianNodeCount: Int,
    val memoryCount: Int,
    val kgTripleCount: Int,
    val ngramCount: Int,
    val sha256Short: String
)

/**
 * Captures and exports complete, version-control-friendly JSON snapshots of Sarah-Neural v1's
 * memory state (weight matrices, activation state, Hebbian plasticity nodes, episodic memories,
 * knowledge graph triples, and Markov N-gram transitions).
 *
 * Uses app-private storage for instant local snapshots and Android Storage Access Framework (SAF)
 * [Uri] output streams for zero-permission external file backup.
 */
class NeuralSnapshotManager(
    private val context: Context,
    private val db: SarahDatabase,
    private val neuralRepository: NeuralStateRepository,
    private val neuralEngine: SarahNeuralEngine,
    private val installer: SarahModelInstaller
) {
    val snapshotsDir: File
        get() = File(context.filesDir, SNAPSHOT_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    suspend fun buildSnapshotJson(
        userId: String,
        label: String = ""
    ): Pair<String, NeuralSnapshotSummary> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val snapshotId = UUID.randomUUID().toString()
        val cleanLabel = label.trim().take(48).ifBlank { "Manual Checkpoint" }
        val config = runCatching { installer.readConfig() }.getOrElse { SarahModelConfig() }
        val matrices = neuralRepository.getWeightMatricesSnapshot()
        val activation = neuralRepository.loadActivationState()
        val hebbianNodes = neuralRepository.getAllHebbianNodesSnapshot()
        val memories = db.memoryDao().getMemoriesSnapshot(userId)
        val (triples, ngrams) = neuralEngine.exportLearnedAssociations()

        val payloadObj = JSONObject().apply {
            put("modelConfig", JSONObject().apply {
                put("modelName", config.modelName)
                put("epochsTrained", config.epochsTrained)
                put("totalUpdates", config.totalUpdates)
                put("lastTrainingLoss", config.lastTrainingLoss.toDouble())
                put("mlpTrainingAccuracy", config.mlpTrainingAccuracy.toDouble())
                put("hebbianUpdates", config.hebbianUpdates)
                put("synapticFrobeniusNorm", config.synapticFrobeniusNorm.toDouble())
                put("learningRate", config.learningRate.toDouble())
            })

            put("weightMatrices", JSONArray().apply {
                matrices.forEach { m ->
                    put(JSONObject().apply {
                        put("matrixId", m.matrixId)
                        put("modelVersion", m.modelVersion)
                        put("rows", m.rows)
                        put("cols", m.cols)
                        put("formatVersion", m.formatVersion)
                        put("frobeniusNorm", m.frobeniusNorm.toDouble())
                        put("epochsTrained", m.epochsTrained)
                        put("totalUpdates", m.totalUpdates)
                        put("lastLoss", m.lastLoss.toDouble())
                        put("accuracy", m.accuracy.toDouble())
                        put("revision", m.revision)
                        put("checksumCrc32", m.checksumCrc32)
                        put("updatedAtMs", m.updatedAtMs)
                        put("weightBlobBase64", Base64.encodeToString(m.weightBlob, Base64.NO_WRAP))
                        put("biasOrTraceBlobBase64", Base64.encodeToString(m.biasOrTraceBlob, Base64.NO_WRAP))
                    })
                }
            })

            if (activation != null) {
                put("activationState", JSONObject().apply {
                    put("stateKey", activation.stateKey)
                    put("lastQuery", activation.lastQuery)
                    put("activeExpertIndex", activation.activeExpertIndex)
                    put("activeExpertLabel", activation.activeExpertLabel)
                    put("confidence", activation.confidence.toDouble())
                    put("hiddenReLuCsv", activation.hiddenReLuCsv)
                    put("hebbianConceptCsv", activation.hebbianConceptCsv)
                    put("expertProbsCsv", activation.expertProbsCsv)
                    put("eligibilityTraceCsv", activation.eligibilityTraceCsv)
                    put("synapticEnergy", activation.synapticEnergy.toDouble())
                    put("epochsTrained", activation.epochsTrained)
                    put("hebbianSteps", activation.hebbianSteps)
                    put("updatedAtMs", activation.updatedAtMs)
                })
            }

            put("hebbianNodes", JSONArray().apply {
                hebbianNodes.forEach { n ->
                    put(JSONObject().apply {
                        put("nodeId", n.nodeId)
                        put("conceptLabel", n.conceptLabel)
                        put("domain", n.domain)
                        put("source", n.source)
                        put("vector64Csv", n.vector64Csv)
                        put("activationEnergy", n.activationEnergy.toDouble())
                        put("synapticWeight", n.synapticWeight.toDouble())
                        put("firingCount", n.firingCount)
                        put("cumulativeReward", n.cumulativeReward.toDouble())
                        put("createdAtMs", n.createdAtMs)
                        put("lastFiredAtMs", n.lastFiredAtMs)
                    })
                }
            })

            put("episodicMemories", JSONArray().apply {
                memories.forEach { mem ->
                    put(JSONObject().apply {
                        put("id", mem.id)
                        put("content", mem.content)
                        put("source", mem.source)
                        put("tagsCsv", mem.tagsCsv)
                        put("vectorCsv", mem.vectorCsv)
                        put("importance", mem.importance)
                        put("createdAtMs", mem.createdAtMs)
                    })
                }
            })

            put("knowledgeGraph", JSONArray().apply {
                triples.forEach { t ->
                    put(JSONObject().apply {
                        put("subject", t.subject)
                        put("predicate", t.predicate)
                        put("object", t.obj)
                        put("weight", t.weight.toDouble())
                        put("source", t.source)
                    })
                }
            })

            put("ngramTransitions", JSONObject().apply {
                ngrams.forEach { (bigram, nextMap) ->
                    put(bigram, JSONObject().apply {
                        nextMap.forEach { (word, count) -> put(word, count) }
                    })
                }
            })
        }

        val sha256Hex = sha256(payloadObj.toString())
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val envelope = JSONObject().apply {
            put("schema", SCHEMA_ID)
            put("formatVersion", FORMAT_VERSION)
            put("snapshotId", snapshotId)
            put("label", cleanLabel)
            put("createdAtMs", now)
            put("createdAtIso", isoFormatter.format(Date(now)))
            put("sha256", sha256Hex)
            put("counts", JSONObject().apply {
                put("matrices", matrices.size)
                put("hebbianNodes", hebbianNodes.size)
                put("memories", memories.size)
                put("knowledgeTriples", triples.size)
                put("ngramStates", ngrams.size)
            })
            put("payload", payloadObj)
        }

        val jsonText = envelope.toString(2)
        val fileName = suggestedFileName(cleanLabel, now)
        val summary = NeuralSnapshotSummary(
            snapshotId = snapshotId,
            label = cleanLabel,
            fileName = fileName,
            absolutePath = File(snapshotsDir, fileName).absolutePath,
            createdAtMs = now,
            sizeBytes = jsonText.toByteArray(Charsets.UTF_8).size.toLong(),
            matrixCount = matrices.size,
            hebbianNodeCount = hebbianNodes.size,
            memoryCount = memories.size,
            kgTripleCount = triples.size,
            ngramCount = ngrams.size,
            sha256Short = sha256Hex.take(12)
        )
        jsonText to summary
    }

    suspend fun saveLocalSnapshot(
        userId: String,
        label: String = ""
    ): NeuralSnapshotSummary = withContext(Dispatchers.IO) {
        val (jsonText, summary) = buildSnapshotJson(userId, label)
        val targetFile = File(snapshotsDir, summary.fileName)
        targetFile.writeText(jsonText, Charsets.UTF_8)
        val written = summary.copy(
            absolutePath = targetFile.absolutePath,
            sizeBytes = targetFile.length()
        )
        emitSnapshotTelemetry(written, destination = "local")
        written
    }

    suspend fun exportSnapshotToUri(
        userId: String,
        uri: Uri,
        label: String = ""
    ): Result<NeuralSnapshotSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val (jsonText, summary) = buildSnapshotJson(userId, label)
            val stream = context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Unable to open destination file stream for export.")
            stream.use { out ->
                exportJsonToStream(jsonText, out)
            }
            val exported = summary.copy(absolutePath = uri.toString())
            emitSnapshotTelemetry(exported, destination = "saf_export")
            exported
        }
    }

    fun exportJsonToStream(jsonText: String, outputStream: OutputStream) {
        outputStream.write(jsonText.toByteArray(Charsets.UTF_8))
        outputStream.flush()
    }

    suspend fun listLocalSnapshots(): List<NeuralSnapshotSummary> = withContext(Dispatchers.IO) {
        val files = snapshotsDir.listFiles { file ->
            file.isFile && file.name.endsWith(".json", ignoreCase = true)
        } ?: return@withContext emptyList()

        files.mapNotNull { file ->
            runCatching {
                val obj = JSONObject(file.readText(Charsets.UTF_8))
                val counts = obj.optJSONObject("counts")
                NeuralSnapshotSummary(
                    snapshotId = obj.optString("snapshotId", file.nameWithoutExtension),
                    label = obj.optString("label", file.nameWithoutExtension),
                    fileName = file.name,
                    absolutePath = file.absolutePath,
                    createdAtMs = obj.optLong("createdAtMs", file.lastModified()),
                    sizeBytes = file.length(),
                    matrixCount = counts?.optInt("matrices", 0) ?: 0,
                    hebbianNodeCount = counts?.optInt("hebbianNodes", 0) ?: 0,
                    memoryCount = counts?.optInt("memories", 0) ?: 0,
                    kgTripleCount = counts?.optInt("knowledgeTriples", 0) ?: 0,
                    ngramCount = counts?.optInt("ngramStates", 0) ?: 0,
                    sha256Short = obj.optString("sha256", "").take(12)
                )
            }.getOrNull()
        }.sortedByDescending { it.createdAtMs }
    }

    suspend fun deleteLocalSnapshot(fileName: String): Boolean = withContext(Dispatchers.IO) {
        val safeName = File(fileName).name
        val target = File(snapshotsDir, safeName)
        target.exists() && target.delete()
    }

    private fun emitSnapshotTelemetry(summary: NeuralSnapshotSummary, destination: String) {
        NeuralLogStream.shared.emit(
            type = SynapticEventType.SYSTEM,
            expertLabel = "SnapshotManager",
            conceptLabel = "${summary.label} (${destination})",
            activeNeurons = summary.hebbianNodeCount,
            totalNeurons = (summary.hebbianNodeCount + summary.matrixCount).coerceAtLeast(1),
            confidence = 1.0f,
            synapticEnergy = summary.sizeBytes / 1024f,
            latencyMs = 1L,
            detail = "${summary.fileName} • ${summary.sizeBytes / 1024} KB • sha256:${summary.sha256Short}"
        )
    }

    companion object {
        const val SCHEMA_ID = "sarah-neural-v1-snapshot"
        const val FORMAT_VERSION = 1
        private const val SNAPSHOT_DIR_NAME = "sarah_snapshots"

        fun suggestedFileName(label: String = "", timestampMs: Long = System.currentTimeMillis()): String {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(timestampMs))
            val slug = label.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
                .take(24)
            return if (slug.isBlank()) {
                "sarah-neural-$stamp.json"
            } else {
                "sarah-neural-$slug-$stamp.json"
            }
        }

        private fun sha256(content: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(content.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(Locale.US, it) }
        }
    }
}
