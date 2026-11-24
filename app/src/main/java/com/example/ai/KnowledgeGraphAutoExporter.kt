package com.example.ai

import android.content.Context
import android.net.Uri
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class KnowledgeGraphBackupState(
    val autoSyncEnabled: Boolean = true,
    val isExporting: Boolean = false,
    val lastExportedAtMs: Long = 0L,
    val lastExportPath: String = "",
    val lastExportBytes: Long = 0L,
    val lastChecksumSha256: String = "",
    val nodeCount: Int = 0,
    val edgeCount: Int = 0,
    val tripleCount: Int = 0,
    val syncedExportCount: Int = 0,
    val lastError: String? = null
)

/**
 * Automatic synchronized exporter that serializes Sarah's live KnowledgeGraph state
 * (linked Room memories, Hebbian concept nodes, relational edges, and learned triples)
 * to local device storage as an atomic JSON backup file.
 *
 * Uses zero-permission app-private storage (`filesDir/knowledge_graph_backups/`) for
 * continuous automatic sync, and supports user-chosen local destinations via Android SAF.
 */
class KnowledgeGraphAutoExporter(private val context: Context) {

    private val _state = MutableStateFlow(KnowledgeGraphBackupState())
    val state: StateFlow<KnowledgeGraphBackupState> = _state.asStateFlow()

    val backupDirectory: File
        get() = File(context.filesDir, BACKUP_DIR_NAME).apply { mkdirs() }

    val latestBackupFile: File
        get() = File(backupDirectory, LATEST_BACKUP_FILENAME)

    fun setAutoSyncEnabled(enabled: Boolean) {
        _state.update { it.copy(autoSyncEnabled = enabled) }
    }

    /**
     * Builds a deterministic JSON representation of Sarah's current KnowledgeGraph along with
     * a SHA-256 content digest for change detection and backup integrity verification.
     */
    fun buildBackupPayload(
        memories: List<MemoryChunkEntity>,
        hebbianNodes: List<HebbianMemoryNodeEntity>,
        triples: List<KnowledgeTriple>,
        exportedAtMs: Long = System.currentTimeMillis()
    ): Pair<String, BackupMetrics> {
        val graph = RoomKnowledgeGraphLinker.build(
            memories = memories,
            hebbianNodes = hebbianNodes,
            triples = triples,
            filter = KnowledgeGraphFilter.ALL,
            maxNodes = 120
        )

        val nodesArray = JSONArray().apply {
            graph.nodes.forEach { node ->
                put(
                    JSONObject().apply {
                        put("id", node.id)
                        put("label", node.label)
                        put("kind", node.kind.name)
                        put("source", node.source)
                        put("weight", node.weight.toDouble())
                        put("isWebResearch", node.isWebResearch)
                        put("isCameraVision", node.isCameraVision)
                        put("degree", node.degree)
                        put("detail", node.detail)
                        if (node.metadata.isNotEmpty()) {
                            put("metadata", JSONObject(node.metadata))
                        }
                    }
                )
            }
        }

        val edgesArray = JSONArray().apply {
            graph.edges.forEach { edge ->
                put(
                    JSONObject().apply {
                        put("sourceId", edge.sourceId)
                        put("targetId", edge.targetId)
                        put("relation", edge.relation)
                        put("weight", edge.weight.toDouble())
                        put("isWebResearch", edge.isWebResearch)
                        put("isCameraVision", edge.isCameraVision)
                    }
                )
            }
        }

        val triplesArray = JSONArray().apply {
            triples.forEach { t ->
                put(
                    JSONObject().apply {
                        put("subject", t.subject)
                        put("predicate", t.predicate)
                        put("object", t.obj)
                        put("source", t.source)
                        put("weight", t.weight.toDouble())
                        if (t.updatedAtMs > 0L) {
                            put("updatedAtMs", t.updatedAtMs)
                        }
                        if (t.metadata.isNotEmpty()) {
                            put("metadata", JSONObject(t.metadata))
                        }
                    }
                )
            }
        }

        // Canonical digest over graph content (independent of timestamp) for deduplicated auto-sync
        val canonicalContent = "${nodesArray}|${edgesArray}|${triplesArray}"
        val checksum = sha256Hex(canonicalContent)

        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val root = JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("engine", "Sarah-Neural-v1")
            put("exportedAtMs", exportedAtMs)
            put("exportedAtIso", isoFmt.format(Date(exportedAtMs)))
            put("checksumSha256", checksum)
            put(
                "stats",
                JSONObject().apply {
                    put("nodeCount", graph.nodes.size)
                    put("edgeCount", graph.edges.size)
                    put("tripleCount", triples.size)
                    put("linkedRoomMemoryCount", graph.linkedRoomMemoryCount)
                    put("webEntityCount", graph.webEntityCount)
                    put("cameraObjectCount", graph.cameraObjectCount)
                }
            )
            put("nodes", nodesArray)
            put("edges", edgesArray)
            put("triples", triplesArray)
        }

