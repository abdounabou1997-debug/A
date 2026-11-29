package com.example.ai

import java.util.Locale

/**
 * Conversational intents detected when the user talks to Sarah to control the app.
 * "One interface, one brain, many skills and abilities" — every view, setting,
 * file operation, backup, share, or tool can be invoked naturally by asking Sarah.
 */
sealed class SarahConversationalAction {
    data class OpenMemory(val initialTab: Int = 0) : SarahConversationalAction()
    data object OpenWorkspace : SarahConversationalAction()
    data object OpenTerminal : SarahConversationalAction()
    data object OpenCamera : SarahConversationalAction()
    data object OpenVoice : SarahConversationalAction()
    data object StopHandsFreeVoice : SarahConversationalAction()
    data class SetVoiceAutoSpeak(val enabled: Boolean) : SarahConversationalAction()
    data object OpenController : SarahConversationalAction()
    data object OpenHeadTracking : SarahConversationalAction()
    data class SetHeadTracking(val enabled: Boolean, val calibrate: Boolean = false) : SarahConversationalAction()
    data object OpenShortcuts : SarahConversationalAction()
    data object OpenAdmin : SarahConversationalAction()
    data class SwitchContextMode(val mode: PersonalityContextMode) : SarahConversationalAction()
    data class SetLocalOnlyMode(val enabled: Boolean) : SarahConversationalAction()
    data class SetNoirMode(val enable: Boolean) : SarahConversationalAction()
    data object ExportKnowledgeGraph : SarahConversationalAction()
    data object ShareLastResponse : SarahConversationalAction()
    data object SignOut : SarahConversationalAction()
    data class SetPerformanceProfile(
        val profile: com.example.ai.quantum.QuantumPerformanceProfile,
        val autoBalanced: Boolean
    ) : SarahConversationalAction()

    // Universal File Studio conversational actions
    data object OpenFilePicker : SarahConversationalAction()
    data class GenerateFile(
        val fileName: String,
        val formatExt: String,
        val topicOrContent: String
    ) : SarahConversationalAction()
    data class ModifyFile(
        val fileNameHint: String?,
        val instruction: String,
        val appendMode: Boolean
    ) : SarahConversationalAction()
    data class CopyFile(
        val sourceHint: String?,
        val targetName: String?
    ) : SarahConversationalAction()
    data class ShareFile(val fileNameHint: String?) : SarahConversationalAction()
    data object ListFiles : SarahConversationalAction()
}

object SarahConversationalRouter {

    private val SUPPORTED_EXTENSIONS = listOf(
        "pdf", "json", "csv", "md", "markdown", "html", "xml", "txt",
        "kt", "py", "js", "ts", "java", "sql", "yaml", "yml", "sh",
        "png", "jpg", "jpeg", "zip"
    )

