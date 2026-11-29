package com.example.appscli

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.ai.v2.SarahToolRegistry
import java.util.Locale

/**
 * Core execution engine for Sarah Apps CLI.
 * Combines command parsing, PackageManager discovery, Accessibility automation,
 * NotificationListener access, safety guardrails, cached app guides, and diagnostic doctor checks.
 */
class SarahAppsCliEngine(
    private val context: Context,
    private val discoveryService: AppDiscoveryAndGuideService = AppDiscoveryAndGuideService(context),
    private val screenDriver: ScreenAutomationDriver = AccessibilityScreenAutomationDriver,
    private val notificationBridge: NotificationBridge = LiveNotificationBridge
) {

    fun execute(rawCommand: String, fromAiTool: Boolean = false): AppsCliExecutionOutcome {
        return when (val parsed = AppsCliParser.parse(rawCommand)) {
            is AppsCliParser.ParseResult.Error -> {
                val msg = if (!parsed.usage.isNullOrBlank()) {
                    "${parsed.message}\nUsage: ${parsed.usage}"
                } else {
                    parsed.message
                }
                AppsCliExecutionOutcome(
                    response = AppsCliResponse(ok = false, data = null, error = parsed.message),
                    humanText = msg,
                    exitCode = 1,
                    actionCategory = "PARSE_ERROR",
                    auditActionName = "APPS_CLI_PARSE_ERROR"
                )
            }

            is AppsCliParser.ParseResult.Success -> dispatchCommand(parsed.command, rawCommand, fromAiTool)
        }
    }

    private fun dispatchCommand(
        cmd: AppsCliCommand,
        rawCommand: String,
        fromAiTool: Boolean
    ): AppsCliExecutionOutcome {
        return when (cmd) {
            is AppsCliCommand.Help -> {
                val data = mapOf("commands" to AppsCliCommandRegistry.commands)
                AppsCliExecutionOutcome(
                    response = AppsCliResponse(ok = true, data = data, error = null),
                    humanText = AppsCliCommandRegistry.helpText(),
                    exitCode = 0,
                    actionCategory = "HELP",
                    auditActionName = "APPS_CLI_HELP"
                )
            }

            is AppsCliCommand.Doctor -> executeDoctor()

            is AppsCliCommand.AppsList -> {
                val apps = discoveryService.listInstalledApps(cmd.allPackages)
                val data = mapOf("count" to apps.size, "apps" to apps)
                val human = if (apps.isEmpty()) {
                    "No launchable apps discovered. Check QUERY_ALL_PACKAGES in 'doctor'."
                } else {
                    buildString {
                        appendLine("Installed Apps (${apps.size}, Google=${apps.count { it.isGoogleApp }}):")
                        apps.take(40).forEach { app ->
                            val badge = if (app.isGoogleApp) "[GOOGLE]" else "[APP]"
                            appendLine("  $badge ${app.label} — ${app.packageName}")
                        }
                        if (apps.size > 40) {
                            append("...and ${apps.size - 40} more (use 'apps search <name>' or '--json').")
                        }
                    }.trim()
                }
                AppsCliExecutionOutcome(
                    response = AppsCliResponse(ok = true, data = data, error = null),
                    humanText = human,
                    exitCode = 0,
                    actionCategory = "APPS_LIST",
                    auditActionName = "APPS_CLI_LIST"
                )
            }

            is AppsCliCommand.AppsSearch -> {
                val matches = discoveryService.searchApps(cmd.query)
                val data = mapOf("query" to cmd.query, "count" to matches.size, "apps" to matches)
                val human = if (matches.isEmpty()) {
                    "No installed apps found matching '${cmd.query}'."
                } else {
                    buildString {
                        appendLine("Search results for '${cmd.query}' (${matches.size}):")
                        matches.take(20).forEach { app ->
                            val g = if (app.isGoogleApp) "[GOOGLE] " else ""
                            appendLine("  • $g${app.label} (${app.packageName})")
                        }
                    }.trim()
                }
                AppsCliExecutionOutcome(
                    response = AppsCliResponse(ok = true, data = data, error = null),
                    humanText = human,
                    exitCode = 0,
                    actionCategory = "APPS_SEARCH",
                    auditActionName = "APPS_CLI_SEARCH"
                )
            }

            is AppsCliCommand.AppsInfo -> {
                val info = discoveryService.getAppInfo(cmd.packageOrName)
                if (info == null) {
                    val err = "No installed app found matching '${cmd.packageOrName}'."
                    AppsCliExecutionOutcome(
                        response = AppsCliResponse(ok = false, data = null, error = err),
                        humanText = err,
                        exitCode = 1,
                        actionCategory = "APPS_INFO",
                        auditActionName = "APPS_CLI_INFO"
                    )
                } else {
                    val human = buildString {
                        appendLine("${info.label} (${info.packageName})")
                        appendLine("  Version : ${info.versionName.ifBlank { "unknown" }} (${info.versionCode})")
                        appendLine("  Type    : ${if (info.isGoogleApp) "Google App" else if (info.isSystemApp) "System App" else "User App"} | Category=${info.category}")
                        appendLine("  Launch  : ${info.isLaunchable} | Enabled=${info.enabled} | GuideCached=${info.guideCached}")
                        append("  Intents : ${info.supportedIntents.joinToString(", ").ifBlank { "none" }}")
                    }
                    AppsCliExecutionOutcome(
                        response = AppsCliResponse(ok = true, data = info, error = null),
                        humanText = human,
                        exitCode = 0,
                        actionCategory = "APPS_INFO",
                        auditActionName = "APPS_CLI_INFO"
                    )
                }
            }

            is AppsCliCommand.AppsOpen -> {
                discoveryService.buildLaunchIntent(cmd.packageOrName).fold(
                    onSuccess = { (summary, intent) ->
                        val data = mapOf("launched" to summary.packageName, "label" to summary.label)
                        AppsCliExecutionOutcome(
                            response = AppsCliResponse(ok = true, data = data, error = null),
                            humanText = "Opening ${summary.label} (${summary.packageName}).",
                            exitCode = 0,
                            launchIntent = intent,
                            actionCategory = "APPS_OPEN",
                            auditActionName = "APPS_CLI_OPEN"
                        )
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "Failed to open '${cmd.packageOrName}'."
                        AppsCliExecutionOutcome(
                            response = AppsCliResponse(ok = false, data = null, error = msg),
                            humanText = msg,
                            exitCode = 1,
                            actionCategory = "APPS_OPEN",
                            auditActionName = "APPS_CLI_OPEN"
                        )
                    }
                )
            }

            is AppsCliCommand.AppsIntent -> executeAppsIntent(cmd)

            is AppsCliCommand.AppsGuide -> {
                discoveryService.getOrGenerateGuide(cmd.packageOrName, cmd.refresh).fold(
                    onSuccess = { guide ->
                        val human = buildString {
                            appendLine("Guide: ${guide.appLabel} (${guide.packageName}) [cached=${guide.cached}]")
                            appendLine("  ${guide.summary}")
                            appendLine("  Capabilities : ${guide.capabilities.joinToString("; ")}")
                            appendLine("  UI Targets   : ${guide.commonUiTargets.joinToString(", ")}")
                            appendLine("  Voice Flow   :")
                            guide.voiceWorkflows.forEach { appendLine("    - $it") }
                            append("  Sample CLI   : ${guide.sampleCommands.joinToString(" | ")}")
                        }
                        AppsCliExecutionOutcome(
                            response = AppsCliResponse(ok = true, data = guide, error = null),
                            humanText = human,
                            exitCode = 0,
                            actionCategory = "APPS_GUIDE",
                            auditActionName = "APPS_CLI_GUIDE"
                        )
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "Could not generate guide for '${cmd.packageOrName}'."
                        AppsCliExecutionOutcome(
                            response = AppsCliResponse(ok = false, data = null, error = msg),
                            humanText = msg,
                            exitCode = 1,
                            actionCategory = "APPS_GUIDE",
                            auditActionName = "APPS_CLI_GUIDE"
                        )
                    }
                )
            }

            is AppsCliCommand.ScreenRead -> executeScreenRead(fromAiTool)
            is AppsCliCommand.ScreenTap -> executeScreenTap(cmd, rawCommand)
            is AppsCliCommand.ScreenType -> executeScreenType(cmd)
            is AppsCliCommand.ScreenScroll -> executeScreenScroll(cmd)
            is AppsCliCommand.ScreenBack -> executeScreenBack()
            is AppsCliCommand.ScreenHome -> executeScreenHome()

            is AppsCliCommand.NotificationsList -> executeNotificationsList(fromAiTool)
            is AppsCliCommand.NotificationsOpen -> executeNotificationsOpen(cmd, rawCommand)
        }
    }

    private fun executeAppsIntent(cmd: AppsCliCommand.AppsIntent): AppsCliExecutionOutcome {
        val summary = discoveryService.resolvePackage(cmd.packageOrName)
        val resolvedPkg = summary?.packageName ?: cmd.packageOrName
        if (ScreenSafetyGuard.isSecurePackage(resolvedPkg)) {
            val err = "BLOCKED: Refusing automated intent targeting protected financial/security app ($resolvedPkg)."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = err),
                humanText = err,
                exitCode = 2,
                blockedSecureScreen = true,
                actionCategory = "SECURITY_BLOCK",
                auditActionName = "APPS_CLI_SECURITY_BLOCK"
            )
        }

        val risk = ScreenSafetyGuard.assessIntentAction(cmd.action, cmd.extras, resolvedPkg)
        if (risk.requiresConfirmation && !cmd.confirmed) {
            val confirmCmd = buildConfirmableCommand("apps intent ${cmd.packageOrName} ${cmd.action}", cmd.extras)
            val reason = risk.reason ?: "Confirm action before continuing."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(
                    ok = false,
                    data = mapOf(
                        "requiresConfirmation" to true,
                        "category" to (risk.category ?: "confirm"),
                        "confirmCommand" to confirmCmd
                    ),
                    error = reason
                ),
                humanText = "CONFIRM REQUIRED [${risk.category?.uppercase(Locale.US)}]: $reason\nRe-run with '--confirm' or tap/say Approve.",
                exitCode = 3,
                requiresConfirmation = true,
                pendingConfirmationCommand = confirmCmd,
                confirmationSummary = "Apps intent '${cmd.action}' -> ${summary?.label ?: resolvedPkg}",
                confirmationRiskNote = reason,
                actionCategory = "CONFIRM_REQUIRED",
                auditActionName = "APPS_CLI_CONFIRM_REQUIRED"
            )
        }

        return discoveryService.buildTypedIntent(cmd.packageOrName, cmd.action, cmd.extras).fold(
            onSuccess = { (appSummary, intent) ->
                val data = mapOf(
                    "packageName" to appSummary.packageName,
                    "label" to appSummary.label,
                    "action" to cmd.action
                )
                AppsCliExecutionOutcome(
                    response = AppsCliResponse(ok = true, data = data, error = null),
                    humanText = "Dispatched '${cmd.action}' intent to ${appSummary.label} (${appSummary.packageName}).",
                    exitCode = 0,
                    launchIntent = intent,
                    chooserTitle = if (cmd.action == "share") "Share to ${appSummary.label}" else null,
                    actionCategory = "APPS_INTENT_${cmd.action.uppercase(Locale.US)}",
                    auditActionName = "APPS_CLI_INTENT"
                )
            },
            onFailure = { err ->
                val msg = err.message ?: "Failed to build intent."
                val code = if (err is SecurityException) 2 else 1
                AppsCliExecutionOutcome(
                    response = AppsCliResponse(ok = false, data = null, error = msg),
                    humanText = msg,
                    exitCode = code,
                    actionCategory = "APPS_INTENT",
                    auditActionName = "APPS_CLI_INTENT"
                )
            }
        )
    }

    private fun executeScreenRead(fromAiTool: Boolean): AppsCliExecutionOutcome {
        if (!screenDriver.isServiceActive()) {
            val err = "Sarah Accessibility Service is disabled. Open Accessibility Settings and enable 'Sarah Voice & Cursor Accessibility' (see 'doctor')."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = err),
                humanText = err,
                exitCode = 1,
                actionCategory = "SCREEN_READ",
                auditActionName = "APPS_CLI_SCREEN_READ"
            )
        }
        val snapshot = screenDriver.readScreen()
        val safety = ScreenSafetyGuard.assessSecureScreen(snapshot)
        if (safety.blocked || snapshot == null) {
            val reason = safety.reason ?: "Blocked on secure screen."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = reason),
                humanText = "BLOCKED: $reason",
                exitCode = 2,
                blockedSecureScreen = true,
                actionCategory = "SECURITY_BLOCK",
                auditActionName = "APPS_CLI_SCREEN_BLOCKED"
            )
        }

        val renderedTree = buildString {
            appendLine("Screen: ${snapshot.activePackage ?: "unknown"} (${snapshot.nodeCount} nodes)")
            snapshot.nodes.forEach { n ->
                val flags = buildList {
                    if (n.clickable) add("tap")
                    if (n.editable) add("type")
                    if (n.scrollable) add("scroll")
                }.joinToString(",")
                val idSuffix = n.viewId?.substringAfterLast('/')?.let { " id=$it" }.orEmpty()
                val textBody = n.text?.takeIf { it.isNotBlank() } ?: n.contentDescription.orEmpty()
                appendLine("  [#${n.index}] ${textBody.ifBlank { "(unlabeled)" }}$idSuffix${if (flags.isNotBlank()) " [$flags]" else ""} (${n.centerX},${n.centerY})")
            }
        }.trim()

        val aiSafeHuman = if (fromAiTool) {
            SarahToolRegistry.wrapUntrustedData("screen:${snapshot.activePackage ?: "window"}", renderedTree)
        } else {
            renderedTree
        }

        return AppsCliExecutionOutcome(
            response = AppsCliResponse(ok = true, data = snapshot, error = null),
            humanText = aiSafeHuman,
            exitCode = 0,
            actionCategory = "SCREEN_READ",
            auditActionName = "APPS_CLI_SCREEN_READ"
        )
    }

    private fun executeScreenTap(cmd: AppsCliCommand.ScreenTap, rawCommand: String): AppsCliExecutionOutcome {
        if (!screenDriver.isServiceActive()) {
            val err = "Sarah Accessibility Service is disabled. Enable it in Settings (see 'doctor')."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = err),
                humanText = err,
                exitCode = 1,
                actionCategory = "SCREEN_TAP",
                auditActionName = "APPS_CLI_SCREEN_TAP"
            )
        }
        val snapshot = screenDriver.readScreen()
        val safety = ScreenSafetyGuard.assessSecureScreen(snapshot)
        if (safety.blocked || snapshot == null) {
            val reason = safety.reason ?: "Blocked on secure screen."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = reason),
                humanText = "BLOCKED: $reason",
                exitCode = 2,
                blockedSecureScreen = true,
                actionCategory = "SECURITY_BLOCK",
                auditActionName = "APPS_CLI_SCREEN_BLOCKED"
            )
        }

        val candidateNode = screenDriver.findTapTarget(cmd.target, snapshot)
        val risk = ScreenSafetyGuard.assessTapAction(cmd.target, candidateNode, snapshot.activePackage)
        if (risk.requiresConfirmation && !cmd.confirmed) {
            val confirmCmd = if (rawCommand.contains("--confirm")) rawCommand else "$rawCommand --confirm"
            val reason = risk.reason ?: "Sensitive UI action requires confirmation."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(
                    ok = false,
                    data = mapOf(
                        "requiresConfirmation" to true,
                        "category" to (risk.category ?: "confirm"),
                        "target" to (candidateNode?.primaryLabel ?: cmd.target),
                        "confirmCommand" to confirmCmd
                    ),
                    error = reason
                ),
                humanText = "CONFIRM REQUIRED [${risk.category?.uppercase(Locale.US)}]: $reason\nRe-run with '--confirm' or say 'yes' / tap Approve.",
                exitCode = 3,
                requiresConfirmation = true,
                pendingConfirmationCommand = confirmCmd,
                confirmationSummary = "Tap '${candidateNode?.primaryLabel ?: cmd.target}' in ${snapshot.activePackage ?: "active app"}",
                confirmationRiskNote = reason,
                actionCategory = "CONFIRM_REQUIRED",
                auditActionName = "APPS_CLI_CONFIRM_REQUIRED"
            )
        }

        val tapResult = screenDriver.tap(cmd.target, snapshot)
        return if (tapResult.success) {
            val data = mapOf(
                "tapped" to (tapResult.matchedNode?.primaryLabel ?: cmd.target),
                "activePackage" to (snapshot.activePackage ?: "unknown")
            )
            AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = true, data = data, error = null),
                humanText = tapResult.detail,
                exitCode = 0,
                actionCategory = "SCREEN_TAP",
                auditActionName = "APPS_CLI_SCREEN_TAP"
            )
        } else {
            AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = tapResult.detail),
                humanText = tapResult.detail,
                exitCode = 1,
                actionCategory = "SCREEN_TAP",
                auditActionName = "APPS_CLI_SCREEN_TAP"
            )
        }
    }

    private fun executeScreenType(cmd: AppsCliCommand.ScreenType): AppsCliExecutionOutcome {
        if (!screenDriver.isServiceActive()) {
            val err = "Sarah Accessibility Service is disabled. Enable it in Settings (see 'doctor')."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = err),
                humanText = err,
                exitCode = 1,
                actionCategory = "SCREEN_TYPE",
                auditActionName = "APPS_CLI_SCREEN_TYPE"
            )
        }
        val snapshot = screenDriver.readScreen()
        val safety = ScreenSafetyGuard.assessSecureScreen(snapshot)
        if (safety.blocked || snapshot == null) {
            val reason = safety.reason ?: "Blocked on secure screen."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = reason),
                humanText = "BLOCKED: $reason",
                exitCode = 2,
                blockedSecureScreen = true,
                actionCategory = "SECURITY_BLOCK",
                auditActionName = "APPS_CLI_SCREEN_BLOCKED"
            )
        }

        val typeResult = screenDriver.typeText(cmd.text)
        return if (typeResult.success) {
            AppsCliExecutionOutcome(
                response = AppsCliResponse(
                    ok = true,
                    data = mapOf("typedLength" to cmd.text.length, "activePackage" to (snapshot.activePackage ?: "unknown")),
                    error = null
                ),
                humanText = typeResult.detail,
                exitCode = 0,
                actionCategory = "SCREEN_TYPE",
                auditActionName = "APPS_CLI_SCREEN_TYPE"
            )
        } else {
            AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = typeResult.detail),
                humanText = typeResult.detail,
                exitCode = 1,
                actionCategory = "SCREEN_TYPE",
                auditActionName = "APPS_CLI_SCREEN_TYPE"
            )
        }
    }

    private fun executeScreenScroll(cmd: AppsCliCommand.ScreenScroll): AppsCliExecutionOutcome {
        if (!screenDriver.isServiceActive()) {
            val err = "Sarah Accessibility Service is disabled. Enable it in Settings (see 'doctor')."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = err),
                humanText = err,
                exitCode = 1,
                actionCategory = "SCREEN_SCROLL",
                auditActionName = "APPS_CLI_SCREEN_SCROLL"
            )
        }
        val snapshot = screenDriver.readScreen()
        val safety = ScreenSafetyGuard.assessSecureScreen(snapshot)
        if (safety.blocked) {
            val reason = safety.reason ?: "Blocked on secure screen."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = reason),
                humanText = "BLOCKED: $reason",
                exitCode = 2,
                blockedSecureScreen = true,
                actionCategory = "SECURITY_BLOCK",
                auditActionName = "APPS_CLI_SCREEN_BLOCKED"
            )
        }

        val res = screenDriver.scroll(cmd.direction)
        return AppsCliExecutionOutcome(
            response = AppsCliResponse(
                ok = res.success,
                data = if (res.success) mapOf("direction" to cmd.direction) else null,
                error = if (res.success) null else res.detail
            ),
            humanText = res.detail,
            exitCode = if (res.success) 0 else 1,
            actionCategory = "SCREEN_SCROLL",
            auditActionName = "APPS_CLI_SCREEN_SCROLL"
        )
    }

    private fun executeScreenBack(): AppsCliExecutionOutcome {
        if (!screenDriver.isServiceActive()) {
            val err = "Sarah Accessibility Service is disabled."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = err),
                humanText = err,
                exitCode = 1,
                actionCategory = "SCREEN_BACK",
                auditActionName = "APPS_CLI_SCREEN_BACK"
            )
        }
        val ok = screenDriver.pressBack()
        val msg = if (ok) "Navigated Back." else "Global Back gesture could not be dispatched."
        return AppsCliExecutionOutcome(
            response = AppsCliResponse(ok = ok, data = if (ok) mapOf("action" to "back") else null, error = if (ok) null else msg),
            humanText = msg,
            exitCode = if (ok) 0 else 1,
            actionCategory = "SCREEN_BACK",
            auditActionName = "APPS_CLI_SCREEN_BACK"
        )
    }

    private fun executeScreenHome(): AppsCliExecutionOutcome {
        if (!screenDriver.isServiceActive()) {
            val err = "Sarah Accessibility Service is disabled."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = err),
                humanText = err,
                exitCode = 1,
                actionCategory = "SCREEN_HOME",
                auditActionName = "APPS_CLI_SCREEN_HOME"
            )
        }
        val ok = screenDriver.pressHome()
        val msg = if (ok) "Returned to Android Home screen." else "Global Home gesture could not be dispatched."
        return AppsCliExecutionOutcome(
            response = AppsCliResponse(ok = ok, data = if (ok) mapOf("action" to "home") else null, error = if (ok) null else msg),
            humanText = msg,
            exitCode = if (ok) 0 else 1,
            actionCategory = "SCREEN_HOME",
            auditActionName = "APPS_CLI_SCREEN_HOME"
        )
    }

    private fun executeNotificationsList(fromAiTool: Boolean): AppsCliExecutionOutcome {
        if (!notificationBridge.isListenerEnabled(context)) {
            val err = "Notification Access is disabled for Sarah. Enable 'Sarah Notifications Reader' in Notification Access settings (see 'doctor')."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = err),
                humanText = err,
                exitCode = 1,
                actionCategory = "NOTIF_LIST",
                auditActionName = "APPS_CLI_NOTIF_LIST"
            )
        }
        val list = notificationBridge.listNotifications()
        val safeFiltered = list.map { snap ->
            if (ScreenSafetyGuard.isSecurePackage(snap.packageName)) {
                snap.copy(title = "[PROTECTED]", text = "Hidden on secure banking/auth notification")
            } else {
                snap
            }
        }
        val rawHuman = if (safeFiltered.isEmpty()) {
            "No active notifications right now."
        } else {
            buildString {
                appendLine("Active Notifications (${safeFiltered.size}):")
                safeFiltered.forEach { n ->
                    appendLine("  [${n.id}] ${n.appLabel}: ${n.title} — ${n.text.take(120)}")
                }
            }.trim()
        }
        val human = if (fromAiTool && safeFiltered.isNotEmpty()) {
            SarahToolRegistry.wrapUntrustedData("notifications", rawHuman)
        } else {
            rawHuman
        }
        return AppsCliExecutionOutcome(
            response = AppsCliResponse(ok = true, data = mapOf("count" to safeFiltered.size, "notifications" to safeFiltered), error = null),
            humanText = human,
            exitCode = 0,
            actionCategory = "NOTIF_LIST",
            auditActionName = "APPS_CLI_NOTIF_LIST"
        )
    }

    private fun executeNotificationsOpen(
        cmd: AppsCliCommand.NotificationsOpen,
        rawCommand: String
    ): AppsCliExecutionOutcome {
        if (!notificationBridge.isListenerEnabled(context)) {
            val err = "Notification Access is disabled for Sarah. Enable it in Settings (see 'doctor')."
            return AppsCliExecutionOutcome(
                response = AppsCliResponse(ok = false, data = null, error = err),
                humanText = err,
                exitCode = 1,
                actionCategory = "NOTIF_OPEN",
                auditActionName = "APPS_CLI_NOTIF_OPEN"
            )
        }
        val snap = notificationBridge.findById(cmd.id)
        if (snap != null) {
            if (ScreenSafetyGuard.isSecurePackage(snap.packageName)) {
                val err = "BLOCKED: Refusing to open protected banking/password/auth notification (${snap.appLabel})."
                return AppsCliExecutionOutcome(
                    response = AppsCliResponse(ok = false, data = null, error = err),
                    humanText = err,
                    exitCode = 2,
                    blockedSecureScreen = true,
                    actionCategory = "SECURITY_BLOCK",
                    auditActionName = "APPS_CLI_NOTIF_BLOCKED"
                )
            }
            val risk = ScreenSafetyGuard.assessNotificationOpen(snap)
            if (risk.requiresConfirmation && !cmd.confirmed) {
                val confirmCmd = if (rawCommand.contains("--confirm")) rawCommand else "$rawCommand --confirm"
                val reason = risk.reason ?: "Confirm before opening notification."
                return AppsCliExecutionOutcome(
                    response = AppsCliResponse(
                        ok = false,
                        data = mapOf("requiresConfirmation" to true, "id" to snap.id, "confirmCommand" to confirmCmd),
                        error = reason
                    ),
                    humanText = "CONFIRM REQUIRED [${risk.category?.uppercase(Locale.US)}]: $reason",
                    exitCode = 3,
                    requiresConfirmation = true,
                    pendingConfirmationCommand = confirmCmd,
                    confirmationSummary = "Open notification ${snap.id} (${snap.appLabel}: ${snap.title})",
                    confirmationRiskNote = reason,
                    actionCategory = "CONFIRM_REQUIRED",
                    auditActionName = "APPS_CLI_CONFIRM_REQUIRED"
                )
            }
        }

        val outcome = notificationBridge.openNotification(cmd.id)
        return AppsCliExecutionOutcome(
            response = AppsCliResponse(
                ok = outcome.success,
                data = outcome.openedSnapshot,
                error = if (outcome.success) null else outcome.message
            ),
            humanText = outcome.message,
            exitCode = if (outcome.success) 0 else 1,
            actionCategory = "NOTIF_OPEN",
            auditActionName = "APPS_CLI_NOTIF_OPEN"
        )
    }

    fun inspectDoctor(): DoctorReport {
        val installedAll = discoveryService.listInstalledApps(includeSystemWithoutLauncher = false)
        val accessibilityReady = screenDriver.isServiceActive()
        val notifReady = notificationBridge.isListenerEnabled(context)
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val hasPostNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val queryDeclared = runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            }
            pkgInfo.requestedPermissions?.contains(Manifest.permission.QUERY_ALL_PACKAGES) == true
        }.getOrDefault(false) || installedAll.size > 1

        val checks = listOf(
            DoctorCheckItem(
                key = "accessibility_service",
                title = "Accessibility Service (Screen Read / Tap / Type)",
                granted = accessibilityReady,
                requiredForFullVoiceControl = true,
                detail = if (accessibilityReady) "Connected & active." else "Not enabled yet.",
                actionHint = "Settings -> Accessibility -> Sarah Voice & Cursor Accessibility"
            ),
            DoctorCheckItem(
                key = "notification_listener",
                title = "Notification Listener (Notifications List / Open)",
                granted = notifReady,
                requiredForFullVoiceControl = true,
                detail = if (notifReady) "Notification listener active." else "Not enabled yet.",
                actionHint = "Settings -> Notifications -> Notification access -> Sarah Notifications Reader"
            ),
            DoctorCheckItem(
                key = "query_all_packages",
                title = "Full Device App Discovery (QUERY_ALL_PACKAGES)",
                granted = queryDeclared,
                requiredForFullVoiceControl = true,
                detail = "Declared=$queryDeclared | Launchable apps visible=${installedAll.size}",
                actionHint = "Built into APK manifest; ensure Full Device Mode sideload permissions are intact."
            ),
            DoctorCheckItem(
                key = "record_audio",
                title = "Microphone Permission (Hands-Free Voice Control)",
                granted = hasMic,
                requiredForFullVoiceControl = true,
                detail = if (hasMic) "Granted." else "Not granted yet.",
                actionHint = "Tap Mic or Grant Microphone in Workspace -> Apps CLI"
            ),
            DoctorCheckItem(
                key = "post_notifications",
                title = "Post Notifications Permission",
                granted = hasPostNotifications,
                requiredForFullVoiceControl = false,
                detail = if (hasPostNotifications) "Granted." else "Not granted yet (API 33+).",
                actionHint = "Allow notifications in Android App Info"
            )
        )

        val ready = checks.count { it.granted }
        val fullReady = checks.filter { it.requiredForFullVoiceControl }.all { it.granted }
        return DoctorReport(
            readyCount = ready,
            totalChecks = checks.size,
            fullDeviceModeReady = fullReady,
            checks = checks,
            installedAppCount = installedAll.size,
            googleAppCount = installedAll.count { it.isGoogleApp }
        )
    }

    private fun executeDoctor(): AppsCliExecutionOutcome {
        val report = inspectDoctor()
        val human = buildString {
            appendLine("Sarah Apps CLI Doctor (${report.readyCount}/${report.totalChecks} ready | Full Voice Mode=${report.fullDeviceModeReady}):")
            appendLine("  Discovered Apps: ${report.installedAppCount} launchable (${report.googleAppCount} Google apps)")
            report.checks.forEach { chk ->
                val badge = if (chk.granted) "[OK]     " else "[MISSING]"
                appendLine("  $badge ${chk.title}: ${chk.detail}")
                if (!chk.granted) {
                    appendLine("            Fix: ${chk.actionHint}")
                }
            }
        }.trim()
        return AppsCliExecutionOutcome(
            response = AppsCliResponse(ok = true, data = report, error = null),
            humanText = human,
            exitCode = if (report.fullDeviceModeReady) 0 else 0,
            actionCategory = "DOCTOR",
            auditActionName = "APPS_CLI_DOCTOR"
        )
    }

    private fun buildConfirmableCommand(prefix: String, extras: List<String>): String {
        val quotedExtras = extras.joinToString(" ") { ex ->
            if (ex.any { it.isWhitespace() }) "\"${ex.replace("\"", "\\\"")}\"" else ex
        }
        return listOf(prefix, quotedExtras, "--confirm")
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }
}
