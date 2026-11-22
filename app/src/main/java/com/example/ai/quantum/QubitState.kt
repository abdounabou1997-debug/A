package com.example.ai.quantum

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Complex probability amplitude z = real + i * imag.
 */
data class ComplexAmplitude(
    val real: Double,
    val imag: Double = 0.0
) {
    val magnitudeSquared: Double
        get() = real * real + imag * imag

    val magnitude: Double
        get() = sqrt(magnitudeSquared)

    val phase: Double
        get() = atan2(imag, real)

    fun conjugate(): ComplexAmplitude = ComplexAmplitude(real, -imag)

    operator fun plus(other: ComplexAmplitude): ComplexAmplitude =
        ComplexAmplitude(real + other.real, imag + other.imag)

    operator fun minus(other: ComplexAmplitude): ComplexAmplitude =
        ComplexAmplitude(real - other.real, imag - other.imag)

    operator fun times(other: ComplexAmplitude): ComplexAmplitude =
        ComplexAmplitude(
            real * other.real - imag * other.imag,
            real * other.imag + imag * other.real
        )

    operator fun times(scalar: Double): ComplexAmplitude =
        ComplexAmplitude(real * scalar, imag * scalar)

    companion object {
        val ZERO = ComplexAmplitude(0.0, 0.0)
        val ONE = ComplexAmplitude(1.0, 0.0)

        fun fromPolar(r: Double, phi: Double): ComplexAmplitude =
            ComplexAmplitude(r * cos(phi), r * sin(phi))
    }
}

/**
 * Complex-valued quantum-inspired qubit state:
 *   |ψ⟩ = (alpha + i * alphaImag)|0⟩ + (beta + i * betaImag)|1⟩
 * strictly normalized to unit norm: |α|² + |β|² = 1.0.
 *
 * Backward-compatible with real-valued construction `QubitState(alpha, beta)`
 * while supporting full complex phase rotations (`rotateZ`, `rotateBloch`) and
 * Hermitian interference `|⟨ψ|φ⟩|²`.
 */