    /**
     * Parses a natural-language user prompt to determine if the user is asking Sarah
     * to open a skill surface, perform a file operation, modify a live setting, export data, or share output.
     * Returns null for normal conversational/reasoning/terminal/search prompts.
     */
    fun detectAction(rawPrompt: String): SarahConversationalAction? {
        val text = rawPrompt.trim()
        if (text.isBlank() || text.startsWith("!")) return null
        val lower = text.lowercase(Locale.US)

        // 1. Admin / Ops (owner-gated at execution time)
        if (
            lower.contains("open admin") ||
            lower.contains("show admin") ||
            lower.contains("admin panel") ||
            lower.contains("admin console") ||
            lower.contains("admin dashboard") ||
            lower.contains("ops dashboard") ||
            lower.contains("open ops") ||
            lower.contains("system telemetry") ||
            lower == "admin" ||
            lower == "ops"
        ) {
            return SarahConversationalAction.OpenAdmin
        }

        // 2. Context mode switching (modifies PersonalityDriver directly)
        if (lower.contains("academic research") && (lower.contains("mode") || lower.contains("switch") || lower.contains("set") || lower.contains("use"))) {
            return SarahConversationalAction.SwitchContextMode(PersonalityContextMode.ACADEMIC_RESEARCH)
        }
        if (lower.contains("technical coding") && (lower.contains("mode") || lower.contains("switch") || lower.contains("set") || lower.contains("use"))) {
            return SarahConversationalAction.SwitchContextMode(PersonalityContextMode.TECHNICAL_CODING)
        }
        if ((lower.contains("casual sarcasm") || lower.contains("max black")) && (lower.contains("mode") || lower.contains("switch") || lower.contains("set") || lower.contains("use"))) {
            return SarahConversationalAction.SwitchContextMode(PersonalityContextMode.CASUAL_SARCASM)
        }

        // 3. Local-Only Privacy Mode toggle
        if (lower.contains("local-only") || lower.contains("local only") || lower.contains("privacy mode")) {
            val disable = lower.contains("disable") || lower.contains("turn off") || lower.contains("off") || lower.contains("stop")
            return SarahConversationalAction.SetLocalOnlyMode(enabled = !disable)
        }
        if (lower.contains("disable cloud sync") || lower.contains("turn off cloud sync")) {
            return SarahConversationalAction.SetLocalOnlyMode(enabled = true)
        }
        if (lower.contains("enable cloud sync") || lower.contains("turn on cloud sync")) {
            return SarahConversationalAction.SetLocalOnlyMode(enabled = false)
        }

        // 3.2 Sarah-Noir 18+ Stealth / Unfiltered Mode
        if (
            lower.contains("exit noir") ||
            lower.contains("leave noir") ||
            lower.contains("turn off noir") ||
            lower.contains("disable noir") ||
            lower.contains("turn off 18+") ||
            lower.contains("disable 18+") ||
            lower.contains("exit shadow") ||
            lower.contains("turn off dark mode 18")
        ) {
            return SarahConversationalAction.SetNoirMode(enable = false)
        }
        if (
            lower.contains("sarah noir") ||
            lower.contains("sarah-noir") ||
            lower.contains("noir mode") ||
            lower.contains("dark mode 18") ||
            lower.contains("18+ mode") ||
            lower.contains("unlock 18+") ||
            lower.contains("enter noir") ||
            lower.contains("enable noir") ||
            lower.contains("turn on noir") ||
            lower.contains("shadow sarah") ||
            lower.contains("shadow mode")
        ) {
            return SarahConversationalAction.SetNoirMode(enable = true)
        }

        // 3.5 Quantum Thinking Speed / Strength / Balanced Performance Profile
        if (lower.contains("speed mode") || lower.contains("fast mode") || lower.contains("instant reflex")) {
            return SarahConversationalAction.SetPerformanceProfile(
                profile = com.example.ai.quantum.QuantumPerformanceProfile.SPEED_REFLEX,
                autoBalanced = false
            )
        }
        if (lower.contains("deep quantum") || lower.contains("max intelligence") || lower.contains("deep thinking mode") || lower.contains("maximum strength")) {
            return SarahConversationalAction.SetPerformanceProfile(
                profile = com.example.ai.quantum.QuantumPerformanceProfile.DEEP_STRENGTH,
                autoBalanced = false
            )
        }
        if (lower.contains("balanced performance") || lower.contains("balanced mode") || lower.contains("auto performance")) {
            return SarahConversationalAction.SetPerformanceProfile(
                profile = com.example.ai.quantum.QuantumPerformanceProfile.BALANCED,
                autoBalanced = true
            )
        }

        // 4. KnowledgeGraph JSON Export / Backup
        if (
            (lower.contains("export") || lower.contains("backup") || lower.contains("save")) &&
            (lower.contains("knowledge graph") || lower.contains("memory backup") || lower.contains("json backup"))
        ) {
            return SarahConversationalAction.ExportKnowledgeGraph
        }

        // 5. Universal File Studio Intents (read, generate, modify, copy, share, list)
        detectFileAction(text, lower)?.let { return it }

        // 6. Share last text response
        if (
            lower == "share" ||
            lower.contains("share this") ||
            lower.contains("share that") ||
            lower.contains("share your answer") ||
            lower.contains("share last response") ||
            lower.contains("share response")
        ) {
            return SarahConversationalAction.ShareLastResponse
        }

        // 7. Camera Vision
        if (
            lower.contains("open camera") ||
            lower.contains("use camera") ||
            lower.contains("look around") ||
            lower.contains("see what's in front") ||
            lower.contains("camera vision")
        ) {
            return SarahConversationalAction.OpenCamera
        }

        // 8. Hands-Free Voice Mode & Speech Control
        if (
            lower.contains("stop listening") ||
            lower.contains("exit voice") ||
            lower.contains("close voice") ||
            lower.contains("end voice") ||
            lower.contains("stop hands free") ||
            lower.contains("stop hands-free")
        ) {
            return SarahConversationalAction.StopHandsFreeVoice
        }
        if (
            lower.contains("mute voice") ||
            lower.contains("be quiet") ||
            lower.contains("stop talking") ||
            lower.contains("turn off voice")
        ) {
            return SarahConversationalAction.SetVoiceAutoSpeak(enabled = false)
        }
        if (
            lower.contains("unmute voice") ||
            lower.contains("speak out loud") ||
            lower.contains("turn on voice") ||
            lower.contains("enable voice replies")
        ) {
            return SarahConversationalAction.SetVoiceAutoSpeak(enabled = true)
        }
        if (
            lower.contains("open voice") ||
            lower.contains("voice mode") ||
            lower.contains("hands free") ||
            lower.contains("hands-free") ||
            lower.contains("listen to me") ||
            lower.contains("talk to me")
        ) {
            return SarahConversationalAction.OpenVoice
        }

        // 9. Memory / D3 Growth / Knowledge Graph / Skills view
        if (
            lower.contains("d3") ||
            lower.contains("growth chart") ||
            lower.contains("word acquisition") ||
            lower.contains("memory map") ||
            lower.contains("synaptic map")
        ) {
            return SarahConversationalAction.OpenMemory(initialTab = 5)
        }
        if (
            lower.contains("show my memory") ||
            lower.contains("open memory") ||
            lower.contains("show knowledge graph") ||
            lower.contains("open knowledge graph") ||
            lower.contains("show my skills") ||
            lower.contains("open skills")
        ) {
            return SarahConversationalAction.OpenMemory(initialTab = 0)
        }

        // 10. Workspace (GitHub / Web / SAF Storage)
        if (
            lower.contains("open workspace") ||
            lower.contains("connect github") ||
            lower.contains("configure github") ||
            lower.contains("browse my files") ||
            lower.contains("index my files") ||
            lower.contains("open web workspace")
        ) {
            return SarahConversationalAction.OpenWorkspace
        }

        // 10.2 Head-Tracking & Gaze-Control Hands-Free Navigation (before generic mouse/controller routing)
        if (
            lower.contains("calibrate head") ||
            lower.contains("recalibrate head") ||
            lower.contains("calibrate gaze") ||
            lower.contains("center head cursor") ||
            lower.contains("calibrate center pose")
        ) {
            return SarahConversationalAction.SetHeadTracking(enabled = true, calibrate = true)
        }
        if (
            (lower.contains("stop") || lower.contains("disable") || lower.contains("turn off") || lower.contains("pause")) &&
            (lower.contains("head tracking") || lower.contains("head-tracking") || lower.contains("gaze control") || lower.contains("gaze navigation") || lower.contains("head cursor") || lower.contains("eye tracking"))
        ) {
            return SarahConversationalAction.SetHeadTracking(enabled = false, calibrate = false)
        }
        if (
            (lower.contains("start") || lower.contains("enable") || lower.contains("turn on") || lower.contains("activate")) &&
            (lower.contains("head tracking") || lower.contains("head-tracking") || lower.contains("gaze control") || lower.contains("gaze navigation") || lower.contains("head cursor") || lower.contains("eye tracking"))
        ) {
            return SarahConversationalAction.SetHeadTracking(enabled = true, calibrate = false)
        }
        if (
            lower.contains("head tracking") ||
            lower.contains("head-tracking") ||
            lower.contains("gaze control") ||
            lower.contains("gaze navigation") ||
            lower.contains("head cursor") ||
            lower.contains("eye tracking") ||
            lower.contains("hands-free cursor") ||
            lower.contains("hands free cursor")
        ) {
            return SarahConversationalAction.OpenHeadTracking
        }

        // 10.5 DualShock 4 / Controller & Predictive Mouse Cursor
        if (
            lower.contains("dualshock") ||
            lower.contains("dualshok") ||
            lower.contains("ds4") ||
            lower.contains("controller mouse") ||
            lower.contains("mouse cursor") ||
            lower.contains("gamepad") ||
            lower.contains("ps4 controller") ||
            ((lower.contains("open") || lower.contains("connect") || lower.contains("setup") || lower.contains("configure")) && lower.contains("controller"))
        ) {
            return SarahConversationalAction.OpenController
        }

        // 10.7 Command Shortcuts & Voice Automation Chains
        if (
            lower.contains("command shortcut") ||
            lower.contains("voice shortcut") ||
            lower.contains("voice macro") ||
            lower.contains("automation shortcut") ||
            lower.contains("shortcut studio") ||
            lower.contains("open shortcuts") ||
            lower.contains("manage shortcuts") ||
            lower.contains("show shortcuts") ||
            lower.contains("edit shortcuts") ||
            lower == "shortcuts"
        ) {
            return SarahConversationalAction.OpenShortcuts
        }

        // 11. Full Terminal Console
        if (
            lower.contains("open terminal") ||
            lower.contains("open console") ||
            lower.contains("full terminal")
        ) {
            return SarahConversationalAction.OpenTerminal
        }

        // 12. Sign Out
        if (lower == "sign out" || lower == "log out" || lower.contains("sign me out")) {
            return SarahConversationalAction.SignOut
        }

        return null
    }

