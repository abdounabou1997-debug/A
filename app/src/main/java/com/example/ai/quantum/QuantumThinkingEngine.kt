package com.example.ai.quantum

import com.example.ai.BatteryPowerSnapshot
import com.example.ai.CognitiveExpert
import com.example.ai.KnowledgeTriple
import com.example.ai.PersonalityTraitWeights
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Adaptive Compute Balance Mode (System-1 Speed vs. System-2 Deep Quantum Strength).
 */
enum class QuantumPerformanceProfile(
    val label: String,
    val maxGroverIterations: Int,
    val streamChunkWords: Int,
    val streamDelayMs: Long
) {
    SPEED_REFLEX(
        label = "Speed Reflex",
        maxGroverIterations = 1,
        streamChunkWords = 6,
        streamDelayMs = 10L
    ),
    BALANCED(
        label = "Balanced Quantum",
        maxGroverIterations = 2,
        streamChunkWords = 5,
        streamDelayMs = 15L
    ),
    DEEP_STRENGTH(
        label = "Deep Quantum Strength",
        maxGroverIterations = 4,
        streamChunkWords = 4,
        streamDelayMs = 18L
    )
}

enum class QuantumSkillDomain(val label: String) {
    FIRST_PRINCIPLES("First-Principles Decomposition"),
    STRATEGIC_DECISION("Strategic Trade-Off Matrix"),
    ANALOGICAL_SYNTHESIS("Quantum Analogical Synthesis"),
    ENGINEERING_LOGIC("Engineering & Math Verification"),
    EMPATHIC_RESONANCE("Human Empathic Resonance"),
    CREATIVE_IDEATION("Divergent Creative Superposition")
}

data class QuantumHypothesis(
    val skill: QuantumSkillDomain,
    val amplitude: Double,
    val fitnessScore: Double,
    val synthesisCue: String
) {
    val probability: Double get() = amplitude * amplitude
}

data class QuantumThoughtResult(
    val profileUsed: QuantumPerformanceProfile,
    val dominantSkill: QuantumSkillDomain,
    val winningHypothesis: QuantumHypothesis,
    val amplifiedHypotheses: List<QuantumHypothesis>,
    val quantumSoftmax: QuantumSoftmaxResult,
    val groverIterationsRun: Int,
    val coherenceScore: Double,
    val reasoningBrief: String,
    val computeTimeMs: Long
)

data class QuantumCognitiveTelemetry(
    val activeProfile: QuantumPerformanceProfile = QuantumPerformanceProfile.BALANCED,
    val lastDominantSkill: QuantumSkillDomain = QuantumSkillDomain.FIRST_PRINCIPLES,
    val lastCoherence: Double = 0.86,
    val lastGroverGain: Double = 1.42,
    val lastComputeMs: Long = 2L,
    val thoughtsSynthesized: Long = 0L,
    val autoGovernorEnabled: Boolean = true
)

/**
 * Advanced High-Intelligence Quantum Thinking Engine for Sarah AI.
 *
 * Combines:
 * 1. Adaptive System-1 / System-2 Compute Allocation governed by query complexity & device battery.
 * 2. Grover-Inspired Amplitude Amplification over parallel cognitive skill hypotheses.
 * 3. Born-Rule Q-Softmax intent superposition & Quantum Interference memory scoring.
 */
