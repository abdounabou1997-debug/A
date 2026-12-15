package com.example.ai

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Guardrails for Sarah's real shell. This is a convenience filter, not a security boundary: the
 * shell runs as the app's own Android user, so the real protections are the Local-Only rule,
 * the confirmation card for model-initiated commands, the timeout/output caps, and the audit log.
 */
object ShellPolicy {

    sealed interface Verdict {
        data object Allowed : Verdict
        data class Denied(val reason: String) : Verdict
    }

    const val MAX_COMMAND_LENGTH = 2000

    /** Network clients are blocked so the shell cannot bypass Sarah's NetworkGate / Local-Only guarantee. */
    private val NETWORK_TOOLS = setOf(
        "nc", "netcat", "ncat", "socat", "wget", "curl", "telnet", "ssh", "scp", "sftp", "ftp",
        "ftpget", "ftpput", "tftp", "nslookup", "dig", "host", "ping", "ping6", "traceroute",
        "ifconfig", "netstat", "ss", "ip", "nmap"
    )

    private val PRIVILEGE_TOOLS = setOf(
        "su", "sudo", "mount", "umount", "reboot", "shutdown", "mkfs", "insmod", "rmmod", "chroot", "setenforce"
    )

    private val WRAPPERS = setOf(
        "env", "nohup", "exec", "command", "time", "xargs", "busybox", "toybox", "timeout", "nice", "setsid", "eval", "sh", "bash"
    )

    private val SEGMENT_SPLIT = Regex("""[;&|()`\n]|\$\(""")
    private val ASSIGNMENT = Regex("""^[A-Za-z_][A-Za-z0-9_]*=.*""")

    /** Command words: the first word of each pipeline/list segment, looking through wrappers like env or xargs. */
    fun commandWords(command: String): List<String> {
        val words = mutableListOf<String>()
        for (segment in command.split(SEGMENT_SPLIT)) {
            val tokens = segment.trim().split(Regex("""\s+""")).map { it.trim('"', '\'') }.filter { it.isNotEmpty() }
            var i = 0
            while (i < tokens.size && ASSIGNMENT.matches(tokens[i])) i++
            while (i < tokens.size) {
                val name = tokens[i].substringAfterLast('/').lowercase(Locale.US)
                words += name
                if (name in WRAPPERS) {
                    i++
                    while (i < tokens.size && (tokens[i].startsWith("-") || ASSIGNMENT.matches(tokens[i]))) i++
                } else {
                    break
                }
            }
        }
        return words
    }

    /**
     * @param protectedRoots the app's private data directories (shell must not touch them when the model chose the command)
     * @param allowedWithinProtected the sandbox folder that is allowed even though it lives inside a protected root
     */
    fun evaluate(
        command: String,
        localOnly: Boolean,
        agentInitiated: Boolean,
        protectedRoots: List<String> = emptyList(),
        allowedWithinProtected: String? = null
    ): Verdict {
        val text = command.trim()
        if (text.isEmpty()) return Verdict.Denied("Empty command.")
        if (text.length > MAX_COMMAND_LENGTH) return Verdict.Denied("Command is longer than $MAX_COMMAND_LENGTH characters.")
        if (text.contains('\u0000')) return Verdict.Denied("Command contains an invalid character.")
        if (localOnly) {
            return Verdict.Denied(
                "Local-Only mode is on, and a shell could reach the network. Turn Local-Only off to use the shell."
            )
        }
        for (word in commandWords(text)) {
            if (word in NETWORK_TOOLS) {
                return Verdict.Denied(
                    "'$word' is a network tool. It is disabled so the shell can't bypass Sarah's network gate. " +
                        "Use the web and GitHub tools instead."
                )
            }
            if (word in PRIVILEGE_TOOLS) {
                return Verdict.Denied("'$word' needs privileges this app doesn't have and is blocked.")
            }
        }
        if (agentInitiated) {
            if (Regex("""(^|[\s/'"=])\.\.($|[\s/'";|&])""").containsMatchIn(text)) {
                return Verdict.Denied("Commands chosen by Sarah can't use '..' to leave the sandbox folder.")
            }
            var scan = text
            if (allowedWithinProtected != null) scan = scan.replace(allowedWithinProtected, "")
            for (root in protectedRoots) {
                if (root.isNotEmpty() && scan.contains(root)) {
                    return Verdict.Denied("Commands chosen by Sarah can't touch the app's private data folders.")
                }
            }
            if (Regex("""shared_prefs|datastore|/databases\b|proc/self/environ""").containsMatchIn(scan)) {
                return Verdict.Denied("Commands chosen by Sarah can't read the app's stored settings or databases.")
            }
        }
        return Verdict.Allowed
    }
}

