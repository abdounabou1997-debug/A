package com.example.ai.v2

import org.json.JSONObject
import java.util.Locale

enum class ToolPermissionTier(val code: String, val description: String) {
    TIER_A_AUTO("A", "Read-only or reversible; executes immediately"),
    TIER_B_CONFIRM("B", "Persistent or outward-facing; requires Yes/No confirmation"),
    TIER_C_BLOCKED("C", "Blocked from AI tool execution")
}

data class RegisteredTool(
    val name: String,
    val tier: ToolPermissionTier,
    val requiredArgs: List<String>,
    val optionalArgs: List<String> = emptyList(),
    val defaultScene: SceneType,
    val summary: String
)

data class ValidatedToolCall(
    val tool: RegisteredTool,
    val args: Map<String, String>,
    val rawJson: String
)

sealed interface ToolValidationResult {
    data class Valid(val call: ValidatedToolCall) : ToolValidationResult
    data class Blocked(val toolName: String, val reason: String) : ToolValidationResult
    data class Invalid(val reason: String) : ToolValidationResult
}

/**
 * Frozen Sarah v2 JSON tool registry with Tiers A/B/C, GBNF grammar definition for LLM
 * constrained decoding, strict schema validation, and untrusted-content injection delimiters.
 */
object SarahToolRegistry {

    const val SCHEMA_VERSION = "2.4.0"

