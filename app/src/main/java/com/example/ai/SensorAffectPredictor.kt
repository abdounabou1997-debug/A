package com.example.ai

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Emotional states predicted through novel multi-sensor kinematic fusion:
 * micro-tremor accelerometer variance + gyroscope fidget energy + ambient lux +
 * proximity distance + interaction cadence kinematics + circadian phase.
 */
enum class PredictedEmotionalState(
    val label: String,
    val shortBadge: String,
    val coachingCue: String
) {
    WIRED_ANXIOUS(
        label = "Wired / Anxious",
        shortBadge = "WIRED",
        coachingCue = "High micro-tremor and rapid cadence — ground with blunt, reassuring humor and zero fluff."
    ),
    RESTLESS_FRUSTRATED(
        label = "Restless / Frustrated",
        shortBadge = "RESTLESS",
        coachingCue = "Sharp motion spikes and punchy input — validate the annoyance with dry sarcasm and fast action."
    ),
    LATE_NIGHT_INTIMATE(
        label = "Late-Night / Intimate",
        shortBadge = "INTIMATE",
        coachingCue = "Low ambient lux, close steady hold, calm cadence — lower husky pitch, candid sultry wit."
    ),
    EXHAUSTED_DRAINED(
        label = "Exhausted / Drained",
        shortBadge = "DRAINED",
        coachingCue = "Still posture, dim light, slow cadence — soften the snark into fierce, comforting Brooklyn loyalty."
    ),
    ENERGIZED_PLAYFUL(
        label = "Energized / Playful",
        shortBadge = "PLAYFUL",
        coachingCue = "Lively grip motion and bright environment — fire back with quick one-liners and playful roasting."
    ),
    FOCUSED_LOCKED_IN(
        label = "Focused / Locked-In",
        shortBadge = "FOCUSED",
        coachingCue = "Rock-steady grip and structured cadence — stay sharp, direct, and drop a dry zinger after the answer."
    ),
    CHILL_DEADPAN(
        label = "Chill / Deadpan",
        shortBadge = "DEADPAN",
        coachingCue = "Balanced kinematic baseline — classic unbothered Max Black deadpan banter."
    )
}

data class SensorAffectSnapshot(
    val state: PredictedEmotionalState = PredictedEmotionalState.CHILL_DEADPAN,
    val arousal: Float = 0.35f,           // 0f (still/calm) .. 1f (high kinetic/cadence energy)
    val valence: Float = 0.05f,           // -1f (tense/heavy) .. +1f (upbeat/warm)
    val intimacyProximity: Float = 0.20f, // 0f (arm's length/bright) .. 1f (dim/close/late-night)
    val microTremorRms: Float = 0.08f,    // m/s^2 high-pass gravity-removed jitter
    val gyroFidgetRadPerSec: Float = 0.05f,
    val ambientLux: Float = 180f,
    val isNearFace: Boolean = false,
    val typingBurstTempo: Float = 0.35f,  // 0f (slow) .. 1f (rapid fire)
    val activeSensorsCount: Int = 0,
    val hardwareBacked: Boolean = false,
    val confidence: Float = 0.62f,
    val signalSummary: String = "Baseline kinematic calibration"
)

/**
 * Novel Sensor-Kinematic Affect Predictor for Sarah-Neural v1.
 *
 * Uses zero-permission Android hardware sensors ([Sensor.TYPE_ACCELEROMETER],
 * [Sensor.TYPE_GYROSCOPE], [Sensor.TYPE_LIGHT], [Sensor.TYPE_PROXIMITY]) fused with
 * user interaction cadence kinematics and circadian phase to infer the user's real-time
 * emotional state without requiring camera/microphone permissions.
 */
