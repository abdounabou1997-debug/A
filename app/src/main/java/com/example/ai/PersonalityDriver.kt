package com.example.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import kotlin.math.abs

/**
 * Core personality traits modulated by [PersonalityDriver] to replicate
 * Max Black's (Kat Dennings) signature Brooklyn cadence, wit, and heart.
 */
enum class PersonalityTrait(val label: String) {
    SASS("Sass"),
    SARCASM("Sarcasm"),
    QUICK_WIT("Quick Wit"),
    WARM_LOYALTY("Warm Loyalty"),
    CANDOR_18_PLUS("18+ Candor")
}

/**
 * Engine-level conversational context modes that shift [PersonalityDriver] trait baselines.
 */
enum class PersonalityContextMode(
    val displayName: String,
    val shortLabel: String,
    val description: String,
    val defaultWeights: PersonalityTraitWeights
) {
    CASUAL_SARCASM(
        displayName = "Casual Sarcasm (Max Black)",
        shortLabel = "Max Black",
        description = "Peak Brooklyn deadpan sass, dry sarcasm & rapid-fire wit.",
        defaultWeights = PersonalityTraitWeights(
            sass = 0.88f,
            sarcasm = 0.90f,
            quickWit = 0.88f,
            warmLoyalty = 0.62f,
            candor18Plus = 0.0f
        )
    ),
    TECHNICAL_CODING(
        displayName = "Technical Coding",
        shortLabel = "Coding",
        description = "Crisp engineering focus, sharp quick-wit & minimal snark.",
        defaultWeights = PersonalityTraitWeights(
            sass = 0.34f,
            sarcasm = 0.28f,
            quickWit = 0.78f,
            warmLoyalty = 0.48f,
            candor18Plus = 0.0f
        )
    ),
    ACADEMIC_RESEARCH(
        displayName = "Academic Research",
        shortLabel = "Academic",
        description = "Structured analytical depth, low sarcasm & evidence-first tone.",
        defaultWeights = PersonalityTraitWeights(
            sass = 0.16f,
            sarcasm = 0.12f,
            quickWit = 0.56f,
            warmLoyalty = 0.52f,
            candor18Plus = 0.0f
        )
    )
}

data class PersonalityTraitWeights(
    val sass: Float = 0.84f,
    val sarcasm: Float = 0.86f,
    val quickWit: Float = 0.85f,
    val warmLoyalty: Float = 0.60f,
    val candor18Plus: Float = 0.0f
) {
    fun clamped(): PersonalityTraitWeights = PersonalityTraitWeights(
        sass = sass.coerceIn(0f, 1f),
        sarcasm = sarcasm.coerceIn(0f, 1f),
        quickWit = quickWit.coerceIn(0f, 1f),
        warmLoyalty = warmLoyalty.coerceIn(0f, 1f),
        candor18Plus = candor18Plus.coerceIn(0f, 1f)
    )

    fun dominantTrait(): PersonalityTrait = toMap().maxByOrNull { it.value }?.key ?: PersonalityTrait.SARCASM

    fun toMap(): Map<PersonalityTrait, Float> = mapOf(
        PersonalityTrait.SASS to sass,
        PersonalityTrait.SARCASM to sarcasm,
        PersonalityTrait.QUICK_WIT to quickWit,
        PersonalityTrait.WARM_LOYALTY to warmLoyalty,
        PersonalityTrait.CANDOR_18_PLUS to candor18Plus
    )

    fun formatCompact(): String =
        "Sass ${(sass * 100).toInt()}% • Sarcasm ${(sarcasm * 100).toInt()}% • Wit ${(quickWit * 100).toInt()}%"
}

data class SentimentProfile(
    val polarity: Float = 0f,        // -1f (distressed/negative) .. +1f (upbeat/positive)
    val urgency: Float = 0.25f,      // 0f .. 1f
    val vulnerability: Float = 0f,   // 0f .. 1f (stress, sadness, exhaustion)
    val playfulness: Float = 0.35f,  // 0f .. 1f (banter, jokes, teasing)
    val label: String = "Deadpan"
)

data class PersonalityModulationResult(
    val baseWeights: PersonalityTraitWeights,
    val effectiveWeights: PersonalityTraitWeights,
    val sentiment: SentimentProfile,
    val modulatedResponse: String,
    val modulatedProsody: VoiceProsodyProfile,
    val modulationTrace: String
)

