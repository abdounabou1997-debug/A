package com.example.ai.v2

import com.example.ai.CognitiveExpert
import com.example.ai.KnowledgeTriple
import com.example.ai.LiveVisionState
import com.example.ai.SarahChatMessage
import com.example.data.local.MemoryChunkEntity
import com.example.integrations.SarahFileArtifact
import java.util.Locale

enum class HorizonActionKind {
    OPEN_SCENE,
    SEND_PROMPT,
    RUN_BENCHMARK
}

data class PredictiveActionSuggestion(
    val id: String,
    val label: String,
    val rationale: String,
    val kind: HorizonActionKind,
    val targetScene: SceneType? = null,
    val promptToSend: String? = null
)

/**
 * Generates contextual, non-fabricated next-step intelligence ("Predictive Horizon")
 * strictly from live conversation turns, Room episodic memories, Knowledge Graph links,
 * active camera/vision detections, thermal budget, and NetworkGate status.
 */
object PredictiveHorizonEngine {

    fun computeSuggestions(
        messages: List<SarahChatMessage>,
        memories: List<MemoryChunkEntity>,
        triples: List<KnowledgeTriple>,
        workspaceFiles: List<SarahFileArtifact>,
        activeScene: SceneType,
        thermalState: ThermalGovernanceState,
        networkGate: NetworkGateSnapshot,
        liveVisionState: LiveVisionState
    ): List<PredictiveActionSuggestion> {
        val suggestions = mutableListOf<PredictiveActionSuggestion>()
        val lastMsg = messages.lastOrNull()
        val lastUserMsg = messages.lastOrNull { it.isUser }

        // 1. Live thermal / battery protection prediction (real device telemetry)
        if (thermalState.severity >= ThermalSeverity.MODERATE && !networkGate.localOnlyEnabled) {
            suggestions += PredictiveActionSuggestion(
                id = "horizon_thermal_guard",
                label = "Inspect Thermal & CPU (${thermalState.batteryTempC}°C)",
                rationale = "Governor: ${thermalState.severity.label}",
                kind = HorizonActionKind.OPEN_SCENE,
                targetScene = SceneType.DIAGNOSTICS
            )
        }

        // 2. React to latest expert context cleanly inside Stage
        when (lastMsg?.expert) {
            CognitiveExpert.CODING_GITHUB -> {
                if (activeScene != SceneType.GITHUB && activeScene != SceneType.CODE) {
                    suggestions += PredictiveActionSuggestion(
                        id = "horizon_open_github",
                        label = "Open GitHub Inspector on Stage",
                        rationale = if (networkGate.localOnlyEnabled) "Local Cache" else "Code Context",
                        kind = HorizonActionKind.OPEN_SCENE,
                        targetScene = SceneType.GITHUB
                    )
                }
            }
            CognitiveExpert.SYSTEM_TERMINAL -> {
                if (activeScene != SceneType.TERMINAL) {
                    suggestions += PredictiveActionSuggestion(
                        id = "horizon_open_terminal",
                        label = "Open Live Terminal Stage",
                        rationale = "Sandbox Ready",
                        kind = HorizonActionKind.OPEN_SCENE,
                        targetScene = SceneType.TERMINAL
                    )
                }
            }
            CognitiveExpert.WEB_RESEARCH -> {
                if (activeScene != SceneType.WEB_RESEARCH && !networkGate.localOnlyEnabled) {
                    suggestions += PredictiveActionSuggestion(
                        id = "horizon_open_web",
                        label = "Explore Sources on Web Stage",
                        rationale = "Research",
                        kind = HorizonActionKind.OPEN_SCENE,
                        targetScene = SceneType.WEB_RESEARCH
                    )
                }
            }
            CognitiveExpert.VISION_AUDIO -> {
                if (activeScene != SceneType.CAMERA) {
                    suggestions += PredictiveActionSuggestion(
                        id = "horizon_open_camera",
                        label = "Open Vision Telemetry Stage",
                        rationale = "Multimodal",
                        kind = HorizonActionKind.OPEN_SCENE,
                        targetScene = SceneType.CAMERA
                    )
                }
            }
            else -> Unit
        }

        // 3. Real camera frame memory hook
        val latestVision = liveVisionState.latestResult
        if (latestVision != null && activeScene != SceneType.CAMERA) {
            suggestions += PredictiveActionSuggestion(
                id = "horizon_vision_recap",
                label = "Ask about '${latestVision.vision.sceneClassification.take(24)}'",
                rationale = "CameraX",
                kind = HorizonActionKind.SEND_PROMPT,
                promptToSend = "What did you just observe in my camera view (${latestVision.vision.sceneClassification})?"
            )
        }

        // 4. Real Knowledge Graph entity cross-reference from recent user query
        if (triples.isNotEmpty() && lastUserMsg != null) {
            val lowerPrompt = lastUserMsg.text.lowercase(Locale.US)
            val matchedTriple = triples.firstOrNull { t ->
                t.subject.length > 3 && lowerPrompt.contains(t.subject.lowercase(Locale.US))
            } ?: triples.lastOrNull()
            if (matchedTriple != null && activeScene != SceneType.MEMORY_MAP) {
                suggestions += PredictiveActionSuggestion(
                    id = "horizon_kg_map",
                    label = "Graph: ${matchedTriple.subject.take(18)} → ${matchedTriple.obj.take(16)}",
                    rationale = "${triples.size} KG links",
                    kind = HorizonActionKind.OPEN_SCENE,
                    targetScene = SceneType.MEMORY_MAP
                )
            }
        }

        // 5. Real Room Memory & File Studio hooks
        if (workspaceFiles.isNotEmpty() && activeScene != SceneType.FILES) {
            val latestFile = workspaceFiles.first()
            suggestions += PredictiveActionSuggestion(
                id = "horizon_files_stage",
                label = "Open ${latestFile.fileName.take(22)}",
                rationale = "${workspaceFiles.size} file(s)",
                kind = HorizonActionKind.OPEN_SCENE,
                targetScene = SceneType.FILES
            )
        }

        if (memories.size >= 3 && activeScene != SceneType.LEARNED) {
            suggestions += PredictiveActionSuggestion(
                id = "horizon_learned_digest",
                label = "What did you learn from me?",
                rationale = "${memories.size} memories",
                kind = HorizonActionKind.OPEN_SCENE,
                targetScene = SceneType.LEARNED
            )
        }

        // 5b. Code snippet inspection or Truth Shield civic audit from recent messages
        if (lastMsg != null && !lastMsg.isUser && lastMsg.text.contains("```") && activeScene != SceneType.CODE) {
            suggestions += PredictiveActionSuggestion(
                id = "horizon_inspect_code",
                label = "Inspect Code on Stage",
                rationale = "Markdown Block",
                kind = HorizonActionKind.OPEN_SCENE,
                targetScene = SceneType.CODE
            )
        }
        val lowerLastUser = lastUserMsg?.text?.lowercase(Locale.US).orEmpty()
        if ((lastMsg?.expert == CognitiveExpert.WEB_RESEARCH ||
                lowerLastUser.contains("http") ||
                lowerLastUser.contains("claim") ||
                lowerLastUser.contains("fact")) &&
            activeScene != SceneType.TABLE_CHART
        ) {
            suggestions += PredictiveActionSuggestion(
                id = "horizon_truth_shield",
                label = "Run Truth Shield Audit",
                rationale = "Society Studio",
                kind = HorizonActionKind.OPEN_SCENE,
                targetScene = SceneType.TABLE_CHART
            )
        }

        // 6. Hardware Benchmark fallback if room/messages are still light
        if (suggestions.size < 2 && activeScene != SceneType.DIAGNOSTICS) {
            suggestions += PredictiveActionSuggestion(
                id = "horizon_bench",
                label = "Run On-Device Bench",
                rationale = thermalState.recommendedMaxLane.badge,
                kind = HorizonActionKind.RUN_BENCHMARK,
                targetScene = SceneType.DIAGNOSTICS
            )
        }

        return suggestions
            .distinctBy { it.id }
            .take(3)
    }
}
