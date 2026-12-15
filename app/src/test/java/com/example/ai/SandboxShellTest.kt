package com.example.ai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Runs against the host's /bin/sh; on a phone the same code uses /system/bin/sh. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SandboxShellTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun shell(path: String = "/bin/sh") = SandboxShell(File(tmp.root, "shell"), path)

    @Test
    fun runsACommandAndCapturesOutputAndExitCode() = runBlocking {
        val ok = shell().run("echo hello")
        assertEquals(0, ok.exitCode)
        assertEquals("hello", ok.output.trim())
        assertFalse(ok.timedOut)

        assertEquals(3, shell().run("exit 3").exitCode)
    }

    @Test
    fun stderrIsMergedIntoTheOutput() = runBlocking {
        val r = shell().run("echo oops 1>&2")
        assertTrue(r.output.contains("oops"))
    }

    @Test
    fun runsInsideTheSandboxFolder_andFilesPersistBetweenCommands() = runBlocking {
        val sh = shell()
        sh.run("echo built > artifact.txt")
        val r = sh.run("cat artifact.txt && pwd")
        assertTrue(r.output.contains("built"))
        assertTrue(r.output.trim().endsWith("shell"))
        assertTrue(File(tmp.root, "shell/artifact.txt").exists())
    }

    @Test
    fun theEnvironmentIsScrubbed() = runBlocking {
        val r = shell().run("env")
        assertFalse(r.output.contains("GITHUB"))
        assertFalse(r.output.contains("JAVA_HOME"))
        assertTrue(r.output.contains("HOME="))
        assertTrue(r.output.contains("TERM=dumb"))
    }

    @Test
    fun aRunawayCommandIsStoppedAtTheTimeLimit() = runBlocking {
        val r = shell().run("sleep 5", timeoutMs = 300)
        assertTrue(r.timedOut)
        assertEquals(137, r.exitCode)
        assertTrue("took ${r.durationMs} ms", r.durationMs < 4000)
        assertTrue(r.render().contains("time limit"))
    }

    @Test
    fun hugeOutputIsCapped() = runBlocking {
        val r = shell().run("head -c 100000 /dev/zero | tr '\\0' 'a'", maxOutputBytes = 1000)
        assertTrue(r.truncated)
        assertTrue("output was ${r.output.length} chars", r.output.length <= 1000)
        assertTrue(r.render().contains("truncated"))
    }

    @Test
    fun aMissingShellBinaryIsReportedNotThrown() = runBlocking {
        val r = shell("/nonexistent/sh").run("echo hi")
        assertEquals(127, r.exitCode)
        assertTrue(r.output.contains("Couldn't start"))
    }
}
