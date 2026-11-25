package com.example.ai.v2

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Frozen Sarah v2 Interactive Stage scene registry (all 17 scenes from spec Section 8).
 */
enum class SceneType(val id: String, val label: String, val fullScreenCapable: Boolean) {
    ORB("orb", "Live Orb", false),
    RESULT_CARD("result_card", "Result Card", true),
    TERMINAL("terminal", "Terminal", true),
    CODE("code", "Code Inspector", true),
    GITHUB("github", "GitHub Browser", true),
    WEB_RESEARCH("web_research", "Web Research", true),
    FILES("files", "Files & Workspace", true),
    CAMERA("camera", "Live Vision", true),
    MEMORY_MAP("memory_map", "Memory Graph", true),
    TIMELINE("timeline", "Timers & Timeline", false),
    COMPOSE("compose", "Message Draft", false),
    TABLE_CHART("table_chart", "Metrics Chart", true),
    CONFIRM("confirm", "Action Confirmation", false),
    PROGRESS("progress", "Live Progress", false),
    DIAGNOSTICS("diagnostics", "Hardware & Bench", true),
    SETTINGS_INLINE("settings_inline", "Quick Control", false),
    LEARNED("learned", "What I Learned", false);

    companion object {
        fun fromId(raw: String): SceneType? {
            val clean = raw.trim().lowercase()
            return entries.firstOrNull { it.id == clean || it.name.lowercase() == clean }
        }
    }
}

data class SceneRequest(
    val scene: SceneType,
    val title: String = scene.label,
    val subtitle: String = "",
    val params: Map<String, String> = emptyMap(),
    val pinned: Boolean = false
)

