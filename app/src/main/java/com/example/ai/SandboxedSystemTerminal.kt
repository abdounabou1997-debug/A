package com.example.ai

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Structured output from executing a command inside Sarah's sandboxed local terminal.
 * Attached directly to [SarahChatMessage] so chat bubbles render live monospace terminal cards.
 */
data class TerminalExecutionBlock(
    val command: String,
    val output: String,
    val exitCode: Int,
    val durationMs: Long,
    val workingDir: String = "/sandbox",
    val isBlocked: Boolean = false,
    val blockedReason: String? = null
)

/**
 * Policy-compliant, zero-shell-escape sandboxed local system terminal for Sarah-Neural v1.
 *
 * Security invariants:
 * 1. Never spawns `/system/bin/sh` or loads dynamic code (`.dex`/`.jar`/`.so`).
 * 2. Strictly rejects shell metacharacters, command chaining, redirection, and privileged binaries.
 * 3. Jails all filesystem inspection (`ls`, `cat`, `pwd`) inside `context.filesDir.canonicalFile`.
 * 4. Computes local system telemetry (`uname`, `uptime`, `free`, `df`, `cpu`, `ps`, `net`, `date`, `whoami`, `env`)
 *    exclusively via Android SDK & JVM APIs.
 */
class SandboxedSystemTerminal(private val context: Context) {

    private val sandboxRoot: File
        get() = context.filesDir.canonicalFile