        val jsonText = root.toString(2)
        return jsonText to BackupMetrics(
            nodeCount = graph.nodes.size,
            edgeCount = graph.edges.size,
            tripleCount = triples.size,
            checksumSha256 = checksum
        )
    }

    /**
     * Synchronizes Sarah's KnowledgeGraph to `filesDir/knowledge_graph_backups/sarah_knowledge_graph_latest.json`.
     * Uses atomic write (`.tmp` -> rename) and skips redundant disk I/O when the content checksum is unchanged
     * unless [forceWrite] is true.
     */
    suspend fun syncExportNow(
        memories: List<MemoryChunkEntity>,
        hebbianNodes: List<HebbianMemoryNodeEntity>,
        triples: List<KnowledgeTriple>,
        forceWrite: Boolean = false
    ): Result<KnowledgeGraphBackupState> = withContext(Dispatchers.IO) {
        runCatching {
            _state.update { it.copy(isExporting = true, lastError = null) }
            val nowMs = System.currentTimeMillis()
            val (jsonText, metrics) = buildBackupPayload(memories, hebbianNodes, triples, nowMs)

            val target = latestBackupFile
            val prev = _state.value
            if (!forceWrite && target.exists() && prev.lastChecksumSha256 == metrics.checksumSha256) {
                val unchanged = prev.copy(
                    isExporting = false,
                    nodeCount = metrics.nodeCount,
                    edgeCount = metrics.edgeCount,
                    tripleCount = metrics.tripleCount
                )
                _state.value = unchanged
                return@runCatching unchanged
            }

            val bytes = jsonText.toByteArray(Charsets.UTF_8)
            val tmpFile = File(backupDirectory, "$LATEST_BACKUP_FILENAME.tmp")
            tmpFile.writeBytes(bytes)
            if (!tmpFile.renameTo(target)) {
                target.writeBytes(bytes)
                tmpFile.delete()
            }

            val updated = _state.value.copy(
                isExporting = false,
                lastExportedAtMs = nowMs,
                lastExportPath = "$BACKUP_DIR_NAME/$LATEST_BACKUP_FILENAME",
                lastExportBytes = bytes.size.toLong(),
                lastChecksumSha256 = metrics.checksumSha256,
                nodeCount = metrics.nodeCount,
                edgeCount = metrics.edgeCount,
                tripleCount = metrics.tripleCount,
                syncedExportCount = _state.value.syncedExportCount + 1,
                lastError = null
            )
            _state.value = updated
            updated
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isExporting = false,
                    lastError = err.localizedMessage ?: "KnowledgeGraph export failed"
                )
            }
        }
    }

    /**
     * Exports a copy of Sarah's current KnowledgeGraph JSON backup to a user-selected
     * device storage location via Android Storage Access Framework (SAF).
     */
    suspend fun exportToSafUri(
        uri: Uri,
        memories: List<MemoryChunkEntity>,
        hebbianNodes: List<HebbianMemoryNodeEntity>,
        triples: List<KnowledgeTriple>
    ): Result<KnowledgeGraphBackupState> = withContext(Dispatchers.IO) {
        runCatching {
            _state.update { it.copy(isExporting = true, lastError = null) }
            val nowMs = System.currentTimeMillis()
            val (jsonText, metrics) = buildBackupPayload(memories, hebbianNodes, triples, nowMs)
            val bytes = jsonText.toByteArray(Charsets.UTF_8)

            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: error("Unable to open destination file stream.")

            val updated = _state.value.copy(
                isExporting = false,
                lastExportedAtMs = nowMs,
                lastExportPath = uri.lastPathSegment ?: uri.toString(),
                lastExportBytes = bytes.size.toLong(),
                lastChecksumSha256 = metrics.checksumSha256,
                nodeCount = metrics.nodeCount,
                edgeCount = metrics.edgeCount,
                tripleCount = metrics.tripleCount,
                syncedExportCount = _state.value.syncedExportCount + 1,
                lastError = null
            )
            _state.value = updated
            updated
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isExporting = false,
                    lastError = err.localizedMessage ?: "SAF export failed"
                )
            }
        }
    }

    fun readLatestBackupJson(): String? {
        val file = latestBackupFile
        return if (file.exists()) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    data class BackupMetrics(
        val nodeCount: Int,
        val edgeCount: Int,
        val tripleCount: Int,
        val checksumSha256: String
    )

    companion object {
        const val SCHEMA_VERSION = "sarah-kg-backup-v1"
        const val BACKUP_DIR_NAME = "knowledge_graph_backups"
        const val LATEST_BACKUP_FILENAME = "sarah_knowledge_graph_latest.json"
    }
}