data class QubitState(
    val alpha: Double,
    val beta: Double,
    val alphaImag: Double = 0.0,
    val betaImag: Double = 0.0
) {
    val alphaComplex: ComplexAmplitude
        get() = ComplexAmplitude(alpha, alphaImag)

    val betaComplex: ComplexAmplitude
        get() = ComplexAmplitude(beta, betaImag)

    /** Probability of collapsing to |0⟩: P(0) = |α|² = α_r² + α_i². */
    val probabilityZero: Double
        get() = (alpha * alpha + alphaImag * alphaImag).coerceIn(0.0, 1.0)

    /** Probability of collapsing to |1⟩: P(1) = |β|² = β_r² + β_i². */
    val probabilityOne: Double
        get() = (beta * beta + betaImag * betaImag).coerceIn(0.0, 1.0)

    /** Polar angle θ ∈ [0, π] on the Bloch sphere: θ = 2 arccos(|α|). */
    val blochTheta: Double
        get() = 2.0 * acos(alphaComplex.magnitude.coerceIn(0.0, 1.0))

    /** Relative azimuthal phase φ ∈ [-π, π] on the Bloch sphere: φ = arg(β) - arg(α). */
    val blochPhi: Double
        get() {
            val raw = if (alphaImag == 0.0 && betaImag == 0.0) {
                atan2(beta, alpha)
            } else {
                betaComplex.phase - alphaComplex.phase
            }
            return wrapAngle(raw)
        }

    /**
     * Returns a unit-norm copy of this qubit state guaranteeing |α|² + |β|² = 1.0.
     */
    fun normalize(): QubitState = normalizedComplex(alphaComplex, betaComplex)

    /**
     * Applies a real-plane rotation gate R(θ) on both real and imaginary components:
     *   α' = α cos(θ) - β sin(θ)
     *   β' = α sin(θ) + β cos(θ)
     */
    fun rotate(theta: Double): QubitState {
        if (!theta.isFinite() || theta == 0.0) return this
        val c = cos(theta)
        val s = sin(theta)
        val nextAlpha = alphaComplex * c - betaComplex * s
        val nextBeta = alphaComplex * s + betaComplex * c
        return normalizedComplex(nextAlpha, nextBeta)
    }

    /**
     * Applies a Z-axis phase-shift gate R_z(φ):
     *   α' = e^{-iφ/2} α
     *   β' = e^{+iφ/2} β
     * Preserves |α|² and |β|² while shifting the relative Bloch phase by φ.
     */
    fun rotateZ(phi: Double): QubitState {
        if (!phi.isFinite() || phi == 0.0) return this
        val half = phi / 2.0
        val negPhase = ComplexAmplitude(cos(half), -sin(half))
        val posPhase = ComplexAmplitude(cos(half), sin(half))
        return normalizedComplex(alphaComplex * negPhase, betaComplex * posPhase)
    }

    /**
     * Composite unitary Bloch rotation: applies polar rotation θ followed by phase shift φ.
     */
    fun rotateBloch(theta: Double, phi: Double): QubitState {
        return rotate(theta).rotateZ(phi)
    }

    /**
     * Applies the Hadamard gate H = (1/√2) [[1, 1], [1, -1]].
     */
    fun hadamard(): QubitState {
        val invSqrt2 = 1.0 / sqrt(2.0)
        val nextAlpha = (alphaComplex + betaComplex) * invSqrt2
        val nextBeta = (alphaComplex - betaComplex) * invSqrt2
        return normalizedComplex(nextAlpha, nextBeta)
    }

    /**
     * Probabilistic measurement collapse returning `true` (basis |0⟩) with probability |α|².
     */
    fun measure(random: Random = Random.Default): Boolean {
        return random.nextDouble() < probabilityZero
    }

    /**
     * Returns the post-measurement basis state |0⟩ if [measuredZero] is true, else |1⟩.
     */
    fun collapseToBasis(measuredZero: Boolean): QubitState {
        return if (measuredZero) ZERO else ONE
    }

    /**
     * Complex Hermitian quantum interference weight |⟨ψ|φ⟩|² ∈ [0, 1].
     */
    fun interferenceWith(other: QubitState): Double {
        val inner = alphaComplex.conjugate() * other.alphaComplex +
            betaComplex.conjugate() * other.betaComplex
        return inner.magnitudeSquared.coerceIn(0.0, 1.0)
    }

    companion object {
        val SUPERPOSITION = QubitState(0.7071067811865476, 0.7071067811865476)
        val ZERO = QubitState(1.0, 0.0)
        val ONE = QubitState(0.0, 1.0)

        /**
         * Safely normalizes real (a, b) into a finite unit-norm [QubitState].
         */
        fun normalized(a: Double, b: Double): QubitState {
            return normalizedComplex(ComplexAmplitude(a, 0.0), ComplexAmplitude(b, 0.0))
        }

        /**
         * Safely normalizes complex amplitudes (α, β) into a finite unit-norm [QubitState].
         */
        fun normalizedComplex(a: ComplexAmplitude, b: ComplexAmplitude): QubitState {
            val ar = if (a.real.isFinite()) a.real else 1.0
            val ai = if (a.imag.isFinite()) a.imag else 0.0
            val br = if (b.real.isFinite()) b.real else 0.0
            val bi = if (b.imag.isFinite()) b.imag else 0.0
            val normSq = ar * ar + ai * ai + br * br + bi * bi
            val norm = sqrt(normSq)
            if (!norm.isFinite() || norm < 1e-12) return ZERO
            return QubitState(
                alpha = ar / norm,
                beta = br / norm,
                alphaImag = ai / norm,
                betaImag = bi / norm
            )
        }

        /**
         * Constructs a complex-valued qubit from Bloch sphere angles (θ, φ):
         *   |ψ⟩ = cos(θ/2)|0⟩ + e^{iφ} sin(θ/2)|1⟩
         */
        fun fromBlochAngles(theta: Double, phi: Double): QubitState {
            val safeTheta = if (theta.isFinite()) theta.coerceIn(0.0, PI) else PI / 2.0
            val safePhi = if (phi.isFinite()) phi else 0.0
            val a = ComplexAmplitude(cos(safeTheta / 2.0), 0.0)
            val b = ComplexAmplitude.fromPolar(sin(safeTheta / 2.0), safePhi)
            return normalizedComplex(a, b)
        }

        /**
         * Encodes a real weight or activation scalar w ∈ [-1, 1] and optional phase into a qubit state.
         */
        fun fromWeight(weight: Float, phaseRad: Double = 0.0): QubitState {
            val safe = if (weight.isFinite()) weight.toDouble().coerceIn(-1.0, 1.0) else 0.0
            val theta = (1.0 - kotlin.math.abs(safe)) * (PI / 2.0)
            val sign = if (safe < 0.0) -1.0 else 1.0
            val base = normalized(cos(theta), sign * sin(theta))
            return if (phaseRad != 0.0) base.rotateZ(phaseRad) else base
        }

        /**
         * Superposition Index: SI = (Σ |β|²) / N ∈ [0.0, 1.0].
         */
        fun computeSuperpositionIndex(states: Collection<QubitState>): Double {
            if (states.isEmpty()) return 0.0
            val sumBetaSq = states.sumOf { it.probabilityOne }
            return (sumBetaSq / states.size.toDouble()).coerceIn(0.0, 1.0)
        }

        private fun wrapAngle(angle: Double): Double {
            var a = angle
            while (a > PI) a -= 2.0 * PI
            while (a < -PI) a += 2.0 * PI
            return a
        }
    }
}