    val registeredTools: List<RegisteredTool> = listOf(
        RegisteredTool("get_time", ToolPermissionTier.TIER_A_AUTO, emptyList(), emptyList(), SceneType.ORB, "Read current device clock"),
        RegisteredTool("get_battery", ToolPermissionTier.TIER_A_AUTO, emptyList(), emptyList(), SceneType.DIAGNOSTICS, "Read battery & thermal status"),
        RegisteredTool("set_timer", ToolPermissionTier.TIER_A_AUTO, listOf("seconds"), listOf("label"), SceneType.TIMELINE, "Start countdown timer"),
        RegisteredTool("set_alarm", ToolPermissionTier.TIER_B_CONFIRM, listOf("time", "label"), listOf("days"), SceneType.TIMELINE, "Create morning or reminder alarm"),
        RegisteredTool("create_event", ToolPermissionTier.TIER_B_CONFIRM, listOf("title", "when"), listOf("duration", "location"), SceneType.TIMELINE, "Add calendar event"),
        RegisteredTool("dial", ToolPermissionTier.TIER_B_CONFIRM, listOf("contact"), emptyList(), SceneType.CONFIRM, "Open phone dialer for contact"),
        RegisteredTool("open_app", ToolPermissionTier.TIER_B_CONFIRM, listOf("name"), emptyList(), SceneType.CONFIRM, "Launch installed app"),
        RegisteredTool("draft_message", ToolPermissionTier.TIER_A_AUTO, listOf("to", "body"), listOf("channel"), SceneType.COMPOSE, "Draft message without auto-sending"),
        RegisteredTool("write_file", ToolPermissionTier.TIER_B_CONFIRM, listOf("path", "content"), emptyList(), SceneType.CONFIRM, "Save document inside SAF workspace"),
        RegisteredTool("memory_search", ToolPermissionTier.TIER_A_AUTO, listOf("query"), emptyList(), SceneType.RESULT_CARD, "Search local memories and Knowledge Graph"),
        RegisteredTool("memory_correct", ToolPermissionTier.TIER_A_AUTO, listOf("fact"), emptyList(), SceneType.RESULT_CARD, "Correct or update remembered fact"),
        RegisteredTool("web_search", ToolPermissionTier.TIER_A_AUTO, listOf("query"), emptyList(), SceneType.WEB_RESEARCH, "Search public web (disabled in Local-Only)"),
        RegisteredTool("web_fetch", ToolPermissionTier.TIER_A_AUTO, listOf("url"), emptyList(), SceneType.WEB_RESEARCH, "Fetch URL summary (disabled in Local-Only)"),
        RegisteredTool("github_issues", ToolPermissionTier.TIER_A_AUTO, listOf("repo"), listOf("state"), SceneType.GITHUB, "Inspect GitHub repository issues"),
        RegisteredTool("github_read", ToolPermissionTier.TIER_A_AUTO, listOf("repo", "path"), emptyList(), SceneType.CODE, "Read repository source file"),
        RegisteredTool("search_files", ToolPermissionTier.TIER_A_AUTO, listOf("query"), emptyList(), SceneType.FILES, "Search SAF indexed workspace files"),
        RegisteredTool("analyze_image", ToolPermissionTier.TIER_A_AUTO, listOf("source"), emptyList(), SceneType.CAMERA, "Analyze live CameraX frame or photo"),
        RegisteredTool("run_command", ToolPermissionTier.TIER_B_CONFIRM, listOf("command"), emptyList(), SceneType.TERMINAL, "Run allowlisted sandbox command"),
        RegisteredTool("show_scene", ToolPermissionTier.TIER_A_AUTO, listOf("scene"), listOf("params"), SceneType.ORB, "Switch interactive Stage scene"),
        RegisteredTool("set_local_only", ToolPermissionTier.TIER_B_CONFIRM, listOf("enabled"), emptyList(), SceneType.SETTINGS_INLINE, "Toggle Local-Only NetworkGate"),
        RegisteredTool("apps_discover", ToolPermissionTier.TIER_A_AUTO, listOf("subcommand"), listOf("target", "query", "all", "refresh"), SceneType.TERMINAL, "Discover installed apps, usage guides, or run apps doctor"),
        RegisteredTool("apps_control", ToolPermissionTier.TIER_B_CONFIRM, listOf("subcommand", "pkg"), listOf("action", "extras", "confirm"), SceneType.CONFIRM, "Launch an installed app or run typed view/share/send intent"),
        RegisteredTool("screen_inspect", ToolPermissionTier.TIER_A_AUTO, emptyList(), listOf("format"), SceneType.TERMINAL, "Read current non-sensitive screen UI tree via Accessibility"),
        RegisteredTool("screen_interact", ToolPermissionTier.TIER_B_CONFIRM, listOf("action"), listOf("target", "text", "direction", "confirm"), SceneType.CONFIRM, "Voice-assistive screen action (tap, type, scroll, back, home)"),
        RegisteredTool("notifications_cli", ToolPermissionTier.TIER_A_AUTO, listOf("subcommand"), listOf("id", "confirm"), SceneType.TERMINAL, "List or open active notifications via NotificationListener"),
        // Everyday task tools (schema 2.1.0). Navigation, links and settings open a system app for you to finish.
        RegisteredTool("navigate", ToolPermissionTier.TIER_B_CONFIRM, listOf("destination"), listOf("mode"), SceneType.CONFIRM, "Open turn-by-turn directions to a place (driving, walking, bicycling, transit)"),
        RegisteredTool("compose_email", ToolPermissionTier.TIER_A_AUTO, listOf("to"), listOf("subject", "body"), SceneType.COMPOSE, "Open an email draft for your final tap; never sends by itself"),
        RegisteredTool("open_url", ToolPermissionTier.TIER_B_CONFIRM, listOf("url"), emptyList(), SceneType.CONFIRM, "Open an http(s) link in the browser"),
        RegisteredTool("open_settings", ToolPermissionTier.TIER_B_CONFIRM, listOf("page"), emptyList(), SceneType.CONFIRM, "Open an Android settings page (wifi, bluetooth, display, sound, battery, location, ...)"),
        RegisteredTool("calculate", ToolPermissionTier.TIER_A_AUTO, listOf("expression"), emptyList(), SceneType.RESULT_CARD, "Evaluate arithmetic safely, e.g. 15% of 80 or sqrt(144)"),
        RegisteredTool("convert_units", ToolPermissionTier.TIER_A_AUTO, listOf("value", "from", "to"), emptyList(), SceneType.RESULT_CARD, "Convert length, mass, volume, speed, data, time and temperature units"),
        // Linux build environment (schema 2.2.0): GitHub-hosted Ubuntu runners, nothing runs on the phone.
        RegisteredTool("github_build", ToolPermissionTier.TIER_B_CONFIRM, listOf("repo", "workflow"), listOf("ref"), SceneType.GITHUB, "Start a GitHub Actions build on a Linux runner (workflow_dispatch) for a repo you own"),
        RegisteredTool("github_runs", ToolPermissionTier.TIER_A_AUTO, listOf("repo"), emptyList(), SceneType.GITHUB, "Show recent GitHub Actions builds and the artifacts of the latest finished one"),
        // Real shell (schema 2.3.0): confirmed every time, private sandbox folder, no network tools.
        RegisteredTool("shell_exec", ToolPermissionTier.TIER_B_CONFIRM, listOf("command"), emptyList(), SceneType.TERMINAL, "Run a shell command in Sarah's private sandbox folder (asks first; 20s limit; no network tools)"),
        RegisteredTool("flashlight", ToolPermissionTier.TIER_A_AUTO, listOf("enabled"), emptyList(), SceneType.ORB, "Turn the phone torch on or off (no permission needed)")
    )

    private val byName: Map<String, RegisteredTool> = registeredTools.associateBy { it.name }

    val blockedToolNames: Set<String> = setOf(
        "accessibility_control",
        "auto_send_message",
        "send_sms",
        "payment",
        "transfer_funds",
        "install_app"
    )

    val allowedTerminalCommands: Set<String> = setOf("uname", "ls", "pwd", "date", "df", "cat")

    fun find(name: String): RegisteredTool? = byName[name.trim().lowercase(Locale.US)]

