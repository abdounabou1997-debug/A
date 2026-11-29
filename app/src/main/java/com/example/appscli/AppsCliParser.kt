package com.example.appscli

import java.util.Locale

/**
 * Registry and deterministic tokenizer/parser for Sarah Apps CLI commands.
 */
object AppsCliCommandRegistry {

    val commands: List<CommandSpec> = listOf(
        CommandSpec("apps", "list", "apps list [--all] [--json]", "List installed apps (launchable by default, --all for full package inventory).", "SAFE"),
        CommandSpec("apps", "info", "apps info <pkg|name> [--json]", "Inspect version, Google status, supported intents, and cached guide state.", "SAFE"),
        CommandSpec("apps", "open", "apps open <pkg|name> [--json]", "Launch an installed app by package or friendly name (e.g. gmail, maps, youtube).", "ASSISTIVE"),
        CommandSpec("apps", "search", "apps search <query> [--json]", "Search installed apps by name or package ID.", "SAFE"),
        CommandSpec("apps", "intent", "apps intent <pkg|name> <share|view|send> [extras...] [--confirm] [--json]", "Launch typed Android intent targeted to an app. 'send' requires confirmation.", "CONFIRM_ON_SEND"),
        CommandSpec("apps", "guide", "apps guide <pkg|name> [--refresh] [--json]", "Return cached or auto-generated voice control playbook & capabilities per app.", "SAFE"),
        CommandSpec("screen", "read", "screen read [--json]", "Dump active screen UI tree as indexed text (blocked on secure/banking/password screens).", "SAFE_GUARDED"),
        CommandSpec("screen", "tap", "screen tap <text|id|#idx|x,y> [--confirm] [--json]", "Tap UI element by text, view ID, index, or coordinates. Confirms send/delete/pay/install.", "CONFIRM_ON_RISKY"),
        CommandSpec("screen", "type", "screen type <text> [--confirm] [--json]", "Type text into focused/editable field (blocked on password fields).", "GUARDED"),
        CommandSpec("screen", "scroll", "screen scroll [up|down|left|right] [--json]", "Scroll active view in the requested direction.", "ASSISTIVE"),
        CommandSpec("screen", "back", "screen back [--json]", "Perform system global Back navigation.", "ASSISTIVE"),
        CommandSpec("screen", "home", "screen home [--json]", "Return to Android Home launcher.", "ASSISTIVE"),
        CommandSpec("notifications", "list", "notifications list [--json]", "List active device notifications with short alias IDs (n1, n2, ...).", "SAFE"),
        CommandSpec("notifications", "open", "notifications open <id> [--confirm] [--json]", "Open notification by alias ID or key.", "CONFIRM_ON_RISKY"),
        CommandSpec("doctor", "doctor", "doctor [--json]", "Check permissions & Android services needed for Full Device Voice Control.", "SAFE")
    )

    val rootVerbs: Set<String> = setOf("apps", "app", "screen", "notifications", "notification", "notif", "doctor")

    fun isAppsCliCommand(rawCommand: String): Boolean {
        val first = AppsCliParser.tokenize(rawCommand).firstOrNull()?.lowercase(Locale.US) ?: return false
        return first in rootVerbs
    }

    fun helpText(): String = buildString {
        appendLine("Sarah Apps CLI — Hands-Free Device Control (--json supported on all commands):")
        commands.forEach { spec ->
            appendLine("  ${spec.syntax.padEnd(56)} ${spec.description}")
        }
        append("Flags: --json (machine envelope {ok,data,error}), --confirm (explicit confirmation for send/delete/pay/install)")
    }
}

object AppsCliParser {

    sealed interface ParseResult {
        data class Success(val command: AppsCliCommand) : ParseResult
        data class Error(
            val message: String,
            val asJson: Boolean,
            val usage: String? = null
        ) : ParseResult
    }

