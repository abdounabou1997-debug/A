package com.example.ai.quantum

import com.example.ai.PersonalityContextMode
import com.example.ai.PersonalityTraitWeights
import com.example.data.local.EntangleEntity
import com.example.data.local.HebbianMemoryNodeEntity
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

data class BlochQubitPoint(
    val nodeId: String,
    val label: String,
    val domain: String,
    val alpha: Double,
    val beta: Double,
    val blochTheta: Double,
    val blochPhi: Double,
    val probabilityZero: Double,
    val probabilityOne: Double
)

data class QuantumTrainingStepReport(
    val stepIndex: Long,
    val qubitsRotated: Int,
    val mutationsApplied: Int,
    val superpositionIndex: Double,
    val stagnationEscaped: Boolean
)

data class QuantumDiagnosticsSnapshot(
    val superpositionIndex: Double = 0.5,
    val siHistory: List<Float> = listOf(0.50f),
    val topBlochQubits: List<BlochQubitPoint> = emptyList(),
    val entanglementCount: Int = 0,
    val entanglementDensity: Float = 0f,
    val pruningEventsCount: Int = 0,
    val trainingStepsCount: Long = 0L,
    val lastPruneSparsity: Float = 0f,
    val lastQuantumEntropy: Double = 0.0,
    val activeEntanglements: List<EntangleEntity> = emptyList()
)

/**
 * Adjusts [PersonalityTraitWeights] subtly using the current Superposition Index (SI)
 * so high superposition unlocks higher quick-wit/creativity while collapsed states stay crisp.
 */
object QuantumTraitAdjuster {
    fun adjust(
        base: PersonalityTraitWeights,
        superpositionIndex: Double,
        mode: PersonalityContextMode
    ): PersonalityTraitWeights {
        val si = superpositionIndex.coerceIn(0.0, 1.0).toFloat()
        val witDelta = (si - 0.5f) * 0.14f
        val sarcasmDelta = when (mode) {
            PersonalityContextMode.CASUAL_SARCASM -> (si - 0.45f) * 0.12f
            PersonalityContextMode.TECHNICAL_CODING -> (0.5f - si) * -0.06f
            PersonalityContextMode.ACADEMIC_RESEARCH -> -0.04f * si
        }
        return base.copy(
            quickWit = (base.quickWit + witDelta).coerceIn(0f, 1f),
            sarcasm = (base.sarcasm + sarcasmDelta).coerceIn(0f, 1f)
        ).clamped()
    }
}

/**
 * Quantum-Resilient Training Loop: applies controlled quantum rotation and low-probability
 * phase mutations to Hebbian memory qubits to stabilize learning and escape local minima.
 */
class QuantumTrainingLoop {
    private var stepCounter: Long = 0L

    fun step(
        nodes: List<HebbianMemoryNodeEntity>,
        learningRate: Double = 0.06,
        mutationProb: Double = 0.08,
        random: Random = Random.Default
    ): Pair<List<HebbianMemoryNodeEntity>, QuantumTrainingStepReport> {
        stepCounter += 1L
        if (nodes.isEmpty()) {
            return emptyList<HebbianMemoryNodeEntity>() to QuantumTrainingStepReport(
                stepIndex = stepCounter,
                qubitsRotated = 0,
                mutationsApplied = 0,
                superpositionIndex = 0.0,
                stagnationEscaped = false
            )
        }

        var mutations = 0
        val updatedNodes = ArrayList<HebbianMemoryNodeEntity>(nodes.size)
        val states = ArrayList<QubitState>(nodes.size)

        for (node in nodes) {
            val baseQubit = QubitState.normalized(node.qubitAlpha, node.qubitBeta)
            val rewardSignal = node.cumulativeReward.toDouble().coerceIn(-2.0, 2.0)
            val theta = learningRate * (rewardSignal * 0.35 + (random.nextDouble() - 0.5) * 0.25)
            var nextQubit = baseQubit.rotate(theta)

            if (random.nextDouble() < mutationProb) {
                val kick = (random.nextDouble() * 2.0 - 1.0) * (PI / 8.0)
                nextQubit = nextQubit.rotate(kick)
                mutations++
            }
            states.add(nextQubit)
            updatedNodes.add(
                node.copy(
                    qubitAlpha = nextQubit.alpha,
                    qubitBeta = nextQubit.beta
                )
            )
        }

        val si = QubitState.computeSuperpositionIndex(states)
        return updatedNodes to QuantumTrainingStepReport(
            stepIndex = stepCounter,
            qubitsRotated = updatedNodes.size,
            mutationsApplied = mutations,
            superpositionIndex = si,
            stagnationEscaped = mutations > 0
        )
    }

    companion object {
        fun buildDiagnosticsSnapshot(
            nodes: List<HebbianMemoryNodeEntity>,
            entanglements: List<EntangleEntity>,
            previousHistory: List<Float>,
            pruningEventsCount: Int,
            trainingStepsCount: Long,
            lastPruneSparsity: Float,
            lastQuantumEntropy: Double
        ): QuantumDiagnosticsSnapshot {
            val qubits = nodes.map { node ->
                val q = QubitState.normalized(node.qubitAlpha, node.qubitBeta)
                BlochQubitPoint(
                    nodeId = node.nodeId,
                    label = node.conceptLabel,
                    domain = node.domain,
                    alpha = q.alpha,
                    beta = q.beta,
                    blochTheta = q.blochTheta,
                    blochPhi = q.blochPhi,
                    probabilityZero = q.probabilityZero,
                    probabilityOne = q.probabilityOne
                )
            }
            val si = QubitState.computeSuperpositionIndex(
                qubits.map { QubitState(it.alpha, it.beta) }
            )
            val maxPossibleLinks = if (nodes.size > 1) (nodes.size * (nodes.size - 1)) / 2f else 1f
            val density = (entanglements.size.toFloat() / maxPossibleLinks).coerceIn(0f, 1f)
            val nextHistory = (previousHistory + si.toFloat()).takeLast(24)

            return QuantumDiagnosticsSnapshot(
                superpositionIndex = si,
                siHistory = nextHistory,
                topBlochQubits = qubits.sortedByDescending { it.probabilityZero }.take(12),
                entanglementCount = entanglements.size,
                entanglementDensity = density,
                pruningEventsCount = pruningEventsCount,
                trainingStepsCount = trainingStepsCount,
                lastPruneSparsity = lastPruneSparsity,
                lastQuantumEntropy = lastQuantumEntropy,
                activeEntanglements = entanglements.take(12)
            )
        }
    }
}