    fun validateJsonCall(rawJson: String): ToolValidationResult {
        val cleaned = rawJson.trim()
        if (!cleaned.startsWith("{") || !cleaned.endsWith("}")) {
            return ToolValidationResult.Invalid("Tool payload must be a strict JSON object.")
        }
        val root = runCatching { JSONObject(cleaned) }.getOrElse {
            return ToolValidationResult.Invalid("Malformed tool JSON: ${it.message}")
        }
        val toolName = root.optString("tool", "").trim().lowercase(Locale.US)
        if (toolName.isBlank()) {
            return ToolValidationResult.Invalid("Missing required 'tool' field.")
        }
        if (toolName in blockedToolNames) {
            return ToolValidationResult.Blocked(
                toolName = toolName,
                reason = "Tier C action '$toolName' is permanently blocked from automated tool execution."
            )
        }
        val spec = find(toolName) ?: return ToolValidationResult.Blocked(
            toolName = toolName,
            reason = "Unknown tool '$toolName' is not in the frozen v$SCHEMA_VERSION registry."
        )

        val argsObj = root.optJSONObject("args") ?: JSONObject()
        val argsMap = linkedMapOf<String, String>()
        val keys = argsObj.keys()
        val allowedKeys = (spec.requiredArgs + spec.optionalArgs).toSet()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k in allowedKeys) {
                val rawVal = argsObj.opt(k)?.toString()?.trim().orEmpty()
                if (rawVal.isNotEmpty()) {
                    argsMap[k] = rawVal
                }
            }
        }
        val missing = spec.requiredArgs.filter { argsMap[it].isNullOrBlank() }
        if (missing.isNotEmpty()) {
            return ToolValidationResult.Invalid(
                "Missing required arguments for '${spec.name}': ${missing.joinToString(", ")}"
            )
        }

        if (spec.name == "run_command") {
            val cmd = argsMap["command"].orEmpty()
            if (!isCommandAllowlisted(cmd)) {
                return ToolValidationResult.Blocked(
                    toolName = spec.name,
                    reason = "Terminal allowlist permits only: ${allowedTerminalCommands.joinToString(", ")}."
                )
            }
        }

        return ToolValidationResult.Valid(
            ValidatedToolCall(
                tool = spec,
                args = argsMap,
                rawJson = cleaned
            )
        )
    }

    fun isCommandAllowlisted(commandLine: String): Boolean {
        val trimmed = commandLine.trim()
        if (trimmed.isEmpty()) return false
        val dangerous = listOf(";", "&&", "||", "|", "`", "$(", ">", "<", "../", "!env")
        if (dangerous.any { trimmed.contains(it) }) return false
        val head = trimmed.split(Regex("\\s+")).firstOrNull()?.lowercase(Locale.US) ?: return false
        return head in allowedTerminalCommands
    }

    /**
     * Wraps scraped web pages, GitHub files, or storage text in explicit data delimiters and neutralizes
     * embedded JSON tool-call injection attempts so external text can never invoke tools directly.
     */
    fun wrapUntrustedData(sourceLabel: String, content: String, maxChars: Int = 2400): String {
        val truncated = content.take(maxChars)
        val sanitized = truncated
            .replace(Regex("""\{\s*"tool"\s*:"""), "{\"untrusted_text\":")
            .replace("<<<UNTRUSTED_DATA", "[UNTRUSTED_DATA")
            .replace("<<<END_UNTRUSTED_DATA", "[END_UNTRUSTED_DATA")
        return "<<<UNTRUSTED_DATA source=\"$sourceLabel\">>>\n$sanitized\n<<<END_UNTRUSTED_DATA>>>"
    }

    /**
     * GBNF grammar consumed by llama.cpp in native builds to guarantee 100% schema-valid tool JSON.
     */
    val TOOL_CALL_GBNF: String = """
        root ::= "{" ws "\"tool\"" ws ":" ws tool-name ws "," ws "\"args\"" ws ":" ws object ws "}"
        tool-name ::= "\"get_time\"" | "\"get_battery\"" | "\"set_timer\"" | "\"set_alarm\"" |
                      "\"create_event\"" | "\"dial\"" | "\"open_app\"" | "\"draft_message\"" |
                      "\"write_file\"" | "\"memory_search\"" | "\"memory_correct\"" |
                      "\"web_search\"" | "\"web_fetch\"" | "\"github_issues\"" | "\"github_read\"" |
                      "\"search_files\"" | "\"analyze_image\"" | "\"run_command\"" |
                      "\"show_scene\"" | "\"set_local_only\"" |
                      "\"apps_discover\"" | "\"apps_control\"" | "\"screen_inspect\"" |
                      "\"screen_interact\"" | "\"notifications_cli\"" |
                      "\"navigate\"" | "\"compose_email\"" | "\"open_url\"" |
                      "\"open_settings\"" | "\"calculate\"" | "\"convert_units\"" |
                      "\"github_build\"" | "\"github_runs\"" | "\"shell_exec\"" | "\"flashlight\""
        object ::= "{" ws (pair ("," ws pair)*)? ws "}"
        pair ::= string ws ":" ws value
        value ::= string | number | "true" | "false"
        string ::= "\"" [^"\\]* "\""
        number ::= [0-9]+ ("." [0-9]+)?
        ws ::= [ \t\n]*
    """.trimIndent()
}