data class SceneHistoryItem(
    val id: String = UUID.randomUUID().toString(),
    val request: SceneRequest,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PendingToolConfirmation(
    val id: String = UUID.randomUUID().toString(),
    val call: ValidatedToolCall,
    val humanSummary: String,
    val riskNote: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class StageTimelineItem(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val kind: String, // "Timer" | "Alarm" | "Event"
    val targetEpochMs: Long,
    val totalSeconds: Long,
    val active: Boolean = true
)

data class StageDraftItem(
    val id: String = UUID.randomUUID().toString(),
    val to: String,
    val channel: String,
    val body: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class StageLearnedDigest(
    val headline: String,
    val bullets: List<String>,
    val generatedAtMs: Long = System.currentTimeMillis()
)

data class StageTableChartData(
    val title: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val barValues: List<Pair<String, Float>> = emptyList()
)

data class StageResultCardData(
    val title: String,
    val headline: String,
    val body: String,
    val badges: List<String> = emptyList(),
    val shareText: String = body
)

data class StageProgressData(
    val title: String,
    val stepLabel: String,
    val progress: Float = 0f,
    val indeterminate: Boolean = false
)

sealed interface UiEvent {
    data class ApproveTool(val confirmationId: String) : UiEvent
    data class DismissTool(val confirmationId: String) : UiEvent
    data class CancelTimelineItem(val itemId: String) : UiEvent
    data class UpdateDraftBody(val draftId: String, val body: String) : UiEvent
    data class ShareDraft(val draftId: String) : UiEvent
    data class ToggleLocalOnly(val enabled: Boolean) : UiEvent
    data class SetSassLevel(val level: Int) : UiEvent
    data object RunBenchmark : UiEvent
    data class ExecuteTerminal(val command: String) : UiEvent
    data object TriggerSelfImprovement : UiEvent
    data object ExportKnowledgeGraph : UiEvent
    data class DeleteMemory(val memoryId: String) : UiEvent
    data class SearchGithub(val query: String) : UiEvent
    data object LoadMyGithubRepos : UiEvent
    data class OpenGithubRepoSlug(val fullName: String, val path: String = "") : UiEvent
    data class OpenGithubFilePath(val path: String) : UiEvent
    data class SelectGithubRepoSection(val section: Int) : UiEvent
    data object RefreshGithubActivity : UiEvent
    data class RunWebResearch(val query: String) : UiEvent
    data object OpenFilePicker : UiEvent
    data class CreateQuickNote(val title: String, val body: String) : UiEvent
    data class AskSarah(val prompt: String) : UiEvent
    data object LaunchCameraOverlay : UiEvent
    data class SetClarityMode(val mode: CognitiveClarityMode) : UiEvent
    data class RunFutureSocietyBrief(val domain: FutureSocietyDomain, val inputText: String) : UiEvent
    data class InspectCodeSnippet(val language: String, val code: String) : UiEvent
    data object GoBackScene : UiEvent
    data object ToggleExpanded : UiEvent
    data object CloseStage : UiEvent
    data class OpenScene(
        val scene: SceneType,
        val title: String = scene.label,
        val subtitle: String = "",
        val params: Map<String, String> = emptyMap()
    ) : UiEvent
}

data class SceneDirectorState(
    val current: SceneRequest = SceneRequest(SceneType.ORB),
    val backStack: List<SceneHistoryItem> = emptyList(),
    val history: List<SceneHistoryItem> = emptyList(),
    val isExpanded: Boolean = false,
    val pendingConfirmation: PendingToolConfirmation? = null,
    val timelineItems: List<StageTimelineItem> = emptyList(),
    val activeDraft: StageDraftItem? = null,
    val resultCard: StageResultCardData? = null,
    val tableChart: StageTableChartData? = null,
    val learnedDigest: StageLearnedDigest? = null,
    val progressData: StageProgressData? = null,
    val clarityMode: CognitiveClarityMode = CognitiveClarityMode.MAX_DEADPAN,
    val energyFootprint: EnergyFootprintSnapshot? = null,
    val societyReport: FutureSocietyReport? = null,
    val inspectedCodeSnippet: Pair<String, String>? = null,
    val lastFallbackNote: String? = null
) {
    val isStageVisible: Boolean
        get() = current.scene != SceneType.ORB
}

/**
 * Coordinates the single-surface Interactive Stage next to / above Sarah's conversational stream:
 * maintains scene stack, full-screen expansion, scene history strip, Tier B confirmations,
 * timers/drafts/diagnostics/learned cards, safe fallback to [SceneType.RESULT_CARD],
 * and lightweight JSON persistence across process restarts.
 */
class SceneDirector {

    private val _state = MutableStateFlow(SceneDirectorState())
    val state: StateFlow<SceneDirectorState> = _state.asStateFlow()

    private val _uiEvents = MutableSharedFlow<UiEvent>(extraBufferCapacity = 32)
    val uiEvents: SharedFlow<UiEvent> = _uiEvents.asSharedFlow()

    fun sendUiEvent(event: UiEvent) {
        when (event) {
            is UiEvent.GoBackScene -> goBack()
            is UiEvent.ToggleExpanded -> toggleExpanded()
            is UiEvent.CloseStage -> close()
            is UiEvent.OpenScene -> open(
                SceneRequest(
                    scene = event.scene,
                    title = event.title,
                    subtitle = event.subtitle,
                    params = event.params
                )
            )
            else -> _uiEvents.tryEmit(event)
        }
    }

    fun open(request: SceneRequest, fallbackNote: String? = null) {
        _state.update { cur ->
            val prev = cur.current
            val newStack = if (prev.scene != SceneType.ORB && prev.scene != request.scene) {
                (cur.backStack + SceneHistoryItem(request = prev)).takeLast(6)
            } else {
                cur.backStack
            }
            val newHistory = if (request.scene != SceneType.ORB) {
                (cur.history.filterNot { it.request.scene == request.scene && it.request.title == request.title } +
                    SceneHistoryItem(request = request)).takeLast(5)
            } else {
                cur.history
            }
            cur.copy(
                current = request,
                backStack = newStack,
                history = newHistory,
                isExpanded = if (!request.scene.fullScreenCapable) false else cur.isExpanded,
                lastFallbackNote = fallbackNote
            )
        }
    }

    fun openWithFallback(request: SceneRequest, fallbackBody: String, errorReason: String? = null) {
        if (!errorReason.isNullOrBlank()) {
            _state.update { cur ->
                cur.copy(
                    resultCard = StageResultCardData(
                        title = request.title,
                        headline = "Rendered as Summary Card",
                        body = fallbackBody,
                        badges = listOf(request.scene.label, "Fallback"),
                        shareText = fallbackBody
                    )
                )
            }
            open(
                request = SceneRequest(SceneType.RESULT_CARD, title = request.title, subtitle = errorReason),
                fallbackNote = errorReason
            )
        } else {
            open(request)
        }
    }

    fun showConfirmation(confirmation: PendingToolConfirmation) {
        _state.update { it.copy(pendingConfirmation = confirmation) }
        open(
            SceneRequest(
                scene = SceneType.CONFIRM,
                title = "Confirm ${confirmation.call.tool.name.replace('_', ' ')}",
                subtitle = confirmation.humanSummary
            )
        )
    }

    fun clearConfirmation() {
        _state.update { cur ->
            val nextScene = if (cur.current.scene == SceneType.CONFIRM) SceneRequest(SceneType.ORB) else cur.current
            cur.copy(pendingConfirmation = null, current = nextScene, isExpanded = false)
        }
    }

    fun addTimelineItem(item: StageTimelineItem, openScene: Boolean = true) {
        _state.update { cur ->
            cur.copy(timelineItems = (listOf(item) + cur.timelineItems).take(12))
        }
        if (openScene) {
            open(SceneRequest(SceneType.TIMELINE, title = "Timers & Timeline", subtitle = item.label))
        }
    }

    fun removeTimelineItem(id: String) {
        _state.update { cur ->
            val updated = cur.timelineItems.filterNot { it.id == id }
            val nextCurrent = if (updated.isEmpty() && cur.current.scene == SceneType.TIMELINE) {
                SceneRequest(SceneType.ORB)
            } else {
                cur.current
            }
            cur.copy(timelineItems = updated, current = nextCurrent)
        }
    }

    fun showDraft(draft: StageDraftItem) {
        _state.update { it.copy(activeDraft = draft) }
        open(SceneRequest(SceneType.COMPOSE, title = "Draft to ${draft.to}", subtitle = draft.channel))
    }

    fun updateDraftBody(body: String) {
        _state.update { cur ->
            val d = cur.activeDraft ?: return@update cur
            cur.copy(activeDraft = d.copy(body = body, updatedAtMs = System.currentTimeMillis()))
        }
    }

    fun showResultCard(card: StageResultCardData) {
        _state.update { it.copy(resultCard = card) }
        open(SceneRequest(SceneType.RESULT_CARD, title = card.title, subtitle = card.headline))
    }

    fun showTableChart(chart: StageTableChartData) {
        _state.update { it.copy(tableChart = chart) }
        open(SceneRequest(SceneType.TABLE_CHART, title = chart.title))
    }

    fun showLearnedDigest(digest: StageLearnedDigest) {
        _state.update { it.copy(learnedDigest = digest) }
        open(SceneRequest(SceneType.LEARNED, title = digest.headline))
    }

    fun showProgress(progress: StageProgressData) {
        _state.update { it.copy(progressData = progress) }
        open(SceneRequest(SceneType.PROGRESS, title = progress.title, subtitle = progress.stepLabel))
    }

    fun setClarityMode(mode: CognitiveClarityMode) {
        _state.update { it.copy(clarityMode = mode) }
    }

    fun updateEnergyFootprint(snapshot: EnergyFootprintSnapshot) {
        _state.update { it.copy(energyFootprint = snapshot) }
    }

    fun showSocietyReport(report: FutureSocietyReport, openScene: Boolean = true) {
        _state.update { it.copy(societyReport = report) }
        if (openScene) {
            open(
                SceneRequest(
                    scene = SceneType.TABLE_CHART,
                    title = report.domain.title,
                    subtitle = report.poweredBy
                )
            )
        }
    }

    fun openCodeSnippet(language: String, code: String) {
        _state.update { it.copy(inspectedCodeSnippet = language to code) }
        val langTitle = language.trim().uppercase().ifBlank { "Code" }
        val lineCount = code.lines().size
        open(
            SceneRequest(
                scene = SceneType.CODE,
                title = "$langTitle Snippet",
                subtitle = "$lineCount line(s) from conversation"
            )
        )
    }

    fun toggleExpanded(forceValue: Boolean? = null) {
        _state.update { cur ->
            if (!cur.current.scene.fullScreenCapable) {
                cur.copy(isExpanded = false)
            } else {
                cur.copy(isExpanded = forceValue ?: !cur.isExpanded)
            }
        }
    }

    fun goBack(): Boolean {
        var popped = false
        _state.update { cur ->
            if (cur.isExpanded) {
                popped = true
                cur.copy(isExpanded = false)
            } else if (cur.backStack.isNotEmpty()) {
                popped = true
                val prev = cur.backStack.last().request
                cur.copy(
                    current = prev,
                    backStack = cur.backStack.dropLast(1)
                )
            } else if (cur.current.scene != SceneType.ORB) {
                popped = true
                cur.copy(current = SceneRequest(SceneType.ORB), isExpanded = false)
            } else {
                cur
            }
        }
        return popped
    }

    fun close() {
        _state.update { cur ->
            cur.copy(
                current = SceneRequest(SceneType.ORB),
                isExpanded = false
            )
        }
    }

    fun exportSnapshotJson(): String {
        val snap = _state.value
        val now = System.currentTimeMillis()
        val root = org.json.JSONObject()
        root.put("sceneId", snap.current.scene.id)
        root.put("title", snap.current.title)
        root.put("subtitle", snap.current.subtitle)
        val timers = org.json.JSONArray()
        snap.timelineItems
            .filter { it.active && it.targetEpochMs > now }
            .take(12)
            .forEach { t ->
                timers.put(
                    org.json.JSONObject()
                        .put("id", t.id)
                        .put("label", t.label)
                        .put("kind", t.kind)
                        .put("targetEpochMs", t.targetEpochMs)
                        .put("totalSeconds", t.totalSeconds)
                )
            }
        root.put("timelineItems", timers)
        return root.toString()
    }

    fun restoreSnapshotJson(raw: String) {
        if (raw.isBlank()) return
        runCatching {
            val root = org.json.JSONObject(raw)
            val now = System.currentTimeMillis()
            val timers = mutableListOf<StageTimelineItem>()
            val arr = root.optJSONArray("timelineItems")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val target = obj.optLong("targetEpochMs", 0L)
                    if (target > now) {
                        timers += StageTimelineItem(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            label = obj.optString("label", "Timer"),
                            kind = obj.optString("kind", "Timer"),
                            targetEpochMs = target,
                            totalSeconds = obj.optLong("totalSeconds", 60L).coerceAtLeast(1L),
                            active = true
                        )
                    }
                }
            }
            val sceneId = root.optString("sceneId", SceneType.ORB.id)
            val sceneType = SceneType.fromId(sceneId)?.takeIf {
                it != SceneType.CONFIRM && it != SceneType.PROGRESS
            } ?: SceneType.ORB
            val restoredReq = if (sceneType == SceneType.TIMELINE && timers.isEmpty()) {
                SceneRequest(SceneType.ORB)
            } else {
                SceneRequest(
                    scene = sceneType,
                    title = root.optString("title", sceneType.label).ifBlank { sceneType.label },
                    subtitle = root.optString("subtitle", "")
                )
            }
            _state.update { cur ->
                cur.copy(
                    current = restoredReq,
                    timelineItems = timers,
                    history = if (restoredReq.scene != SceneType.ORB) {
                        listOf(SceneHistoryItem(request = restoredReq))
                    } else {
                        cur.history
                    }
                )
            }
        }
    }
}