class QuantumThinkingEngine(
    private val quantumSoftmax: QuantumSoftmax = QuantumSoftmax()
) {
    private val _telemetry = MutableStateFlow(QuantumCognitiveTelemetry())
    val telemetry: StateFlow<QuantumCognitiveTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var preferredProfile: QuantumPerformanceProfile = QuantumPerformanceProfile.BALANCED

    @Volatile
    private var autoGovernor: Boolean = true

    fun setPerformanceProfile(profile: QuantumPerformanceProfile, manualOverride: Boolean = true) {
        preferredProfile = profile
        autoGovernor = !manualOverride
        _telemetry.value = _telemetry.value.copy(
            activeProfile = profile,
            autoGovernorEnabled = autoGovernor
        )
    }

    fun enableBalancedAutoGovernor() {
        preferredProfile = QuantumPerformanceProfile.BALANCED
        autoGovernor = true
        _telemetry.value = _telemetry.value.copy(
            activeProfile = QuantumPerformanceProfile.BALANCED,
            autoGovernorEnabled = true
        )
    }

    /**
     * Executes a fast, balanced, high-intelligence quantum-inspired reasoning pass.
     */
    fun think(
        query: String,
        embedding384: FloatArray,
        expertDistribution: Map<CognitiveExpert, Float>,
        matchedFacts: List<KnowledgeTriple>,
        personalityWeights: PersonalityTraitWeights,
        batterySnapshot: BatteryPowerSnapshot? = null
    ): QuantumThoughtResult {
        val t0 = System.nanoTime()
        val lower = query.trim().lowercase(Locale.US)
        val wordCount = lower.split(Regex("\\s+")).count { it.isNotBlank() }

        // 1. Adaptive Compute Allocation (Speed vs. Strength vs. Battery Balance)
        val complexity = estimateQueryComplexity(lower, wordCount, matchedFacts.size)
        val effectiveProfile = selectAdaptiveProfile(complexity, batterySnapshot)

        // 2. Born-Rule Quantum-Softmax over 384-d projection + expert distribution
        val baseLogits = FloatArray(CognitiveExpert.entries.size) { idx ->
            val exp = CognitiveExpert.entries[idx]
            expertDistribution[exp] ?: 0.05f
        }
        val qSoft = quantumSoftmax.forward(
            input = embedding384,
            baseLogits = baseLogits,
            personalityWeights = personalityWeights
        )

        // 3. Construct parallel cognitive hypotheses in uniform superposition |s⟩
        val baseHypotheses = buildSkillHypotheses(lower, qSoft.selectedExpert, matchedFacts)
        val initialTopProb = baseHypotheses.maxOfOrNull { it.probability } ?: (1.0 / baseHypotheses.size)

        // 4. Grover-Inspired Amplitude Amplification (Oracle Phase Inversion + Diffusion Operator)
        val iterations = effectiveProfile.maxGroverIterations
        val amplified = runGroverAmplification(baseHypotheses, iterations)
        val winner = amplified.maxByOrNull { it.probability } ?: amplified.first()
        val groverGain = if (initialTopProb > 1e-6) (winner.probability / initialTopProb) else 1.0

        // 5. Compute quantum coherence (1 - normalized entropy weighted by winner probability)
        val coherence = ((1.0 - qSoft.superpositionEntropy * 0.45) * 0.55 + winner.probability * 0.45)
            .coerceIn(0.0, 1.0)

        val reasoningBrief = synthesizeConciseInsight(
            query = query,
            winner = winner,
            runnerUp = amplified.sortedByDescending { it.probability }.getOrNull(1),
            matchedFacts = matchedFacts,
            profile = effectiveProfile
        )

        val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
        _telemetry.value = _telemetry.value.copy(
            activeProfile = effectiveProfile,
            lastDominantSkill = winner.skill,
            lastCoherence = coherence,
            lastGroverGain = groverGain,
            lastComputeMs = elapsedMs,
            thoughtsSynthesized = _telemetry.value.thoughtsSynthesized + 1L
        )

        return QuantumThoughtResult(
            profileUsed = effectiveProfile,
            dominantSkill = winner.skill,
            winningHypothesis = winner,
            amplifiedHypotheses = amplified,
            quantumSoftmax = qSoft,
            groverIterationsRun = iterations,
            coherenceScore = coherence,
            reasoningBrief = reasoningBrief,
            computeTimeMs = elapsedMs
        )
    }

    /**
     * Ranks candidate memory items by combining classical similarity with qubit phase interference.
     */
    fun computeQuantumMemoryScore(
        classicalScore: Float,
        queryPhaseRad: Double,
        memoryImportance: Double
    ): Float {
        val qQuery = QubitState.fromBlochAngles(theta = PI / 3.0, phi = queryPhaseRad)
        val qMem = QubitState.fromWeight(memoryImportance.toFloat().coerceIn(0.05f, 1f))
        val interference = qQuery.interferenceWith(qMem).coerceIn(0.0, 1.0)
        return (classicalScore * 0.80 + interference * 0.20).toFloat()
    }

    private fun estimateQueryComplexity(lower: String, wordCount: Int, factHits: Int): Double {
        var score = (wordCount / 28.0).coerceIn(0.0, 0.50)
        val deepSignals = listOf(
            "why", "how", "compare", "architect", "design", "optimize", "strategy",
            "quantum", "algorithm", "trade-off", "tradeoff", "prove", "derive",
            "analyze", "plan", "system", "solve", "debug", "refactor", "research"
        )
        val hits = deepSignals.count { lower.contains(it) }
        score += (hits * 0.16).coerceAtMost(0.45)
        if (factHits >= 2) score += 0.08
        return score.coerceIn(0.0, 1.0)
    }

    private fun selectAdaptiveProfile(
        complexity: Double,
        battery: BatteryPowerSnapshot?
    ): QuantumPerformanceProfile {
        if (!autoGovernor) return preferredProfile

        // Respect low-battery / eco mode automatically for balanced performance
        if (battery != null && (battery.ecoModeForced || (!battery.isCharging && battery.batteryPercent <= 18))) {
            return QuantumPerformanceProfile.SPEED_REFLEX
        }

        return when {
            complexity >= 0.58 -> QuantumPerformanceProfile.DEEP_STRENGTH
            complexity <= 0.18 -> QuantumPerformanceProfile.SPEED_REFLEX
            else -> QuantumPerformanceProfile.BALANCED
        }
    }

    private fun buildSkillHypotheses(
        lower: String,
        expert: CognitiveExpert,
        matchedFacts: List<KnowledgeTriple>
    ): List<QuantumHypothesis> {
        val n = QuantumSkillDomain.entries.size
        val uniformAmp = 1.0 / sqrt(n.toDouble())

        fun scoreFor(domain: QuantumSkillDomain): Double = when (domain) {
            QuantumSkillDomain.FIRST_PRINCIPLES -> {
                var s = 0.45
                if (lower.contains("why") || lower.contains("how") || lower.contains("explain") || lower.contains("understand")) s += 0.38
                if (expert == CognitiveExpert.WEB_RESEARCH || expert == CognitiveExpert.MEMORY_RECALL) s += 0.12
                s
            }
            QuantumSkillDomain.STRATEGIC_DECISION -> {
                var s = 0.35
                if (lower.contains("compare") || lower.contains("best") || lower.contains("should") || lower.contains("plan") || lower.contains("strategy") || lower.contains("trade")) s += 0.48
                s
            }
            QuantumSkillDomain.ANALOGICAL_SYNTHESIS -> {
                var s = 0.38
                if (matchedFacts.isNotEmpty()) s += 0.25
                if (lower.contains("connect") || lower.contains("relate") || lower.contains("quantum") || lower.contains("future") || lower.contains("revolutionary")) s += 0.32
                s
            }
            QuantumSkillDomain.ENGINEERING_LOGIC -> {
                var s = 0.36
                if (expert == CognitiveExpert.CODING_GITHUB || expert == CognitiveExpert.MATH_LOGIC || expert == CognitiveExpert.SYSTEM_TERMINAL) s += 0.44
                if (lower.contains("code") || lower.contains("bug") || lower.contains("optimize") || lower.contains("speed") || lower.contains("calculate")) s += 0.20
                s
            }
            QuantumSkillDomain.EMPATHIC_RESONANCE -> {
                var s = 0.34
                if (expert == CognitiveExpert.EMPATHIC_CHAT) s += 0.32
                if (lower.contains("feel") || lower.contains("tired") || lower.contains("stress") || lower.contains("help") || lower.contains("human")) s += 0.30
                s
            }
            QuantumSkillDomain.CREATIVE_IDEATION -> {
                var s = 0.36
                if (lower.contains("create") || lower.contains("idea") || lower.contains("design") || lower.contains("brainstorm") || lower.contains("write") || lower.contains("imagine")) s += 0.48
                s
            }
        }.coerceIn(0.05, 1.0)

        fun cueFor(domain: QuantumSkillDomain): String = when (domain) {
            QuantumSkillDomain.FIRST_PRINCIPLES -> "Break the problem down to its core mechanism before layering details."
            QuantumSkillDomain.STRATEGIC_DECISION -> "Weigh speed, quality, and long-term leverage to pick the highest-impact path."
            QuantumSkillDomain.ANALOGICAL_SYNTHESIS -> "Bridge cross-domain patterns from your memory graph into a unified insight."
            QuantumSkillDomain.ENGINEERING_LOGIC -> "Verify invariants, complexity bounds, and edge cases directly."
            QuantumSkillDomain.EMPATHIC_RESONANCE -> "Match emotional pacing first, then offer clear, grounding next steps."
            QuantumSkillDomain.CREATIVE_IDEATION -> "Explore unconventional angles and combine contrasting concepts into something fresh."
        }

        return QuantumSkillDomain.entries.map { domain ->
            QuantumHypothesis(
                skill = domain,
                amplitude = uniformAmp,
                fitnessScore = scoreFor(domain),
                synthesisCue = cueFor(domain)
            )
        }
    }

    /**
     * Classical Grover-inspired amplitude amplification:
     * Marks high-fitness hypotheses via soft phase inversion and reflects amplitudes about the mean,
     * keeping unit L2 norm (Σ |a_i|² = 1.0) at every step.
     */
    private fun runGroverAmplification(
        initial: List<QuantumHypothesis>,
        iterations: Int
    ): List<QuantumHypothesis> {
        val amps = DoubleArray(initial.size) { initial[it].amplitude }
        val fitness = DoubleArray(initial.size) { initial[it].fitnessScore }
        val maxFit = (fitness.maxOrNull() ?: 1.0).coerceAtLeast(1e-6)

        repeat(iterations.coerceIn(1, 5)) {
            // Oracle: soft phase-flip / boost proportional to relative fitness
            for (i in amps.indices) {
                val rel = fitness[i] / maxFit
                val phaseAngle = rel * (PI / 3.0)
                amps[i] = amps[i] * (cos(phaseAngle) + 1.35 * sin(phaseAngle))
            }
            // Diffusion: inversion about the mean with stability damping
            val mean = amps.average()
            for (i in amps.indices) {
                val reflected = (2.0 * mean - amps[i]) * 0.25 + amps[i] * 0.75
                // Bias toward higher fitness so reflection converges cleanly without over-rotation
                amps[i] = abs(reflected) * (0.75 + 0.50 * (fitness[i] / maxFit))
            }
            // Renormalize to exact unit norm
            var normSq = 0.0
            for (a in amps) normSq += a * a
            val norm = if (normSq.isFinite() && normSq > 1e-12) sqrt(normSq) else 1.0
            for (i in amps.indices) amps[i] /= norm
        }

        return initial.mapIndexed { idx, h ->
            h.copy(amplitude = amps[idx])
        }
    }

    private fun synthesizeConciseInsight(
        query: String,
        winner: QuantumHypothesis,
        runnerUp: QuantumHypothesis?,
        matchedFacts: List<KnowledgeTriple>,
        profile: QuantumPerformanceProfile
    ): String {
        if (profile == QuantumPerformanceProfile.SPEED_REFLEX || query.trim().length < 18) {
            return ""
        }
        val factLink = matchedFacts.firstOrNull()?.let { " (linked to ${it.subject} → ${it.obj})" }.orEmpty()
        val secondary = runnerUp?.takeIf { it.probability >= 0.16 }?.let {
            " paired with ${it.skill.label.lowercase(Locale.US)}"
        }.orEmpty()
        return "${winner.synthesisCue}$factLink${if (secondary.isNotEmpty() && profile == QuantumPerformanceProfile.DEEP_STRENGTH) " —$secondary." else ""}"
    }
}
