package com.example.ai.quantum

import androidx.room.withTransaction
import com.example.ai.PersonalityContextMode
import com.example.data.local.EntangleEntity
import com.example.data.local.SarahDatabase
import kotlin.math.abs

data class EntanglementCollapseReport(
    val sourceNodeId: String,
    val measuredState: Boolean,
    val partnersUpdated: Int,
    val averageBetaDelta: Double
)

/**
 * Bell-state Contextual Entanglement Manager.
 *
 * Links concept/memory nodes across contexts (e.g., "Tech" ↔ "Sarcasm", "Research" ↔ "Wit")
 * via a correlation coefficient C ∈ [-1.0, 1.0]. When one node collapses/activates, entangled
 * partners shift their β amplitude by `± C * δ` and re-normalize to unit norm.
 */
class EntangleManager(
    private val db: SarahDatabase
) {
    /**
     * Persists a Bell-state entanglement link between two Hebbian memory nodes.
     */
    suspend fun entangle(
        nodeAId: String,
        nodeBId: String,
        coeff: Double,
        contextLabelA: String = "General",
        contextLabelB: String = "General"
    ): EntangleEntity {
        val clamped = coeff.coerceIn(-1.0, 1.0)
        val stableId = listOf(nodeAId, nodeBId).sorted().joinToString("::")
        val entity = EntangleEntity(
            id = stableId,
            nodeAId = nodeAId,
            nodeBId = nodeBId,
            correlationCoeff = clamped,
            contextLabelA = contextLabelA,
            contextLabelB = contextLabelB
        )
        db.entangleDao().upsertEntanglement(entity)
        return entity
    }

    /**
     * Collapses [nodeId] and propagates correlated amplitude adjustments (`β_entangled += sign * C * δ`)
     * across all entangled partner nodes inside an atomic Room transaction.
     */
    suspend fun collapse(
        nodeId: String,
        delta: Double = DEFAULT_COLLAPSE_DELTA,
        forcedMeasurement: Boolean? = null
    ): EntanglementCollapseReport {
        var partnersUpdated = 0
        var totalDelta = 0.0
        var measured = true

        db.withTransaction {
            val source = db.neuralStateDao().getHebbianNode(nodeId) ?: return@withTransaction
            val sourceQubit = QubitState.normalized(source.qubitAlpha, source.qubitBeta)
            measured = forcedMeasurement ?: sourceQubit.measure()
            val sign = if (measured) 1.0 else -1.0

            val links = db.entangleDao().getEntanglementsForNode(nodeId)
            val now = System.currentTimeMillis()
            for (link in links) {
                val partnerId = if (link.nodeAId == nodeId) link.nodeBId else link.nodeAId
                val partner = db.neuralStateDao().getHebbianNode(partnerId) ?: continue
                val shift = sign * link.correlationCoeff * delta
                val adjusted = QubitState.normalized(
                    partner.qubitAlpha,
                    partner.qubitBeta + shift
                )
                db.neuralStateDao().upsertHebbianNode(
                    partner.copy(
                        qubitAlpha = adjusted.alpha,
                        qubitBeta = adjusted.beta,
                        lastFiredAtMs = now
                    )
                )
                db.entangleDao().upsertEntanglement(link.copy(lastCollapsedAtMs = now))
                partnersUpdated++
                totalDelta += abs(shift)
            }
        }

        val avgDelta = if (partnersUpdated > 0) totalDelta / partnersUpdated else 0.0
        return EntanglementCollapseReport(
            sourceNodeId = nodeId,
            measuredState = measured,
            partnersUpdated = partnersUpdated,
            averageBetaDelta = avgDelta
        )
    }

    /**
     * Automatically collapses entangled nodes aligned with a newly selected [PersonalityContextMode]
     * so Sarah's memory activations and personality stay consistent across context switches.
     */
    suspend fun collapseForContextMode(mode: PersonalityContextMode): Int {
        val links = db.entangleDao().getAllEntanglements()
        if (links.isEmpty()) return 0

        val modeKeywords = when (mode) {
            PersonalityContextMode.CASUAL_SARCASM -> listOf("sarcasm", "max", "humor", "casual", "companion")
            PersonalityContextMode.TECHNICAL_CODING -> listOf("tech", "coding", "github", "terminal", "code")
            PersonalityContextMode.ACADEMIC_RESEARCH -> listOf("academic", "research", "math", "logic", "memory")
        }

        var totalPartners = 0
        for (link in links) {
            val aMatches = modeKeywords.any { link.contextLabelA.contains(it, ignoreCase = true) }
            val bMatches = modeKeywords.any { link.contextLabelB.contains(it, ignoreCase = true) }
            if (aMatches || bMatches) {
                val triggerId = if (aMatches) link.nodeAId else link.nodeBId
                totalPartners += collapse(triggerId, forcedMeasurement = true).partnersUpdated
            }
        }
        return totalPartners
    }

    /**
     * Seeds default cross-context Bell-state links if none exist and at least 2 Hebbian nodes are present.
     */
    suspend fun ensureDefaultEntanglements() {
        val existing = db.entangleDao().getAllEntanglements()
        if (existing.isNotEmpty()) return
        val nodes = db.neuralStateDao().getHebbianNodesSnapshot()
        if (nodes.size < 2) return

        entangle(
            nodeAId = nodes[0].nodeId,
            nodeBId = nodes[1].nodeId,
            coeff = 0.78,
            contextLabelA = nodes[0].domain.ifBlank { "Tech" },
            contextLabelB = "Sarcasm"
        )
        if (nodes.size >= 3) {
            entangle(
                nodeAId = nodes[1].nodeId,
                nodeBId = nodes[2].nodeId,
                coeff = -0.45,
                contextLabelA = "Academic Research",
                contextLabelB = nodes[2].domain.ifBlank { "Casual Sarcasm" }
            )
        }
    }

    companion object {
        const val DEFAULT_COLLAPSE_DELTA: Double = 0.08
    }
}
