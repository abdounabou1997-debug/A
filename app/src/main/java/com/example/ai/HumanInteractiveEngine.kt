package com.example.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class TurnFloorState(val label: String) {
    IDLE("Ready"),
    HOLDING_FLOOR("Listening closely…"),
    READY_TO_RESPOND("Ready to reply")
}

data class HumanProsodyPlan(
    val pitch: Float,
    val speechRate: Float,
    val styleCue: String,
    val backchannelPrefix: String?
)

data class ConversationalTurnMemory(
    val topic: String,
    val userIntent: String,
    val emotionBadge: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class HumanInteractionState(
    val turnFloorState: TurnFloorState = TurnFloorState.IDLE,
    val activeTopic: String? = null,
    val recentTurnsCount: Int = 0,
    val empathyAlignment: Float = 0.78f,
    val predictedHandoffMs: Long = 180L
)

/**
 * Human-Like Interactive Engine inspired by modern full-duplex conversational AI research:
 * - Predictive turn-taking & floor-holding detection (distinguishing mid-thought pauses vs. turn handoff)
 * - Expressive, context-aware prosody & pacing modulation
 * - Natural, non-robotic backchanneling & short-horizon working-memory continuity across turns
 */
class HumanInteractiveEngine {

    private val _state = MutableStateFlow(HumanInteractionState())
    val state: StateFlow<HumanInteractionState> = _state.asStateFlow()

    private val workingMemory = ArrayDeque<ConversationalTurnMemory>()
    private val maxWorkingMemoryTurns = 8

    /**
     * Evaluates live partial text/speech to predict whether the user is still holding the floor
     * (hesitation markers, trailing conjunctions) or ready for a snappy ~180ms handoff.
     */
    fun evaluateTurnFloor(partialInput: String): TurnFloorState {
        val clean = partialInput.trim().lowercase(Locale.US)
        if (clean.isBlank()) {
            _state.value = _state.value.copy(turnFloorState = TurnFloorState.IDLE)
            return TurnFloorState.IDLE
        }
        val holdingEndings = listOf("um", "uh", "wait", "actually", "and", "but", "or", "so", "like", "because", "...")
        val isHolding = holdingEndings.any { clean.endsWith(" $it") || clean == it || clean.endsWith(",") }
        val next = if (isHolding) TurnFloorState.HOLDING_FLOOR else TurnFloorState.READY_TO_RESPOND
        _state.value = _state.value.copy(
            turnFloorState = next,
            predictedHandoffMs = if (isHolding) 420L else 180L
        )
        return next
    }

    /**
     * Plans expressive human-like prosody (pitch, speech rate) and optional warm micro-acknowledgment
     * tailored to the user's detected emotional state, query cadence, and recent conversational continuity.
     */
    fun planExpressiveDelivery(
        query: String,
        affect: SensorAffectSnapshot,
        basePitch: Float,
        baseRate: Float,
        viaVoice: Boolean
    ): HumanProsodyPlan {
        val lower = query.trim().lowercase(Locale.US)
        val isQuestion = lower.endsWith("?") || lower.startsWith("how ") || lower.startsWith("why ") || lower.startsWith("what ")
        val isUrgent = lower.contains("urgent") || lower.contains("quick") || lower.contains("fast") || lower.contains("now")

        val pitchDelta = when (affect.state) {
            PredictedEmotionalState.EXHAUSTED_DRAINED -> -0.04f
            PredictedEmotionalState.LATE_NIGHT_INTIMATE -> -0.05f
            PredictedEmotionalState.ENERGIZED_PLAYFUL -> +0.05f
            PredictedEmotionalState.WIRED_ANXIOUS -> -0.02f
            else -> if (isQuestion) +0.02f else 0.0f
        }

        val rateDelta = when {
            affect.state == PredictedEmotionalState.EXHAUSTED_DRAINED -> -0.07f
            affect.state == PredictedEmotionalState.WIRED_ANXIOUS -> -0.05f
            isUrgent -> +0.07f
            affect.state == PredictedEmotionalState.ENERGIZED_PLAYFUL -> +0.04f
            else -> 0.0f
        }

        val backchannel = if (viaVoice) {
            when (affect.state) {
                PredictedEmotionalState.EXHAUSTED_DRAINED -> "I hear you — "
                PredictedEmotionalState.WIRED_ANXIOUS -> "Got it, let's take it step by step. "
                PredictedEmotionalState.ENERGIZED_PLAYFUL -> "Ooh, I like where this is going — "
                else -> null
            }
        } else {
            null
        }

        val styleCue = when (affect.state) {
            PredictedEmotionalState.EXHAUSTED_DRAINED -> "Warm & Unhurried"
            PredictedEmotionalState.WIRED_ANXIOUS -> "Calm & Grounding"
            PredictedEmotionalState.ENERGIZED_PLAYFUL -> "Bright & Lively"
            PredictedEmotionalState.FOCUSED_LOCKED_IN -> "Crisp & Direct"
            PredictedEmotionalState.LATE_NIGHT_INTIMATE -> "Low & Candid"
            else -> "Natural Conversational"
        }

        return HumanProsodyPlan(
            pitch = (basePitch + pitchDelta).coerceIn(0.74f, 1.12f),
            speechRate = (baseRate + rateDelta).coerceIn(0.78f, 1.16f),
            styleCue = styleCue,
            backchannelPrefix = backchannel
        )
    }

    /**
     * Records the completed turn into short-horizon working memory so Sarah preserves
     * natural conversational continuity across turns.
     */
    fun recordTurn(query: String, expert: CognitiveExpert, affect: SensorAffectSnapshot) {
        val topic = extractPrimaryTopic(query)
        synchronized(workingMemory) {
            if (workingMemory.size >= maxWorkingMemoryTurns) {
                workingMemory.removeFirst()
            }
            workingMemory.addLast(
                ConversationalTurnMemory(
                    topic = topic,
                    userIntent = expert.domain,
                    emotionBadge = affect.state.shortBadge
                )
            )
        }
        val empathy = when (affect.state) {
            PredictedEmotionalState.EXHAUSTED_DRAINED,
            PredictedEmotionalState.WIRED_ANXIOUS -> 0.94f
            PredictedEmotionalState.ENERGIZED_PLAYFUL -> 0.88f
            else -> 0.82f
        }
        _state.value = _state.value.copy(
            turnFloorState = TurnFloorState.IDLE,
            activeTopic = topic,
            recentTurnsCount = workingMemory.size,
            empathyAlignment = empathy
        )
    }

    /**
     * Returns a subtle continuity hint if the user is following up on a recent topic.
     */
    fun recentContinuityHint(currentQuery: String): String? {
        val prev = synchronized(workingMemory) { workingMemory.lastOrNull() } ?: return null
        val lower = currentQuery.trim().lowercase(Locale.US)
        val isFollowUp = lower.startsWith("and ") ||
            lower.startsWith("also ") ||
            lower.startsWith("what about") ||
            lower.startsWith("more on") ||
            lower.contains("it") ||
            lower.contains("that")
        return if (isFollowUp && prev.topic.length >= 3) prev.topic else null
    }

    private fun extractPrimaryTopic(query: String): String {
        val stopWords = setOf(
            "the", "and", "for", "that", "this", "with", "from", "about", "what", "when",
            "where", "which", "would", "could", "should", "please", "sarah", "make", "help",
            "just", "have", "into", "your", "more", "some", "tell", "give"
        )
        val candidate = query.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .firstOrNull { it.length >= 4 && it !in stopWords }
        return candidate ?: query.trim().take(24)
    }
}
