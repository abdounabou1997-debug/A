package com.example.ai.agent

import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

/** How much Sarah may do on her own while working through a multi-step goal. */
enum class AutonomyLevel(val label: String, val blurb: String) {
    OFF("off", "The agent never runs; Sarah answers and uses single commands only."),
    CAUTIOUS("cautious", "Asks before every action except pure local look-ups (time, battery, maths, units)."),
    BALANCED("balanced", "Runs safe actions by itself and asks before anything that opens apps, sends or starts something."),
    HANDS_ON("hands-on", "Also runs confirm-level actions by itself, except shell commands, builds, and anything after reading outside content.");

    companion object {
        fun parse(raw: String?): AutonomyLevel? = when (raw?.trim()?.lowercase(Locale.US)) {
            "off", "disabled", "none" -> OFF
            "cautious", "careful", "ask" -> CAUTIOUS
            "balanced", "default", "normal" -> BALANCED
            "hands-on", "hands_on", "handson", "auto", "autonomous" -> HANDS_ON
            else -> null
        }
    }
}

/** What the model decided for one step. */
sealed interface AgentReply {
    data class Final(val text: String, val thought: String = "") : AgentReply
    data class ToolUse(val thought: String, val name: String, val args: Map<String, String>) : AgentReply
    data class Invalid(val reason: String, val raw: String) : AgentReply
}

/**
 * Reads the model's reply. The contract is one JSON object per turn:
 * {"thought": "...", "tool": "name or empty", "args" or "argsJson": {...}, "final": "answer or empty"}.
 * A reply that is plain text (no JSON at all) is treated as the final answer so the loop degrades
 * to ordinary chat instead of failing.
 */
object AgentReplyParser {
    private val FENCE = Regex("""^```[A-Za-z]*\s*|\s*```$""")

    private fun clean(value: String): String {
        val t = value.trim()
        return if (t.equals("null", ignoreCase = true)) "" else t
    }

    fun parse(raw: String): AgentReply {
        val text = raw.trim().replace(FENCE, "").trim()
        if (text.isEmpty()) return AgentReply.Invalid("The reply was empty.", raw)

        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0) return AgentReply.Final(text)
        if (end <= start) return AgentReply.Invalid("The JSON object was not closed.", raw)

        val obj = try {
            JSONObject(text.substring(start, end + 1))
        } catch (e: JSONException) {
            return AgentReply.Invalid("The reply was not valid JSON (${e.message}).", raw)
        }

        val thought = clean(obj.optString("thought", ""))
        val tool = clean(obj.optString("tool", ""))
        val final = clean(obj.optString("final", ""))

        if (tool.isNotEmpty()) {
            val argsObj = obj.optJSONObject("args") ?: run {
                val encoded = clean(obj.optString("argsJson", ""))
                if (encoded.isEmpty()) null else runCatching { JSONObject(encoded) }.getOrNull()
            }
            val args = linkedMapOf<String, String>()
            if (argsObj != null) {
                val keys = argsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = argsObj.opt(k)
                    if (v != null && v != JSONObject.NULL) args[k] = v.toString()
                }
            }
            return AgentReply.ToolUse(thought, tool.lowercase(Locale.US), args)
        }
        if (final.isNotEmpty()) return AgentReply.Final(final, thought)
        return AgentReply.Invalid("The JSON had neither a tool nor a final answer.", raw)
    }
}

/** Decides when a normal chat message should be handed to the agent instead. */
object AgentTriggers {
    private val PREFIX = Regex("""^\s*(?:/agent|agent:|do:)\s*""", RegexOption.IGNORE_CASE)
    private val QUESTION_START = Regex(
        """^(?:how|why|what|who|when|where|explain|tell me|describe|define)\b""", RegexOption.IGNORE_CASE
    )
    private val ACTION = Regex(
        """\b(?:find|search|look up|check|open|build|run|start|create|schedule|remind|summari[sz]e|compare|list|show me|send|draft|fix|update|deploy|convert|calculate|set up|download|clean up|organi[sz]e|plan|prepare|monitor)\b""",
        RegexOption.IGNORE_CASE
    )
    private val SEQUENCE = Regex(
        """\b(?:and then|then|after that|afterwards|once (?:that'?s|it'?s) done|first)\b|,\s*(?:then|and)\b""",
        RegexOption.IGNORE_CASE
    )
    private val DOMAIN = Regex(
        """\b(?:repo|repository|github|workflow|build|ci|artifact|file|folder|calendar|event|meeting|email|timer|alarm|notification|app|screen|battery|wifi|bluetooth|flashlight|directions|terminal|shell|command|apk)\b""",
        RegexOption.IGNORE_CASE
    )

    fun explicit(text: String): Boolean = PREFIX.containsMatchIn(text)

    fun stripPrefix(text: String): String = text.replaceFirst(PREFIX, "").trim()

    fun shouldEngage(text: String): Boolean {
        val t = text.trim()
        if (t.length < 15 || t.length > 600) return false
        val action = ACTION.containsMatchIn(t)
        val sequence = SEQUENCE.containsMatchIn(t)
        val domain = DOMAIN.containsMatchIn(t)
        if (QUESTION_START.containsMatchIn(t) && !sequence) return false
        return (action && domain) || (action && sequence)
    }
}
