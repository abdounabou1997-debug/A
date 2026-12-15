package com.example.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellPolicyTest {

    private fun user(cmd: String, localOnly: Boolean = false) =
        ShellPolicy.evaluate(cmd, localOnly, agentInitiated = false)

    private fun agent(
        cmd: String,
        roots: List<String> = listOf("/data/user/0/com.example"),
        allowed: String? = "/data/user/0/com.example/files/sarah_sandbox/shell"
    ) = ShellPolicy.evaluate(cmd, false, agentInitiated = true, protectedRoots = roots, allowedWithinProtected = allowed)

    private fun assertDenied(v: ShellPolicy.Verdict, contains: String) {
        assertTrue("expected a denial but got $v", v is ShellPolicy.Verdict.Denied)
        assertTrue((v as ShellPolicy.Verdict.Denied).reason, v.reason.contains(contains, ignoreCase = true))
    }

    @Test
    fun everydayBuildAndFileCommandsAreAllowed() {
        listOf(
            "ls -la", "tar czf out.tgz *", "echo hi | wc -c", "ls ip.txt", "grep curl notes.txt",
            "mkdir -p build && cd build && echo done > a.txt", "sha256sum out.tgz", "gzip -k big.log"
        ).forEach { assertEquals("should allow '$it'", ShellPolicy.Verdict.Allowed, user(it)) }
    }

    @Test
    fun networkClientsAreBlocked_evenBehindPipesWrappersAndPaths() {
        listOf(
            "curl http://x", "echo hi | nc host 1", "FOO=1 wget x", "env nc x 1", "/system/bin/ping 1.1.1.1",
            "sh -c 'curl x'", "xargs ssh host", "ls; telnet host", "echo `dig example.com`", "echo \$(wget -q x)"
        ).forEach { assertDenied(user(it), "network") }
    }

    @Test
    fun privilegeCommandsAreBlocked() {
        listOf("su -c id", "sudo ls", "reboot", "mount -o remount /").forEach { assertDenied(user(it), "privileges") }
    }

    @Test
    fun localOnlyModeBlocksTheShellEntirely() {
        assertDenied(user("ls", localOnly = true), "Local-Only")
    }

    @Test
    fun emptyOversizedAndNulCommandsAreRejected() {
        assertDenied(user("   "), "Empty")
        assertDenied(user("a".repeat(ShellPolicy.MAX_COMMAND_LENGTH + 1)), "longer")
        assertDenied(user("ls\u0000"), "invalid")
    }

    @Test
    fun commandsChosenBySarah_cannotEscapeTheSandboxFolder() {
        assertDenied(agent("cat ../x"), "..")
        assertDenied(agent("cd .. && ls"), "..")
        assertDenied(agent("ls a/../b"), "..")
        assertEquals(ShellPolicy.Verdict.Allowed, agent("ls ..foo"))
    }

    @Test
    fun commandsChosenBySarah_cannotTouchPrivateAppData() {
        assertDenied(agent("cat /data/user/0/com.example/databases/app.db"), "private data")
        assertDenied(agent("cat shared_prefs/secrets.xml"), "stored settings")
        assertEquals(
            ShellPolicy.Verdict.Allowed,
            agent("ls /data/user/0/com.example/files/sarah_sandbox/shell/out")
        )
    }

    @Test
    fun commandsTypedByTheUser_mayInspectTheirOwnAppData() {
        assertEquals(
            ShellPolicy.Verdict.Allowed,
            ShellPolicy.evaluate(
                "ls /data/user/0/com.example/databases", false, agentInitiated = false,
                protectedRoots = listOf("/data/user/0/com.example")
            )
        )
    }

    @Test
    fun commandWordsLookThroughAssignmentsAndWrappers() {
        assertEquals(listOf("env", "nc"), ShellPolicy.commandWords("FOO=1 env nc host 80"))
        assertEquals(listOf("ls", "wc"), ShellPolicy.commandWords("ls | wc -l"))
        assertEquals(listOf("echo"), ShellPolicy.commandWords("echo curl wget"))
    }
}