data class ShellResult(
    val exitCode: Int,
    val output: String,
    val timedOut: Boolean,
    val truncated: Boolean,
    val durationMs: Long
) {
    /** Text shown in the terminal or chat. */
    fun render(): String = buildString {
        if (output.isNotEmpty()) {
            append(output.trimEnd('\n'))
            append('\n')
        }
        if (truncated) append("[output truncated]\n")
        if (timedOut) append("[stopped: time limit reached]\n")
        append("[exit $exitCode, ${durationMs} ms]")
    }
}

/**
 * Runs one command with `sh -c` inside Sarah's private sandbox folder, with a scrubbed environment,
 * a hard time limit and an output cap. Pure JVM except for the folder lookup, so it is unit-tested.
 */
class SandboxShell(
    private val workDir: File,
    private val shellPath: String = "/system/bin/sh"
) {
    constructor(context: Context) : this(File(context.filesDir, SANDBOX_SUBDIR))

    val sandboxPath: String get() = workDir.absolutePath

    suspend fun run(
        command: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        maxOutputBytes: Int = MAX_OUTPUT_BYTES
    ): ShellResult = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
        fun elapsedMs() = (System.nanoTime() - startNs) / 1_000_000L

        val tmpDir = File(workDir, "tmp")
        try {
            workDir.mkdirs()
            tmpDir.mkdirs()
        } catch (e: SecurityException) {
            return@withContext ShellResult(127, "Couldn't prepare the sandbox folder: ${e.message}", false, false, elapsedMs())
        }

        val builder = ProcessBuilder(shellPath, "-c", command)
            .directory(workDir)
            .redirectErrorStream(true)
        builder.environment().apply {
            clear()
            put("PATH", "/system/bin:/system/xbin:/usr/bin:/bin")
            put("HOME", workDir.absolutePath)
            put("TMPDIR", tmpDir.absolutePath)
            put("TERM", "dumb")
        }

        val process = try {
            builder.start()
        } catch (e: IOException) {
            return@withContext ShellResult(127, "Couldn't start the shell: ${e.message}", false, false, elapsedMs())
        }

        val buffer = ByteArrayOutputStream()
        val truncated = AtomicBoolean(false)
        val reader = Thread {
            try {
                process.inputStream.use { input ->
                    val chunk = ByteArray(4096)
                    while (true) {
                        val n = input.read(chunk)
                        if (n < 0) break
                        val room = maxOutputBytes - synchronized(buffer) { buffer.size() }
                        if (room > 0) synchronized(buffer) { buffer.write(chunk, 0, minOf(n, room)) }
                        if (n > room) truncated.set(true)
                    }
                }
            } catch (_: IOException) {
                // process was destroyed
            }
        }.apply { isDaemon = true; start() }

        val deadlineNs = startNs + timeoutMs * 1_000_000L
        var exit: Int? = null
        while (exit == null && System.nanoTime() < deadlineNs) {
            exit = try {
                process.exitValue()
            } catch (_: IllegalThreadStateException) {
                Thread.sleep(25)
                null
            }
        }

        var timedOut = false
        if (exit == null) {
            timedOut = true
            process.destroy()
            Thread.sleep(250)
            val stillRunning = try { process.exitValue(); false } catch (_: IllegalThreadStateException) { true }
            if (stillRunning && Build.VERSION.SDK_INT >= 26) process.destroyForcibly()
        }
        reader.join(1000)

        val exitCode: Int = exit ?: 137
        val text = synchronized(buffer) { String(buffer.toByteArray(), Charsets.UTF_8) }
        ShellResult(exitCode, text, timedOut, truncated.get(), elapsedMs())
    }

    companion object {
        const val SANDBOX_SUBDIR = "sarah_sandbox/shell"
        const val DEFAULT_TIMEOUT_MS = 20_000L
        const val MAX_OUTPUT_BYTES = 16_384
    }
}
