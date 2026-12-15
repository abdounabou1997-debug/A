package com.example.ai.v2

import com.example.integrations.GitHubBuilds
import java.util.Locale

/**
 * One recognised everyday request. Either a tool call ([tool] + [args]) or, when something needed is
 * missing, a [followUp] question and no tool call.
 */
data class TaskReflex(
    val tool: String,
    val args: Map<String, String>,
    val summary: String,
    val ack: String,
    val risk: String = "",
    val followUp: String? = null
)

/**
 * Turns plain requests ("navigate to the airport", "15% of 80", "5 km to miles") into tool calls for
 * Lane 0. Pure Kotlin, unit-tested. Every pattern is strict and validated with the same helpers the
 * tools use, so ordinary conversation is not hijacked: if a phrase only loosely resembles a command it
 * falls through to the normal brain.
 */
object TaskReflexes {

    private val FILE_LIKE_TLDS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "png", "jpg", "jpeg", "gif", "zip",
        "apk", "mp3", "mp4", "csv", "json", "md", "kt", "java", "xml", "py", "js", "sh", "log", "db", "jar"
    )

    private val OPT = RegexOption.IGNORE_CASE

    private val FLASHLIGHT = Regex(
        """^(?:(?:turn|switch)\s+(on|off)\s+(?:the\s+|my\s+)?(?:flash\s?light|torch|flash)|(?:flash\s?light|torch)\s+(on|off))$""", OPT
    )
    private val NAVIGATE = Regex(
        """^(?:navigate|drive|walk|take me|give me directions|directions|route|how (?:do|can) i get)\s*(?:me\s+)?(?:to|from here to)\s+(.+?)(?:\s+(?:by|on|via)\s+(car|foot|bike|bicycle|bus|train|transit|walking|driving|cycling|public transport))?$""", OPT
    )
    private val EMAIL = Regex(
        """^(?:send|write|compose|email|mail)\s+(?:an?\s+)?(?:email\s+|mail\s+)?(?:to\s+)?([\w.+-]+@[\w-]+(?:\.[\w-]+)+)(?:\s+(?:about|regarding|re|subject)[:\s]+(.+?))?(?:\s+(?:saying|that says|body)[:\s]+(.+))?$""", OPT
    )
    private val OPEN_URL = Regex(
        """^(?:open|go to|visit|browse(?: to)?)\s+(?:the\s+)?(?:website\s+|site\s+|link\s+|url\s+)?(https?://\S+|(?:www\.)?[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}(?::\d+)?(?:/\S*)?)$""", OPT
    )
    private val OPEN_SETTINGS = Regex("""^(?:open|show|go to|take me to|launch)\s+(?:the\s+|my\s+)?(.+?)\s+settings$""", OPT)
    private val OPEN_SETTINGS_BARE = Regex("""^(?:open|show|launch)\s+(?:the\s+|my\s+)?settings$""", OPT)
    private val CALCULATE = Regex("""^(?:what(?:'s| is| are)|calculate|compute|how much is|solve|evaluate)\s+(.+)$""", OPT)
    private val CONVERT = Regex(
        """^(?:convert\s+|how (?:much|many)\s+(?:is\s+)?)?(-?\d+(?:[.,]\d+)?)\s*([A-Za-z°/ ]{1,20}?)\s+(?:to|in|into|equals?)\s+([A-Za-z°/ ]{1,20})$""", OPT
    )
    private val BUILD_STATUS = Regex(
        """^(?:(?:what(?:'s| is)|show|check|get)(?: me)?(?: the)?\s+)?(?:latest |recent |current )?(?:builds?|ci|build status|ci status|actions)(?: status)?\s+(?:for|of|on)\s+(\S+)$""", OPT
    )
    private val BUILD_START = Regex(
        """^(?:start|run|trigger|kick off|launch)\s+(?:a\s+|the\s+)?(?:linux\s+)?(?:build|ci)(?:\s+workflow)?\s+(?:for|of|on)\s+(\S+?)(?:\s+(?:using|with|workflow)\s+(\S+\.ya?ml))?(?:\s+(?:on|branch|ref)\s+(\S+))?$""", OPT
    )
    private val SCHEDULE = Regex(
        """^(?:schedule|add|create|book|put|set up)\s+(?:an?\s+)?(?:(?:calendar\s+)?event\s+|meeting\s+|appointment\s+)?(?:called\s+|named\s+|for\s+)?(.+)$""", OPT
    )
    private val TIME_MARKER = Regex(
        """\b(?:today|tomorrow|tonight|day after tomorrow|next\s+[a-z]+|on\s+(?:sun|mon|tue|wed|thu|fri|sat)[a-z]*|at\s+\d|in\s+\d+\s*(?:min|mins|minutes?|hours?|hrs?|days?|weeks?)|\d{4}-\d{2}-\d{2}|\d{1,2}(?::\d{2})?\s*(?:am|pm)|noon)""", OPT
    )
    private val TRAILING_DURATION = Regex("""\s+for\s+(\d+(?:\.\d+)?\s*(?:h|hr|hrs|hours?|m|mins?|minutes?))$""", OPT)

    private fun normalizeMath(text: String): String {
        var t = text.trim().trimEnd('?', '!', '.').lowercase(Locale.US)
        t = t.replace(Regex("""\s*percent of\s*"""), "% of ")
            .replace(Regex("""\s*percent\b"""), "%")
            .replace(" times ", " * ").replace(" multiplied by ", " * ")
            .replace(" plus ", " + ").replace(" minus ", " - ")
            .replace(" divided by ", " / ").replace(" over ", " / ")
            .replace("to the power of", "^").replace("squared", "^2").replace("cubed", "^3")
        return t.trim()
    }

    private fun looksLikeMath(expr: String): Boolean =
        Regex("""[+\-*/^%×÷]|\b(?:of|mod|sqrt|abs|round|floor|ceil|ln|log|sin|cos|tan)\b""").containsMatchIn(expr) &&
            Regex("""\d|\bpi\b""").containsMatchIn(expr)

    /** Returns the matching request, or null when the text should go to the normal brain. */
    fun match(raw: String): TaskReflex? {
        var text = raw.trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
        text = text.replace(Regex("""^(?:hey |ok |okay )?(?:sarah[,:]?\s+)?(?:please\s+|can you\s+|could you\s+|would you\s+)*""", OPT), "").trim()
        if (text.isEmpty() || text.length > 400) return null

        FLASHLIGHT.find(text)?.let { m ->
            val state = m.groupValues[1].ifEmpty { m.groupValues[2] }.lowercase(Locale.US)
            return TaskReflex(
                tool = "flashlight",
                args = mapOf("enabled" to state),
                summary = "Flashlight $state",
                ack = "Flashlight $state."
            )
        }

        NAVIGATE.find(text)?.let { m ->
            val destination = m.groupValues[1].trim().trimEnd(',')
            if (destination.length in 2..200) {
                val mode = m.groupValues[2].ifBlank { "driving" }
                return TaskReflex(
                    tool = "navigate",
                    args = mapOf("destination" to destination, "mode" to mode),
                    summary = "Directions to $destination ($mode)",
                    ack = "Opening directions to $destination.",
                    risk = "Opens Maps with directions"
                )
            }
        }

        EMAIL.find(text)?.let { m ->
            val to = m.groupValues[1]
            if (TaskLinks.parseEmailAddresses(to) != null) {
                val args = mutableMapOf("to" to to)
                m.groupValues[2].trim().takeIf { it.isNotEmpty() }?.let { args["subject"] = it }
                m.groupValues[3].trim().takeIf { it.isNotEmpty() }?.let { args["body"] = it }
                return TaskReflex(
                    tool = "compose_email",
                    args = args,
                    summary = "Email draft to $to",
                    ack = "Opening an email draft to $to for your final tap."
                )
            }
        }

        OPEN_URL.find(text)?.let { m ->
            val candidate = m.groupValues[1]
            val tld = candidate.substringBefore('/').substringAfterLast('.').lowercase(Locale.US)
            if (candidate.startsWith("http", ignoreCase = true) || tld !in FILE_LIKE_TLDS) {
                val url = TaskLinks.normalizeWebUrl(candidate)
                if (url != null) {
                    return TaskReflex(
                        tool = "open_url",
                        args = mapOf("url" to candidate),
                        summary = "Open $url",
                        ack = "Opening $url.",
                        risk = "Opens a web link in your browser"
                    )
                }
            }
        }

        val settingsPage = OPEN_SETTINGS.find(text)?.groupValues?.get(1)?.trim()
            ?: if (OPEN_SETTINGS_BARE.matches(text)) "settings" else null
        if (settingsPage != null && TaskLinks.settingsAction(settingsPage) != null) {
            return TaskReflex(
                tool = "open_settings",
                args = mapOf("page" to settingsPage),
                summary = "Open $settingsPage settings",
                ack = "Opening $settingsPage settings.",
                risk = "Opens an Android settings page"
            )
        }

        CALCULATE.find(text)?.let { m ->
            val expr = normalizeMath(m.groupValues[1])
            if (looksLikeMath(expr) && SafeCalculator.evaluate(expr).isSuccess) {
                return TaskReflex(
                    tool = "calculate",
                    args = mapOf("expression" to expr),
                    summary = "Calculate $expr",
                    ack = "Calculating."
                )
            }
        }

        CONVERT.find(text)?.let { m ->
            val value = m.groupValues[1].replace(',', '.')
            val from = m.groupValues[2].trim()
            val to = m.groupValues[3].trim()
            val number = value.toDoubleOrNull()
            if (number != null && UnitConverter.convert(number, from, to).isSuccess) {
                return TaskReflex(
                    tool = "convert_units",
                    args = mapOf("value" to value, "from" to from, "to" to to),
                    summary = "Convert $value $from to $to",
                    ack = "Converting."
                )
            }
        }

        BUILD_STATUS.find(text)?.let { m ->
            val repo = GitHubBuilds.parseRepo(m.groupValues[1])
            if (repo != null) {
                return TaskReflex(
                    tool = "github_runs",
                    args = mapOf("repo" to repo.slug),
                    summary = "Build status for ${repo.slug}",
                    ack = "Checking the latest builds for ${repo.slug}."
                )
            }
        }

        BUILD_START.find(text)?.let { m ->
            val repo = GitHubBuilds.parseRepo(m.groupValues[1])
            if (repo != null) {
                val workflow = m.groupValues[2].trim()
                if (workflow.isEmpty()) {
                    return TaskReflex(
                        tool = "github_build",
                        args = emptyMap(),
                        summary = "",
                        ack = "",
                        followUp = "Which workflow file should I run on ${repo.slug}? For example: " +
                            "\"start a build for ${repo.slug} using android.yml\"."
                    )
                }
                val args = mutableMapOf("repo" to repo.slug, "workflow" to workflow)
                m.groupValues[3].trim().takeIf { it.isNotEmpty() }?.let { args["ref"] = it }
                return TaskReflex(
                    tool = "github_build",
                    args = args,
                    summary = "Run $workflow on ${repo.slug}" + (args["ref"]?.let { " ($it)" } ?: ""),
                    ack = "Starting the build.",
                    risk = "Starts a build on GitHub's Linux runners and uses your Actions minutes"
                )
            }
        }

        SCHEDULE.find(text)?.let { m ->
            val rest = m.groupValues[1].trim()
            val marker = TIME_MARKER.find(rest)
            if (marker != null) {
                var title = rest.substring(0, marker.range.first).trim().trimEnd(',')
                title = title.replace(Regex("""\s+(?:on|at|for)$""", OPT), "").trim()
                var whenText = rest.substring(marker.range.first).trim()
                var duration: String? = null
                TRAILING_DURATION.find(whenText)?.let { d ->
                    duration = d.groupValues[1]
                    whenText = whenText.substring(0, d.range.first).trim()
                }
                if (EventTimeParser.parseStartMillis(whenText, System.currentTimeMillis()) != null) {
                    val args = mutableMapOf("title" to title.ifBlank { "Event" }, "when" to whenText)
                    duration?.let { args["duration"] = it }
                    return TaskReflex(
                        tool = "create_event",
                        args = args,
                        summary = "Add '${args["title"]}' to your calendar ($whenText)",
                        ack = "Preparing the calendar event.",
                        risk = "Opens Calendar with this event for your final tap"
                    )
                }
            }
        }

        return null
    }
}
