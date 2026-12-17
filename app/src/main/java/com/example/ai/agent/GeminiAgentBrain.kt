package com.example.ai.agent

import com.example.ai.v2.SarahGeminiHybridBrain

/** Adapts the cloud brain to the loop's [AgentBrain] contract. */
class GeminiAgentBrain(private val brain: SarahGeminiHybridBrain) : AgentBrain {
    override suspend fun step(system: String, transcript: String): Result<String> =
        brain.completeAgentStep(system, transcript)
}