    private fun detectFileAction(raw: String, lower: String): SarahConversationalAction? {
        // List files
        if (
            lower.contains("list my files") ||
            lower.contains("show my files") ||
            lower.contains("what files do i have") ||
            lower == "my files" ||
            lower == "files"
        ) {
            return SarahConversationalAction.ListFiles
        }

        // Open / Read a file via SAF picker
        if (
            lower.contains("read a file") ||
            lower.contains("open a file") ||
            lower.contains("pick a file") ||
            lower.contains("upload a file") ||
            lower.contains("attach a file") ||
            lower.contains("inspect a file") ||
            lower.contains("read file") ||
            lower.contains("open file")
        ) {
            return SarahConversationalAction.OpenFilePicker
        }

        val explicitFileName = Regex("""([a-zA-Z0-9_\-]+\.(?:pdf|json|csv|md|markdown|html|xml|txt|kt|py|js|ts|java|sql|yaml|yml|sh|png|jpg|jpeg|zip))""", RegexOption.IGNORE_CASE)
            .find(raw)?.groupValues?.getOrNull(1)

        // Share a specific or latest file
        if (
            (lower.contains("share") || lower.contains("send")) &&
            (explicitFileName != null || lower.contains("file") || lower.contains("pdf") || lower.contains("document") || lower.contains("zip"))
        ) {
            return SarahConversationalAction.ShareFile(fileNameHint = explicitFileName)
        }

        // Copy / duplicate a file
        if (
            (lower.contains("copy") || lower.contains("duplicate") || lower.contains("clone")) &&
            (explicitFileName != null || lower.contains("file") || lower.contains("document") || lower.contains("pdf"))
        ) {
            val targetName = Regex("""(?:to|as)\s+([a-zA-Z0-9._\-]+)""", RegexOption.IGNORE_CASE)
                .find(raw)?.groupValues?.getOrNull(1)
            return SarahConversationalAction.CopyFile(
                sourceHint = explicitFileName,
                targetName = targetName
            )
        }

        // Modify / edit / append to a file
        if (
            (lower.contains("modify") || lower.contains("edit") || lower.contains("update") || lower.contains("append") || lower.contains("rewrite")) &&
            (explicitFileName != null || lower.contains("file") || lower.contains("document") || lower.contains("note"))
        ) {
            val appendMode = lower.contains("append") || lower.contains("add ")
            val instruction = raw
                .replace(Regex("""^(?:please\s+)?(?:modify|edit|update|append|rewrite)\s+(?:the\s+)?(?:file\s+)?""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { raw }
            return SarahConversationalAction.ModifyFile(
                fileNameHint = explicitFileName,
                instruction = instruction,
                appendMode = appendMode
            )
        }

        // Generate / create a file of any format
        val wantsCreate = lower.contains("generate") || lower.contains("create") || lower.contains("make") || lower.contains("write") || lower.contains("build")
        val detectedExt = explicitFileName?.substringAfterLast('.')?.lowercase(Locale.US)
            ?: SUPPORTED_EXTENSIONS.firstOrNull { ext ->
                Regex("""\b$ext\b""").containsMatchIn(lower)
            }
            ?: when {
                lower.contains("image") || lower.contains("poster") || lower.contains("graphic") -> "png"
                lower.contains("archive") -> "zip"
                lower.contains("markdown") -> "md"
                lower.contains("spreadsheet") || lower.contains("table") -> "csv"
                lower.contains("webpage") -> "html"
                lower.contains("document") || lower.contains("file") -> "txt"
                else -> null
            }

        if (wantsCreate && detectedExt != null && (explicitFileName != null || lower.contains("file") || lower.contains("document") || lower.contains("pdf") || lower.contains("json") || lower.contains("csv") || lower.contains("zip") || lower.contains("markdown") || lower.contains("html") || lower.contains("image"))) {
            val cleanExt = if (detectedExt == "markdown") "md" else detectedExt
            val suggestedName = explicitFileName ?: "sarah_${cleanExt}_${System.currentTimeMillis() % 10000}.$cleanExt"
            return SarahConversationalAction.GenerateFile(
                fileName = suggestedName,
                formatExt = cleanExt,
                topicOrContent = raw
            )
        }

        return null
    }
}