    fun tokenize(raw: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        var escaping = false
        var hasTokenContent = false

        for (ch in raw.trim()) {
            when {
                escaping -> {
                    current.append(ch)
                    escaping = false
                    hasTokenContent = true
                }
                ch == '\\' && !inSingle -> {
                    escaping = true
                    hasTokenContent = true
                }
                ch == '\'' && !inDouble -> {
                    inSingle = !inSingle
                    hasTokenContent = true
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                    hasTokenContent = true
                }
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    if (hasTokenContent) {
                        tokens.add(current.toString())
                        current.setLength(0)
                        hasTokenContent = false
                    }
                }
                else -> {
                    current.append(ch)
                    hasTokenContent = true
                }
            }
        }
        if (escaping) current.append('\\')
        if (hasTokenContent) {
            tokens.add(current.toString())
        }
        return tokens
    }

    fun parse(raw: String): ParseResult {
        val rawTokens = tokenize(raw)
        if (rawTokens.isEmpty()) {
            return ParseResult.Error("Empty command.", asJson = false)
        }

        val asJson = rawTokens.any { it == "--json" || it == "-j" }
        val confirmed = rawTokens.any { it == "--confirm" || it == "--yes" || it == "-y" }
        val includeAll = rawTokens.any { it == "--all" || it == "-a" }
        val refresh = rawTokens.any { it == "--refresh" || it == "-r" }

        val args = rawTokens.filterNot {
            it in setOf("--json", "-j", "--confirm", "--yes", "-y", "--all", "-a", "--refresh", "-r")
        }
        if (args.isEmpty()) {
            return ParseResult.Error("Missing command verb.", asJson = asJson)
        }

        return when (val domain = args[0].lowercase(Locale.US)) {
            "doctor" -> {
                if (args.size > 1 && args[1].lowercase(Locale.US) !in setOf("check", "status")) {
                    ParseResult.Error("Unknown doctor option '${args[1]}'. Usage: doctor [--json]", asJson, "doctor [--json]")
                } else {
                    ParseResult.Success(AppsCliCommand.Doctor(asJson))
                }
            }

            "apps", "app" -> parseAppsCommand(args.drop(1), asJson, confirmed, includeAll, refresh)

            "screen" -> parseScreenCommand(args.drop(1), asJson, confirmed)

            "notifications", "notification", "notif" -> parseNotificationsCommand(args.drop(1), asJson, confirmed)

            "help", "--help", "-h" -> ParseResult.Success(AppsCliCommand.Help(asJson))

            else -> ParseResult.Error(
                message = "Unknown Sarah Apps CLI domain '$domain'. Expected: apps, screen, notifications, doctor.",
                asJson = asJson,
                usage = AppsCliCommandRegistry.helpText()
            )
        }
    }

    private fun parseAppsCommand(
        rest: List<String>,
        asJson: Boolean,
        confirmed: Boolean,
        includeAll: Boolean,
        refresh: Boolean
    ): ParseResult {
        val verb = rest.firstOrNull()?.lowercase(Locale.US)
            ?: return ParseResult.Error("Missing apps subcommand. Expected: list, info, open, search, intent, guide.", asJson, "apps list | info <pkg> | open <pkg> | search <name> | intent <pkg> <action> [extras] | guide <pkg>")

        val tail = rest.drop(1)
        return when (verb) {
            "list", "ls" -> ParseResult.Success(AppsCliCommand.AppsList(allPackages = includeAll, asJson = asJson))

            "info" -> {
                val target = tail.joinToString(" ").trim()
                if (target.isBlank()) {
                    ParseResult.Error("Missing package or app name for 'apps info'.", asJson, "apps info <pkg|name> [--json]")
                } else {
                    ParseResult.Success(AppsCliCommand.AppsInfo(target, asJson))
                }
            }

            "open", "launch" -> {
                val target = tail.joinToString(" ").trim()
                if (target.isBlank()) {
                    ParseResult.Error("Missing package or app name for 'apps open'.", asJson, "apps open <pkg|name> [--json]")
                } else {
                    ParseResult.Success(AppsCliCommand.AppsOpen(target, asJson))
                }
            }

            "search", "find" -> {
                val query = tail.joinToString(" ").trim()
                if (query.isBlank()) {
                    ParseResult.Error("Missing search query for 'apps search'.", asJson, "apps search <name> [--json]")
                } else {
                    ParseResult.Success(AppsCliCommand.AppsSearch(query, asJson))
                }
            }

            "guide" -> {
                val target = tail.joinToString(" ").trim()
                if (target.isBlank()) {
                    ParseResult.Error("Missing package or app name for 'apps guide'.", asJson, "apps guide <pkg|name> [--refresh] [--json]")
                } else {
                    ParseResult.Success(AppsCliCommand.AppsGuide(target, refresh, asJson))
                }
            }

            "intent" -> {
                if (tail.size < 2) {
                    ParseResult.Error(
                        "Missing arguments for 'apps intent'. Usage: apps intent <pkg> <share|view|send> [extras]",
                        asJson,
                        "apps intent <pkg> <share|view|send> [extras] [--confirm] [--json]"
                    )
                } else {
                    val pkg = tail[0]
                    val action = tail[1].lowercase(Locale.US)
                    if (action !in setOf("share", "view", "send")) {
                        ParseResult.Error(
                            "Unsupported intent action '$action'. Allowed actions: share, view, send.",
                            asJson,
                            "apps intent <pkg> <share|view|send> [extras]"
                        )
                    } else {
                        ParseResult.Success(
                            AppsCliCommand.AppsIntent(
                                packageOrName = pkg,
                                action = action,
                                extras = tail.drop(2),
                                confirmed = confirmed,
                                asJson = asJson
                            )
                        )
                    }
                }
            }

            "doctor" -> ParseResult.Success(AppsCliCommand.Doctor(asJson))
            "help" -> ParseResult.Success(AppsCliCommand.Help(asJson))

            else -> ParseResult.Error(
                "Unknown apps subcommand '$verb'. Expected: list, info, open, search, intent, guide.",
                asJson,
                "apps list | info <pkg> | open <pkg> | search <name> | intent <pkg> <action> [extras] | guide <pkg>"
            )
        }
    }

    private fun parseScreenCommand(
        rest: List<String>,
        asJson: Boolean,
        confirmed: Boolean
    ): ParseResult {
        val verb = rest.firstOrNull()?.lowercase(Locale.US)
            ?: return ParseResult.Error(
                "Missing screen subcommand. Expected: read, tap, type, scroll, back, home.",
                asJson,
                "screen read | tap <text|id|x,y> | type <text> | scroll [up|down|left|right] | back | home"
            )
        val tail = rest.drop(1)
        return when (verb) {
            "read", "dump", "inspect" -> ParseResult.Success(AppsCliCommand.ScreenRead(asJson))

            "tap", "click", "press" -> {
                val target = tail.joinToString(" ").trim()
                if (target.isBlank()) {
                    ParseResult.Error("Missing tap target for 'screen tap'.", asJson, "screen tap <text|id|#idx|x,y> [--confirm] [--json]")
                } else {
                    ParseResult.Success(AppsCliCommand.ScreenTap(target, confirmed, asJson))
                }
            }

            "type", "input" -> {
                val text = tail.joinToString(" ")
                if (text.isBlank()) {
                    ParseResult.Error("Missing text for 'screen type'.", asJson, "screen type <text> [--confirm] [--json]")
                } else {
                    ParseResult.Success(AppsCliCommand.ScreenType(text, confirmed, asJson))
                }
            }

            "scroll", "swipe" -> {
                val dir = tail.firstOrNull()?.lowercase(Locale.US) ?: "down"
                if (dir !in setOf("up", "down", "left", "right")) {
                    ParseResult.Error("Invalid scroll direction '$dir'. Expected: up, down, left, right.", asJson, "screen scroll [up|down|left|right]")
                } else {
                    ParseResult.Success(AppsCliCommand.ScreenScroll(dir, asJson))
                }
            }

            "back" -> ParseResult.Success(AppsCliCommand.ScreenBack(asJson))
            "home" -> ParseResult.Success(AppsCliCommand.ScreenHome(asJson))

            else -> ParseResult.Error(
                "Unknown screen subcommand '$verb'. Expected: read, tap, type, scroll, back, home.",
                asJson,
                "screen read | tap <text|id|x,y> | type <text> | scroll [up|down|left|right] | back | home"
            )
        }
    }

    private fun parseNotificationsCommand(
        rest: List<String>,
        asJson: Boolean,
        confirmed: Boolean
    ): ParseResult {
        val verb = rest.firstOrNull()?.lowercase(Locale.US)
            ?: return ParseResult.Error(
                "Missing notifications subcommand. Expected: list, open.",
                asJson,
                "notifications list | open <id> [--json]"
            )
        val tail = rest.drop(1)
        return when (verb) {
            "list", "ls" -> ParseResult.Success(AppsCliCommand.NotificationsList(asJson))
            "open" -> {
                val id = tail.firstOrNull()?.trim().orEmpty()
                if (id.isBlank()) {
                    ParseResult.Error("Missing notification id for 'notifications open'.", asJson, "notifications open <id> [--json]")
                } else {
                    ParseResult.Success(AppsCliCommand.NotificationsOpen(id, confirmed, asJson))
                }
            }
            else -> ParseResult.Error(
                "Unknown notifications subcommand '$verb'. Expected: list, open.",
                asJson,
                "notifications list | open <id> [--json]"
            )
        }
    }
}
