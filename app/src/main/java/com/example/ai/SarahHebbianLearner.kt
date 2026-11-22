package com.example.ai

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Biologically inspired Hebbian plasticity engine for Sarah-Neural v1 on-device self-improvement.
 *
 * Implements three coupled local learning rules (no cloud backpropagation required):
 * 1. Oja's Normalized Hebbian Rule on a 64x64 lateral semantic concept matrix:
 *      dW[i, j] = eta * y[i] * (x[j] - y[i] * W[i, j]) - decay * W[i, j]
 * 2. BCM (Bienenstock-Cooper-Munro) Homeostatic Sliding Plasticity Threshold (theta[i]):
 *      Modulates concept selectivity via y[i] * (y[i] - theta[i]) while theta[i] tracks EMA(y[i]^2),
 *      preventing synaptic saturation and sharpening sparse semantic attractors.
 * 3. Three-Factor Reward-Modulated Hebbian Plasticity (LTP / LTD) on an 8x64 expert bridge:
 *      dH[e, j] = eta_r * reward * y[j] - decay * H[e, j]
 *    Strengthens synapses connecting co-firing semantic states to successful cognitive experts.
 */
class SarahHebbianLearner(
    private val ojaRate: Float = 0.018f,
    private val bcmRate: Float = 0.012f,
    private val rewardRate: Float = 0.045f,
    private val synapticDecay: Float = 0.0015f,
    private val weightBound: Float = 2.0f
) {

    data class HebbianTelemetry(
        val stepsTotal: Long,
        val latentFrobeniusNorm: Float,
        val bridgeFrobeniusNorm: Float,
        val activeSynapseRatio: Float,
        val meanBcmThreshold: Float = 0.15f,
        val maxBridgeWeight: Float = 0f
    )

    /**
     * Computes stabilized post-synaptic concept activation y = normalize(ReLU(W_latent * x64)).
     */
    fun activateLatentConcepts(
        hebbian: SarahWeightStorage.HebbianMatrices,
        x64: FloatArray
    ): FloatArray {
        val dim = hebbian.latentDim
        val y = FloatArray(dim)
        for (i in 0 until dim) {
            var sum = 0f
            val rowOffset = i * dim
            for (j in 0 until dim) {
                sum += hebbian.wLatent[rowOffset + j] * x64[j]
            }
            y[i] = max(0f, sum)
        }
        return l2Normalize(y)
    }

    /**
     * Unsupervised Oja + BCM homeostatic self-organization update from any observed semantic vector.
     */
    fun applyOjaConsolidation(
        hebbian: SarahWeightStorage.HebbianMatrices,
        x64: FloatArray
    ): SarahWeightStorage.HebbianMatrices {
        val dim = hebbian.latentDim
        val normX = l2Normalize(x64)
        val y = activateLatentConcepts(hebbian, normX)
        val bcm = if (hebbian.bcmThreshold.size == dim) {
            hebbian.bcmThreshold
        } else {
            FloatArray(dim) { 0.15f }
        }

        // Blend instantaneous input with short-term presynaptic eligibility trace
        for (j in 0 until dim) {
            hebbian.preTrace[j] = 0.80f * hebbian.preTrace[j] + 0.20f * normX[j]
        }

        for (i in 0 until dim) {
            val yi = y[i]
            // Update BCM homeostatic sliding threshold toward EMA(y_i^2)
            bcm[i] = (0.90f * bcm[i] + 0.10f * (yi * yi * 4.0f)).coerceIn(0.02f, 0.85f)
            if (yi <= 1e-5f) continue

            val bcmModulator = (yi - bcm[i]).coerceIn(-0.4f, 0.6f)
            val rowOffset = i * dim
            for (j in 0 until dim) {
                val wij = hebbian.wLatent[rowOffset + j]
                val pre = 0.75f * normX[j] + 0.25f * hebbian.preTrace[j]
                val ojaDelta = ojaRate * yi * (pre - yi * wij)
                val bcmDelta = bcmRate * yi * bcmModulator * pre
                val delta = ojaDelta + bcmDelta - synapticDecay * wij
                hebbian.wLatent[rowOffset + j] = (wij + delta).coerceIn(-weightBound, weightBound)
            }
        }

        return hebbian.copy(
            hebbianSteps = hebbian.hebbianSteps + 1L,
            bcmThreshold = bcm
        )
    }

    /**
     * Three-factor reward-modulated Hebbian LTP (+reward) or anti-Hebbian LTD (-reward)
     * linking co-firing concept states with the chosen cognitive expert.
     */
    fun applyRewardModulatedUpdate(
        hebbian: SarahWeightStorage.HebbianMatrices,
        x64: FloatArray,
        expertIndex: Int,
        reward: Float
    ): SarahWeightStorage.HebbianMatrices {
        val updated = applyOjaConsolidation(hebbian, x64)
        val dim = updated.latentDim
        val y = activateLatentConcepts(updated, l2Normalize(x64))
        val clampedReward = reward.coerceIn(-1f, 1f)

        for (e in 0 until updated.expertDim) {
            val rowOffset = e * dim
            val factor = if (e == expertIndex) {
                clampedReward
            } else {
                // Mild lateral inhibition on competing experts when reinforcing a winner
                -0.15f * clampedReward
            }
            for (j in 0 until dim) {
                val hij = updated.wExpertBridge[rowOffset + j]
                val delta = rewardRate * factor * y[j] - synapticDecay * hij
                updated.wExpertBridge[rowOffset + j] = (hij + delta).coerceIn(-weightBound, weightBound)
            }
        }

        return updated.copy(hebbianSteps = updated.hebbianSteps + 1L)
    }

    /**
     * Computes associative expert excitation logits H_bridge * activateLatentConcepts(x64).
     */
    fun computeAssociativeLogits(
        hebbian: SarahWeightStorage.HebbianMatrices,
        x64: FloatArray
    ): FloatArray {
        val dim = hebbian.latentDim
        val y = activateLatentConcepts(hebbian, l2Normalize(x64))
        val logits = FloatArray(hebbian.expertDim)
        for (e in 0 until hebbian.expertDim) {
            var sum = 0f
            val rowOffset = e * dim
            for (j in 0 until dim) {
                sum += hebbian.wExpertBridge[rowOffset + j] * y[j]
            }
            logits[e] = sum
        }
        return logits
    }

    fun inspectTelemetry(hebbian: SarahWeightStorage.HebbianMatrices): HebbianTelemetry {
        var latSq = 0.0
        var active = 0
        for (w in hebbian.wLatent) {
            latSq += (w * w)
            if (abs(w) > 0.02f) active++
        }
        var bridgeSq = 0.0
        var maxBridge = 0f
        for (w in hebbian.wExpertBridge) {
            bridgeSq += (w * w)
            if (abs(w) > maxBridge) maxBridge = abs(w)
            if (abs(w) > 0.02f) active++
        }
        val totalSynapses = (hebbian.wLatent.size + hebbian.wExpertBridge.size).coerceAtLeast(1)
        val meanBcm = if (hebbian.bcmThreshold.isNotEmpty()) {
            hebbian.bcmThreshold.average().toFloat()
        } else {
            0.15f
        }
        return HebbianTelemetry(
            stepsTotal = hebbian.hebbianSteps,
            latentFrobeniusNorm = sqrt(latSq).toFloat(),
            bridgeFrobeniusNorm = sqrt(bridgeSq).toFloat(),
            activeSynapseRatio = active.toFloat() / totalSynapses,
            meanBcmThreshold = meanBcm,
            maxBridgeWeight = maxBridge
        )
    }

    private fun l2Normalize(v: FloatArray): FloatArray {
        var norm = 0f
        for (value in v) norm += value * value
        val inv = 1f / sqrt(norm).coerceAtLeast(1e-6f)
        return FloatArray(v.size) { v[it] * inv }
    }
}
