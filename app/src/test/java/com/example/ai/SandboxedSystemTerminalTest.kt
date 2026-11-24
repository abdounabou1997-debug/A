package com.example.ai

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SandboxedSystemTerminalTest {

    private lateinit var terminal: SandboxedSystemTerminal
    private lateinit var sandboxFilesDir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        terminal = SandboxedSystemTerminal(context)
        sandboxFilesDir = context.filesDir
        sandboxFilesDir.mkdirs()
    }

    @Test
    fun extractChatCommand_parsesExplicitTerminalPrefixesOnly() {
        assertEquals("uname -a", terminal.extractChatCommand("!uname -a"))
        assertEquals("free", terminal.extractChatCommand("/run free"))
        assertEquals("ls", terminal.extractChatCommand("exec: ls"))
        assertEquals("status", terminal.extractChatCommand("/sh status"))
        assertNull(terminal.extractChatCommand("Hey Sarah, how are you doing today?"))
        assertNull(terminal.extractChatCommand("!"))
    }

    @Test
    fun execute_runsSafeLocalSystemCommands() {
        val uname = terminal.execute("uname -a")
        assertEquals(0, uname.exitCode)
        assertFalse(uname.isBlocked)
        assertTrue(uname.output.contains("Android"))

        val pwd = terminal.execute("pwd")
        assertEquals(0, pwd.exitCode)
        assertEquals(SandboxedSystemTerminal.VIRTUAL_SANDBOX_PATH, pwd.output)

        val free = terminal.execute("free")
        assertEquals(0, free.exitCode)
        assertTrue(free.output.contains("JVM Heap"))

        val cpu = terminal.execute("cpu")
        assertEquals(0, cpu.exitCode)
        assertTrue(cpu.output.contains("CPU Cores"))

        val echo = terminal.execute("echo hello sarah sandbox")
        assertEquals(0, echo.exitCode)
        assertEquals("hello sarah sandbox", echo.output)
    }

    @Test
    fun execute_lsAndCatReadFilesStrictlyInsideAppSandbox() {
        val testFile = File(sandboxFilesDir, "sandbox_note.txt")
        testFile.writeText("Sarah sandbox verification line")

        val ls = terminal.execute("ls")
        assertEquals(0, ls.exitCode)
        assertTrue(ls.output.contains("sandbox_note.txt"))

        val cat = terminal.execute("cat sandbox_note.txt")
        assertEquals(0, cat.exitCode)
        assertTrue(cat.output.contains("Sarah sandbox verification line"))

        testFile.delete()
    }

    @Test
    fun execute_blocksShellInjectionAndDangerousCommands() {
        val chained = terminal.execute("ls && rm -rf /")
        assertTrue(chained.isBlocked)
        assertEquals(126, chained.exitCode)
        assertNotNull(chained.blockedReason)

        val piped = terminal.execute("echo secret | cat")
        assertTrue(piped.isBlocked)
        assertEquals(126, piped.exitCode)

        val privileged = terminal.execute("su")
        assertTrue(privileged.isBlocked)
        assertEquals(126, privileged.exitCode)

        val destructive = terminal.execute("rm sandbox_note.txt")
        assertTrue(destructive.isBlocked)
        assertEquals(126, destructive.exitCode)
    }

    @Test
    fun execute_blocksPathTraversalAndSystemPaths() {
        val traversal = terminal.execute("cat ../../etc/passwd")
        assertTrue(traversal.isBlocked)
        assertEquals(126, traversal.exitCode)

        val systemDir = terminal.execute("ls /system/bin")
        assertTrue(systemDir.isBlocked)
        assertEquals(126, systemDir.exitCode)
    }
}
