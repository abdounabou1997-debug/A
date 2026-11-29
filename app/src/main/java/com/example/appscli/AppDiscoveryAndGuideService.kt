package com.example.appscli

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Discovers installed packages via PackageManager (Full Device Mode: QUERY_ALL_PACKAGES),
 * builds safe launch & typed intents (view/share/send), and auto-generates cached voice
 * navigation guides (with rich playbooks for Google apps) so Sarah can operate every app smoothly.
 */
class AppDiscoveryAndGuideService(
    private val context: Context
) {
    private val guideCacheDir: File by lazy {
        File(context.filesDir, "apps_cli_guides").apply { mkdirs() }
    }

    private val friendlyPackageAliases: Map<String, String> = mapOf(
        "gmail" to "com.google.android.gm",
        "mail" to "com.google.android.gm",
        "email" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "navigation" to "com.google.android.apps.maps",
        "youtube" to "com.google.android.youtube",
        "yt" to "com.google.android.youtube",
        "calendar" to "com.google.android.calendar",
        "google calendar" to "com.google.android.calendar",
        "clock" to "com.google.android.deskclock",
        "alarm" to "com.google.android.deskclock",
        "timer" to "com.google.android.deskclock",
        "chrome" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "drive" to "com.google.android.apps.docs",
        "google drive" to "com.google.android.apps.docs",
        "keep" to "com.google.android.keep",
        "notes" to "com.google.android.keep",
        "messages" to "com.google.android.apps.messaging",
        "sms" to "com.google.android.apps.messaging",
        "photos" to "com.google.android.apps.photos",
        "phone" to "com.google.android.dialer",
        "dialer" to "com.google.android.dialer",
        "contacts" to "com.google.android.contacts",
        "files" to "com.google.android.apps.nbu.files",
        "play store" to "com.android.vending",
        "meet" to "com.google.android.apps.meetings",
        "translate" to "com.google.android.apps.translate",
        "assistant" to "com.google.android.apps.googleassistant",
        "settings" to "com.android.settings",
        "camera" to "com.android.camera2",
        "spotify" to "com.spotify.music",
        "whatsapp" to "com.whatsapp",
        "telegram" to "org.telegram.messenger",
        "github" to "com.github.android"
    )

    private val allowedViewSchemes = setOf("https", "http", "geo", "tel", "mailto", "smsto")

    fun listInstalledApps(includeSystemWithoutLauncher: Boolean = false): List<AppSummary> {
        val pm = context.packageManager
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
        }.getOrDefault(emptyList())

        return installed.mapNotNull { appInfo ->
            val launchIntent = pm.getLaunchIntentForPackage(appInfo.packageName)
            val isLaunchable = launchIntent != null
            if (!includeSystemWithoutLauncher && !isLaunchable) {
                return@mapNotNull null
            }
            toSummary(pm, appInfo, isLaunchable)
        }.sortedWith(compareByDescending<AppSummary> { it.isGoogleApp }.thenBy { it.label.lowercase(Locale.US) })
    }

    fun searchApps(query: String): List<AppSummary> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        val lower = clean.lowercase(Locale.US)
        val aliasPkg = friendlyPackageAliases[lower]

        val all = listInstalledApps(includeSystemWithoutLauncher = true)
        return all.filter { app ->
            app.packageName.equals(clean, ignoreCase = true) ||
                (aliasPkg != null && app.packageName.equals(aliasPkg, ignoreCase = true)) ||
                app.label.contains(clean, ignoreCase = true) ||
                app.packageName.contains(clean, ignoreCase = true)
        }.sortedWith(
            compareByDescending<AppSummary> { it.packageName.equals(clean, ignoreCase = true) }
                .thenByDescending { aliasPkg != null && it.packageName.equals(aliasPkg, ignoreCase = true) }
                .thenByDescending { it.label.equals(clean, ignoreCase = true) }
                .thenByDescending { it.isLaunchable }
                .thenBy { it.label.lowercase(Locale.US) }
        )
    }

    fun resolvePackage(packageOrName: String): AppSummary? {
        val clean = packageOrName.trim()
        if (clean.isBlank()) return null
        val pm = context.packageManager

        // 1. Exact package match
        runCatching {
            val info = getAppInfoCompat(pm, clean)
            return toSummary(pm, info, pm.getLaunchIntentForPackage(info.packageName) != null)
        }

        // 2. Friendly Google / popular alias
        val aliasPkg = friendlyPackageAliases[clean.lowercase(Locale.US)]
        if (aliasPkg != null) {
            runCatching {
                val info = getAppInfoCompat(pm, aliasPkg)
                return toSummary(pm, info, pm.getLaunchIntentForPackage(info.packageName) != null)
            }
        }

        // 3. Fuzzy search match
        return searchApps(clean).firstOrNull()
    }

    fun getAppInfo(packageOrName: String): AppInfoDetail? {
        val summary = resolvePackage(packageOrName) ?: return null
        val pm = context.packageManager
        val appInfo = runCatching { getAppInfoCompat(pm, summary.packageName) }.getOrNull() ?: return null
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(summary.packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(summary.packageName, 0)
            }
        }.getOrNull()

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo?.longVersionCode ?: 0L
        } else {
            @Suppress("DEPRECATION")
            pkgInfo?.versionCode?.toLong() ?: 0L
        }
        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val intents = probeSupportedIntents(pm, summary.packageName, summary.isLaunchable)
        val cached = guideCacheFile(summary.packageName).exists()

        return AppInfoDetail(
            packageName = summary.packageName,
            label = summary.label,
            versionName = pkgInfo?.versionName ?: "",
            versionCode = versionCode,
            isGoogleApp = summary.isGoogleApp,
            isSystemApp = isSystem,
            isLaunchable = summary.isLaunchable,
            enabled = appInfo.enabled,
            category = summary.category,
            supportedIntents = intents,
            guideCached = cached
        )
    }

    fun buildLaunchIntent(packageOrName: String): Result<Pair<AppSummary, Intent>> {
        val summary = resolvePackage(packageOrName)
            ?: return Result.failure(IllegalArgumentException("No installed app matches '$packageOrName'."))
        val launch = context.packageManager.getLaunchIntentForPackage(summary.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return Result.failure(
            IllegalStateException("App '${summary.label}' (${summary.packageName}) has no launchable main activity.")
        )
        return Result.success(summary to launch)
    }

    fun buildTypedIntent(
        packageOrName: String,
        rawAction: String,
        extras: List<String>
    ): Result<Pair<AppSummary, Intent>> {
        val summary = resolvePackage(packageOrName)
            ?: return Result.failure(IllegalArgumentException("No installed app matches '$packageOrName'."))

        val action = rawAction.trim().lowercase(Locale.US)
        val parsedKv = parseKeyValueExtras(extras)
        val freeText = extras.filterNot { it.contains("=") }.joinToString(" ").trim()

        val intent = when (action) {
            "share" -> {
                val text = parsedKv["text"] ?: parsedKv["body"] ?: freeText
                if (text.isBlank()) {
                    return Result.failure(IllegalArgumentException("Missing text to share. Example: apps intent ${summary.packageName} share \"text=Hello\""))
                }
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                    parsedKv["subject"]?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
                    setPackage(summary.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            "view" -> {
                val rawUri = (parsedKv["uri"] ?: parsedKv["url"] ?: parsedKv["data"] ?: freeText).trim()
                if (rawUri.isBlank()) {
                    return Result.failure(IllegalArgumentException("Missing URL/URI for view. Example: apps intent ${summary.packageName} view https://example.com"))
                }
                val parsedUri = Uri.parse(rawUri)
                val scheme = parsedUri.scheme?.lowercase(Locale.US).orEmpty()
                if (scheme !in allowedViewSchemes) {
                    return Result.failure(
                        SecurityException("Blocked URI scheme '$scheme'. Allowed schemes: ${allowedViewSchemes.joinToString(", ")}.")
                    )
                }
                Intent(Intent.ACTION_VIEW, parsedUri).apply {
                    setPackage(summary.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            "send" -> {
                val to = parsedKv["to"].orEmpty().trim()
                val subject = parsedKv["subject"].orEmpty().trim()
                val body = (parsedKv["body"] ?: parsedKv["text"] ?: freeText).trim()
                when {
                    to.contains("@") || summary.packageName == "com.google.android.gm" -> {
                        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$to")).apply {
                            if (to.isNotBlank()) putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
                            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
                            if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
                            setPackage(summary.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    to.any { it.isDigit() || it == '+' } || summary.packageName.contains("messaging") -> {
                        val digits = to.filter { it.isDigit() || it == '+' }
                        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$digits")).apply {
                            if (body.isNotBlank()) putExtra("sms_body", body)
                            setPackage(summary.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    else -> {
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
                            if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
                            setPackage(summary.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                }
            }

            else -> return Result.failure(IllegalArgumentException("Unsupported intent action '$action'. Use share, view, or send."))
        }

        return Result.success(summary to intent)
    }

    fun getOrGenerateGuide(packageOrName: String, forceRefresh: Boolean = false): Result<AppGuide> {
        val summary = resolvePackage(packageOrName)
            ?: return Result.failure(IllegalArgumentException("No installed app matches '$packageOrName'."))
        val cacheFile = guideCacheFile(summary.packageName)
        if (!forceRefresh && cacheFile.exists()) {
            val cachedGuide = runCatching {
                val json = JSONObject(cacheFile.readText())
                AppGuide.fromJsonObject(json, cached = true)
            }.getOrNull()
            if (cachedGuide != null && cachedGuide.packageName == summary.packageName) {
                return Result.success(cachedGuide)
            }
        }

        val detail = getAppInfo(summary.packageName)
        val intents = detail?.supportedIntents ?: listOf("launch")
        val freshGuide = buildGuideForPackage(summary, intents)
        runCatching {
            cacheFile.writeText(freshGuide.toJsonObject().toString(2))
        }
        return Result.success(freshGuide)
    }

    private fun buildGuideForPackage(summary: AppSummary, supportedIntents: List<String>): AppGuide {
        val pkg = summary.packageName
        val label = summary.label
        val now = System.currentTimeMillis()

        val preset = googlePlaybooks[pkg]
        if (preset != null) {
            return AppGuide(
                packageName = pkg,
                appLabel = label,
                isGoogleApp = true,
                cached = false,
                generatedAtMs = now,
                summary = preset.summary,
                capabilities = (preset.capabilities + supportedIntents.map { "Intent: $it" }).distinct(),
                voiceWorkflows = preset.voiceWorkflows,
                commonUiTargets = preset.commonUiTargets,
                sampleCommands = preset.sampleCommands
            )
        }

        val workflows = mutableListOf(
            "Launch $label via: apps open $pkg",
            "Inspect controls currently visible via: screen read",
            "Tap any visible label via: screen tap \"<label>\" or scroll via: screen scroll down"
        )
        if ("share" in supportedIntents) {
            workflows += "Share text directly into $label via: apps intent $pkg share \"text=...\""
        }
        if ("view" in supportedIntents) {
            workflows += "Open supported links in $label via: apps intent $pkg view \"https://...\""
        }

        return AppGuide(
            packageName = pkg,
            appLabel = label,
            isGoogleApp = summary.isGoogleApp,
            cached = false,
            generatedAtMs = now,
            summary = "Voice-control playbook for $label ($pkg). Category: ${summary.category}.",
            capabilities = supportedIntents.ifEmpty { listOf("accessibility_navigation") },
            voiceWorkflows = workflows,
            commonUiTargets = listOf("Search", "Back", "More options", "Settings"),
            sampleCommands = listOf(
                "apps open $pkg",
                "screen read",
                "screen scroll down"
            )
        )
    }

    private fun probeSupportedIntents(
        pm: PackageManager,
        packageName: String,
        isLaunchable: Boolean
    ): List<String> {
        val list = mutableListOf<String>()
        if (isLaunchable) list += "launch"
        fun resolves(intent: Intent): Boolean {
            val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            return matches.isNotEmpty()
        }
        if (resolves(Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(packageName))) {
            list += "share"
        }
        if (resolves(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).setPackage(packageName))) {
            list += "view"
        }
        if (resolves(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).setPackage(packageName)) ||
            resolves(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).setPackage(packageName))
        ) {
            list += "send"
        }
        if (resolves(Intent(Intent.ACTION_SEARCH).setPackage(packageName))) {
            list += "search"
        }
        return list.distinct()
    }

    private fun toSummary(
        pm: PackageManager,
        info: ApplicationInfo,
        isLaunchable: Boolean
    ): AppSummary {
        val label = runCatching { pm.getApplicationLabel(info).toString() }
            .getOrDefault(info.packageName)
            .ifBlank { info.packageName }
        val version = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(info.packageName, PackageManager.PackageInfoFlags.of(0L)).versionName
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(info.packageName, 0).versionName
            }
        }.getOrNull().orEmpty()

        val pkgLower = info.packageName.lowercase(Locale.US)
        val isGoogle = pkgLower.startsWith("com.google.") || pkgLower == "com.android.chrome" || pkgLower == "com.android.vending"
        val category = when {
            pkgLower.contains("gm") || pkgLower.contains("mail") || pkgLower.contains("messaging") -> "Communication"
            pkgLower.contains("maps") -> "Navigation"
            pkgLower.contains("youtube") || pkgLower.contains("music") || pkgLower.contains("photos") -> "Media"
            pkgLower.contains("docs") || pkgLower.contains("calendar") || pkgLower.contains("keep") -> "Productivity"
            pkgLower.contains("chrome") || pkgLower.contains("browser") -> "Browser"
            isGoogle -> "Google"
            else -> "Installed"
        }
        return AppSummary(
            packageName = info.packageName,
            label = label,
            versionName = version,
            isGoogleApp = isGoogle,
            isLaunchable = isLaunchable,
            category = category
        )
    }

    private fun getAppInfoCompat(pm: PackageManager, pkg: String): ApplicationInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(pkg, 0)
        }
    }

    private fun parseKeyValueExtras(extras: List<String>): Map<String, String> {
        val map = linkedMapOf<String, String>()
        extras.forEach { item ->
            val eq = item.indexOf('=')
            if (eq > 0) {
                val k = item.substring(0, eq).trim().lowercase(Locale.US)
                val v = item.substring(eq + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) map[k] = v
            }
        }
        return map
    }

    private fun guideCacheFile(packageName: String): File {
        val safeName = packageName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(guideCacheDir, "$safeName.json")
    }

    private data class GoogleAppPlaybook(
        val summary: String,
        val capabilities: List<String>,
        val voiceWorkflows: List<String>,
        val commonUiTargets: List<String>,
        val sampleCommands: List<String>
    )

    private val googlePlaybooks: Map<String, GoogleAppPlaybook> = mapOf(
        "com.google.android.gm" to GoogleAppPlaybook(
            summary = "Gmail voice-control guide: read inbox, compose/reply via confirmation, search threads.",
            capabilities = listOf("Read emails via screen read", "Compose draft via apps intent send", "Search inbox via screen tap Search mail"),
            voiceWorkflows = listOf(
                "Open Gmail: apps open com.google.android.gm",
                "Read visible emails: screen read",
                "Start new email: screen tap \"Compose\", fill fields with screen type, confirm before Send"
            ),
            commonUiTargets = listOf("Compose", "Search in mail", "Send", "Reply", "Archive"),
            sampleCommands = listOf(
                "apps open com.google.android.gm",
                "screen tap \"Compose\"",
                "apps intent com.google.android.gm send \"to=friend@example.com\" \"subject=Hi\" \"body=Checking in\""
            )
        ),
        "com.google.android.apps.maps" to GoogleAppPlaybook(
            summary = "Google Maps voice-control guide: search places, launch navigation, read directions.",
            capabilities = listOf("Open place search or geo coordinates via view intent", "Tap Start/Directions via voice"),
            voiceWorkflows = listOf(
                "Open Google Maps: apps open com.google.android.apps.maps",
                "Navigate to place: apps intent com.google.android.apps.maps view \"geo:0,0?q=Coffee+Shop\"",
                "Tap Directions or Start: screen tap \"Directions\" then screen tap \"Start\""
            ),
            commonUiTargets = listOf("Search here", "Directions", "Start", "Mute", "Recenter"),
            sampleCommands = listOf(
                "apps open com.google.android.apps.maps",
                "apps intent com.google.android.apps.maps view \"geo:0,0?q=Nearest+Pharmacy\"",
                "screen tap \"Start\""
            )
        ),
        "com.google.android.youtube" to GoogleAppPlaybook(
            summary = "YouTube voice-control guide: search videos, play/pause, scroll feed, open subscriptions.",
            capabilities = listOf("Search & play videos hands-free", "Scroll shorts/feed", "Open direct video URLs"),
            voiceWorkflows = listOf(
                "Open YouTube: apps open com.google.android.youtube",
                "Search video: screen tap \"Search\", then screen type \"chill lo-fi\"",
                "Scroll feed: screen scroll down"
            ),
            commonUiTargets = listOf("Search", "Subscriptions", "Home", "Pause video", "Play video", "Skip Ad"),
            sampleCommands = listOf(
                "apps open com.google.android.youtube",
                "screen tap \"Search\"",
                "screen scroll down"
            )
        ),
        "com.google.android.calendar" to GoogleAppPlaybook(
            summary = "Google Calendar voice-control guide: inspect today's schedule, create events, jump dates.",
            capabilities = listOf("Read daily agenda via screen read", "Tap Create event button"),
            voiceWorkflows = listOf(
                "Open Calendar: apps open com.google.android.calendar",
                "Inspect schedule: screen read",
                "New event: screen tap \"Create\", enter title with screen type"
            ),
            commonUiTargets = listOf("Create", "Today", "Schedule", "Save"),
            sampleCommands = listOf("apps open com.google.android.calendar", "screen read", "screen tap \"Create\"")
        ),
        "com.google.android.deskclock" to GoogleAppPlaybook(
            summary = "Clock voice-control guide: manage alarms, timers, stopwatch hands-free.",
            capabilities = listOf("Switch Alarm/Timer/Stopwatch tabs", "Toggle alarms via screen tap"),
            voiceWorkflows = listOf(
                "Open Clock: apps open com.google.android.deskclock",
                "Switch tabs: screen tap \"Timer\" or screen tap \"Alarm\""
            ),
            commonUiTargets = listOf("Alarm", "Clock", "Timer", "Stopwatch", "Start", "Pause"),
            sampleCommands = listOf("apps open com.google.android.deskclock", "screen tap \"Timer\"")
        ),
        "com.android.chrome" to GoogleAppPlaybook(
            summary = "Chrome voice-control guide: open URLs, read pages, scroll articles, navigate back.",
            capabilities = listOf("Open any HTTPS URL directly", "Read visible webpage text", "Scroll and tap links"),
            voiceWorkflows = listOf(
                "Open link in Chrome: apps intent com.android.chrome view \"https://wikipedia.org\"",
                "Read webpage content: screen read",
                "Scroll article: screen scroll down"
            ),
            commonUiTargets = listOf("Search or type web address", "New tab", "Back", "Forward"),
            sampleCommands = listOf(
                "apps intent com.android.chrome view \"https://news.ycombinator.com\"",
                "screen read",
                "screen scroll down"
            )
        ),
        "com.google.android.apps.messaging" to GoogleAppPlaybook(
            summary = "Google Messages voice-control guide: read conversations, draft SMS, confirm before sending.",
            capabilities = listOf("Read incoming texts via screen read or notifications list", "Prepare SMS via send intent (confirmed)"),
            voiceWorkflows = listOf(
                "Open Messages: apps open com.google.android.apps.messaging",
                "Read threads: screen read",
                "Compose text (confirmation required to send): apps intent com.google.android.apps.messaging send \"to=+15550100\" \"body=On my way\""
            ),
            commonUiTargets = listOf("Start chat", "Text message", "Send", "Reply"),
            sampleCommands = listOf("apps open com.google.android.apps.messaging", "screen read")
        ),
        "com.google.android.apps.docs" to GoogleAppPlaybook(
            summary = "Google Drive voice-control guide: search files, open docs, share links.",
            capabilities = listOf("Search Drive files", "Scroll and open folders/documents"),
            voiceWorkflows = listOf(
                "Open Drive: apps open com.google.android.apps.docs",
                "Search Drive: screen tap \"Search in Drive\", screen type \"notes\""
            ),
            commonUiTargets = listOf("Search in Drive", "Home", "Starred", "Shared", "Files"),
            sampleCommands = listOf("apps open com.google.android.apps.docs", "screen read")
        ),
        "com.google.android.keep" to GoogleAppPlaybook(
            summary = "Google Keep voice-control guide: dictate notes, read checklists, scroll pins.",
            capabilities = listOf("Dictate quick notes hands-free", "Share snippets to Keep"),
            voiceWorkflows = listOf(
                "Share note to Keep: apps intent com.google.android.keep share \"text=Pick up groceries\"",
                "New note: screen tap \"Take a note\", screen type \"Call Mom\""
            ),
            commonUiTargets = listOf("Take a note", "New list note", "Search your notes"),
            sampleCommands = listOf("apps open com.google.android.keep", "screen tap \"Take a note\"")
        ),
        "com.google.android.apps.photos" to GoogleAppPlaybook(
            summary = "Google Photos voice-control guide: browse library, search memories, scroll albums.",
            capabilities = listOf("Scroll photos hands-free", "Search by date/subject"),
            voiceWorkflows = listOf(
                "Open Photos: apps open com.google.android.apps.photos",
                "Scroll gallery: screen scroll down"
            ),
            commonUiTargets = listOf("Photos", "Collections", "Search"),
            sampleCommands = listOf("apps open com.google.android.apps.photos", "screen scroll down")
        ),
        "com.google.android.dialer" to GoogleAppPlaybook(
            summary = "Phone by Google voice-control guide: browse recents, dial contacts, speaker toggle.",
            capabilities = listOf("Open recent calls & contacts", "Toggle Speaker / End call"),
            voiceWorkflows = listOf(
                "Open Phone: apps open com.google.android.dialer",
                "Switch tabs: screen tap \"Recents\" or screen tap \"Contacts\""
            ),
            commonUiTargets = listOf("Recents", "Contacts", "Keypad", "Speaker", "End call"),
            sampleCommands = listOf("apps open com.google.android.dialer", "screen tap \"Recents\"")
        )
    )
}
