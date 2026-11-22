package com.example.ai.quantum

import com.example.ai.KnowledgeTriple
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.SarahDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.random.Random

/**
 * A KnowledgeGraph or Hebbian memory node encoded as a complex-valued [QubitState].
 */
data class QubitNodeRecord(
    val nodeId: String,
    val conceptLabel: String,
    val domain: String,
    val state: QubitState,
    val measurementCount: Long = 0L,
    val lastMeasuredZero: Boolean? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class QubitMeasurementResult(
    val nodeId: String,
    val conceptLabel: String,
    val measuredZero: Boolean,
    val probabilityZeroBefore: Double,
    val probabilityOneBefore: Double,
    val stateAfter: QubitState
)

data class QubitRegistrySnapshot(
    val totalEncodedNodes: Int = 0,
    val superpositionIndex: Double = 0.0,
    val totalRotations: Long = 0L,
    val totalMeasurements: Long = 0L,
    val recentNodes: List<QubitNodeRecord> = emptyList()
)

/**
 * Service managing complex-valued [QubitState] memory nodes for Sarah AI's on-device
 * KnowledgeGraph and Hebbian memory architecture.
 *
 * Provides thread-safe initialization, unitary rotation (`rotateNode`, `applyHadamard`),
 * Born-rule measurement (`measureNode`), and complex interference scoring
 * (`rankByQuantumInterference`), with optional Room persistence.
 */
class QubitManager(
    private val db: SarahDatabase? = null
) {
    private val registry = ConcurrentHashMap<String, QubitNodeRecord>()
    private var totalRotations: Long = 0L
    private var totalMeasurements: Long = 0L

    private val _snapshot = MutableStateFlow(QubitRegistrySnapshot())
    val snapshot: StateFlow<QubitRegistrySnapshot> = _snapshot.asStateFlow()

    /**
     * Initializes or updates a single memory node as a complex-valued qubit.
     * [initialWeight] ∈ [-1, 1] maps to polar amplitude; [phaseRad] sets azimuthal Bloch phase.
     */
    fun initializeNode(
        nodeId: String,
        conceptLabel: String,
        domain: String = "KnowledgeGraph",
        initialWeight: Float = 0.5f,
        phaseRad: Double = 0.0
    ): QubitNodeRecord {
        val state = QubitState.fromWeight(initialWeight, phaseRad)
        val record = QubitNodeRecord(
            nodeId = nodeId,
            conceptLabel = conceptLabel,
            domain = domain,
            state = state
        )
        registry[nodeId] = record
        publishSnapshot()
        return record
    }

    /**
     * Initializes a node directly from Bloch sphere angles (θ, φ).
     */
    fun initializeNodeFromBloch(
        nodeId: String,
        conceptLabel: String,
        domain: String = "KnowledgeGraph",
        theta: Double = PI / 2.0,
        phi: Double = 0.0
    ): QubitNodeRecord {
        val record = QubitNodeRecord(
            nodeId = nodeId,
            conceptLabel = conceptLabel,
            domain = domain,
            state = QubitState.fromBlochAngles(theta, phi)
        )
        registry[nodeId] = record
        publishSnapshot()
        return record
    }

    /**
     * Encodes an on-device [KnowledgeTriple] into a complex-valued qubit node.
     * Weight determines |α|² probability; predicate + object hash determines complex phase φ ∈ [-π, π].
     */
    fun encodeKnowledgeTriple(triple: KnowledgeTriple): QubitNodeRecord {
        val nodeId = "kg_${triple.subject.lowercase()}_${triple.predicate.lowercase()}_${triple.obj.lowercase()}"
            .replace(Regex("[^a-z0-9_]"), "_")
            .take(72)
        val label = "${triple.subject} ${triple.predicate} ${triple.obj}"
        val normalizedWeight = (triple.weight / 2.0f).coerceIn(-1f, 1f)
        val phaseHash = ((triple.predicate.hashCode() * 31 + triple.obj.hashCode()) and 0x7FFFFFFF) % 360
        val phaseRad = (phaseHash / 180.0 - 1.0) * PI
        return initializeNode(
            nodeId = nodeId,
            conceptLabel = label,
            domain = triple.source.ifBlank { "KnowledgeGraph" },
            initialWeight = normalizedWeight,
            phaseRad = phaseRad
        )
    }

    /**
     * Batch-encodes a full list of KnowledgeGraph triples into the qubit registry.
     */
    fun encodeKnowledgeGraph(triples: List<KnowledgeTriple>): List<QubitNodeRecord> {
        val encoded = triples.map { encodeKnowledgeTriple(it) }
        publishSnapshot()
        return encoded
    }

    /**
     * Registers a Room [HebbianMemoryNodeEntity] into the in-memory complex qubit registry.
     */
    fun encodeHebbianNode(node: HebbianMemoryNodeEntity): QubitNodeRecord {
        val phaseHash = (node.conceptLabel.hashCode() and 0x7FFFFFFF) % 360
        val subtlePhase = ((phaseHash / 360.0) - 0.5) * (PI / 3.0)
        val state = QubitState.normalized(node.qubitAlpha, node.qubitBeta).rotateZ(subtlePhase)
        val record = QubitNodeRecord(
            nodeId = node.nodeId,
            conceptLabel = node.conceptLabel,
            domain = node.domain,
            state = state,
            updatedAtMs = node.lastFiredAtMs
        )
        registry[node.nodeId] = record
        publishSnapshot()
        return record
    }

    /**
     * Applies a unitary rotation R_z(phasePhi) · R(theta) to the specified qubit node.
     * If [db] is attached and a matching Room Hebbian node exists, persists the updated amplitudes.
     */
    suspend fun rotateNode(
        nodeId: String,
        theta: Double,
        phasePhi: Double = 0.0
    ): QubitNodeRecord? {
        val current = registry[nodeId] ?: return null
        val rotated = current.state.rotateBloch(theta, phasePhi)
        val updated = current.copy(
            state = rotated,
            updatedAtMs = System.currentTimeMillis()
        )
        registry[nodeId] = updated
        totalRotations++
        persistIfHebbianExists(nodeId, rotated)
        publishSnapshot()
        return updated
    }

    /**
     * Places a qubit node into equal superposition via the Hadamard gate H.
     */
    suspend fun applyHadamard(nodeId: String): QubitNodeRecord? {
        val current = registry[nodeId] ?: return null
        val next = current.state.hadamard()
        val updated = current.copy(
            state = next,
            updatedAtMs = System.currentTimeMillis()
        )
        registry[nodeId] = updated
        totalRotations++
        persistIfHebbianExists(nodeId, next)
        publishSnapshot()
        return updated
    }

    /**
     * Performs Born-rule measurement on [nodeId] (`P(|0⟩) = |α|²`).
     * When [collapseState] is true, collapses the stored node state to basis |0⟩ or |1⟩.
     */
    suspend fun measureNode(
        nodeId: String,
        collapseState: Boolean = false,
        random: Random = Random.Default
    ): QubitMeasurementResult? {
        val current = registry[nodeId] ?: return null
        val p0 = current.state.probabilityZero
        val p1 = current.state.probabilityOne
        val measuredZero = current.state.measure(random)
        val nextState = if (collapseState) current.state.collapseToBasis(measuredZero) else current.state

        val updated = current.copy(
            state = nextState,
            measurementCount = current.measurementCount + 1L,
            lastMeasuredZero = measuredZero,
            updatedAtMs = System.currentTimeMillis()
        )
        registry[nodeId] = updated
        totalMeasurements++
        if (collapseState) {
            persistIfHebbianExists(nodeId, nextState)
        }
        publishSnapshot()

        return QubitMeasurementResult(
            nodeId = nodeId,
            conceptLabel = current.conceptLabel,
            measuredZero = measuredZero,
            probabilityZeroBefore = p0,
            probabilityOneBefore = p1,
            stateAfter = nextState
        )
    }

    /**
     * Ranks encoded KnowledgeGraph nodes by complex quantum interference |⟨ψ_query|ψ_node⟩|².
     */
    fun rankByQuantumInterference(
        queryState: QubitState,
        topK: Int = 8
    ): List<Pair<QubitNodeRecord, Double>> {
        if (registry.isEmpty()) return emptyList()
        return registry.values
            .map { record -> record to queryState.interferenceWith(record.state) }
            .sortedByDescending { it.second }
            .take(topK.coerceAtLeast(1))
    }

    fun getNode(nodeId: String): QubitNodeRecord? = registry[nodeId]

    fun getAllNodes(): List<QubitNodeRecord> = registry.values.toList()

    fun getSuperpositionIndex(): Double {
        return QubitState.computeSuperpositionIndex(registry.values.map { it.state })
    }

    /**
     * Resets an existing qubit node back to equal superposition |+⟩ = (|0⟩ + |1⟩)/√2.
     */
    suspend fun resetNode(nodeId: String): QubitNodeRecord? {
        val current = registry[nodeId] ?: return null
        val updated = current.copy(
            state = QubitState.SUPERPOSITION,
            lastMeasuredZero = null,
            updatedAtMs = System.currentTimeMillis()
        )
        registry[nodeId] = updated
        persistIfHebbianExists(nodeId, QubitState.SUPERPOSITION)
        publishSnapshot()
        return updated
    }

    /**
     * Removes a qubit node from the active KnowledgeGraph lifecycle registry.
     */
    fun removeNode(nodeId: String): Boolean {
        val removed = registry.remove(nodeId) != null
        if (removed) publishSnapshot()
        return removed
    }

    /**
     * Lifecycle cleanup: evicts decohered nodes whose |α|² probability has fallen below [minProbabilityZero].
     */
    fun pruneDecoheredNodes(minProbabilityZero: Double = 0.05): Int {
        val toRemove = registry.values
            .filter { it.state.probabilityZero < minProbabilityZero }
            .map { it.nodeId }
        toRemove.forEach { registry.remove(it) }
        if (toRemove.isNotEmpty()) publishSnapshot()
        return toRemove.size
    }

    fun clear() {
        registry.clear()
        totalRotations = 0L
        totalMeasurements = 0L
        publishSnapshot()
    }

    private suspend fun persistIfHebbianExists(nodeId: String, state: QubitState) {
        val database = db ?: return
        runCatching {
            val existing = database.neuralStateDao().getHebbianNode(nodeId) ?: return
            database.neuralStateDao().upsertHebbianNode(
                existing.copy(
                    qubitAlpha = state.alpha,
                    qubitBeta = state.beta,
                    lastFiredAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun publishSnapshot() {
        val all = registry.values.sortedByDescending { abs(it.state.probabilityZero) }
        _snapshot.value = QubitRegistrySnapshot(
            totalEncodedNodes = all.size,
            superpositionIndex = QubitState.computeSuperpositionIndex(all.map { it.state }),
            totalRotations = totalRotations,
            totalMeasurements = totalMeasurements,
            recentNodes = all.take(16)
        )
    }
}