    fun extractChatCommand(query: String): String? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("!") && trimmed.length > 1) {
            return trimmed.drop(1).trim().takeIf { it.isNotEmpty() }
        }

        val slashPrefixes = listOf("/sh ", "/run ", "/exec ", "/cmd ", "/term ", "/terminal ")
        val lower = trimmed.lowercase(Locale.US)
        for (prefix in slashPrefixes) {
            if (lower.startsWith(prefix)) {
                return trimmed.drop(prefix.length).trim().takeIf { it.isNotEmpty() }
            }
        }

        val colonPrefixes = listOf("run:", "exec:", "shell:", "terminal:", "cmd:")
        for (prefix in colonPrefixes) {
            if (lower.startsWith(prefix)) {
                return trimmed.drop(prefix.length).trim().takeIf { it.isNotEmpty() }
            }
        }

        return null
    }

    fun isLocalSystemCommand(rawCmd: String): Boolean {
        val cmd = rawCmd.trim()
        if (cmd.isEmpty()) return false
        if (validateCommand(cmd) != null) return true
        val verb = cmd.split(Regex("\\s+")).firstOrNull()?.lowercase(Locale.US).orEmpty()
        return verb in SUPPORTED_SYSTEM_VERBS
    }

    /**
     * Returns a non-null denial reason if [rawCmd] violates sandbox security guardrails.
     */
    fun validateCommand(rawCmd: String): String? {
        val cmd = rawCmd.trim()
        if (cmd.isEmpty()) return "Empty command."
        if (cmd.length > MAX_COMMAND_LENGTH) {
            return "Command exceeds sandbox length limit ($MAX_COMMAND_LENGTH chars)."
        }

        for (token in BLOCKED_SHELL_METACHARS) {
            if (cmd.contains(token)) {
                return "Blocked shell metacharacter '$token' — command chaining, piping, and redirection are prohibited in sandbox mode."
            }
        }

        val parts = cmd.split(Regex("\\s+"))
        val verb = parts.first().lowercase(Locale.US).substringAfterLast('/')
        if (verb in BLOCKED_DANGEROUS_VERBS) {
            return "Blocked privileged/destructive command '$verb' — sandbox permits read-only telemetry and app-private inspection only."
        }

        val args = parts.drop(1)
        for (arg in args) {
            val lowerArg = arg.lowercase(Locale.US)
            if (lowerArg.contains("..")) {
                return "Blocked path traversal ('..') — filesystem access is strictly jailed to /sandbox."
            }
            for (forbiddenPrefix in BLOCKED_PATH_PREFIXES) {
                if (lowerArg == forbiddenPrefix || lowerArg.startsWith("$forbiddenPrefix/")) {
                    return "Blocked restricted system path '$arg' — access outside app sandbox is denied."
                }
            }
        }

        return null
    }

    fun execute(rawCmd: String): TerminalExecutionBlock {
        val startMs = SystemClock.elapsedRealtime()
        val cmd = rawCmd.trim()

        val denial = validateCommand(cmd)
        if (denial != null) {
            val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            return TerminalExecutionBlock(
                command = cmd,
                output = "SANDBOX DENIED: $denial",
                exitCode = 126,
                durationMs = elapsed,
                workingDir = VIRTUAL_SANDBOX_PATH,
                isBlocked = true,
                blockedReason = denial
            )
        }

        val parts = cmd.split(Regex("\\s+"))
        val verb = parts[0].lowercase(Locale.US)
        val args = parts.drop(1)

        val (output, exitCode) = when (verb) {
            "help", "syshelp" -> buildHelpText() to 0
            "uname" -> runUname(args) to 0
            "uptime" -> runUptime() to 0
            "date" -> runDate() to 0
            "whoami", "id" -> runWhoAmI() to 0
            "pwd" -> VIRTUAL_SANDBOX_PATH to 0
            "ls", "dir" -> runLs(args.firstOrNull())
            "cat" -> runCat(args.firstOrNull())
            "df" -> runDf() to 0
            "free", "meminfo" -> runFree() to 0
            "cpu", "cpuinfo", "nproc" -> runCpu() to 0
            "ps" -> runPs() to 0
            "net", "netstat" -> runNet() to 0
            "env" -> runEnv() to 0
            "echo" -> args.joinToString(" ") to 0
            "sysinfo" -> runSysInfo() to 0
            else -> "sandbox: '$verb' is not a local system command. Try `help` or `!status`." to 127
        }

        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
        return TerminalExecutionBlock(
            command = cmd,
            output = output,
            exitCode = exitCode,
            durationMs = elapsed,
            workingDir = VIRTUAL_SANDBOX_PATH,
            isBlocked = false,
            blockedReason = null
        )
    }

    private fun buildHelpText(): String = buildString {
        appendLine("Sarah Sandboxed Local Terminal (Jail: $VIRTUAL_SANDBOX_PATH)")
        appendLine("Invoke directly in chat with `!cmd`, `/run cmd`, or `exec: cmd`:")
        appendLine("  uname [-a]     Device kernel, Android SDK, ABI, and hardware")
        appendLine("  uptime         System elapsed uptime & awake duration")
        appendLine("  free           JVM heap & device RAM availability")
        appendLine("  df             App sandbox storage capacity & free space")
        appendLine("  cpu            CPU core count & supported ABIs")
        appendLine("  ps             Current sandboxed app process & thread count")
        appendLine("  net            Active network transport & metered status")
        appendLine("  pwd            Print sandbox root path ($VIRTUAL_SANDBOX_PATH)")
        appendLine("  ls [subdir]    List files inside app-private sandbox")
        appendLine("  cat <file>     Read UTF-8 text file inside app-private sandbox")
        appendLine("  date           Current local date, time & timezone")
        appendLine("  whoami         App sandbox UID, PID, and package identity")
        appendLine("  env            Sanitized runtime environment variables")
        appendLine("  echo <text>    Print text safely inside terminal output")
        appendLine("  sysinfo        Combined hardware & sandbox telemetry snapshot")
        append("  status / tensors / model inspect  Sarah-Neural engine diagnostics")
    }

    private fun runUname(args: List<String>): String {
        val arch = System.getProperty("os.arch") ?: Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val osName = System.getProperty("os.name") ?: "Linux"
        val osVer = System.getProperty("os.version") ?: "android"
        return if (args.contains("-a")) {
            "$osName ${Build.MODEL} $osVer Android/${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) $arch [sandbox]"
        } else {
            "$osName Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) $arch"
        }
    }

    private fun runUptime(): String {
        val elapsedSec = SystemClock.elapsedRealtime() / 1000L
        val awakeSec = SystemClock.uptimeMillis() / 1000L
        return "up ${formatDuration(elapsedSec)} (awake ${formatDuration(awakeSec)}) | load: sandbox-local"
    }

    private fun runDate(): String {
        val tz = TimeZone.getDefault()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z (EEE)", Locale.US).apply {
            timeZone = tz
        }
        return fmt.format(Date())
    }

    private fun runWhoAmI(): String {
        return "user=sarah_sandbox uid=${Process.myUid()} pid=${Process.myPid()} pkg=${context.packageName}"
    }

    private fun runLs(relativePath: String?): Pair<String, Int> {
        val target = resolveSandboxTarget(relativePath)
            ?: return "ls: access denied — path escapes $VIRTUAL_SANDBOX_PATH." to 126
        if (!target.exists()) {
            return "ls: cannot access '${relativePath.orEmpty()}': No such file or directory" to 1
        }
        if (target.isFile) {
            return "-  ${target.length().toString().padStart(9)} B  ${target.name}" to 0
        }
        val children = target.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.US) }))
            .orEmpty()
        if (children.isEmpty()) {
            return "(empty directory)" to 0
        }
        val lines = children.take(MAX_LS_ENTRIES).map { f ->
            val kind = if (f.isDirectory) "d" else "-"
            val sizeStr = if (f.isDirectory) "<DIR>".padStart(9) else "${f.length()} B".padStart(9)
            val suffix = if (f.isDirectory) "/" else ""
            "$kind  $sizeStr  ${f.name}$suffix"
        }
        val extra = if (children.size > MAX_LS_ENTRIES) "\n... (${children.size - MAX_LS_ENTRIES} more entries)" else ""
        return (lines.joinToString("\n") + extra) to 0
    }

    private fun runCat(relativePath: String?): Pair<String, Int> {
        if (relativePath.isNullOrBlank()) {
            return "Usage: cat <sandbox_relative_file>" to 1
        }
        val target = resolveSandboxTarget(relativePath)
            ?: return "cat: access denied — path escapes $VIRTUAL_SANDBOX_PATH." to 126
        if (!target.exists()) {
            return "cat: $relativePath: No such file" to 1
        }
        if (target.isDirectory) {
            return "cat: $relativePath: Is a directory" to 1
        }
        val bytes = runCatching { target.readBytes() }.getOrElse {
            return "cat: unable to read '$relativePath': ${it.localizedMessage}" to 1
        }
        val truncated = bytes.size > MAX_CAT_BYTES
        val slice = if (truncated) bytes.copyOf(MAX_CAT_BYTES) else bytes
        val hasBinary = slice.any { b -> b.toInt() == 0 }
        if (hasBinary) {
            return "cat: '$relativePath' appears to be a binary artifact (${bytes.size} B); refusing raw dump." to 1
        }
        val text = String(slice, Charsets.UTF_8)
        return (if (truncated) "$text\n... [truncated at $MAX_CAT_BYTES B]" else text) to 0
    }

    private fun runDf(): String {
        val stat = runCatching { StatFs(sandboxRoot.absolutePath) }.getOrNull()
        return if (stat != null) {
            val totalMb = stat.totalBytes / (1024L * 1024L)
            val availMb = stat.availableBytes / (1024L * 1024L)
            val usedMb = (totalMb - availMb).coerceAtLeast(0L)
            val pct = if (totalMb > 0L) ((usedMb * 100L) / totalMb).toInt() else 0
            buildString {
                appendLine("Filesystem      Size      Used     Avail  Use%  Mounted on")
                append(
                    String.format(
                        Locale.US,
                        "%-14s %6dMB  %6dMB  %6dMB  %3d%%  %s",
                        "app_sandbox", totalMb, usedMb, availMb, pct, VIRTUAL_SANDBOX_PATH
                    )
                )
            }
        } else {
            "Filesystem: $VIRTUAL_SANDBOX_PATH (StatFs unavailable in host environment)"
        }
    }

    private fun runFree(): String {
        val rt = Runtime.getRuntime()
        val heapMaxMb = rt.maxMemory() / (1024L * 1024L)
        val heapTotalMb = rt.totalMemory() / (1024L * 1024L)
        val heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val hasSysMem = am != null && runCatching { am.getMemoryInfo(memInfo); true }.getOrDefault(false)

        return buildString {
            appendLine("Memory Pool    Total      Used      Free")
            appendLine(
                String.format(
                    Locale.US,
                    "%-12s %6dMB  %6dMB  %6dMB",
                    "JVM Heap", heapMaxMb, heapUsedMb, (heapMaxMb - heapUsedMb).coerceAtLeast(0L)
                )
            )
            appendLine(
                String.format(
                    Locale.US,
                    "%-12s %6dMB  %6dMB  %6dMB",
                    "JVM Alloc", heapTotalMb, heapUsedMb, (heapTotalMb - heapUsedMb).coerceAtLeast(0L)
                )
            )
            if (hasSysMem && memInfo.totalMem > 0L) {
                val sysTotalMb = memInfo.totalMem / (1024L * 1024L)
                val sysAvailMb = memInfo.availMem / (1024L * 1024L)
                val sysUsedMb = (sysTotalMb - sysAvailMb).coerceAtLeast(0L)
                append(
                    String.format(
                        Locale.US,
                        "%-12s %6dMB  %6dMB  %6dMB  (lowMem=%s)",
                        "Device RAM", sysTotalMb, sysUsedMb, sysAvailMb, memInfo.lowMemory
                    )
                )
            } else {
                append("Device RAM   : sandbox-isolated")
            }
        }
    }

    private fun runCpu(): String {
        val cores = Runtime.getRuntime().availableProcessors()
        val abis = Build.SUPPORTED_ABIS.joinToString(", ").ifBlank { System.getProperty("os.arch") ?: "unknown" }
        return buildString {
            appendLine("CPU Cores   : $cores logical processors")
            appendLine("ABIs        : $abis")
            append("Hardware    : ${Build.HARDWARE} / ${Build.BOARD} (${Build.MANUFACTURER} ${Build.MODEL})")
        }
    }

    private fun runPs(): String {
        val threads = Thread.activeCount()
        return buildString {
            appendLine("PID     UID     THREADS  STATE  COMMAND")
            append(
                String.format(
                    Locale.US,
                    "%-7d %-7d %-8d %-6s %s",
                    Process.myPid(), Process.myUid(), threads, "RUN", context.packageName
                )
            )
        }
    }

    private fun runNet(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Network: ConnectivityManager unavailable"
        val active = cm.activeNetwork ?: return "Network: OFFLINE (no active transport)"
        val caps = cm.getNetworkCapabilities(active) ?: return "Network: OFFLINE (no capabilities)"
        val transports = buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("WIFI")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("CELLULAR")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ETHERNET")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
        }.ifEmpty { listOf("OTHER") }
        val internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return "Network: ${if (internet) "ONLINE" else "LOCAL"} | transport=${transports.joinToString("+")} | unmetered=$unmetered"
    }

    private fun runEnv(): String = buildString {
        appendLine("SANDBOX_ROOT=$VIRTUAL_SANDBOX_PATH")
        appendLine("APP_PACKAGE=${context.packageName}")
        appendLine("ANDROID_SDK=${Build.VERSION.SDK_INT}")
        appendLine("ANDROID_RELEASE=${Build.VERSION.RELEASE}")
        appendLine("LOCALE=${Locale.getDefault()}")
        appendLine("TIMEZONE=${TimeZone.getDefault().id}")
        append("SARAH_ENGINE=Sarah-Neural-v1")
    }

    private fun runSysInfo(): String = buildString {
        appendLine("OS      : Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | ${Build.MODEL}")
        appendLine("CPU     : ${Runtime.getRuntime().availableProcessors()} cores (${Build.SUPPORTED_ABIS.firstOrNull() ?: "jvm"})")
        appendLine("Uptime  : ${runUptime()}")
        appendLine("Process : pid=${Process.myPid()} uid=${Process.myUid()} threads=${Thread.activeCount()}")
        append("Sandbox : $VIRTUAL_SANDBOX_PATH (${sandboxRoot.listFiles()?.size ?: 0} items)")
    }

    private fun resolveSandboxTarget(relativePath: String?): File? {
        val root = sandboxRoot
        val clean = relativePath?.trim()?.removePrefix("/")?.removePrefix("./").orEmpty()
        val candidate = if (clean.isEmpty()) root else File(root, clean)
        val canonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        val rootPath = root.path
        val candidatePath = canonical.path
        if (candidatePath != rootPath && !candidatePath.startsWith("$rootPath${File.separator}")) {
            return null
        }
        return canonical
    }

    private fun formatDuration(totalSeconds: Long): String {
        val hours = totalSeconds / 3600L
        val mins = (totalSeconds % 3600L) / 60L
        val secs = totalSeconds % 60L
        return String.format(Locale.US, "%dh %02dm %02ds", hours, mins, secs)
    }

    companion object {
        const val VIRTUAL_SANDBOX_PATH = "/sandbox"
        private const val MAX_COMMAND_LENGTH = 512
        private const val MAX_LS_ENTRIES = 40
        private const val MAX_CAT_BYTES = 4096

        val SUPPORTED_SYSTEM_VERBS = setOf(
            "help", "syshelp", "uname", "uptime", "date", "whoami", "id",
            "pwd", "ls", "dir", "cat", "df", "free", "meminfo",
            "cpu", "cpuinfo", "nproc", "ps", "net", "netstat", "env", "echo", "sysinfo"
        )

        private val BLOCKED_SHELL_METACHARS = listOf(
            ";", "&&", "||", "|", "`", "$(", ">", "<", "\n", "\r", "\u0000"
        )

        private val BLOCKED_DANGEROUS_VERBS = setOf(
            "rm", "rmdir", "su", "sudo", "sh", "bash", "zsh", "ash",
            "chmod", "chown", "chgrp", "kill", "killall", "pkill",
            "dd", "mkfs", "mount", "umount", "reboot", "shutdown",
            "pm", "am", "setprop", "getprop", "insmod", "rmmod",
            "curl", "wget", "nc", "netcat", "telnet", "ssh", "scp",
            "dalvikvm", "dex2oat", "app_process"
        )

        private val BLOCKED_PATH_PREFIXES = listOf(
            "/etc", "/system", "/proc", "/dev", "/root", "/data", "/sdcard", "/storage", "/vendor", "/apex"
        )
    }
}
