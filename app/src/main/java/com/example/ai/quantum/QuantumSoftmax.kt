package com.example.ai.quantum

import com.example.ai.CognitiveExpert
import com.example.ai.PersonalityTraitWeights
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class QuantumSoftmaxResult(
    val probabilities: DoubleArray,
    val selectedExpertIndex: Int,
    val sampledExpertIndex: Int,
    val superpositionEntropy: Double,
    val traitBiasTheta: Double,
    val stateAmplitudes: DoubleArray
) {
    val selectedExpert: CognitiveExpert
        get() = CognitiveExpert.entries.getOrElse(selectedExpertIndex) { CognitiveExpert.EMPATHIC_CHAT }
}

/**
 * Quantum-Softmax (Q-Softmax) probabilistic intent layer.
 *
 * Maps a 384-dim projection vector `x` (plus optional base MLP logits and PersonalityDriver
 * trait weights) onto an 8-dimensional normalized quantum state vector |ψ⟩, applies a
 * personality-conditioned rotation gate R(θ), and computes Born-rule intent probabilities:
 *   p_i = |⟨i|ψ⟩|²   such that Σ p_i = 1.0.
 */
class QuantumSoftmax(
    private val expertCount: Int = CognitiveExpert.entries.size
) {
    /**
     * Computes Born-rule intent probabilities from a 384-dim projection vector `input`,
     * optional classical MLP logits, and PersonalityDriver traits.
     */
    fun forward(
        input: FloatArray,
        baseLogits: FloatArray? = null,
        personalityWeights: PersonalityTraitWeights? = null,
        random: Random = Random.Default
    ): QuantumSoftmaxResult {
        val rawScores = DoubleArray(expertCount)
        val dim = input.size.coerceAtLeast(1)

        // 1. Fold 384-dim projection vector into 8 orthogonal quantum basis channels
        for (i in 0 until expertCount) {
            var acc = 0.0
            var count = 0
            var idx = i
            while (idx < dim) {
                val v = input[idx].toDouble()
                if (v.isFinite()) acc += v
                count++
                idx += expertCount
            }
            val channelVal = if (count > 0) acc / sqrt(count.toDouble()) else 0.0
            val logitVal = baseLogits?.getOrNull(i)?.takeIf { it.isFinite() }?.toDouble() ?: 0.0
            rawScores[i] = channelVal * 0.45 + logitVal * 0.85
        }

        // 2. Dynamic rotation angle θ biased by PersonalityDriver traits
        val traitBiasTheta = computeTraitBiasTheta(personalityWeights)
        if (personalityWeights != null) {
            // Bias coding/empathic/research channels gently via trait energy
            rawScores[CognitiveExpert.EMPATHIC_CHAT.index] += personalityWeights.sass * 0.22 + personalityWeights.sarcasm * 0.18
            rawScores[CognitiveExpert.CODING_GITHUB.index] += (1.0 - personalityWeights.sarcasm) * 0.14 + personalityWeights.quickWit * 0.10
            rawScores[CognitiveExpert.WEB_RESEARCH.index] += (1.0 - personalityWeights.sass) * 0.12
        }

        // 3. Map to complex-amplitude-inspired state vector |ψ⟩ with Born-rule normalization
        val maxScore = rawScores.maxOrNull() ?: 0.0
        val unnormalizedAmp = DoubleArray(expertCount) { i ->
            val shifted = (rawScores[i] - maxScore).coerceIn(-20.0, 20.0)
            sqrt(exp(shifted))
        }

        // Apply pairwise quantum rotation gate R(θ) across adjacent basis pairs for interference
        val rotatedAmp = unnormalizedAmp.copyOf()
        val c = cos(traitBiasTheta)
        val s = sin(traitBiasTheta)
        var pair = 0
        while (pair + 1 < expertCount) {
            val a = rotatedAmp[pair]
            val b = rotatedAmp[pair + 1]
            rotatedAmp[pair] = a * c - b * s
            rotatedAmp[pair + 1] = a * s + b * c
            pair += 2
        }

        // Normalize |ψ⟩ to unit L2 norm so Σ |⟨i|ψ⟩|² = 1.0
        var normSq = 0.0
        for (a in rotatedAmp) normSq += a * a
        val norm = if (normSq.isFinite() && normSq > 1e-12) sqrt(normSq) else 1.0
        val stateAmplitudes = DoubleArray(expertCount) { i -> rotatedAmp[i] / norm }
        val probabilities = DoubleArray(expertCount) { i -> stateAmplitudes[i] * stateAmplitudes[i] }

        // Guard exact sum = 1.0 within floating-point ε
        val probSum = probabilities.sum()
        if (probSum > 0.0 && probSum.isFinite()) {
            for (i in probabilities.indices) probabilities[i] /= probSum
        } else {
            val uniform = 1.0 / expertCount.toDouble()
            for (i in probabilities.indices) probabilities[i] = uniform
        }

        // Argmax and probabilistic measurement collapse
        var argmax = 0
        var bestP = -1.0
        for (i in probabilities.indices) {
            if (probabilities[i] > bestP) {
                bestP = probabilities[i]
                argmax = i
            }
        }
        val sampled = sampleMeasurement(probabilities, random)

        // Normalized Shannon entropy ∈ [0, 1] as superposition measure
        val maxEntropy = ln(expertCount.toDouble()).coerceAtLeast(1e-6)
        var entropy = 0.0
        for (p in probabilities) {
            if (p > 1e-12) entropy -= p * ln(p)
        }
        val normalizedEntropy = (entropy / maxEntropy).coerceIn(0.0, 1.0)

        return QuantumSoftmaxResult(
            probabilities = probabilities,
            selectedExpertIndex = argmax,
            sampledExpertIndex = sampled,
            superpositionEntropy = normalizedEntropy,
            traitBiasTheta = traitBiasTheta,
            stateAmplitudes = stateAmplitudes
        )
    }

    private fun computeTraitBiasTheta(weights: PersonalityTraitWeights?): Double {
        if (weights == null) return 0.0
        val creativity = ((weights.sass + weights.sarcasm + weights.quickWit) / 3.0).coerceIn(0.0, 1.0)
        // Subtle rotation angle in [0, π/12] so creative/sarcastic modes increase superposition mixing
        return creativity * (PI / 12.0)
    }

    private fun sampleMeasurement(probs: DoubleArray, random: Random): Int {
        val r = random.nextDouble()
        var cumulative = 0.0
        for (i in probs.indices) {
            cumulative += probs[i]
            if (r <= cumulative) return i
        }
        return probs.lastIndex
    }
}
