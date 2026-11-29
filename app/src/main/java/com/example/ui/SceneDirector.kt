package com.example.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Typed single-surface scene catalog unifying v1's summoned [SarahSkillOverlay]
 * workspaces with v2's deterministic [SceneDirector] stage & history stack.
 */
enum class SceneType(val label: String) {
    ORB("Sarah Hub"),
    RESULT_CARD("Result Card"),
    MEMORY_MAP("Memory & Knowledge Graph"),
    WORKSPACE("GitHub, Web & Storage"),
    TERMINAL("Neural Terminal"),
    CAMERA("CameraX Vision"),
    CONTROLLER("DualShock 4 Driver"),
    HEAD_TRACKING("Head & Gaze Control"),
    SHORTCUTS("Command Shortcuts"),
    ADMIN_OPS("Diagnostics & Admin Ops")
}

data class SceneEntry(
    val id: String,
    val type: SceneType,
    val detail: String = "",
    val openedAtMs: Long = System.currentTimeMillis(),
    val pinned: Boolean = false
)

data class SceneUiEvent(
    val sceneType: SceneType,
    val action: String,
    val payload: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class SceneDirectorSnapshot(
    val activeScene: SceneEntry = SceneEntry(id = "scene_orb", type = SceneType.ORB),
    val backStack: List<SceneEntry> = emptyList(),
    val recentEvents: List<SceneUiEvent> = emptyList(),
    val fallbackTriggeredCount: Int = 0
)

/**
 * Deterministic scene coordinator wrapping v1's [SarahSkillOverlay] state with a scene stack,
 * "go back" support, structured UI events, and automatic fallback to [SceneType.RESULT_CARD]
 * if an overlay is restricted or unavailable.
 */
class SceneDirector {

    private val _state = MutableStateFlow(SceneDirectorSnapshot())
    val state: StateFlow<SceneDirectorSnapshot> = _state.asStateFlow()

    fun openScene(
        type: SceneType,
        detail: String = "",
        isAllowed: Boolean = true
    ): SceneType {
        val resolvedType = if (isAllowed) {
            type
        } else {
            _state.update { it.copy(fallbackTriggeredCount = it.fallbackTriggeredCount + 1) }
            SceneType.RESULT_CARD
        }
        val next = SceneEntry(
            id = "scene_${resolvedType.name.lowercase()}_${System.currentTimeMillis()}",
            type = resolvedType,
            detail = detail
        )
        _state.update { cur ->
            val updatedStack = if (cur.activeScene.type != resolvedType) {
                (cur.backStack + cur.activeScene).takeLast(8)
            } else {
                cur.backStack
            }
            cur.copy(
                activeScene = next,
                backStack = updatedStack
            )
        }
        recordEvent(resolvedType, "OPEN", detail)
        return resolvedType
    }

    fun popToPreviousScene(): SceneType {
        var target = SceneType.ORB
        _state.update { cur ->
            val prev = cur.backStack.lastOrNull()
            if (prev != null) {
                target = prev.type
                cur.copy(
                    activeScene = prev,
                    backStack = cur.backStack.dropLast(1)
                )
            } else {
                target = SceneType.ORB
                cur.copy(activeScene = SceneEntry(id = "scene_orb", type = SceneType.ORB))
            }
        }
        recordEvent(target, "GO_BACK", "")
        return target
    }

    fun returnToHub() {
        _state.update { cur ->
            val updatedStack = if (cur.activeScene.type != SceneType.ORB) {
                (cur.backStack + cur.activeScene).takeLast(8)
            } else {
                cur.backStack
            }
            cur.copy(
                activeScene = SceneEntry(id = "scene_orb", type = SceneType.ORB),
                backStack = updatedStack
            )
        }
    }

    fun recordEvent(sceneType: SceneType, action: String, payload: String = "") {
        val evt = SceneUiEvent(sceneType = sceneType, action = action, payload = payload)
        _state.update { cur ->
            cur.copy(recentEvents = (listOf(evt) + cur.recentEvents).take(16))
        }
    }

    companion object {
        fun overlayToSceneType(overlay: SarahSkillOverlay?): SceneType = when (overlay) {
            null -> SceneType.ORB
            SarahSkillOverlay.MEMORY -> SceneType.MEMORY_MAP
            SarahSkillOverlay.WORKSPACE -> SceneType.WORKSPACE
            SarahSkillOverlay.TERMINAL -> SceneType.TERMINAL
            SarahSkillOverlay.CONTROLLER -> SceneType.CONTROLLER
            SarahSkillOverlay.HEAD_TRACKING -> SceneType.HEAD_TRACKING
            SarahSkillOverlay.SHORTCUTS -> SceneType.SHORTCUTS
            SarahSkillOverlay.ADMIN_OPS -> SceneType.ADMIN_OPS
        }

        fun sceneTypeToOverlay(type: SceneType): SarahSkillOverlay? = when (type) {
            SceneType.MEMORY_MAP -> SarahSkillOverlay.MEMORY
            SceneType.WORKSPACE -> SarahSkillOverlay.WORKSPACE
            SceneType.TERMINAL -> SarahSkillOverlay.TERMINAL
            SceneType.CONTROLLER -> SarahSkillOverlay.CONTROLLER
            SceneType.HEAD_TRACKING -> SarahSkillOverlay.HEAD_TRACKING
            SceneType.SHORTCUTS -> SarahSkillOverlay.SHORTCUTS
            SceneType.ADMIN_OPS -> SarahSkillOverlay.ADMIN_OPS
            SceneType.ORB, SceneType.RESULT_CARD, SceneType.CAMERA -> null
        }
    }
}