class SensorAffectPredictor(
    context: Context
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager: SensorManager? =
        runCatching { appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }.getOrNull()

    private val _snapshot = MutableStateFlow(SensorAffectSnapshot())
    val snapshot: StateFlow<SensorAffectSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var monitoring = false

    // High-pass gravity filter state for accelerometer micro-tremor extraction
    private var gravityX = 0f
    private var gravityY = 0f
    private var gravityZ = SensorManager.GRAVITY_EARTH
    private var smoothedTremorRms = 0.08f
    private var smoothedGyroMag = 0.05f
    private var latestLux = 180f
    private var latestNearFace = false
    private var registeredCount = 0

    // Interaction cadence kinematics
    private var lastInteractionMs = 0L
    private var smoothedBurstTempo = 0.35f
    private var lastLexicalValence = 0.05f
    private var lastLexicalArousal = 0.35f

    fun startMonitoring() {
        if (monitoring) return
        val sm = sensorManager ?: return
        monitoring = true
        var count = 0

        listOf(
            Sensor.TYPE_ACCELEROMETER to SensorManager.SENSOR_DELAY_UI,
            Sensor.TYPE_GYROSCOPE to SensorManager.SENSOR_DELAY_UI,
            Sensor.TYPE_LIGHT to SensorManager.SENSOR_DELAY_NORMAL,
            Sensor.TYPE_PROXIMITY to SensorManager.SENSOR_DELAY_NORMAL
        ).forEach { (type, rate) ->
            val sensor = runCatching { sm.getDefaultSensor(type) }.getOrNull()
            if (sensor != null) {
                val ok = runCatching { sm.registerListener(this, sensor, rate) }.getOrDefault(false)
                if (ok) count++
            }
        }
        registeredCount = count
        recomputeAffect(currentHour24 = currentHourOfDay())
    }

    fun stopMonitoring() {
        if (!monitoring) return
        monitoring = false
        runCatching { sensorManager?.unregisterListener(this) }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val alpha = 0.82f
                gravityX = alpha * gravityX + (1f - alpha) * event.values[0]
                gravityY = alpha * gravityY + (1f - alpha) * event.values[1]
                gravityZ = alpha * gravityZ + (1f - alpha) * event.values[2]
                val linX = event.values[0] - gravityX
                val linY = event.values[1] - gravityY
                val linZ = event.values[2] - gravityZ
                val mag = sqrt(linX * linX + linY * linY + linZ * linZ)
                smoothedTremorRms = smoothedTremorRms * 0.78f + mag * 0.22f
            }
            Sensor.TYPE_GYROSCOPE -> {
                val gx = event.values[0]
                val gy = event.values[1]
                val gz = event.values[2]
                val mag = sqrt(gx * gx + gy * gy + gz * gz)
                smoothedGyroMag = smoothedGyroMag * 0.80f + mag * 0.20f
            }
            Sensor.TYPE_LIGHT -> {
                latestLux = event.values[0].coerceAtLeast(0f)
            }
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = event.sensor.maximumRange.takeIf { it > 0f } ?: 5f
                latestNearFace = event.values[0] < (maxRange * 0.5f).coerceAtLeast(2.5f)
            }
        }
        recomputeAffect(currentHour24 = currentHourOfDay())
    }

    /**
     * Records a user interaction (typed or spoken message) to fuse cadence kinematics
     * and punctuation/lexical energy with live hardware sensor readings.
     */
    fun recordInteractionCadence(
        text: String,
        timestampMs: Long = System.currentTimeMillis(),
        hourOfDay24: Int = currentHourOfDay()
    ): SensorAffectSnapshot {
        val gapMs = if (lastInteractionMs > 0L) (timestampMs - lastInteractionMs).coerceAtLeast(150L) else 8_000L
        lastInteractionMs = timestampMs

        val instantTempo = when {
            gapMs < 2_500L -> 0.92f
            gapMs < 6_000L -> 0.72f
            gapMs < 15_000L -> 0.48f
            gapMs < 40_000L -> 0.28f
            else -> 0.16f
        }
        smoothedBurstTempo = smoothedBurstTempo * 0.55f + instantTempo * 0.45f

        val lower = text.lowercase(Locale.US)
        val exclamations = text.count { it == '!' }
        val questions = text.count { it == '?' }
        val letters = text.count { it.isLetter() }.coerceAtLeast(1)
        val upperRatio = text.count { it.isUpperCase() }.toFloat() / letters

        lastLexicalArousal = (0.28f + exclamations * 0.14f + upperRatio * 0.45f + questions * 0.05f).coerceIn(0.1f, 1f)
        lastLexicalValence = estimateLexicalValence(lower)

        return recomputeAffect(currentHour24 = hourOfDay24)
    }

    /**
     * Deterministic sensor injection helper for calibration & local JVM unit tests.
     */
    fun evaluateSignals(
        microTremorRms: Float,
        gyroFidgetRadPerSec: Float,
        ambientLux: Float,
        isNearFace: Boolean,
        typingBurstTempo: Float,
        lexicalValence: Float = 0f,
        hourOfDay24: Int = 14
    ): SensorAffectSnapshot {
        smoothedTremorRms = microTremorRms.coerceAtLeast(0f)
        smoothedGyroMag = gyroFidgetRadPerSec.coerceAtLeast(0f)
        latestLux = ambientLux.coerceAtLeast(0f)
        latestNearFace = isNearFace
        smoothedBurstTempo = typingBurstTempo.coerceIn(0f, 1f)
        lastLexicalValence = lexicalValence.coerceIn(-1f, 1f)
        lastLexicalArousal = typingBurstTempo.coerceIn(0.1f, 1f)
        return recomputeAffect(currentHour24 = hourOfDay24)
    }

    private fun recomputeAffect(currentHour24: Int): SensorAffectSnapshot {
        val tremorNorm = (smoothedTremorRms / 2.2f).coerceIn(0f, 1f)
        val gyroNorm = (smoothedGyroMag / 1.8f).coerceIn(0f, 1f)
        val isLateNight = currentHour24 >= 22 || currentHour24 <= 4
        val isDim = latestLux < 25f
        val isBright = latestLux > 160f

        // 1. Arousal fuses micro-tremor + gyro fidget + interaction cadence
        val arousal = (tremorNorm * 0.40f + gyroNorm * 0.28f + smoothedBurstTempo * 0.22f + lastLexicalArousal * 0.10f)
            .coerceIn(0f, 1f)

        // 2. Intimacy / Proximity fuses dim light + near-face + steady hold + late-night circadian phase
        val steadyBonus = (1f - tremorNorm).coerceIn(0f, 1f) * 0.22f
        val intimacyProximity = (
            (if (isDim) 0.34f else if (latestLux < 70f) 0.18f else 0.04f) +
                (if (latestNearFace) 0.26f else 0.06f) +
                (if (isLateNight) 0.22f else 0.04f) +
                steadyBonus
            ).coerceIn(0f, 1f)

        // 3. Valence fuses lexical tone + lighting warmth - tremor stress penalty
        val stressPenalty = if (tremorNorm > 0.55f && gyroNorm > 0.45f) 0.32f else 0f
        val lightWarmth = if (isBright) 0.12f else if (isDim && isLateNight) -0.05f else 0.02f
        val valence = (lastLexicalValence * 0.68f + lightWarmth - stressPenalty).coerceIn(-1f, 1f)

        val state = when {
            tremorNorm >= 0.52f && gyroNorm >= 0.45f && lastLexicalValence < -0.15f -> PredictedEmotionalState.RESTLESS_FRUSTRATED
            tremorNorm >= 0.48f && arousal >= 0.58f -> PredictedEmotionalState.WIRED_ANXIOUS
            intimacyProximity >= 0.64f && arousal <= 0.58f && valence >= -0.20f -> PredictedEmotionalState.LATE_NIGHT_INTIMATE
            isDim && tremorNorm < 0.18f && smoothedBurstTempo < 0.34f && (isLateNight || valence < -0.10f) -> PredictedEmotionalState.EXHAUSTED_DRAINED
            arousal in 0.42f..0.78f && valence >= 0.20f -> PredictedEmotionalState.ENERGIZED_PLAYFUL
            tremorNorm < 0.22f && gyroNorm < 0.20f && !isDim -> PredictedEmotionalState.FOCUSED_LOCKED_IN
            else -> PredictedEmotionalState.CHILL_DEADPAN
        }

        val confidence = (0.58f + registeredCount * 0.09f + abs(valence) * 0.08f).coerceIn(0.55f, 0.96f)
        val summary = buildString {
            append(state.shortBadge)
            append(" • lux=")
            append(latestLux.toInt())
            append(" • jitter=")
            append(String.format(Locale.US, "%.2f", smoothedTremorRms))
            if (latestNearFace) append(" • close-hold")
            if (isLateNight) append(" • late-night")
        }

        val next = SensorAffectSnapshot(
            state = state,
            arousal = arousal,
            valence = valence,
            intimacyProximity = intimacyProximity,
            microTremorRms = smoothedTremorRms,
            gyroFidgetRadPerSec = smoothedGyroMag,
            ambientLux = latestLux,
            isNearFace = latestNearFace,
            typingBurstTempo = smoothedBurstTempo,
            activeSensorsCount = registeredCount,
            hardwareBacked = registeredCount > 0,
            confidence = confidence,
            signalSummary = summary
        )
        _snapshot.value = next
        return next
    }

    private fun estimateLexicalValence(lower: String): Float {
        val positiveCues = listOf("love", "awesome", "great", "haha", "lol", "funny", "excited", "hot", "sexy", "horny", "desire", "lust", "nice", "happy", "thanks", "amazing", "cool")
        val negativeCues = listOf("stressed", "tired", "exhausted", "hate", "angry", "anxious", "sad", "depressed", "annoyed", "overwhelmed", "broken", "failed", "ugh", "hurt", "lonely", "scared")
        val posHits = positiveCues.count { lower.contains(it) }
        val negHits = negativeCues.count { lower.contains(it) }
        return ((posHits - negHits) * 0.35f).coerceIn(-0.9f, 0.9f)
    }

    private fun currentHourOfDay(): Int =
        runCatching { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }.getOrDefault(14)
}