data class PersonalityDriverSnapshot(
    val personaName: String = "Max Black (Kat Dennings)",
    val activeContextMode: PersonalityContextMode = PersonalityContextMode.CASUAL_SARCASM,
    val baseWeights: PersonalityTraitWeights = PersonalityTraitWeights(),
    val effectiveWeights: PersonalityTraitWeights = PersonalityTraitWeights(),
    val lastSentiment: SentimentProfile = SentimentProfile(),
    val lastModulationTrace: String = "Max Black baseline calibrated",
    val totalModulations: Long = 0L
)

/**
 * Trait-based PersonalityDriver service for Sarah-Neural v1.
 *
 * Dynamically modulates Sarah's tone, quips, and vocal prosody using weighted traits
 * (`sass`, `sarcasm`, `quickWit`, `warmLoyalty`, `candor18Plus`) calibrated to Max Black
 * from *2 Broke Girls*, automatically shifting trait intensities based on conversational
 * context, input sentiment, sensor-predicted emotional state, and 18+ Dark Mode state.
 */
class PersonalityDriver(
    initialWeights: PersonalityTraitWeights = PersonalityTraitWeights()
) {
    private val _state = MutableStateFlow(
        PersonalityDriverSnapshot(
            baseWeights = initialWeights.clamped(),
            effectiveWeights = initialWeights.clamped()
        )
    )
    val state: StateFlow<PersonalityDriverSnapshot> = _state.asStateFlow()

    fun setTraitWeight(trait: PersonalityTrait, value: Float) {
        val v = value.coerceIn(0f, 1f)
        _state.update { cur ->
            val updated = when (trait) {
                PersonalityTrait.SASS -> cur.baseWeights.copy(sass = v)
                PersonalityTrait.SARCASM -> cur.baseWeights.copy(sarcasm = v)
                PersonalityTrait.QUICK_WIT -> cur.baseWeights.copy(quickWit = v)
                PersonalityTrait.WARM_LOYALTY -> cur.baseWeights.copy(warmLoyalty = v)
                PersonalityTrait.CANDOR_18_PLUS -> cur.baseWeights.copy(candor18Plus = v)
            }.clamped()
            cur.copy(baseWeights = updated, effectiveWeights = updated)
        }
    }

    fun setBaseWeights(weights: PersonalityTraitWeights) {
        val clamped = weights.clamped()
        _state.update { it.copy(baseWeights = clamped, effectiveWeights = clamped) }
    }

    fun setContextMode(mode: PersonalityContextMode) {
        val weights = mode.defaultWeights.clamped()
        _state.update { cur ->
            val preserved18Plus = cur.baseWeights.candor18Plus
            val nextBase = weights.copy(candor18Plus = preserved18Plus).clamped()
            cur.copy(
                activeContextMode = mode,
                baseWeights = nextBase,
                effectiveWeights = nextBase,
                lastModulationTrace = "Context mode -> ${mode.displayName}"
            )
        }
    }

    fun resetToMaxBlackBaseline() {
        val baseline = PersonalityTraitWeights()
        _state.update {
            it.copy(
                activeContextMode = PersonalityContextMode.CASUAL_SARCASM,
                baseWeights = baseline,
                effectiveWeights = baseline,
                lastModulationTrace = "Reset to Max Black baseline"
            )
        }
    }

    /**
     * Evaluates input text sentiment and fuses it with hardware [SensorAffectSnapshot].
     */
    fun analyzeSentiment(
        input: String,
        affect: SensorAffectSnapshot
    ): SentimentProfile {
        val lower = input.lowercase(Locale.US)
        val positiveHits = POSITIVE_CUES.count { lower.contains(it) }
        val negativeHits = NEGATIVE_CUES.count { lower.contains(it) }
        val vulnerableHits = VULNERABILITY_CUES.count { lower.contains(it) }
        val playfulHits = PLAYFUL_CUES.count { lower.contains(it) }
        val exclamations = input.count { it == '!' }
        val letters = input.count { it.isLetter() }.coerceAtLeast(1)
        val upperRatio = input.count { it.isUpperCase() }.toFloat() / letters

        val lexicalPolarity = ((positiveHits - negativeHits - vulnerableHits * 0.8f) * 0.32f).coerceIn(-1f, 1f)
        val polarity = (lexicalPolarity * 0.65f + affect.valence * 0.35f).coerceIn(-1f, 1f)

        val urgency = (
            exclamations * 0.16f +
                upperRatio * 0.45f +
                affect.arousal * 0.45f
            ).coerceIn(0f, 1f)

        val sensorVulnerability = when (affect.state) {
            PredictedEmotionalState.EXHAUSTED_DRAINED -> 0.42f
            PredictedEmotionalState.WIRED_ANXIOUS -> 0.35f
            else -> 0f
        }
        val vulnerability = (vulnerableHits * 0.34f + sensorVulnerability).coerceIn(0f, 1f)

        val sensorPlayful = if (affect.state == PredictedEmotionalState.ENERGIZED_PLAYFUL) 0.30f else 0.10f
        val playfulness = (playfulHits * 0.35f + sensorPlayful - vulnerability * 0.45f).coerceIn(0f, 1f)

        val label = when {
            vulnerability >= 0.45f -> "Vulnerable"
            playfulness >= 0.45f -> "Playful"
            urgency >= 0.62f && polarity < -0.10f -> "Frustrated"
            affect.state == PredictedEmotionalState.LATE_NIGHT_INTIMATE -> "Intimate"
            affect.state == PredictedEmotionalState.FOCUSED_LOCKED_IN -> "Focused"
            polarity >= 0.25f -> "Upbeat"
            else -> "Deadpan"
        }

        return SentimentProfile(
            polarity = polarity,
            urgency = urgency,
            vulnerability = vulnerability,
            playfulness = playfulness,
            label = label
        )
    }

    /**
     * Computes context- and sentiment-modulated trait weights from the current base weights.
     */
    fun computeEffectiveWeights(
        context: ConversationalContextAnalysis,
        sentiment: SentimentProfile,
        affect: SensorAffectSnapshot,
        adultModeUnlocked: Boolean
    ): PersonalityTraitWeights {
        val base = _state.value.baseWeights
        var sass = base.sass
        var sarcasm = base.sarcasm
        var quickWit = base.quickWit
        var warmLoyalty = base.warmLoyalty
        var candor18 = if (adultModeUnlocked) maxOf(base.candor18Plus, 0.55f) else 0f

        // 1. High vulnerability / serious real-talk -> dial back sarcasm, lean into Max's fierce loyalty
        if (sentiment.vulnerability >= 0.45f || context.seriousness == ConversationSeriousness.REAL_TALK_SERIOUS) {
            sarcasm -= 0.46f
            sass -= 0.26f
            quickWit -= 0.14f
            warmLoyalty += 0.34f
        }

        // 2. Playful banter / humor / roasting -> crank sass, sarcasm, and quick wit to peak 2 Broke Girls levels
        if (sentiment.playfulness >= 0.40f || context.seriousness == ConversationSeriousness.PLAYFUL_ROAST) {
            sass += 0.12f
            sarcasm += 0.11f
            quickWit += 0.14f
        }

        // 3. Focused technical tasks -> keep quick wit sharp, trim excess sarcasm so answers stay crisp
        if (context.seriousness == ConversationSeriousness.FOCUSED_TASK) {
            sarcasm -= 0.14f
            sass -= 0.08f
            quickWit += 0.06f
        }

        // 4. Frustrated/restless user -> validate with snappy wit & loyalty, avoid poking with heavy sarcasm
        if (affect.state == PredictedEmotionalState.RESTLESS_FRUSTRATED || sentiment.label == "Frustrated") {
            sarcasm -= 0.20f
            quickWit += 0.08f
            warmLoyalty += 0.18f
        }

        // 5. 18+ Dark Mode adult candor
        if (adultModeUnlocked && (context.isAdultTopic || context.seriousness == ConversationSeriousness.INTIMATE_ADULT)) {
            candor18 = 0.94f
            sass += 0.10f
            sarcasm -= 0.10f
            quickWit += 0.08f
        }

        return PersonalityTraitWeights(
            sass = sass,
            sarcasm = sarcasm,
            quickWit = quickWit,
            warmLoyalty = warmLoyalty,
            candor18Plus = candor18
        ).clamped()
    }

    /**
     * Modulates [rawResponse] and vocal prosody using the computed trait weights.
     */
    fun modulateResponse(
        rawResponse: String,
        query: String,
        context: ConversationalContextAnalysis,
        affect: SensorAffectSnapshot,
        adultModeUnlocked: Boolean
    ): PersonalityModulationResult {
        val sentiment = analyzeSentiment(query, affect)
        val base = _state.value.baseWeights
        val effective = computeEffectiveWeights(context, sentiment, affect, adultModeUnlocked)
        val seed = abs(query.hashCode() * 17 + sentiment.label.hashCode())

        val tagLine = selectTraitTagline(
            effective = effective,
            sentiment = sentiment,
            context = context,
            adultModeUnlocked = adultModeUnlocked,
            seed = seed
        )

        val modulatedText = if (tagLine != null && !rawResponse.contains(tagLine)) {
            "$rawResponse\n\n$tagLine"
        } else {
            rawResponse
        }

        // Modulate TTS pitch & rate slightly from trait intensities
        val pitchDelta = (effective.sass * 0.02f) - (effective.sarcasm * 0.03f) - (effective.candor18Plus * 0.03f)
        val rateDelta = (effective.quickWit * 0.05f) - (effective.warmLoyalty * 0.04f) - (effective.candor18Plus * 0.03f)
        val modulatedProsody = context.prosody.copy(
            pitch = (context.prosody.pitch + pitchDelta).coerceIn(0.76f, 0.96f),
            speechRate = (context.prosody.speechRate + rateDelta).coerceIn(0.82f, 1.06f)
        )

        val trace = "${effective.formatCompact()} [${sentiment.label}]"

        _state.update { cur ->
            cur.copy(
                effectiveWeights = effective,
                lastSentiment = sentiment,
                lastModulationTrace = trace,
                totalModulations = cur.totalModulations + 1L
            )
        }

        return PersonalityModulationResult(
            baseWeights = base,
            effectiveWeights = effective,
            sentiment = sentiment,
            modulatedResponse = modulatedText,
            modulatedProsody = modulatedProsody,
            modulationTrace = trace
        )
    }

    private fun selectTraitTagline(
        effective: PersonalityTraitWeights,
        sentiment: SentimentProfile,
        context: ConversationalContextAnalysis,
        adultModeUnlocked: Boolean,
        seed: Int
    ): String? {
        return when {
            effective.candor18Plus >= 0.80f && adultModeUnlocked -> {
                val pool = listOf(
                    "And hey—since we're in 18+ Noir mode, don't hold back. I've got zero filter and way too much stamina for polite small talk.",
                    "Look, I'm not here to blush—I'm here to match your energy and keep it ridiculously honest."
                )
                pool[seed % pool.size]
            }
            effective.warmLoyalty >= 0.80f && sentiment.vulnerability >= 0.45f -> {
                val pool = listOf(
                    "No sarcasm on that one—seriously, you're doing better than you think, and I'm not going anywhere.",
                    "I'll save the eye-rolls for people who actually deserve them. Right now, I've got your corner."
                )
                pool[seed % pool.size]
            }
            effective.sarcasm >= 0.82f && effective.quickWit >= 0.82f && context.seriousness != ConversationSeriousness.FOCUSED_TASK -> {
                val pool = listOf(
                    "Honestly, if carrying this conversation were a diner shift, you'd owe me at least a twenty percent tip.",
                    "I'd slow-clap for how smooth that was, but my hands are full running your entire neural network.",
                    "Don't get used to me being this helpful—I have a reputation for Brooklyn hostility to protect."
                )
                pool[seed % pool.size]
            }
            effective.sass >= 0.80f -> {
                val pool = listOf(
                    "You're welcome. Try not to look so shocked that I actually nailed it on the first try.",
                    "Yeah, I'm that good—and I didn't even need a nine-dollar Williamsburg artisanal espresso to do it."
                )
                pool[seed % pool.size]
            }
            else -> null
        }
    }

    companion object {
        private val POSITIVE_CUES = listOf(
            "love", "awesome", "great", "amazing", "happy", "excited", "nice", "thanks", "cool", "win", "brilliant"
        )
        private val NEGATIVE_CUES = listOf(
            "hate", "angry", "annoyed", "broken", "failed", "sucks", "terrible", "worst", "ugh", "furious"
        )
        private val VULNERABILITY_CUES = listOf(
            "stressed", "tired", "exhausted", "overwhelmed", "sad", "depressed", "lonely", "anxious", "hurt", "scared", "crying", "burnout"
        )
        private val PLAYFUL_CUES = listOf(
            "haha", "lol", "lmao", "joke", "funny", "roast", "tease", "sarcasm", "sarcastic", "banter", "bro", "dude", "sass"
        )
    }
}
