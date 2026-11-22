package com.example.ai.quantum

import com.example.ai.BatteryPowerSnapshot
import com.example.ai.CognitiveExpert
import com.example.ai.HumanInteractiveEngine
import com.example.ai.PersonalityTraitWeights
import com.example.ai.PredictedEmotionalState
import com.example.ai.SarahConversationalAction
import com.example.ai.SarahConversationalRouter
import com.example.ai.SensorAffectSnapshot
import com.example.ai.TurnFloorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class QuantumThinkingAndHumanEngineTest {

    @Test
    fun quantumThinkingEngine_adaptsComputeDepthAndAmplifiesWinningSkill() {
        val engine = QuantumThinkingEngine()
        val emb = FloatArray(384) { i -> if (i % 4 == 0) 0.4f else -0.1f }
        val dist = mapOf(
            CognitiveExpert.CODING_GITHUB to 0.72f,
            CognitiveExpert.EMPATHIC_CHAT to 0.14f
        )

        // Complex architectural query -> DEEP_STRENGTH
        val deep = engine.think(
            query = "Compare and architect a quantum algorithm to optimize speed and analyze trade-offs in our system",
            embedding384 = emb,
            expertDistribution = dist,
            matchedFacts = emptyList(),
            personalityWeights = PersonalityTraitWeights(),
            batterySnapshot = BatteryPowerSnapshot(batteryPercent = 85, isCharging = false)
        )
        assertEquals(QuantumPerformanceProfile.DEEP_STRENGTH, deep.profileUsed)
        assertEquals(4, deep.groverIterationsRun)
        val probSum = deep.amplifiedHypotheses.sumOf { it.probability }
        assertTrue("Grover hypothesis probabilities must sum to 1.0 (was $probSum)", abs(probSum - 1.0) < 1e-6)
        assertTrue("Coherence must be in [0, 1]", deep.coherenceScore in 0.0..1.0)
        assertTrue("Deep mode should synthesize reasoning brief", deep.reasoningBrief.isNotBlank())

        // Low battery -> auto-governor drops to SPEED_REFLEX for balanced performance
        val eco = engine.think(
            query = "Compare and architect a quantum algorithm to optimize speed",
            embedding384 = emb,
            expertDistribution = dist,
            matchedFacts = emptyList(),
            personalityWeights = PersonalityTraitWeights(),
            batterySnapshot = BatteryPowerSnapshot(batteryPercent = 12, isCharging = false)
        )
        assertEquals(QuantumPerformanceProfile.SPEED_REFLEX, eco.profileUsed)
        assertEquals(1, eco.groverIterationsRun)
    }

    @Test
    fun humanInteractiveEngine_predictsTurnFloorAndTracksContinuity() {
        val human = HumanInteractiveEngine()
        assertEquals(TurnFloorState.HOLDING_FLOOR, human.evaluateTurnFloor("I was thinking um"))
        assertEquals(TurnFloorState.READY_TO_RESPOND, human.evaluateTurnFloor("Can you help me design a rocket?"))

        val calmPlan = human.planExpressiveDelivery(
            query = "I'm exhausted today",
            affect = SensorAffectSnapshot(state = PredictedEmotionalState.EXHAUSTED_DRAINED),
            basePitch = 0.87f,
            baseRate = 0.94f,
            viaVoice = true
        )
        assertTrue(calmPlan.speechRate < 0.94f)
        assertNotNull(calmPlan.backchannelPrefix)

        human.recordTurn("Let's build a quantum memory graph", CognitiveExpert.CODING_GITHUB, SensorAffectSnapshot())
        val hint = human.recentContinuityHint("And what about making it faster?")
        assertEquals("build", hint)
    }

    @Test
    fun conversationalRouter_routesPerformanceProfiles() {
        val fast = SarahConversationalRouter.detectAction("Switch to speed mode")
        assertTrue(fast is SarahConversationalAction.SetPerformanceProfile)
        assertEquals(
            QuantumPerformanceProfile.SPEED_REFLEX,
            (fast as SarahConversationalAction.SetPerformanceProfile).profile
        )

        val deep = SarahConversationalRouter.detectAction("Enable deep quantum thinking")
        assertTrue(deep is SarahConversationalAction.SetPerformanceProfile)
        assertEquals(
            QuantumPerformanceProfile.DEEP_STRENGTH,
            (deep as SarahConversationalAction.SetPerformanceProfile).profile
        )

        val balanced = SarahConversationalRouter.detectAction("Use balanced performance")
        assertTrue(balanced is SarahConversationalAction.SetPerformanceProfile)
        assertTrue((balanced as SarahConversationalAction.SetPerformanceProfile).autoBalanced)
    }
}
