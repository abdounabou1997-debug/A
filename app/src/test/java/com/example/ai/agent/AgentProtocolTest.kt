package com.example.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentReplyParserTest {

    @Test
    fun toolCallWithArgsJsonString() {
        val r = AgentReplyParser.parse("""{"thought":"need it","tool":"Calculate","argsJson":"{\"expression\":\"2+2\"}","final":""}""")
        r as AgentReply.ToolUse
        assertEquals("calculate", r.name)
        assertEquals(mapOf("expression" to "2+2"), r.args)
        assertEquals("need it", r.thought)
    }

    @Test
    fun toolCallWithArgsObject_andFences() {
        val r = AgentReplyParser.parse("```json\n{\"tool\":\"open_url\",\"args\":{\"url\":\"example.com\"}}\n```")
        r as AgentReply.ToolUse
        assertEquals(mapOf("url" to "example.com"), r.args)
    }

    @Test
    fun finalAnswer() {
        val r = AgentReplyParser.parse("""{"tool":"","argsJson":"{}","final":"All done."}""")
        assertEquals("All done.", (r as AgentReply.Final).text)
    }

    @Test
    fun nullFieldsAreTreatedAsEmpty() {
        val r = AgentReplyParser.parse("""{"tool":null,"final":"Fine."}""")
        assertEquals("Fine.", (r as AgentReply.Final).text)
    }

    @Test
    fun plainTextIsAFinalAnswer() {
        assertEquals("Just chatting.", (AgentReplyParser.parse("Just chatting.") as AgentReply.Final).text)
    }

    @Test
    fun brokenOrEmptyReplies() {
        assertTrue(AgentReplyParser.parse("{\"tool\": ") is AgentReply.Invalid)
        assertTrue(AgentReplyParser.parse("   ") is AgentReply.Invalid)
        assertTrue(AgentReplyParser.parse("""{"thought":"hm"}""") is AgentReply.Invalid)
    }

    @Test
    fun badArgsJsonBecomesNoArgs_soValidationCanExplainWhatIsMissing() {
        val r = AgentReplyParser.parse("""{"tool":"calculate","argsJson":"not json"}""") as AgentReply.ToolUse
        assertTrue(r.args.isEmpty())
    }
}

class AutonomyAndTriggersTest {

    @Test
    fun autonomyLevelsParseFlexibly() {
        assertEquals(AutonomyLevel.HANDS_ON, AutonomyLevel.parse("hands-on"))
        assertEquals(AutonomyLevel.HANDS_ON, AutonomyLevel.parse("AUTO"))
        assertEquals(AutonomyLevel.CAUTIOUS, AutonomyLevel.parse(" Cautious "))
        assertEquals(AutonomyLevel.OFF, AutonomyLevel.parse("off"))
        assertEquals(AutonomyLevel.BALANCED, AutonomyLevel.parse("balanced"))
        assertNull(AutonomyLevel.parse("reckless"))
        assertNull(AutonomyLevel.parse(null))
    }

    @Test
    fun explicitPrefixesAreRecognisedAndStripped() {
        assertTrue(AgentTriggers.explicit("agent: find my build"))
        assertTrue(AgentTriggers.explicit("/agent check things"))
        assertEquals("find my build", AgentTriggers.stripPrefix("Agent:   find my build"))
        assertFalse(AgentTriggers.explicit("the agent was here"))
    }

    @Test
    fun taskLikeMessagesEngageTheAgent() {
        listOf(
            "check the latest build for octo/app and tell me which artifacts it made",
            "summarize my repo and then draft an email to bob@example.com",
            "open my calendar and then set a timer for ten minutes",
            "find the apk file in my sandbox folder and tell me its size"
        ).forEach { assertTrue("should engage: $it", AgentTriggers.shouldEngage(it)) }
    }

    @Test
    fun conversationAndQuestionsDoNot() {
        listOf(
            "tell me a joke about robots please",
            "how do I run a build locally?",
            "what is the difference between a repo and a folder",
            "good morning Sarah, how are you today",
            "ok",
            "explain how a calendar app works"
        ).forEach { assertFalse("should not engage: $it", AgentTriggers.shouldEngage(it)) }
    }
}

class AgentPolicyTest {

    private fun tool(name: String) = com.example.ai.v2.SarahToolRegistry.find(name)!!

    @Test
    fun approvalMatrix() {
        val a = AgentPolicy::needsApproval
        // Tier A
        assertFalse(a(tool("get_time"), AutonomyLevel.CAUTIOUS, false))
        assertTrue(a(tool("set_timer"), AutonomyLevel.CAUTIOUS, false))
        assertFalse(a(tool("set_timer"), AutonomyLevel.BALANCED, false))
        assertFalse(a(tool("set_timer"), AutonomyLevel.HANDS_ON, true))
        // Tier B
        assertTrue(a(tool("open_url"), AutonomyLevel.CAUTIOUS, false))
        assertTrue(a(tool("open_url"), AutonomyLevel.BALANCED, false))
        assertFalse(a(tool("open_url"), AutonomyLevel.HANDS_ON, false))
        assertTrue(a(tool("open_url"), AutonomyLevel.HANDS_ON, true))
        // always ask
        listOf("shell_exec", "github_build").forEach {
            AutonomyLevel.entries.filter { l -> l != AutonomyLevel.OFF }.forEach { level ->
                assertTrue("$it at $level", a(tool(it), level, false))
            }
        }
    }

    @Test
    fun outsideContentToolsAreMarkedUntrusted_andDeviceContentIsWithheldFromTheCloudByDefault() {
        listOf("web_fetch", "github_read", "shell_exec", "notifications_cli", "screen_inspect").forEach {
            assertTrue("$it should be untrusted", it in AgentPolicy.UNTRUSTED_SOURCES)
        }
        val withheld = AgentPolicy.allowedToolNames(shareDeviceContentWithCloud = false)
        assertFalse("screen_inspect" in withheld)
        assertFalse("notifications_cli" in withheld)
        assertTrue("calculate" in withheld)
        assertTrue("screen_inspect" in AgentPolicy.allowedToolNames(shareDeviceContentWithCloud = true))
    }

    @Test
    fun failureDetection() {
        assertTrue(AgentPolicy.looksFailed("SHELL DENIED: Local-Only mode is on"))
        assertTrue(AgentPolicy.looksFailed("I couldn't calculate that: nope"))
        assertFalse(AgentPolicy.looksFailed("2+2 = 4"))
    }
}
