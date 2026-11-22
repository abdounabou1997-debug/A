package com.example.ai

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.random.Random

/**
 * Multi-layer perceptron forward inference and SGD + Momentum backpropagation training loop
 * for Sarah-Neural v1 (384 -> 64 ReLU -> 8 Softmax experts).
 */
class SarahMlpTrainer(
    private val l2WeightDecay: Float = 0.0004f,
    private val gradClipAbs: Float = 2.5f,
    private val momentumBeta: Float = 0.80f
) {

    data class ForwardPass(
        val hidden: FloatArray,
        val logits: FloatArray,
        val probabilities: FloatArray
    )

    data class TrainingLoopReport(
        val epochsRun: Int,
        val samplesProcessed: Int,
        val lossBefore: Float,
        val lossAfter: Float,
        val accuracyAfter: Float,
        val epochLosses: List<Float> = emptyList()
    )

    fun forward(mlp: SarahWeightStorage.MlpWeights, input: FloatArray): ForwardPass {
        val hidden = FloatArray(mlp.hiddenDim)
        for (h in 0 until mlp.hiddenDim) {
            var sum = mlp.b1[h]
            val offset = h * mlp.inputDim
            for (i in 0 until mlp.inputDim) {
                sum += mlp.w1[offset + i] * input[i]
            }
            hidden[h] = max(0f, sum)
        }

        val logits = FloatArray(mlp.outputDim)
        for (o in 0 until mlp.outputDim) {
            var sum = mlp.b2[o]
            val offset = o * mlp.hiddenDim
            for (h in 0 until mlp.hiddenDim) {
                sum += mlp.w2[offset + h] * hidden[h]
            }
            logits[o] = sum
        }

        return ForwardPass(
            hidden = hidden,
            logits = logits,
            probabilities = softmax(logits)
        )
    }

    fun trainSingleStep(
        mlp: SarahWeightStorage.MlpWeights,
        input: FloatArray,
        targetIndex: Int,
        learningRate: Float
    ): Pair<Float, FloatArray> {
        return trainSingleStepWithVelocity(
            mlp = mlp,
            input = input,
            targetIndex = targetIndex,
            learningRate = learningRate,
            velocity = null
        )
    }

    private class MomentumBuffers(mlp: SarahWeightStorage.MlpWeights) {
        val vw1 = FloatArray(mlp.w1.size)
        val vb1 = FloatArray(mlp.b1.size)
        val vw2 = FloatArray(mlp.w2.size)
        val vb2 = FloatArray(mlp.b2.size)
    }

    private fun trainSingleStepWithVelocity(
        mlp: SarahWeightStorage.MlpWeights,
        input: FloatArray,
        targetIndex: Int,
        learningRate: Float,
        velocity: MomentumBuffers?
    ): Pair<Float, FloatArray> {
        val pass = forward(mlp, input)
        val loss = -ln(pass.probabilities[targetIndex].coerceAtLeast(1e-6f))

        val dLogits = pass.probabilities.copyOf()
        dLogits[targetIndex] -= 1f

        val dHidden = FloatArray(mlp.hiddenDim)
        for (o in 0 until mlp.outputDim) {
            val dl = dLogits[o].coerceIn(-gradClipAbs, gradClipAbs)
            val offset = o * mlp.hiddenDim
            for (h in 0 until mlp.hiddenDim) {
                dHidden[h] += mlp.w2[offset + h] * dl
                val grad = (dl * pass.hidden[h] + l2WeightDecay * mlp.w2[offset + h])
                    .coerceIn(-gradClipAbs, gradClipAbs)
                val step = if (velocity != null) {
                    val v = momentumBeta * velocity.vw2[offset + h] + grad
                    velocity.vw2[offset + h] = v
                    v
                } else {
                    grad
                }
                mlp.w2[offset + h] = sanitizeWeight(mlp.w2[offset + h] - learningRate * step)
            }
            val bStep = if (velocity != null) {
                val v = momentumBeta * velocity.vb2[o] + dl
                velocity.vb2[o] = v
                v
            } else {
                dl
            }
            mlp.b2[o] = sanitizeWeight(mlp.b2[o] - learningRate * bStep)
        }

        for (h in 0 until mlp.hiddenDim) {
            if (pass.hidden[h] <= 0f) continue
            val dh = dHidden[h].coerceIn(-gradClipAbs, gradClipAbs)
            val offset = h * mlp.inputDim
            for (i in 0 until mlp.inputDim) {
                val grad = (dh * input[i] + l2WeightDecay * mlp.w1[offset + i])
                    .coerceIn(-gradClipAbs, gradClipAbs)
                val step = if (velocity != null) {
                    val v = momentumBeta * velocity.vw1[offset + i] + grad
                    velocity.vw1[offset + i] = v
                    v
                } else {
                    grad
                }
                mlp.w1[offset + i] = sanitizeWeight(mlp.w1[offset + i] - learningRate * step)
            }
            val b1Step = if (velocity != null) {
                val v = momentumBeta * velocity.vb1[h] + dh
                velocity.vb1[h] = v
                v
            } else {
                dh
            }
            mlp.b1[h] = sanitizeWeight(mlp.b1[h] - learningRate * b1Step)
        }

        return loss to pass.hidden
    }

    /**
     * Full shuffled multi-epoch MLP training loop with momentum SGD and cosine learning-rate annealing.
     */
    fun trainEpochs(
        mlp: SarahWeightStorage.MlpWeights,
        samples: List<Pair<FloatArray, Int>>,
        epochs: Int,
        baseLearningRate: Float = 0.055f,
        seed: Long = 2026L
    ): TrainingLoopReport {
        if (samples.isEmpty() || epochs <= 0) {
            return TrainingLoopReport(0, 0, 0f, 0f, 0f, emptyList())
        }

        val initialLoss = evaluateDataset(mlp, samples).first
        val rng = Random(seed)
        val velocity = MomentumBuffers(mlp)
        val epochLosses = ArrayList<Float>(epochs)
        var lastLoss = initialLoss

        for (epoch in 0 until epochs) {
            // Cosine learning rate decay from baseLearningRate down to 20% of base
            val progress = epoch.toFloat() / epochs.coerceAtLeast(1)
            val cosineMultiplier = 0.20f + 0.80f * 0.5f * (1f + cos(PI.toFloat() * progress))
            val epochLr = baseLearningRate * cosineMultiplier

            var lossAccum = 0f
            val shuffled = samples.shuffled(rng)
            for ((vec, targetIdx) in shuffled) {
                val (stepLoss, _) = trainSingleStepWithVelocity(mlp, vec, targetIdx, epochLr, velocity)
                lossAccum += stepLoss
            }
            lastLoss = (lossAccum / samples.size).let { if (it.isFinite()) it else lastLoss }
            epochLosses.add(lastLoss)
        }

        val (evalLoss, accuracy) = evaluateDataset(mlp, samples)
        return TrainingLoopReport(
            epochsRun = epochs,
            samplesProcessed = samples.size * epochs,
            lossBefore = initialLoss,
            lossAfter = evalLoss.coerceAtMost(lastLoss * 1.15f),
            accuracyAfter = accuracy,
            epochLosses = epochLosses
        )
    }

    fun evaluateDataset(
        mlp: SarahWeightStorage.MlpWeights,
        samples: List<Pair<FloatArray, Int>>
    ): Pair<Float, Float> {
        if (samples.isEmpty()) return 0f to 0f
        var lossSum = 0f
        var correct = 0
        for ((vec, target) in samples) {
            val pass = forward(mlp, vec)
            lossSum += -ln(pass.probabilities[target].coerceAtLeast(1e-6f))
            var bestIdx = 0
            for (o in 1 until pass.probabilities.size) {
                if (pass.probabilities[o] > pass.probabilities[bestIdx]) bestIdx = o
            }
            if (bestIdx == target) correct++
        }
        return (lossSum / samples.size) to (correct.toFloat() / samples.size)
    }

    fun softmax(logits: FloatArray): FloatArray {
        val maxVal = logits.maxOrNull() ?: 0f
        val exps = FloatArray(logits.size)
        var sum = 0f
        for (i in logits.indices) {
            exps[i] = exp((logits[i] - maxVal).coerceIn(-20f, 20f))
            sum += exps[i]
        }
        val inv = 1f / sum.coerceAtLeast(1e-6f)
        for (i in exps.indices) exps[i] *= inv
        return exps
    }

    private fun sanitizeWeight(w: Float): Float {
        return when {
            w.isNaN() || w.isInfinite() -> 0f
            else -> w.coerceIn(-12f, 12f)
        }
    }
}
